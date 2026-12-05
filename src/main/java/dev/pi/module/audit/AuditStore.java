package dev.pi.module.audit;

import dev.pi.api.ErrorCode;
import dev.pi.api.PiException;
import dev.pi.api.storage.Storage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class AuditStore {

    private static final String COLUMNS = "id, ts, action, player_uuid, player_name, world, x, y, z, "
            + "target_id, old_state, new_state, item_data, source, rolled_back, rollback_of";
    private static final String ROLLBACKABLE_ACTIONS =
            "'block_break','block_place','container_take','container_put','container_change'";

    private final Storage.StorageNamespace namespace;
    private final String table;
    private final String snapshotTable;

    public AuditStore(Storage.StorageNamespace namespace) {
        this.namespace = namespace;
        this.table = namespace.table("records");
        this.snapshotTable = namespace.table("container_slots");
    }

    public CompletableFuture<Void> init() {
        return namespace.execute("""
                        CREATE TABLE IF NOT EXISTS %s (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            ts INTEGER NOT NULL,
                            action TEXT NOT NULL,
                            player_uuid TEXT,
                            player_name TEXT,
                            world TEXT NOT NULL,
                            x INTEGER NOT NULL,
                            y INTEGER NOT NULL,
                            z INTEGER NOT NULL,
                            target_id TEXT,
                            old_state TEXT,
                            new_state TEXT,
                            item_data TEXT,
                            source TEXT,
                            rolled_back INTEGER NOT NULL DEFAULT 0,
                            rollback_of INTEGER
                        )
                        """.formatted(table))
                .thenCompose(ignored -> namespace.execute(
                        "CREATE INDEX IF NOT EXISTS " + namespace.table("ts_idx") + " ON " + table + "(ts)"))
                .thenCompose(ignored -> namespace.execute(
                        "CREATE INDEX IF NOT EXISTS " + namespace.table("pos_idx") + " ON " + table + "(world, x, z, ts)"))
                .thenCompose(ignored -> namespace.execute(
                        "CREATE INDEX IF NOT EXISTS " + namespace.table("player_idx") + " ON " + table + "(player_uuid, ts)"))
                .thenCompose(ignored -> namespace.execute(
                        "CREATE INDEX IF NOT EXISTS " + namespace.table("action_idx") + " ON " + table + "(action, ts)"))
                .thenCompose(ignored -> namespace.execute("""
                        CREATE TABLE IF NOT EXISTS %s (
                            record_id INTEGER NOT NULL,
                            side TEXT NOT NULL,
                            slot INTEGER NOT NULL,
                            item TEXT,
                            PRIMARY KEY (record_id, side, slot)
                        )
                        """.formatted(snapshotTable)))
                .thenCompose(ignored -> namespace.execute(
                        "CREATE INDEX IF NOT EXISTS " + namespace.table("snap_record_idx")
                                + " ON " + snapshotTable + "(record_id)"))
                .thenCompose(ignored -> namespace.execute("""
                        CREATE TABLE IF NOT EXISTS pi_schema_version (
                            module TEXT PRIMARY KEY,
                            version INTEGER NOT NULL,
                            applied_at INTEGER NOT NULL
                        )
                        """))
                .thenCompose(ignored -> namespace.execute(
                        "INSERT OR IGNORE INTO pi_schema_version(module, version, applied_at) VALUES('audit', 1, ?)",
                        System.currentTimeMillis()))
                .thenApply(ignored -> null);
    }

    public CompletableFuture<Void> insertBatch(List<AuditEntry> entries) {
        if (entries.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        String sql = "INSERT INTO " + table
                + "(ts, action, player_uuid, player_name, world, x, y, z, target_id, old_state, new_state, "
                + "item_data, source, rolled_back, rollback_of) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        return namespace.transaction(transaction -> {
            for (AuditEntry entry : entries) {
                AuditRecord record = entry.record();
                long recordId = transaction.insert(sql,
                        record.timestamp(),
                        record.action(),
                        record.playerUuid() == null ? null : record.playerUuid().toString(),
                        record.playerName(),
                        record.world(),
                        record.x(),
                        record.y(),
                        record.z(),
                        record.targetId(),
                        record.oldState(),
                        record.newState(),
                        record.itemData(),
                        record.source(),
                        record.rolledBack() ? 1 : 0,
                        record.rollbackOf());
                if (entry.hasSnapshots()) {
                    insertSnapshot(transaction, recordId, "before", entry.before());
                    insertSnapshot(transaction, recordId, "after", entry.after());
                }
            }
        }).thenAccept(result -> {
            if (!result.ok()) {
                throw new PiException(result.error() == null ? ErrorCode.STORAGE_ERROR : result.error(),
                        result.message() == null ? "audit insert failed" : result.message());
            }
        });
    }

    public CompletableFuture<Optional<ContainerSnapshot>> loadSnapshot(long recordId, String side) {
        String sql = "SELECT slot, item FROM " + snapshotTable
                + " WHERE record_id = ? AND side = ? ORDER BY slot";
        return namespace.query(sql, recordId, side).thenApply(rows -> {
            if (rows.isEmpty()) {
                return Optional.empty();
            }
            int size = rows.get(rows.size() - 1).getInt("slot") + 1;
            List<String> slots = new ArrayList<>(Collections.nCopies(size, (String) null));
            for (Storage.Row row : rows) {
                int slot = row.getInt("slot");
                if (slot >= 0 && slot < size) {
                    slots.set(slot, row.getString("item"));
                }
            }
            return Optional.of(new ContainerSnapshot(size, slots, 0));
        });
    }

    private void insertSnapshot(Storage.Transaction transaction,
                                long recordId,
                                String side,
                                ContainerSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        String sql = "INSERT INTO " + snapshotTable + "(record_id, side, slot, item) VALUES(?,?,?,?)";
        for (int slot = 0; slot < snapshot.size(); slot++) {
            transaction.insert(sql, recordId, side, slot, snapshot.slots().get(slot));
        }
    }

    public CompletableFuture<List<AuditRecord>> query(AuditQuery query) {
        StringBuilder sql = new StringBuilder("SELECT " + COLUMNS + " FROM " + table + " WHERE 1=1");
        List<Object> params = new ArrayList<>();
        appendFilters(sql, params, query);
        sql.append(" ORDER BY id DESC LIMIT ? OFFSET ?");
        params.add(query.pageSize());
        params.add(Math.max(0, query.page() - 1) * query.pageSize());

        return namespace.query(sql.toString(), params.toArray())
                .thenApply(rows -> rows.stream().map(AuditStore::map).toList());
    }

    public CompletableFuture<Long> countBatch(AuditQuery query) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) AS c FROM " + table + " WHERE 1=1");
        List<Object> params = new ArrayList<>();
        appendFilters(sql, params, query);
        sql.append(" AND action IN (").append(ROLLBACKABLE_ACTIONS).append(") AND rolled_back = 0");
        return namespace.query(sql.toString(), params.toArray())
                .thenApply(rows -> rows.isEmpty() ? 0L : rows.get(0).getLong("c"));
    }

    public CompletableFuture<List<AuditRecord>> queryBatch(AuditQuery query, int limit) {
        StringBuilder sql = new StringBuilder("SELECT " + COLUMNS + " FROM " + table + " WHERE 1=1");
        List<Object> params = new ArrayList<>();
        appendFilters(sql, params, query);
        sql.append(" AND action IN (").append(ROLLBACKABLE_ACTIONS)
                .append(") AND rolled_back = 0 ORDER BY id DESC LIMIT ?");
        params.add(Math.max(1, limit));
        return namespace.query(sql.toString(), params.toArray())
                .thenApply(rows -> rows.stream().map(AuditStore::map).toList());
    }

    private static void appendFilters(StringBuilder sql, List<Object> params, AuditQuery query) {
        if (query.playerName() != null) {
            sql.append(" AND player_name = ?");
            params.add(query.playerName());
        }
        if (query.action() != null) {
            sql.append(" AND action = ?");
            params.add(query.action());
        }
        if (query.since() != null) {
            sql.append(" AND ts >= ?");
            params.add(query.since());
        }
        if (query.radius() != null && query.world() != null) {
            int radius = query.radius();
            sql.append(" AND world = ? AND x BETWEEN ? AND ? AND z BETWEEN ? AND ?");
            params.add(query.world());
            params.add(query.centerX() - radius);
            params.add(query.centerX() + radius);
            params.add(query.centerZ() - radius);
            params.add(query.centerZ() + radius);
        }
    }

    public CompletableFuture<Optional<AuditRecord>> find(long id) {
        return namespace.query("SELECT " + COLUMNS + " FROM " + table + " WHERE id = ?", id)
                .thenApply(rows -> rows.stream().findFirst().map(AuditStore::map));
    }

    public CompletableFuture<Void> markRolledBack(long id) {
        return namespace.execute("UPDATE " + table + " SET rolled_back = 1 WHERE id = ?", id)
                .thenApply(ignored -> null);
    }

    public CompletableFuture<Void> markRolledBack(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
        return namespace.execute("UPDATE " + table + " SET rolled_back = 1 WHERE id IN (" + placeholders + ")",
                        ids.toArray())
                .thenApply(ignored -> null);
    }

    public CompletableFuture<Long> countOlderThan(long cutoff) {
        return namespace.query("SELECT COUNT(*) AS c FROM " + table + " WHERE ts < ?", cutoff)
                .thenApply(rows -> rows.isEmpty() ? 0L : rows.get(0).getLong("c"));
    }

    public CompletableFuture<Long> deleteOlderThan(long cutoff, int batchSize) {
        int batch = Math.max(1, batchSize);
        String snapshotDelete = "DELETE FROM " + snapshotTable
                + " WHERE record_id IN (SELECT id FROM " + table + " WHERE ts < ? ORDER BY id LIMIT ?)";
        String recordDelete = "DELETE FROM " + table
                + " WHERE id IN (SELECT id FROM " + table + " WHERE ts < ? ORDER BY id LIMIT ?)";
        return namespace.execute(snapshotDelete, cutoff, batch)
                .thenCompose(ignored -> namespace.execute(recordDelete, cutoff, batch))
                .thenCompose(deleted -> {
                    if (deleted <= 0) {
                        return CompletableFuture.completedFuture(0L);
                    }
                    if (deleted < batch) {
                        return CompletableFuture.completedFuture((long) deleted);
                    }
                    return deleteOlderThan(cutoff, batch).thenApply(rest -> deleted + rest);
                });
    }

    private static AuditRecord map(Storage.Row row) {
        String uuid = row.getString("player_uuid");
        long rollbackOf = row.getLong("rollback_of");
        return new AuditRecord(
                row.getLong("id"),
                row.getLong("ts"),
                row.getString("action"),
                uuid == null ? null : UUID.fromString(uuid),
                row.getString("player_name"),
                row.getString("world"),
                row.getInt("x"),
                row.getInt("y"),
                row.getInt("z"),
                row.getString("target_id"),
                row.getString("old_state"),
                row.getString("new_state"),
                row.getString("item_data"),
                row.getString("source"),
                row.getBoolean("rolled_back"),
                rollbackOf == 0 ? null : rollbackOf
        );
    }
}