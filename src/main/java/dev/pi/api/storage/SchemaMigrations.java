package dev.pi.api.storage;

import dev.pi.api.ErrorCode;
import dev.pi.api.PiException;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class SchemaMigrations {

    private static final String VERSION_TABLE_SQL = """
            CREATE TABLE IF NOT EXISTS pi_schema_version (
                module TEXT PRIMARY KEY,
                version INTEGER NOT NULL,
                applied_at INTEGER NOT NULL
            )
            """;

    private SchemaMigrations() {
    }

    public static CompletableFuture<Void> apply(Storage.StorageNamespace namespace, String module,
                                                List<Migration> migrations) {
        List<Migration> sorted = migrations.stream()
                .sorted(Comparator.comparingInt(Migration::version))
                .toList();
        return namespace.execute(VERSION_TABLE_SQL)
                .thenCompose(ignored -> namespace.query(
                        "SELECT version FROM pi_schema_version WHERE module = ?", module))
                .thenCompose(rows -> {
                    int current = rows.isEmpty() ? 0 : rows.get(0).getInt("version");
                    CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
                    for (Migration migration : sorted) {
                        if (migration.version() <= current) {
                            continue;
                        }
                        chain = chain.thenCompose(ignored -> applyOne(namespace, module, migration));
                    }
                    return chain;
                });
    }

    private static CompletableFuture<Void> applyOne(Storage.StorageNamespace namespace, String module,
                                                    Migration migration) {
        return namespace.transaction(tx -> {
            for (String statement : migration.statements()) {
                tx.execute(statement);
            }
            tx.execute("INSERT OR REPLACE INTO pi_schema_version(module, version, applied_at) VALUES(?,?,?)",
                    module, migration.version(), System.currentTimeMillis());
        }).thenAccept(result -> {
            if (!result.ok()) {
                throw new PiException(result.error() == null ? ErrorCode.STORAGE_ERROR : result.error(),
                        result.message() == null ? "schema migration failed: " + module : result.message());
            }
        });
    }

    public record Migration(int version, List<String> statements) {

        public Migration(int version, String... statements) {
            this(version, List.of(statements));
        }
    }
}
