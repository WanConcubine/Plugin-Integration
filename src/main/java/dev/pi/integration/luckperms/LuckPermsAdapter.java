package dev.pi.integration.luckperms;

import dev.pi.core.permission.ExternalPermissionBridge;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.CachedMetaData;
import net.luckperms.api.cacheddata.CachedPermissionData;
import net.luckperms.api.model.user.User;
import net.luckperms.api.platform.PlayerAdapter;
import net.luckperms.api.query.QueryOptions;
import net.luckperms.api.util.Tristate;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LuckPermsAdapter implements ExternalPermissionBridge {

    private static final Logger LOG = LoggerFactory.getLogger("pi.integration.luckperms");

    private final PlayerAdapter<ServerPlayer> players;
    private final String version;
    private volatile long lastWarnAt;

    public LuckPermsAdapter() {
        LuckPerms api = LuckPermsProvider.get();
        this.players = api.getPlayerAdapter(ServerPlayer.class);
        this.version = String.valueOf(api.getPluginMetadata().getVersion());
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public String providerId() {
        return "luckperms";
    }

    @Override
    public String version() {
        return version;
    }

    @Override
    public Boolean has(ServerPlayer player, String node) {
        try {
            CachedPermissionData data = permissionData(player);
            if (data == null) {
                return null;
            }
            Tristate result = data.checkPermission(node);
            return switch (result) {
                case TRUE -> Boolean.TRUE;
                case FALSE -> Boolean.FALSE;
                default -> null;
            };
        } catch (RuntimeException ex) {
            warnOnce("permission check failed", ex);
            return null;
        }
    }

    @Override
    public String prefix(ServerPlayer player) {
        try {
            CachedMetaData meta = metaData(player);
            return meta == null ? null : meta.getPrefix();
        } catch (RuntimeException ex) {
            warnOnce("prefix lookup failed", ex);
            return null;
        }
    }

    @Override
    public String suffix(ServerPlayer player) {
        try {
            CachedMetaData meta = metaData(player);
            return meta == null ? null : meta.getSuffix();
        } catch (RuntimeException ex) {
            warnOnce("suffix lookup failed", ex);
            return null;
        }
    }

    private CachedPermissionData permissionData(ServerPlayer player) {
        User user = players.getUser(player);
        if (user == null) {
            return null;
        }
        QueryOptions options = players.getQueryOptions(player);
        return user.getCachedData().getPermissionData(options);
    }

    private CachedMetaData metaData(ServerPlayer player) {
        User user = players.getUser(player);
        if (user == null) {
            return null;
        }
        QueryOptions options = players.getQueryOptions(player);
        return user.getCachedData().getMetaData(options);
    }

    private void warnOnce(String message, RuntimeException ex) {
        long now = System.currentTimeMillis();
        if (now - lastWarnAt >= 60_000L) {
            lastWarnAt = now;
            LOG.warn("LuckPerms {}: {}", message, ex.toString());
        }
    }
}
