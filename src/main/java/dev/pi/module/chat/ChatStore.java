package dev.pi.module.chat;

import dev.pi.api.storage.SchemaMigrations;
import dev.pi.api.storage.Storage;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class ChatStore {

    private final Storage.StorageNamespace namespace;
    private final String mutes;
    private final String nicknames;

    public ChatStore(Storage.StorageNamespace namespace) {
        this.namespace = namespace;
        this.mutes = namespace.table("mutes");
        this.nicknames = namespace.table("nicknames");
    }

    public CompletableFuture<Void> init() {
        return SchemaMigrations.apply(namespace, "chat", List.of(
                new SchemaMigrations.Migration(1,
                        """
                        CREATE TABLE IF NOT EXISTS %s (
                            player_uuid TEXT PRIMARY KEY,
                            until       BIGINT NOT NULL,
                            reason      TEXT,
                            by_uuid     TEXT,
                            created_at  BIGINT NOT NULL
                        )
                        """.formatted(mutes),
                        """
                        CREATE TABLE IF NOT EXISTS %s (
                            player_uuid TEXT PRIMARY KEY,
                            nickname    TEXT NOT NULL,
                            updated_at  BIGINT NOT NULL
                        )
                        """.formatted(nicknames))));
    }

    public Map<UUID, String> loadNicknames() {
        List<Storage.Row> rows = namespace.query(
                "SELECT player_uuid, nickname FROM " + nicknames).join();
        Map<UUID, String> result = new HashMap<>();
        for (Storage.Row row : rows) {
            try {
                result.put(UUID.fromString(row.getString("player_uuid")), row.getString("nickname"));
            } catch (RuntimeException ignored) {
                // skip malformed rows
            }
        }
        return result;
    }

    public CompletableFuture<Void> setNickname(UUID player, String nickname) {
        return namespace.execute(
                "INSERT INTO " + nicknames + "(player_uuid, nickname, updated_at) VALUES(?,?,?)"
                        + " ON CONFLICT(player_uuid) DO UPDATE SET nickname=excluded.nickname,"
                        + " updated_at=excluded.updated_at",
                player.toString(), nickname, System.currentTimeMillis()).thenApply(ignored -> null);
    }

    public CompletableFuture<Void> clearNickname(UUID player) {
        return namespace.execute("DELETE FROM " + nicknames + " WHERE player_uuid=?",
                player.toString()).thenApply(ignored -> null);
    }

    public Map<UUID, Mute> loadMutes() {
        List<Storage.Row> rows = namespace.query(
                "SELECT player_uuid, until, reason, by_uuid FROM " + mutes).join();
        Map<UUID, Mute> result = new HashMap<>();
        for (Storage.Row row : rows) {
            try {
                result.put(UUID.fromString(row.getString("player_uuid")),
                        new Mute(row.getLong("until"), row.getString("reason"),
                                parseUuid(row.getString("by_uuid"))));
            } catch (RuntimeException ignored) {
                // skip malformed rows
            }
        }
        return result;
    }

    public CompletableFuture<Void> setMute(UUID player, long until, String reason, UUID by) {
        return namespace.execute(
                "INSERT INTO " + mutes + "(player_uuid, until, reason, by_uuid, created_at)"
                        + " VALUES(?,?,?,?,?) ON CONFLICT(player_uuid) DO UPDATE SET"
                        + " until=excluded.until, reason=excluded.reason, by_uuid=excluded.by_uuid,"
                        + " created_at=excluded.created_at",
                player.toString(), until, reason, by == null ? null : by.toString(),
                System.currentTimeMillis()).thenApply(ignored -> null);
    }

    public CompletableFuture<Void> deleteMute(UUID player) {
        return namespace.execute("DELETE FROM " + mutes + " WHERE player_uuid=?",
                player.toString()).thenApply(ignored -> null);
    }

    public CompletableFuture<Void> deleteExpiredMutes(long now) {
        return namespace.execute("DELETE FROM " + mutes + " WHERE until > 0 AND until < ?", now)
                .thenApply(ignored -> null);
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public record Mute(long until, String reason, UUID by) {
    }
}