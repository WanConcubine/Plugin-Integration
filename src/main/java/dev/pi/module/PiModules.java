package dev.pi.module;

import dev.pi.api.economy.EconomyServiceRegistry;
import dev.pi.api.module.PiModule;
import dev.pi.module.audit.AuditModule;
import dev.pi.module.chat.ChatModule;
import dev.pi.module.commands.CommandsModule;
import dev.pi.module.economy.EconomyModule;
import dev.pi.module.menus.MenusModule;
import dev.pi.module.placeholders.PlaceholdersModule;
import dev.pi.module.tools.ToolsModule;

import java.util.List;

public final class PiModules {

    private PiModules() {
    }

    public static List<PiModule> all(EconomyServiceRegistry economyRegistry) {
        return List.of(
                new AuditModule(),
                new PlaceholdersModule(),
                new CommandsModule(),
                new MenusModule(),
                new ChatModule(),
                new EconomyModule(economyRegistry),
                new StubModule("claims"),
                new ToolsModule(),
                new StubModule("auth")
        );
    }
}