package dev.pi.module.tools;

import dev.pi.api.storage.Storage;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class ToolsStore {

    private final Storage.StorageNamespace namespace;
    private final String cooldowns;
    private final String autoClaims;

    public ToolsStore(Storage.StorageNamespace namespace) {
        this.namespace = namespace;
        this.cooldowns = namespace.table("kit_cooldowns");
        this.autoClaims = namespace.table("kit_auto_claims");
    }

    public CompletableFuture<Void> init() {
        return namespace.execute("""
                        CREATE TABLE IF NOT EXISTS %s (
                            player_uuid TEXT NOT NULL,
                            kit         TEXT NOT NULL,
                            until       BIGINT NOT NULL,
                            PRIMARY KEY (player_uuid, kit)
                        )
                        """.formatted(cooldowns))
                .thenCompose(ignored -> namespace.execute("""
                        CREATE TABLE IF NOT EXISTS %s (
                            player_uuid TEXT NOT NULL,
                            kit         TEXT NOT NULL,
                            claimed_at  BIGINT NOT NULL,
                            PRIMARY KEY (player_uuid, kit)
                        )
                        """.formatted(autoClaims)))
                .thenCompose(ignored -> namespace.execute("""
                        CREATE TABLE IF NOT EXISTS pi_schema_version (
                            module TEXT PRIMARY KEY,
                            version INTEGER NOT NULL,
                            applied_at INTEGER NOT NULL
                        )
                        """))
                .thenCompose(ignored -> namespace.execute(
                        "INSERT OR IGNORE INTO pi_schema_version(module, version, applied_at) VALUES('tools', 1, ?)",
                        System.currentTimeMillis()))
                .thenApply(ignored -> null);
    }

    public Map<String, Long> loadCooldowns() {
        List<Storage.Row> rows = namespace.query(
                "SELECT player_uuid, kit, until FROM " + cooldowns).join();
        Map<String, Long> result = new HashMap<>();
        for (Storage.Row row : rows) {
            result.put(key(row.getString("player_uuid"), row.getString("kit")), row.getLong("until"));
        }
        return result;
    }

    public CompletableFuture<Void> setCooldown(UUID player, String kit, long until) {
        return namespace.execute(
                "INSERT INTO " + cooldowns + "(player_uuid, kit, until) VALUES(?,?,?)"
                        + " ON CONFLICT(player_uuid, kit) DO UPDATE SET until=excluded.until",
                player.toString(), kit, until).thenApply(ignored -> null);
    }

    public Set<String> loadAutoClaims() {
        List<Storage.Row> rows = namespace.query(
                "SELECT player_uuid, kit FROM " + autoClaims).join();
        Set<String> result = new HashSet<>();
        for (Storage.Row row : rows) {
            result.add(key(row.getString("player_uuid"), row.getString("kit")));
        }
        return result;
    }

    public CompletableFuture<Void> markAutoClaimed(UUID player, String kit) {
        return namespace.execute(
                "INSERT INTO " + autoClaims + "(player_uuid, kit, claimed_at) VALUES(?,?,?)"
                        + " ON CONFLICT(player_uuid, kit) DO NOTHING",
                player.toString(), kit, System.currentTimeMillis()).thenApply(ignored -> null);
    }

    public CompletableFuture<Void> deleteExpired(long now) {
        return namespace.execute("DELETE FROM " + cooldowns + " WHERE until < ?", now)
                .thenApply(ignored -> null);
    }

    public static String key(String player, String kit) {
        return player + ":" + kit;
    }
}