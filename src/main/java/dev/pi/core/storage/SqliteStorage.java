package dev.pi.core.storage;

import dev.pi.api.ErrorCode;
import dev.pi.api.PiException;
import dev.pi.api.PiResult;
import dev.pi.api.storage.Storage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class SqliteStorage implements Storage {

    private static final Logger LOG = LoggerFactory.getLogger("pi.storage");

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "pi-storage");
        thread.setDaemon(true);
        return thread;
    });

    private volatile Connection connection;
    private volatile Path databasePath;

    public void bindServer(MinecraftServer server) {
        if (connection != null) {
            return;
        }
        try {
            Path world = server.getWorldPath(LevelResource.ROOT);
            Path directory = world.resolve("pi");
            Files.createDirectories(directory);
            databasePath = directory.resolve("pi.db");

            Class.forName("org.sqlite.JDBC");
            Connection opened = DriverManager.getConnection("jdbc:sqlite:" + databasePath.toAbsolutePath());
            try (Statement statement = opened.createStatement()) {
                statement.execute("PRAGMA journal_mode=WAL");
                statement.execute("PRAGMA busy_timeout=5000");
                statement.execute("PRAGMA foreign_keys=ON");
            }
            connection = opened;
            LOG.info("SQLite storage opened at {}", databasePath);
        } catch (Exception ex) {
            LOG.error("failed to open SQLite storage", ex);
        }
    }

    public boolean isOpen() {
        return connection != null;
    }

    public void shutdown() {
        executor.execute(() -> {
            try {
                if (connection != null) {
                    connection.close();
                }
            } catch (SQLException ex) {
                LOG.error("failed to close SQLite storage", ex);
            }
        });
        executor.shutdown();
        try {
            executor.awaitTermination(15, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public StorageNamespace namespace(String moduleId) {
        return new SqlNamespace(moduleId);
    }

    @Override
    public CompletableFuture<Void> migrate(StorageNamespace namespace) {
        return CompletableFuture.completedFuture(null);
    }

    private Connection connection() {
        Connection current = connection;
        if (current == null) {
            throw new PiException(ErrorCode.UNAVAILABLE, "SQLite storage is not initialized");
        }
        return current;
    }

    private <T> CompletableFuture<T> supply(SqlCallable<T> call) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return call.call(connection());
            } catch (SQLException ex) {
                throw new PiException(ErrorCode.STORAGE_ERROR, ex.getMessage(), ex);
            }
        }, executor);
    }

    private static void bind(PreparedStatement statement, Object... params) throws SQLException {
        for (int index = 0; index < params.length; index++) {
            Object param = params[index];
            if (param == null) {
                statement.setObject(index + 1, null);
            } else if (param instanceof Boolean value) {
                statement.setInt(index + 1, value ? 1 : 0);
            } else {
                statement.setObject(index + 1, param);
            }
        }
    }

    private static Row mapRow(ResultSet resultSet) throws SQLException {
        ResultSetMetaData meta = resultSet.getMetaData();
        Map<String, Object> values = new LinkedHashMap<>();
        for (int index = 1; index <= meta.getColumnCount(); index++) {
            values.put(meta.getColumnLabel(index).toLowerCase(), resultSet.getObject(index));
        }
        return new MapRow(values);
    }

    @FunctionalInterface
    private interface SqlCallable<T> {
        T call(Connection connection) throws SQLException;
    }

    private final class SqlNamespace implements StorageNamespace {

        private final String prefix;

        private SqlNamespace(String moduleId) {
            this.prefix = "pi_" + moduleId + "_";
        }

        @Override
        public String table(String name) {
            return prefix + name;
        }

        @Override
        public CompletableFuture<Integer> execute(String sql, Object... params) {
            return supply(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    bind(statement, params);
                    return statement.executeUpdate();
                }
            });
        }

        @Override
        public CompletableFuture<List<Row>> query(String sql, Object... params) {
            return supply(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    bind(statement, params);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        List<Row> rows = new ArrayList<>();
                        while (resultSet.next()) {
                            rows.add(mapRow(resultSet));
                        }
                        return List.copyOf(rows);
                    }
                }
            });
        }

        @Override
        public CompletableFuture<Long> insert(String sql, Object... params) {
            return supply(connection -> {
                try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    bind(statement, params);
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        return keys.next() ? keys.getLong(1) : -1L;
                    }
                }
            });
        }

        @Override
        public CompletableFuture<PiResult<Void>> transaction(Consumer<Transaction> work) {
            return CompletableFuture.supplyAsync(() -> {
                Connection current;
                try {
                    current = connection();
                } catch (PiException ex) {
                    return PiResult.fail(ex.code(), ex.getMessage());
                }
                try {
                    current.setAutoCommit(false);
                    work.accept(new SqlTransaction(current));
                    current.commit();
                    return PiResult.ok(null);
                } catch (Exception ex) {
                    try {
                        current.rollback();
                    } catch (SQLException rollbackError) {
                        LOG.error("failed to rollback transaction", rollbackError);
                    }
                    if (ex instanceof PiException piException) {
                        return PiResult.fail(piException.code(), piException.getMessage());
                    }
                    return PiResult.fail(ErrorCode.STORAGE_ERROR, ex.getMessage());
                } finally {
                    try {
                        current.setAutoCommit(true);
                    } catch (SQLException ignored) {
                        // connection is closed or broken; next operation will surface it
                    }
                }
            }, executor);
        }
    }

    private static final class SqlTransaction implements Transaction {

        private final Connection connection;

        private SqlTransaction(Connection connection) {
            this.connection = connection;
        }

        @Override
        public int execute(String sql, Object... params) {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bind(statement, params);
                return statement.executeUpdate();
            } catch (SQLException ex) {
                throw new PiException(ErrorCode.STORAGE_ERROR, ex.getMessage(), ex);
            }
        }

        @Override
        public long insert(String sql, Object... params) {
            try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bind(statement, params);
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    return keys.next() ? keys.getLong(1) : -1L;
                }
            } catch (SQLException ex) {
                throw new PiException(ErrorCode.STORAGE_ERROR, ex.getMessage(), ex);
            }
        }

        @Override
        public List<Row> query(String sql, Object... params) {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bind(statement, params);
                try (ResultSet resultSet = statement.executeQuery()) {
                    List<Row> rows = new ArrayList<>();
                    while (resultSet.next()) {
                        rows.add(mapRow(resultSet));
                    }
                    return List.copyOf(rows);
                }
            } catch (SQLException ex) {
                throw new PiException(ErrorCode.STORAGE_ERROR, ex.getMessage(), ex);
            }
        }
    }

    private record MapRow(Map<String, Object> values) implements Row {

        @Override
        public String getString(String column) {
            Object value = values.get(column.toLowerCase());
            return value == null ? null : value.toString();
        }

        @Override
        public int getInt(String column) {
            Object value = values.get(column.toLowerCase());
            return value instanceof Number number ? number.intValue() : 0;
        }

        @Override
        public long getLong(String column) {
            Object value = values.get(column.toLowerCase());
            return value instanceof Number number ? number.longValue() : 0L;
        }

        @Override
        public boolean getBoolean(String column) {
            Object value = values.get(column.toLowerCase());
            if (value instanceof Boolean bool) {
                return bool;
            }
            if (value instanceof Number number) {
                return number.intValue() != 0;
            }
            return value != null && Boolean.parseBoolean(value.toString());
        }

        @Override
        public Optional<String> getStringOpt(String column) {
            return Optional.ofNullable(getString(column));
        }
    }
}