package dev.pi.module;

import dev.pi.api.module.PiModule;
import dev.pi.module.audit.AuditModule;
import dev.pi.module.commands.CommandsModule;
import dev.pi.module.menus.MenusModule;
import dev.pi.module.placeholders.PlaceholdersModule;

import java.util.List;

public final class PiModules {

    private PiModules() {
    }

    public static List<PiModule> all() {
        return List.of(
                new AuditModule(),
                new PlaceholdersModule(),
                new CommandsModule(),
                new MenusModule(),
                new StubModule("chat"),
                new StubModule("economy"),
                new StubModule("claims"),
                new StubModule("tools"),
                new StubModule("auth")
        );
    }
}