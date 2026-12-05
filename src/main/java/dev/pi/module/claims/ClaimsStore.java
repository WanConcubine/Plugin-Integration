package dev.pi.module.claims;

import dev.pi.api.ErrorCode;
import dev.pi.api.PiException;
import dev.pi.api.PiResult;
import dev.pi.api.claim.ClaimProvider;
import dev.pi.api.storage.Storage;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ClaimsStore {

    private static final Pattern FLAG = Pattern.compile("\"([a-z_]+)\"\\s*:\\s*\"(allow|deny)\"");

    private final Storage.StorageNamespace namespace;
    private final String claims;
    private final String trust;

    public ClaimsStore(Storage.StorageNamespace namespace) {
        this.namespace = namespace;
        this.claims = namespace.table("claims");
        this.trust = namespace.table("trust");
    }

    public CompletableFuture<Void> init() {
        return namespace.execute("""
                        CREATE TABLE IF NOT EXISTS %s (
                            id          INTEGER PRIMARY KEY AUTOINCREMENT,
                            owner_uuid  TEXT    NOT NULL,
                            world       TEXT    NOT NULL,
                            chunk_x     INTEGER NOT NULL,
                            chunk_z     INTEGER NOT NULL,
                            flags       TEXT    NOT NULL DEFAULT '{}',
                            created_at  BIGINT  NOT NULL,
                            UNIQUE (world, chunk_x, chunk_z)
                        )
                        """.formatted(claims))
                .thenCompose(ignored -> namespace.execute(
                        "CREATE INDEX IF NOT EXISTS " + namespace.table("owner_idx")
                                + " ON " + claims + "(owner_uuid)"))
                .thenCompose(ignored -> namespace.execute("""
                        CREATE TABLE IF NOT EXISTS %s (
                            claim_id    INTEGER NOT NULL,
                            player_uuid TEXT    NOT NULL,
                            granted_at  BIGINT  NOT NULL,
                            PRIMARY KEY (claim_id, player_uuid),
                            FOREIGN KEY (claim_id) REFERENCES %s(id) ON DELETE CASCADE
                        )
                        """.formatted(trust, claims)))
                .thenCompose(ignored -> namespace.execute("""
                        CREATE TABLE IF NOT EXISTS pi_schema_version (
                            module TEXT PRIMARY KEY,
                            version INTEGER NOT NULL,
                            applied_at INTEGER NOT NULL
                        )
                        """))
                .thenCompose(ignored -> namespace.execute(
                        "INSERT OR IGNORE INTO pi_schema_version(module, version, applied_at) VALUES('claims', 1, ?)",
                        System.currentTimeMillis()))
                .thenApply(ignored -> null);
    }

    public List<ClaimRow> loadClaims() {
        List<Storage.Row> rows = namespace.query(
                "SELECT id, owner_uuid, world, chunk_x, chunk_z, flags FROM " + claims).join();
        List<ClaimRow> result = new ArrayList<>(rows.size());
        for (Storage.Row row : rows) {
            try {
                result.add(new ClaimRow(row.getLong("id"),
                        UUID.fromString(row.getString("owner_uuid")),
                        row.getString("world"),
                        row.getInt("chunk_x"),
                        row.getInt("chunk_z"),
                        decodeFlags(row.getString("flags"))));
            } catch (RuntimeException ignored) {
                // skip malformed rows
            }
        }
        return result;
    }

    public Map<Long, Set<UUID>> loadTrust() {
        List<Storage.Row> rows = namespace.query(
                "SELECT claim_id, player_uuid FROM " + trust).join();
        Map<Long, Set<UUID>> result = new HashMap<>();
        for (Storage.Row row : rows) {
            try {
                UUID player = UUID.fromString(row.getString("player_uuid"));
                result.computeIfAbsent(row.getLong("claim_id"), ignored -> new HashSet<>()).add(player);
            } catch (RuntimeException ignored) {
                // skip malformed rows
            }
        }
        return result;
    }

    public long insertClaim(UUID owner, String world, int chunkX, int chunkZ,
                            Map<String, String> flags) {
        return namespace.insert(
                "INSERT INTO " + claims + "(owner_uuid, world, chunk_x, chunk_z, flags, created_at)"
                        + " VALUES(?,?,?,?,?,?)",
                owner.toString(), world, chunkX, chunkZ, encodeFlags(flags),
                System.currentTimeMillis()).join();
    }

    public void deleteClaim(long id) {
        PiResult<Void> result = namespace.transaction(tx -> {
            tx.execute("DELETE FROM " + trust + " WHERE claim_id=?", id);
            tx.execute("DELETE FROM " + claims + " WHERE id=?", id);
        }).join();
        if (!result.ok()) {
            throw new PiException(result.error() == null ? ErrorCode.STORAGE_ERROR : result.error(),
                    result.message() == null ? "claim delete failed" : result.message());
        }
    }

    public void setFlags(long id, Map<String, String> flags) {
        namespace.execute("UPDATE " + claims + " SET flags=? WHERE id=?",
                encodeFlags(flags), id).join();
    }

    public void addTrust(long claimId, UUID player) {
        namespace.execute(
                "INSERT OR IGNORE INTO " + trust + "(claim_id, player_uuid, granted_at) VALUES(?,?,?)",
                claimId, player.toString(), System.currentTimeMillis()).join();
    }

    public void removeTrust(long claimId, UUID player) {
        namespace.execute("DELETE FROM " + trust + " WHERE claim_id=? AND player_uuid=?",
                claimId, player.toString()).join();
    }

    public List<ClaimProvider.ClaimCount> top(int limit) {
        List<Storage.Row> rows = namespace.query(
                "SELECT owner_uuid, COUNT(*) AS amount FROM " + claims
                        + " GROUP BY owner_uuid ORDER BY amount DESC LIMIT ?",
                Math.max(1, Math.min(100, limit))).join();
        List<ClaimProvider.ClaimCount> result = new ArrayList<>(rows.size());
        for (Storage.Row row : rows) {
            try {
                result.add(new ClaimProvider.ClaimCount(
                        UUID.fromString(row.getString("owner_uuid")), row.getInt("amount")));
            } catch (RuntimeException ignored) {
                // skip malformed rows
            }
        }
        return result;
    }

    public static String encodeFlags(Map<String, String> flags) {
        StringBuilder builder = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> entry : flags.entrySet()) {
            if (!first) {
                builder.append(',');
            }
            builder.append('"').append(entry.getKey()).append("\":\"")
                    .append(entry.getValue()).append('"');
            first = false;
        }
        return builder.append('}').toString();
    }

    public static Map<String, String> decodeFlags(String json) {
        Map<String, String> result = new HashMap<>();
        if (json == null || json.isBlank()) {
            return result;
        }
        Matcher matcher = FLAG.matcher(json);
        while (matcher.find()) {
            result.put(matcher.group(1), matcher.group(2));
        }
        return result;
    }

    public record ClaimRow(long id, UUID owner, String world, int chunkX, int chunkZ,
                           Map<String, String> flags) {
    }
}