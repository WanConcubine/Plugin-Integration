package dev.pi.core.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import dev.pi.api.module.ModuleConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class HelpCommands {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("pi.commands.help");

    private static volatile String activeRoot = "help";

    private static final List<HelpEntry> ENTRIES = List.of(
            entry("help", "help [页码|命令]", "查看帮助、翻页或查看某条命令用法", "基础", false),
            entry("whois", "whois [玩家]", "查看玩家信息", "基础", false),
            entry("seen", "seen <玩家>", "查看玩家最后在线时间", "基础", false),
            entry("afk", "afk", "切换暂离状态", "基础", false),
            entry("ping", "ping [玩家]", "查看网络延迟", "基础", false),
            entry("list", "list", "查看在线玩家", "基础", false),

            entry("sethome", "sethome [名称]", "设置家；不填名称使用默认家", "家", false),
            entry("home", "home [名称]", "传送回家；只有一个家时可省略名称", "家", false),
            entry("delhome", "delhome <名称>", "删除家", "家", false),
            entry("listhomes", "listhomes [玩家]", "列出自己或他人的家", "家", false),

            entry("warp", "warp <名称>", "传送到传送点", "传送", false),
            entry("warps", "warps", "列出可用传送点", "传送", false),
            entry("spawn", "spawn", "回到世界出生点", "传送", false),
            entry("tpa", "tpa <玩家>", "请求传送到对方", "传送", false),
            entry("tpahere", "tpahere <玩家>", "请求对方传送到你这里", "传送", false),
            entry("tpaccept", "tpaccept [玩家]", "接受传送请求", "传送", false),
            entry("tpdeny", "tpdeny [玩家]", "拒绝传送请求", "传送", false),
            entry("tptoggle", "tptoggle", "开/关接收传送请求", "传送", false),
            entry("back", "back", "回到上一次死亡或传送前的位置", "传送", false),
            entry("rtp", "rtp", "在当前世界随机传送", "传送", false),
            entry("top", "top", "传送到上方最高安全位置", "传送", false),
            entry("jump", "jump", "向上跳到安全位置", "传送", false),

            entry("balance", "balance [玩家]", "查看余额", "经济", false),
            entry("pay", "pay <玩家> <金额>", "向在线玩家转账", "经济", false),
            entry("baltop", "baltop [页码]", "查看余额排行榜", "经济", false),
            entry("shop", "shop", "打开服务器商店", "经济", false),

            entry("msg", "msg <玩家> <内容>", "私聊（原版命令）", "聊天", false),
            entry("reply", "reply <内容>", "回复最近私聊你的人", "聊天", false),
            entry("nick", "nick <昵称|off>", "设置或清除昵称", "聊天", false),

            entry("claim", "claim", "圈占当前区块", "领地", false),
            entry("unclaim", "unclaim", "取消当前区块的领地", "领地", false),
            entry("claim list", "claim list", "列出自己的领地", "领地", false),
            entry("claim trust", "claim trust <玩家>", "信任玩家（当前领地）", "领地", false),
            entry("claim untrust", "claim untrust <玩家>", "取消信任", "领地", false),
            entry("claim flag", "claim flag <flag> <allow|deny>", "修改当前领地规则", "领地", false),

            entry("trash", "trash", "打开垃圾桶", "实用", false),
            entry("hat", "hat", "把手持物品戴在头上", "实用", false),
            entry("more", "more", "补满手持物品数量", "实用", false),
            entry("repair", "repair", "修复手持物品", "实用", false),
            entry("workbench", "workbench", "打开工作台", "实用", false),
            entry("kit", "kit <名称>", "领取礼包", "实用", false),
            entry("menu", "menu <菜单id>", "打开服务器菜单", "实用", false),
            entry("menu item", "menu item", "获取菜单物品（背包中没有时）", "实用", false),

            entry("fly", "fly [玩家]", "切换飞行", "管理", true),
            entry("god", "god [玩家]", "切换无敌", "管理", true),
            entry("heal", "heal [玩家]", "治疗", "管理", true),
            entry("feed", "feed [玩家]", "恢复饱食度", "管理", true),
            entry("speed", "speed <0-10> [玩家]", "设置移动速度", "管理", true),
            entry("tppos", "tppos <x> <y> <z> [yaw] [pitch] [world]", "传送到坐标", "管理", true),
            entry("tphere", "tphere <玩家>", "把玩家传送到你这里", "管理", true),
            entry("pi status", "pi status", "查看模块状态", "管理", true),
            entry("pi modules", "pi modules list|set <模块> on|auto|off", "查看/切换模块", "管理", true),
            entry("pi reload", "pi reload", "重载全部配置", "管理", true),
            entry("pi audit", "pi audit lookup|rollback|purge", "审计查询与回滚", "管理", true),
            entry("pi placeholders", "pi placeholders list|parse <模板> [玩家]", "占位符调试", "管理", true),
            entry("pi menu", "pi menu open <id> [玩家]|reload", "菜单管理", "管理", true),
            entry("pi chat", "pi chat mute|unmute", "禁言管理", "管理", true),
            entry("pi economy", "pi economy balance|give|take|set|pay|shop", "经济管理", "管理", true),
            entry("pi claims", "pi claims list|unclaim|flag", "领地管理", "管理", true),
            entry("pi tools", "pi tools motd|maintenance|invsee|enderchest|kit|top", "工具管理", "管理", true),
            entry("pi worlds", "pi worlds list|info|rules|reload", "每世界规则", "管理", true),

            entry("tp", "tp <目标>", "原版传送", "原版", false),
            entry("gamemode", "gamemode <模式> [玩家]", "原版游戏模式", "原版", false),
            entry("give", "give <玩家> <物品> [数量]", "原版给予物品", "原版", false),
            entry("time", "time set|add <值>", "原版时间", "原版", false),
            entry("weather", "weather clear|rain|thunder", "原版天气", "原版", false)
    );

    private HelpCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, ModuleConfig config) {
        boolean override = config.getBoolean("help.override_vanilla", true);
        int pageSize = Math.max(4, Math.min(20, config.getInt("help.page_size", 8)));
        if (override) {
            try {
                dispatcher.getRoot().getChildren().removeIf(node -> "help".equals(node.getName()));
            } catch (RuntimeException ex) {
                LOG.warn("could not remove vanilla /help; falling back to /pihelp", ex);
            }
            try {
                registerRoot(dispatcher, "help", pageSize);
                activeRoot = "help";
                return;
            } catch (RuntimeException ex) {
                LOG.warn("could not register /help takeover; falling back to /pihelp", ex);
            }
        }
        registerRoot(dispatcher, "pihelp", pageSize);
        activeRoot = "pihelp";
    }

    private static void registerRoot(CommandDispatcher<CommandSourceStack> dispatcher,
                                     String rootName, int pageSize) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(rootName)
                .executes(ctx -> page(dispatcher, ctx.getSource(), 1, pageSize))
                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(ctx -> page(dispatcher, ctx.getSource(),
                                IntegerArgumentType.getInteger(ctx, "page"), pageSize)))
                .then(Commands.argument("command", StringArgumentType.greedyString())
                        .executes(ctx -> detail(dispatcher, ctx.getSource(),
                                StringArgumentType.getString(ctx, "command"))));
        dispatcher.register(root);
    }

    private static int page(CommandDispatcher<CommandSourceStack> dispatcher,
                            CommandSourceStack source, int page, int pageSize) {
        List<HelpEntry> visible = visible(dispatcher, source);
        int pages = Math.max(1, (visible.size() + pageSize - 1) / pageSize);
        int current = Math.max(1, Math.min(page, pages));
        source.sendSuccess(() -> Component.literal("§6PI Suite 帮助 §7(第 " + current + "/" + pages
                + " 页) §8· §7/" + activeRoot + " <页码> §8· §7/" + activeRoot + " <命令>"), false);
        int start = (current - 1) * pageSize;
        int end = Math.min(visible.size(), start + pageSize);
        String lastCategory = null;
        for (int index = start; index < end; index++) {
            HelpEntry help = visible.get(index);
            if (!help.category().equals(lastCategory)) {
                lastCategory = help.category();
                String category = lastCategory;
                source.sendSuccess(() -> Component.literal("§8—— §e" + category + " §8——"), false);
            }
            source.sendSuccess(() -> line(help), false);
        }
        MutableComponent footer = Component.literal("");
        if (current > 1) {
            footer.append(pageButton("« 上一页", current - 1));
        } else {
            footer.append(Component.literal("§8« 上一页"));
        }
        footer.append(Component.literal(" §8| §7第 " + current + "/" + pages + " 页 §8| "));
        if (current < pages) {
            footer.append(pageButton("下一页 »", current + 1));
        } else {
            footer.append(Component.literal("§8下一页 »"));
        }
        source.sendSuccess(() -> footer, false);
        return 1;
    }

    private static MutableComponent pageButton(String text, int page) {
        return Component.literal("§e" + text).withStyle(style -> style
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,
                        "/" + activeRoot + " " + page))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        Component.literal("§7点击翻到第 " + page + " 页"))));
    }

    private static int detail(CommandDispatcher<CommandSourceStack> dispatcher,
                              CommandSourceStack source, String rawName) {
        String name = rawName.startsWith("/") ? rawName.substring(1) : rawName;
        HelpEntry help = ENTRIES.stream()
                .filter(entry -> entry.command().equalsIgnoreCase(name))
                .findFirst().orElse(null);
        if (help != null) {
            if (help.adminOnly() && !source.hasPermission(2)) {
                source.sendFailure(Component.literal("§c没有权限查看该命令"));
                return 0;
            }
            source.sendSuccess(() -> Component.literal("§6/" + help.command() + " §7- §f" + help.description()), false);
            source.sendSuccess(() -> Component.literal("§7用法: §f/" + help.usage()), false);
            source.sendSuccess(() -> Component.literal("§7分类: §f" + help.category()), false);
            return 1;
        }
        String first = name.contains(" ") ? name.substring(0, name.indexOf(' ')) : name;
        CommandNode<CommandSourceStack> node = dispatcher.getRoot().getChild(first);
        if (node == null) {
            source.sendFailure(Component.literal("§c没有这个命令: /" + name));
            return 0;
        }
        try {
            Map<CommandNode<CommandSourceStack>, String> usage = dispatcher.getSmartUsage(node, source);
            source.sendSuccess(() -> Component.literal("§6/" + first + " §7- 原版/其他模组命令"), false);
            if (usage.isEmpty()) {
                source.sendSuccess(() -> Component.literal("§7用法: §f/" + first), false);
            } else {
                usage.values().forEach(value -> source.sendSuccess(
                        () -> Component.literal("§7用法: §f/" + value), false));
            }
            return 1;
        } catch (Exception ex) {
            source.sendFailure(Component.literal("§c无法解析命令用法: /" + name));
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

    private static Component line(HelpEntry help) {
        String suggest = "/" + help.command().split(" ")[0] + " ";
        Component command = Component.literal("§e/" + help.usage())
                .withStyle(style -> style
                        .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, suggest))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.literal("§7点击补全命令"))));
        return Component.literal("  ").append(command)
                .append(Component.literal(" §8- §7" + help.description()));
    }

    private static HelpEntry entry(String command, String usage, String description,
                                   String category, boolean adminOnly) {
        return new HelpEntry(command, usage, description, category, adminOnly);
    }

    private record HelpEntry(String command, String usage, String description,
                             String category, boolean adminOnly) {
    }
}