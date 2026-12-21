package dev.pi.module.chat;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Locale;

public final class ChatListener {

    private final ChatModule module;

    public ChatListener(ChatModule module) {
        this.module = module;
    }

    @SubscribeEvent
    public void onChat(ServerChatEvent event) {
        if (!module.isEnabled()) {
            return;
        }
        ServerPlayer player = event.getPlayer();
        if (module.isMuted(player.getUUID())) {
            module.notifyMuted(player);
            event.setCanceled(true);
            return;
        }
        if (!module.formatEnabled()) {
            return;
        }
        var formatted = module.formatChat(player, event.getRawText());
        event.setCanceled(true);
        if (formatted != null) {
            module.broadcastFormatted(player, formatted, event.getRawText());
        }
    }

    @SubscribeEvent
    public void onCommand(CommandEvent event) {
        if (!module.isEnabled()) {
            return;
        }
        CommandSourceStack source = event.getParseResults().getContext().getSource();
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return;
        }
        String input = event.getParseResults().getReader().getString().trim();
        if (input.startsWith("/")) {
            input = input.substring(1);
        }
        if (input.isEmpty()) {
            return;
        }
        String[] parts = input.split("\\s+", 3);
        String command = normalize(parts[0]);
        if ("me".equals(command)) {
            if (module.isMuted(player.getUUID())) {
                module.notifyMuted(player);
                event.setCanceled(true);
            }
            return;
        }
        if (!isPrivateCommand(command)) {
            return;
        }
        if (!module.privateEnabled()) {
            source.sendFailure(net.minecraft.network.chat.Component.literal(
                    module.messages().getColored("chat.private.disabled")));
            event.setCanceled(true);
            return;
        }
        if (module.isMuted(player.getUUID())) {
            module.notifyMuted(player);
            event.setCanceled(true);
            return;
        }
        if (parts.length >= 3) {
            ServerPlayer target = source.getServer().getPlayerList().getPlayerByName(parts[1]);
            if (target != null && !target.getUUID().equals(player.getUUID())) {
                module.rememberReply(player.getUUID(), target.getUUID());
            }
        }
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (module.isEnabled() && event.getEntity() instanceof ServerPlayer player) {
            module.broadcastJoin(player);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (module.isEnabled() && event.getEntity() instanceof ServerPlayer player) {
            module.broadcastQuit(player);
            module.forgetPlayer(player.getUUID());
        }
    }

    private static boolean isPrivateCommand(String command) {
        return "msg".equals(command) || "tell".equals(command) || "w".equals(command);
    }

    private static String normalize(String raw) {
        String command = raw.toLowerCase(Locale.ROOT);
        int colon = command.indexOf(':');
        return colon >= 0 ? command.substring(colon + 1) : command;
    }
}