package dev.pi.core.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import dev.pi.api.message.MessageService;
import dev.pi.api.module.ModuleConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class HelpCommands {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("pi.commands.help");

    private static volatile String activeRoot = "help";

    private static final List<HelpEntry> ENTRIES = List.of(
            entry("help", "basics", false),
            entry("whois", "basics", false),
            entry("seen", "basics", false),
            entry("afk", "basics", false),
            entry("ping", "basics", false),
            entry("list", "basics", false),

            entry("sethome", "homes", false),
            entry("home", "homes", false),
            entry("delhome", "homes", false),
            entry("listhomes", "homes", false),

            entry("warp", "teleport", false),
            entry("warps", "teleport", false),
            entry("spawn", "teleport", false),
            entry("tpa", "teleport", false),
            entry("tpahere", "teleport", false),
            entry("tpaccept", "teleport", false),
            entry("tpdeny", "teleport", false),
            entry("tptoggle", "teleport", false),
            entry("back", "teleport", false),
            entry("rtp", "teleport", false),
            entry("top", "teleport", false),
            entry("jump", "teleport", false),

            entry("balance", "economy", false),
            entry("pay", "economy", false),
            entry("baltop", "economy", false),
            entry("shop", "economy", false),

            entry("msg", "chat", false),
            entry("reply", "chat", false),
            entry("nick", "chat", false),

            entry("claim", "claims", false),
            entry("unclaim", "claims", false),
            entry("claim list", "claims", false),
            entry("claim trust", "claims", false),
            entry("claim untrust", "claims", false),
            entry("claim flag", "claims", false),

            entry("trash", "utility", false),
            entry("hat", "utility", false),
            entry("more", "utility", false),
            entry("repair", "utility", false),
            entry("workbench", "utility", false),
            entry("kit", "utility", false),
            entry("menu", "utility", false),
            entry("menu item", "utility", false),

            entry("fly", "admin", true),
            entry("god", "admin", true),
            entry("heal", "admin", true),
            entry("feed", "admin", true),
            entry("speed", "admin", true),
            entry("tppos", "admin", true),
            entry("tphere", "admin", true),
            entry("pi status", "admin", true),
            entry("pi modules", "admin", true),
            entry("pi reload", "admin", true),
            entry("pi audit", "admin", true),
            entry("pi placeholders", "admin", true),
            entry("pi menu", "admin", true),
            entry("pi chat", "admin", true),
            entry("pi economy", "admin", true),
            entry("pi claims", "admin", true),
            entry("pi tools", "admin", true),
            entry("pi worlds", "admin", true),

            entry("tp", "vanilla", false),
            entry("gamemode", "vanilla", false),
            entry("give", "vanilla", false),
            entry("time", "vanilla", false),
            entry("weather", "vanilla", false)
    );

    private HelpCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, ModuleConfig config,
                                MessageService messages) {
        boolean override = config.getBoolean("help.override_vanilla", true);
        int pageSize = Math.max(4, Math.min(20, config.getInt("help.page_size", 8)));
        if (override) {
            try {
                dispatcher.getRoot().getChildren().removeIf(node -> "help".equals(node.getName()));
            } catch (RuntimeException ex) {
                LOG.warn("could not remove vanilla /help; falling back to /pihelp", ex);
            }
            try {
                registerRoot(dispatcher, "help", pageSize, messages);
                activeRoot = "help";
                return;
            } catch (RuntimeException ex) {
                LOG.warn("could not register /help takeover; falling back to /pihelp", ex);
            }
        }
        registerRoot(dispatcher, "pihelp", pageSize, messages);
        activeRoot = "pihelp";
    }

    private static void registerRoot(CommandDispatcher<CommandSourceStack> dispatcher,
                                     String rootName, int pageSize, MessageService messages) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(rootName)
                .executes(ctx -> page(dispatcher, ctx.getSource(), 1, pageSize, messages))
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(ctx -> page(dispatcher, ctx.getSource(),
                                IntegerArgumentType.getInteger(ctx, "page"), pageSize, messages)))
                .then(Commands.argument("command", StringArgumentType.greedyString())
                        .executes(ctx -> detail(dispatcher, ctx.getSource(),
                                StringArgumentType.getString(ctx, "command"), messages)));
        dispatcher.register(root);
    }

    private static int page(CommandDispatcher<CommandSourceStack> dispatcher,
                            CommandSourceStack source, int page, int pageSize, MessageService messages) {
        List<HelpEntry> visible = visible(dispatcher, source);
        int pages = Math.max(1, (visible.size() + pageSize - 1) / pageSize);
        int current = Math.max(1, Math.min(page, pages));
        source.sendSuccess(() -> Component.literal(messages.getColored("help.header",
                current, pages, activeRoot, activeRoot)), false);
        int start = (current - 1) * pageSize;
        int end = Math.min(visible.size(), start + pageSize);
        String lastCategory = null;
        for (int index = start; index < end; index++) {
            HelpEntry help = visible.get(index);
            if (!help.categoryKey().equals(lastCategory)) {
                lastCategory = help.categoryKey();
                String category = messages.getColored(lastCategory);
                source.sendSuccess(() -> Component.literal(
                        messages.getColored("help.category.header", category)), false);
            }
            source.sendSuccess(() -> line(help, messages), false);
        }
        MutableComponent footer = Component.literal("");
        if (current > 1) {
            footer.append(pageButton(messages.getColored("help.page.prev"), current - 1, messages));
        } else {
            footer.append(Component.literal(messages.getColored("help.page.prev.disabled")));
        }
        footer.append(Component.literal(messages.getColored("help.page.middle", current, pages)));
        if (current < pages) {
            footer.append(pageButton(messages.getColored("help.page.next"), current + 1, messages));
        } else {
            footer.append(Component.literal(messages.getColored("help.page.next.disabled")));
        }
        source.sendSuccess(() -> footer, false);
        return 1;
    }

    private static MutableComponent pageButton(String text, int page, MessageService messages) {
        return Component.literal(text).withStyle(style -> style
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,
                        "/" + activeRoot + " " + page))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        Component.literal(messages.getColored("help.page.hover", page)))));
    }

    private static int detail(CommandDispatcher<CommandSourceStack> dispatcher,
                              CommandSourceStack source, String rawName, MessageService messages) {
        String name = rawName.startsWith("/") ? rawName.substring(1) : rawName;
        HelpEntry help = ENTRIES.stream()
                .filter(entry -> entry.command().equalsIgnoreCase(name))
                .findFirst().orElse(null);
        if (help != null) {
            if (help.adminOnly() && !source.hasPermission(2)) {
                source.sendFailure(Component.literal(messages.getColored("help.no_permission")));
                return 0;
            }
            String description = messages.getColored(help.descriptionKey());
            String usage = messages.getColored(help.usageKey());
            String category = messages.getColored(help.categoryKey());
            source.sendSuccess(() -> Component.literal(
                    messages.getColored("help.detail.header", help.command(), description)), false);
            source.sendSuccess(() -> Component.literal(messages.getColored("help.detail.usage", usage)), false);
            source.sendSuccess(() -> Component.literal(messages.getColored("help.detail.category", category)), false);
            return 1;
        }
        String first = name.contains(" ") ? name.substring(0, name.indexOf(' ')) : name;
        CommandNode<CommandSourceStack> node = dispatcher.getRoot().getChild(first);
        if (node == null) {
            source.sendFailure(Component.literal(messages.getColored("help.unknown_command", name)));
            return 0;
        }
        try {
            Map<CommandNode<CommandSourceStack>, String> usage = dispatcher.getSmartUsage(node, source);
            source.sendSuccess(() -> Component.literal(messages.getColored("help.vanilla.header", first)), false);
            if (usage.isEmpty()) {
                source.sendSuccess(() -> Component.literal(messages.getColored("help.detail.usage", first)), false);
            } else {
                usage.values().forEach(value -> source.sendSuccess(
                        () -> Component.literal(messages.getColored("help.detail.usage", value)), false));
            }
            return 1;
        } catch (Exception ex) {
            source.sendFailure(Component.literal(messages.getColored("help.parse_failed", name)));
            return 0;
        }
    }

    private static List<HelpEntry> visible(CommandDispatcher<CommandSourceStack> dispatcher,
                                           CommandSourceStack source) {
        List<HelpEntry> result = new ArrayList<>();
        boolean admin = source.hasPermission(2);
        for (HelpEntry entry : ENTRIES) {
            if (entry.adminOnly() && !admin) {
                continue;
            }
            String first = entry.command().split(" ")[0];
            if (dispatcher.getRoot().getChild(first) == null) {
                continue;
            }
            result.add(entry);
        }
        return result;
    }

    private static Component line(HelpEntry help, MessageService messages) {
        String suggest = "/" + help.command().split(" ")[0] + " ";
        Component command = Component.literal("§e/" + messages.getColored(help.usageKey()))
                .withStyle(style -> style
                        .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, suggest))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.literal(messages.getColored("help.line.click_hint")))));
        return Component.literal("  ").append(command)
                .append(Component.literal(" §8- §7" + messages.getColored(help.descriptionKey())));
    }

    private static HelpEntry entry(String command, String category, boolean adminOnly) {
        String keyId = command.replace(' ', '.');
        return new HelpEntry(command,
                "help." + keyId + ".usage",
                "help." + keyId + ".desc",
                "help.category." + category,
                adminOnly);
    }

    private record HelpEntry(String command, String usageKey, String descriptionKey,
                             String categoryKey, boolean adminOnly) {
    }
}
