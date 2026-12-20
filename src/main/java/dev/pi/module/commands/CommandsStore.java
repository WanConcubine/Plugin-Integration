package dev.pi.module.commands;

import dev.pi.api.PiLogger;
import dev.pi.api.storage.AsyncWrites;
import dev.pi.api.storage.SchemaMigrations;
import dev.pi.api.storage.Storage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class CommandsStore {

    public record Home(String name, String world, double x, double y, double z, float yaw, float pitch) {
    }

    public record Warp(String name, String world, double x, double y, double z, float yaw, float pitch, String permission) {
    }

    public record Back(String world, double x, double y, double z, float yaw, float pitch, String kind) {
    }

    public record Seen(long lastLogin, long lastLogout, long lastSeen) {
    }

    private final Storage.StorageNamespace namespace;
    private final PiLogger logger;
    private final String homesTable;
    private final String warpsTable;
    private final String backTable;
    private final String seenTable;

    private final Map<UUID, Map<String, Home>> homes = new ConcurrentHashMap<>();
    private final Map<String, Warp> warps = new ConcurrentHashMap<>();
    private final Map<UUID, Back> backs = new ConcurrentHashMap<>();
    private final Map<UUID, Seen> seen = new ConcurrentHashMap<>();

    public CommandsStore(Storage.StorageNamespace namespace, PiLogger logger) {
        this.namespace = namespace;
        this.logger = logger;
        this.homesTable = namespace.table("homes");
        this.warpsTable = namespace.table("warps");
        this.backTable = namespace.table("back");
        this.seenTable = namespace.table("seen");
    }

    public CompletableFuture<Void> init() {
        return SchemaMigrations.apply(namespace, "commands", List.of(
                new SchemaMigrations.Migration(1,
                        """
                        CREATE TABLE IF NOT EXISTS %s (
                            player_uuid TEXT NOT NULL,
                            name TEXT NOT NULL,
                            world TEXT NOT NULL,
                            x REAL NOT NULL,
                            y REAL NOT NULL,
                            z REAL NOT NULL,
                            yaw REAL NOT NULL,
                            pitch REAL NOT NULL,
                            created_at INTEGER NOT NULL,
                            PRIMARY KEY (player_uuid, name)
                        )
                        """.formatted(homesTable),
                        """
                        CREATE TABLE IF NOT EXISTS %s (
                            name TEXT PRIMARY KEY,
                            world TEXT NOT NULL,
                            x REAL NOT NULL,
                            y REAL NOT NULL,
                            z REAL NOT NULL,
                            yaw REAL NOT NULL,
                            pitch REAL NOT NULL,
                            permission TEXT,
                            created_by TEXT,
                            created_at INTEGER NOT NULL
                        )
                        """.formatted(warpsTable),
                        """
                        CREATE TABLE IF NOT EXISTS %s (
                            player_uuid TEXT PRIMARY KEY,
                            world TEXT NOT NULL,
                            x REAL NOT NULL,
                            y REAL NOT NULL,
                            z REAL NOT NULL,
                            yaw REAL NOT NULL,
                            pitch REAL NOT NULL,
                            kind TEXT NOT NULL,
                            updated_at INTEGER NOT NULL
                        )
                        """.formatted(backTable),
                        """
                        CREATE TABLE IF NOT EXISTS %s (
                            player_uuid TEXT PRIMARY KEY,
                            last_login INTEGER,
                            last_logout INTEGER,
                            last_seen INTEGER
                        )
                        """.formatted(seenTable)))).thenCompose(ignored -> loadAll());
    }

    private CompletableFuture<Void> loadAll() {
        CompletableFuture<Void> homesFuture = namespace.query("SELECT * FROM " + homesTable)
                .thenAccept(rows -> {
                    homes.clear();
                    for (Storage.Row row : rows) {
                        UUID uuid = uuid(row.getString("player_uuid"));
                        if (uuid == null) {
                            continue;
                        }
                        Home home = new Home(
                                row.getString("name"),
                                row.getString("world"),
                                Double.parseDouble(row.getString("x")),
                                Double.parseDouble(row.getString("y")),
                                Double.parseDouble(row.getString("z")),
                                Float.parseFloat(row.getString("yaw")),
                                Float.parseFloat(row.getString("pitch"))
                        );
                        homes.computeIfAbsent(uuid, key -> new ConcurrentHashMap<>()).put(home.name(), home);
                    }
                });
        CompletableFuture<Void> warpsFuture = namespace.query("SELECT * FROM " + warpsTable)
                .thenAccept(rows -> {
                    warps.clear();
                    for (Storage.Row row : rows) {
                        Warp warp = new Warp(
                                row.getString("name"),
                                row.getString("world"),
                                Double.parseDouble(row.getString("x")),
                                Double.parseDouble(row.getString("y")),
                                Double.parseDouble(row.getString("z")),
                                Float.parseFloat(row.getString("yaw")),
                                Float.parseFloat(row.getString("pitch")),
                                row.getString("permission")
                        );
                        warps.put(warp.name(), warp);
                    }
                });
        CompletableFuture<Void> backFuture = namespace.query("SELECT * FROM " + backTable)
                .thenAccept(rows -> {
                    backs.clear();
                    for (Storage.Row row : rows) {
                        UUID uuid = uuid(row.getString("player_uuid"));
                        if (uuid == null) {
                            continue;
                        }
                        backs.put(uuid, new Back(
                                row.getString("world"),
                                Double.parseDouble(row.getString("x")),
                                Double.parseDouble(row.getString("y")),
                                Double.parseDouble(row.getString("z")),
                                Float.parseFloat(row.getString("yaw")),
                                Float.parseFloat(row.getString("pitch")),
                                row.getString("kind")
                        ));
                    }
                });
        CompletableFuture<Void> seenFuture = namespace.query("SELECT * FROM " + seenTable)
                .thenAccept(rows -> {
                    seen.clear();
                    for (Storage.Row row : rows) {
                        UUID uuid = uuid(row.getString("player_uuid"));
                        if (uuid == null) {
                            continue;
                        }
                        seen.put(uuid, new Seen(
                                row.getLong("last_login"),
                                row.getLong("last_logout"),
                                row.getLong("last_seen")
                        ));
                    }
                });
        return CompletableFuture.allOf(homesFuture, warpsFuture, backFuture, seenFuture);
    }

    public List<Home> homes(UUID player) {
        Map<String, Home> owned = homes.getOrDefault(player, Map.of());
        List<Home> result = new ArrayList<>(owned.values());
        result.sort(Comparator.comparing(Home::name));
        return result;
    }

    public Optional<Home> home(UUID player, String name) {
        return Optional.ofNullable(homes.getOrDefault(player, Map.of()).get(name.toLowerCase()));
    }

    public int homeCount(UUID player) {
        return homes.getOrDefault(player, Map.of()).size();
    }

    public void setHome(UUID player, Home home) {
        homes.computeIfAbsent(player, key -> new ConcurrentHashMap<>())
                .put(home.name().toLowerCase(), home);
        submit("home save", """
                        INSERT OR REPLACE INTO %s
                        (player_uuid, name, world, x, y, z, yaw, pitch, created_at)
                        VALUES (?,?,?,?,?,?,?,?,?)
                        """.formatted(homesTable),
                player.toString(), home.name().toLowerCase(), home.world(),
                home.x(), home.y(), home.z(), home.yaw(), home.pitch(),
                System.currentTimeMillis());
    }

    public void deleteHome(UUID player, String name) {
        Map<String, Home> owned = homes.get(player);
        if (owned != null) {
            owned.remove(name.toLowerCase());
        }
        submit("home delete",
                "DELETE FROM " + homesTable + " WHERE player_uuid = ? AND name = ?",
                player.toString(), name.toLowerCase());
    }

    public List<Warp> warps() {
        List<Warp> result = new ArrayList<>(warps.values());
        result.sort(Comparator.comparing(Warp::name));
        return result;
    }

    public Optional<Warp> warp(String name) {
        return Optional.ofNullable(warps.get(name.toLowerCase()));
    }

    public void setWarp(Warp warp, UUID creator) {
        warps.put(warp.name().toLowerCase(), warp);
        submit("warp save", """
                        INSERT OR REPLACE INTO %s
                        (name, world, x, y, z, yaw, pitch, permission, created_by, created_at)
                        VALUES (?,?,?,?,?,?,?,?,?,?)
                        """.formatted(warpsTable),
                warp.name().toLowerCase(), warp.world(), warp.x(), warp.y(), warp.z(),
                warp.yaw(), warp.pitch(), warp.permission(),
                creator == null ? null : creator.toString(), System.currentTimeMillis());
    }

    public void deleteWarp(String name) {
        warps.remove(name.toLowerCase());
        submit("warp delete",
                "DELETE FROM " + warpsTable + " WHERE name = ?", name.toLowerCase());
    }

    public Optional<Back> back(UUID player) {
        return Optional.ofNullable(backs.get(player));
    }

    public void setBack(UUID player, Back back) {
        backs.put(player, back);
        submit("back save", """
                        INSERT OR REPLACE INTO %s
                        (player_uuid, world, x, y, z, yaw, pitch, kind, updated_at)
                        VALUES (?,?,?,?,?,?,?,?,?)
                        """.formatted(backTable),
                player.toString(), back.world(), back.x(), back.y(), back.z(),
                back.yaw(), back.pitch(), back.kind(), System.currentTimeMillis());
    }

    public Optional<Seen> seen(UUID player) {
        return Optional.ofNullable(seen.get(player));
    }

    public void seenLogin(UUID player) {
        Seen previous = seen.get(player);
        Seen updated = new Seen(System.currentTimeMillis(),
                previous == null ? 0L : previous.lastLogout(), System.currentTimeMillis());
        seen.put(player, updated);
        persistSeen(player, updated);
    }

    public void seenLogout(UUID player) {
        Seen previous = seen.get(player);
        Seen updated = new Seen(previous == null ? 0L : previous.lastLogin(),
                System.currentTimeMillis(), System.currentTimeMillis());
        seen.put(player, updated);
        persistSeen(player, updated);
    }

    private void persistSeen(UUID player, Seen value) {
        submit("seen save", """
                        INSERT OR REPLACE INTO %s
                        (player_uuid, last_login, last_logout, last_seen)
                        VALUES (?,?,?,?)
                        """.formatted(seenTable),
                player.toString(), value.lastLogin(), value.lastLogout(), value.lastSeen());
    }

    private void submit(String description, String sql, Object... params) {
        AsyncWrites.submit(logger, description,
                () -> namespace.execute(sql, params).thenApply(ignored -> null));
    }

    private static UUID uuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}