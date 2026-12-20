package dev.pi.api.storage;

import dev.pi.api.ErrorCode;
import dev.pi.api.PiException;
import dev.pi.api.PiResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaMigrationsTest {

    @Test
    void freshDatabaseAppliesAllMigrationsOnce() {
        FakeNamespace namespace = new FakeNamespace();
        SchemaMigrations.apply(namespace, "demo", sample()).join();
        assertEquals(2, namespace.version("demo"));
        assertEquals(2, namespace.executed.size());

        namespace.executed.clear();
        SchemaMigrations.apply(namespace, "demo", sample()).join();
        assertTrue(namespace.executed.isEmpty());
    }

    @Test
    void existingVersionRunsOnlyPendingMigrations() {
        FakeNamespace namespace = new FakeNamespace();
        namespace.versions.put("demo", 1);
        SchemaMigrations.apply(namespace, "demo", sample()).join();
        assertEquals(2, namespace.version("demo"));
        assertEquals(List.of("CREATE B"), namespace.executed);

        FakeNamespace upToDate = new FakeNamespace();
        upToDate.versions.put("demo", 2);
        SchemaMigrations.apply(upToDate, "demo", sample()).join();
        assertTrue(upToDate.executed.isEmpty());
    }

    @Test
    void failedMigrationRollsBackVersion() {
        FakeNamespace namespace = new FakeNamespace();
        namespace.failOn = "CREATE B";
        CompletionException error = assertThrows(CompletionException.class,
                () -> SchemaMigrations.apply(namespace, "demo", sample()).join());
        assertTrue(error.getCause() instanceof PiException);
        assertEquals(1, namespace.version("demo"));
    }

    @Test
    void emptyMigrationListIsNoop() {
        FakeNamespace namespace = new FakeNamespace();
        SchemaMigrations.apply(namespace, "empty", List.of()).join();
        assertEquals(0, namespace.version("empty"));
    }

    private static List<SchemaMigrations.Migration> sample() {
        return List.of(
                new SchemaMigrations.Migration(1, "CREATE A"),
                new SchemaMigrations.Migration(2, "CREATE B"));
    }

    private static final class FakeNamespace implements Storage.StorageNamespace {

        final Map<String, Integer> versions = new HashMap<>();
        final List<String> executed = new ArrayList<>();
        String failOn;

        int version(String module) {
            return versions.getOrDefault(module, 0);
        }

        @Override
        public String table(String name) {
            return "fake_" + name;
        }

        @Override
        public CompletableFuture<Integer> execute(String sql, Object... params) {
            return CompletableFuture.completedFuture(0);
        }

        @Override
        public CompletableFuture<List<Storage.Row>> query(String sql, Object... params) {
            String module = params.length > 0 ? String.valueOf(params[0]) : "";
            if (versions.containsKey(module)) {
                return CompletableFuture.completedFuture(List.of(new FakeRow(Map.of("version", versions.get(module)))));
            }
            return CompletableFuture.completedFuture(List.of());
        }

        @Override
        public CompletableFuture<Long> insert(String sql, Object... params) {
            return CompletableFuture.completedFuture(1L);
        }

        @Override
        public CompletableFuture<PiResult<Void>> transaction(Consumer<Storage.Transaction> work) {
            Map<String, Integer> staged = new HashMap<>(versions);
            List<String> stagedStatements = new ArrayList<>();
            try {
                work.accept(new Storage.Transaction() {
                    @Override
                    public int execute(String sql, Object... params) {
                        if (failOn != null && sql.contains(failOn)) {
                            throw new PiException(ErrorCode.STORAGE_ERROR, "boom");
                        }
                        if (sql.contains("pi_schema_version")) {
                            staged.put(String.valueOf(params[0]), ((Number) params[1]).intValue());
                        } else {
                            stagedStatements.add(sql);
                        }
                        return 1;
                    }

                    @Override
                    public long insert(String sql, Object... params) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public List<Storage.Row> query(String sql, Object... params) {
                        throw new UnsupportedOperationException();
                    }
                });
            } catch (PiException ex) {
                return CompletableFuture.completedFuture(PiResult.fail(ex.code(), ex.getMessage()));
            }
            versions.putAll(staged);
            executed.addAll(stagedStatements);
            return CompletableFuture.completedFuture(PiResult.ok(null));
        }
    }

    private record FakeRow(Map<String, Object> values) implements Storage.Row {

        @Override
        public String getString(String column) {
            Object value = values.get(column);
            return value == null ? null : value.toString();
        }

        @Override
        public int getInt(String column) {
            Object value = values.get(column);
            return value instanceof Number number ? number.intValue() : 0;
        }

        @Override
        public long getLong(String column) {
            Object value = values.get(column);
            return value instanceof Number number ? number.longValue() : 0L;
        }

        @Override
        public boolean getBoolean(String column) {
            Object value = values.get(column);
            return value instanceof Boolean bool ? bool : value != null && Boolean.parseBoolean(value.toString());
        }

        @Override
        public Optional<String> getStringOpt(String column) {
            return Optional.ofNullable(getString(column));
        }
    }
}
