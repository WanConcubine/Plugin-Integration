package dev.pi.core.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.pi.api.PiException;
import dev.pi.api.message.MessageService;
import dev.pi.api.module.ModuleManager;
import dev.pi.api.module.ModuleMode;
import dev.pi.api.module.ModuleStatus;
import dev.pi.core.service.Services;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;

public final class PiCommands {

    private static final Logger LOG = LoggerFactory.getLogger("pi.commands");

    private PiCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                ModuleManager manager,
                                Services services) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("pi")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("status")
                        .executes(ctx -> status(ctx.getSource(), manager, services.messages)))
                .then(Commands.literal("reload")
                        .executes(ctx -> reload(ctx.getSource(), manager, services.messages)))
                .then(Commands.literal("modules")
                        .then(Commands.literal("list")
                                .executes(ctx -> list(ctx.getSource(), manager)))
                        .then(Commands.literal("set")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((ctx, builder) -> {
                                            manager.statuses().forEach(status -> builder.suggest(status.id()));
                                            return builder.buildFuture();
                                        })
                                        .then(Commands.argument("mode", StringArgumentType.word())
                                                .suggests((ctx, builder) -> {
                                                    builder.suggest("on");
                                                    builder.suggest("auto");
                                                    builder.suggest("off");
                                                    return builder.buildFuture();
                                                })
                                                .executes(ctx -> setMode(ctx.getSource(), manager,
                                                        services.messages,
                                                        StringArgumentType.getString(ctx, "id"),
                                                        StringArgumentType.getString(ctx, "mode")))))));

        services.subcommandRegistrations().stream()
                .filter(registration -> "pi".equals(registration.parent()))
                .forEach(registration -> root.then(registration.command()));

        dispatcher.register(root);
        services.commandRegistrations().forEach(registration -> {
            String name = registration.command().getLiteral();
            if (dispatcher.getRoot().getChild(name) != null) {
                LOG.warn("skipping command /{} because it already exists", name);
                return;
            }
            dispatcher.register(registration.command());
        });
    }

    private static int status(CommandSourceStack source, ModuleManager manager, MessageService messages) {
        source.sendSuccess(() -> Component.literal(messages.getColored("core.status.header")), false);
        source.sendSuccess(() -> Component.literal(
                String.format("%-14s %-6s %-10s %-9s %s", "Module", "Mode", "State", "Degraded", "Reason")), false);
        for (ModuleStatus status : manager.statuses()) {
            String degraded = messages.getColored(status.degraded() ? "core.status.degraded.yes" : "core.status.degraded.no");
            String line = String.format("%-14s %-6s %-10s %-9s %s",
                    status.id(),
                    status.mode().id(),
                    status.state(),
                    degraded,
                    status.reason() == null ? messages.getColored("core.status.reason.none") : status.reason());
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    private static int list(CommandSourceStack source, ModuleManager manager) {
        for (ModuleStatus status : manager.statuses()) {
            String line = status.id() + "  " + status.mode().id() + "  " + status.state()
                    + (status.degraded() ? "  degraded" : "");
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    private static int setMode(CommandSourceStack source, ModuleManager manager,
                               MessageService messages, String id, String rawMode) {
        ModuleMode mode = switch (rawMode.toLowerCase(Locale.ROOT)) {
            case "on" -> ModuleMode.ON;
            case "auto" -> ModuleMode.AUTO;
            case "off" -> ModuleMode.OFF;
            default -> null;
        };
        if (mode == null) {
            source.sendFailure(Component.literal(messages.getColored("core.modules.mode_invalid")));
            return 0;
        }
        try {
            manager.setMode(id, mode);
            source.sendSuccess(() -> Component.literal(
                    messages.getColored("core.modules.set", id, mode.id())), true);
            return 1;
        } catch (PiException ex) {
            source.sendFailure(Component.literal(ex.getMessage()));
            return 0;
        }
    }

    private static int reload(CommandSourceStack source, ModuleManager manager, MessageService messages) {
        manager.reload();
        source.sendSuccess(() -> Component.literal(messages.getColored("core.reload.success")), true);
        return 1;
    }
}