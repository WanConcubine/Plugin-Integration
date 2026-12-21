package dev.pi.module.chat;

import dev.pi.api.event.PiChatFormatEvent;
import dev.pi.api.module.ModuleContext;
import dev.pi.api.module.PiModule;
import dev.pi.api.placeholder.PlaceholderService.PlaceholderContext;
import dev.pi.api.storage.AsyncWrites;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public final class ChatModule implements PiModule {

    private volatile ModuleContext ctx;
    private volatile ChatSettings settings;
    private volatile ChatStore store;
    private volatile ChatListener listener;
    private volatile boolean enabled;
    private volatile boolean formatEnabled;

    private final Map<UUID, String> nicknames = new ConcurrentHashMap<>();
    private final Map<UUID, ChatStore.Mute> mutes = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> replies = new ConcurrentHashMap<>();

    @Override
    public String id() {
        return "chat";
    }

    public dev.pi.api.message.MessageService messages() {
        return ctx.messages();
    }

    @Override
    public void onRegister(ModuleContext ctx) {
        this.ctx = ctx;
        this.settings = ChatSettings.from(ctx.config(), ctx.messages());
        this.store = new ChatStore(ctx.storage().namespace("chat"));
        for (var command : ChatCommands.build(this)) {
            ctx.commands().register(this, command, Set.of());
        }
        ctx.commands().registerSubcommand(this, "pi", ChatCommands.piRoot(this));
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        this.ctx = ctx;
        this.settings = ChatSettings.from(ctx.config(), ctx.messages());
        this.store = new ChatStore(ctx.storage().namespace("chat"));
        try {
            store.init().join();
        } catch (RuntimeException ex) {
            ctx.logger().error("chat storage init failed", ex);
            throw ex;
        }
        ChatStore readyStore = store;
        persist("chat mute cleanup", () -> readyStore.deleteExpiredMutes(System.currentTimeMillis()));
        nicknames.clear();
        nicknames.putAll(store.loadNicknames());
        mutes.clear();
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, ChatStore.Mute> entry : store.loadMutes().entrySet()) {
            if (entry.getValue().until() > 0 && entry.getValue().until() < now) {
                continue;
            }
            mutes.put(entry.getKey(), entry.getValue());
        }
        replies.clear();
        boolean tab = ctx.integrations().isLoaded("tab");
        this.formatEnabled = settings.formatEnabled() && !tab;
        listener = new ChatListener(this);
        ctx.events().register(this, listener);
        enabled = true;
        ctx.logger().info("chat enabled (format={}, nickname={}, private={}, tab={})",
                formatEnabled ? "on" : "off", settings.nicknameEnabled(),
                settings.privateMessageEnabled(), tab);
    }

    @Override
    public void reloadConfig(ModuleContext ctx) {
        this.settings = ChatSettings.from(ctx.config(), ctx.messages());
        boolean tab = ctx.integrations().isLoaded("tab");
        this.formatEnabled = settings.formatEnabled() && !tab;
        ctx.logger().info("chat config reloaded (format={}, nickname={}, private={}, tab={})",
                formatEnabled ? "on" : "off", settings.nicknameEnabled(),
                settings.privateMessageEnabled(), tab);
    }

    @Override
    public void onDisable(ModuleContext ctx) {
        enabled = false;
        if (listener != null) {
            ctx.events().unregisterAll(this);
            listener = null;
        }
        nicknames.clear();
        mutes.clear();
        replies.clear();
    }

    public Component formatChat(ServerPlayer player, String raw) {
        if (!formatEnabled || ctx == null) {
            return null;
        }
        String nickname = nickname(player);
        String prefix = safe(ctx.permissions().prefix(player.getUUID()));
        String suffix = safe(ctx.permissions().suffix(player.getUUID()));
        PiChatFormatEvent event = new PiChatFormatEvent(player.getUUID(), raw,
                settings.format(), prefix, suffix, nickname);
        NeoForge.EVENT_BUS.post(event);
        if (event.isCanceled()) {
            return null;
        }
        String format = event.format() == null ? settings.format() : event.format();
        format = format.replace("%prefix%", safe(event.prefix()))
                .replace("%suffix%", safe(event.suffix()))
                .replace("%nickname%", safe(event.nickname()));
        if (!format.contains("%message%")) {
            format = format + " %message%";
        }
        PlaceholderContext context = new PlaceholderContext(player.getUUID(),
                player.serverLevel().dimension().location().toString(), player.blockPosition());
        format = ctx.placeholders().resolve(format, context);
        format = color(format);
        String message = raw.replace('§', '&').replace('\n', ' ');
        return Component.literal(format.replace("%message%", message));
    }

    public void broadcastJoin(ServerPlayer player) {
        broadcastPresence(player, settings.joinMessage());
    }

    public void broadcastFormatted(ServerPlayer player, Component formatted, String raw) {
        ModuleContext current = ctx;
        if (current != null) {
            current.logger().info("<{}> {}", player.getGameProfile().getName(), raw);
        }
        if (player.getServer() != null) {
            player.getServer().getPlayerList().broadcastSystemMessage(formatted, false);
        }
    }

    public void broadcastQuit(ServerPlayer player) {
        broadcastPresence(player, settings.quitMessage());
    }

    private void broadcastPresence(ServerPlayer player, String template) {
        if (ctx == null || template == null || template.isBlank()) {
            return;
        }
        String message = template
                .replace("%player%", player.getGameProfile().getName())
                .replace("%nickname%", nickname(player));
        PlaceholderContext context = new PlaceholderContext(player.getUUID(),
                player.serverLevel().dimension().location().toString(), player.blockPosition());
        message = ctx.placeholders().resolve(message, context);
        message = color(message);
        player.getServer().getPlayerList().broadcastSystemMessage(Component.literal(message), false);
    }

    public boolean sendPrivate(ServerPlayer from, ServerPlayer to, String raw) {
        if (!settings.privateMessageEnabled()) {
            message(from, msg("chat.private.disabled"));
            return false;
        }
        if (isMuted(from.getUUID())) {
            notifyMuted(from);
            return false;
        }
        String message = raw.replace('§', '&').replace('\n', ' ');
        message(from, msg("chat.private.to", nickname(to), message));
        message(to, msg("chat.private.from", nickname(from), message));
        replies.put(from.getUUID(), to.getUUID());
        replies.put(to.getUUID(), from.getUUID());
        return true;
    }

    public UUID replyTarget(UUID player) {
        return replies.get(player);
    }

    public void rememberReply(UUID from, UUID to) {
        replies.put(from, to);
        replies.put(to, from);
    }

    public void forgetPlayer(UUID player) {
        replies.entrySet().removeIf(entry ->
                entry.getKey().equals(player) || entry.getValue().equals(player));
    }

    public boolean setNickname(ServerPlayer player, String raw) {
        if (!settings.nicknameEnabled()) {
            message(player, msg("chat.nickname.disabled"));
            return false;
        }
        String value = raw == null ? "" : raw.trim();
        if (value.equalsIgnoreCase("off") || value.equals("-") || value.isEmpty()) {
            nicknames.remove(player.getUUID());
            persist("chat nickname clear", () -> store.clearNickname(player.getUUID()));
            message(player, msg("chat.nickname.cleared"));
            return true;
        }
        int max = settings.nicknameMaxLength();
        if (value.length() > max) {
            message(player, msg("chat.nickname.too_long", max));
            return false;
        }
        if (!Pattern.compile("[\\p{L}\\p{N}_]{1," + max + "}").matcher(value).matches()) {
            message(player, msg("chat.nickname.invalid"));
            return false;
        }
        nicknames.put(player.getUUID(), value);
        persist("chat nickname save", () -> store.setNickname(player.getUUID(), value));
        message(player, msg("chat.nickname.set", value));
        return true;
    }

    public boolean mute(UUID player, long until, String reason, UUID by) {
        mutes.put(player, new ChatStore.Mute(until, reason, by));
        persist("chat mute save", () -> store.setMute(player, until, reason, by));
        return true;
    }

    public boolean unmute(UUID player) {
        ChatStore.Mute removed = mutes.remove(player);
        persist("chat mute delete", () -> store.deleteMute(player));
        return removed != null;
    }

    public boolean isMuted(UUID player) {
        ChatStore.Mute mute = mutes.get(player);
        if (mute == null) {
            return false;
        }
        if (mute.until() > 0 && mute.until() < System.currentTimeMillis()) {
            mutes.remove(player);
            persist("chat mute expiry", () -> store.deleteMute(player));
            return false;
        }
        return true;
    }

    private String msg(String key, Object... args) {
        ModuleContext current = ctx;
        return current == null ? key : current.messages().getColored(key, args);
    }

    private void persist(String description, Supplier<CompletableFuture<Void>> write) {
        ModuleContext current = ctx;
        AsyncWrites.submit(current == null ? null : current.logger(), description, write);
    }

    public String muteRemaining(UUID player) {
        ChatStore.Mute mute = mutes.get(player);
        if (mute == null) {
            return "";
        }
        if (mute.until() <= 0 || mute.until() == Long.MAX_VALUE) {
            return msg("common.permanent");
        }
        long seconds = Math.max(1, (mute.until() - System.currentTimeMillis()) / 1000);
        return duration(seconds);
    }

    public void notifyMuted(ServerPlayer player) {
        ChatStore.Mute mute = mutes.get(player.getUUID());
        String reason = mute == null || mute.reason() == null || mute.reason().isBlank()
                ? "" : msg("chat.mute.reason_suffix", mute.reason());
        message(player, msg("chat.mute.notify", muteRemaining(player.getUUID()), reason));
    }

    public String nickname(ServerPlayer player) {
        if (!settings.nicknameEnabled()) {
            return player.getGameProfile().getName();
        }
        return nicknames.getOrDefault(player.getUUID(), player.getGameProfile().getName());
    }

    public static String duration(long seconds) {
        if (seconds <= 0) {
            return "0s";
        }
        long days = seconds / 86_400;
        long hours = (seconds % 86_400) / 3_600;
        long minutes = (seconds % 3_600) / 60;
        long secs = seconds % 60;
        StringBuilder builder = new StringBuilder();
        if (days > 0) {
            builder.append(days).append("d");
        }
        if (hours > 0) {
            builder.append(hours).append("h");
        }
        if (minutes > 0) {
            builder.append(minutes).append("m");
        }
        if (secs > 0 || builder.isEmpty()) {
            builder.append(secs).append("s");
        }
        return builder.toString();
    }

    public ChatSettings settings() {
        return settings;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean formatEnabled() {
        return formatEnabled;
    }

    public boolean privateEnabled() {
        return settings.privateMessageEnabled();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String color(String raw) {
        return raw == null ? "" : raw.replace('&', '§');
    }

    private static void message(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), false);
    }
}