package dev.pi.api.module;

import dev.pi.api.PiLogger;
import dev.pi.api.claim.ClaimProvider;
import dev.pi.api.command.CommandRegistrar;
import dev.pi.api.economy.EconomyService;
import dev.pi.api.event.EventRegistrar;
import dev.pi.api.integration.IntegrationRegistry;
import dev.pi.api.menu.MenuItemService;
import dev.pi.api.message.MessageService;
import dev.pi.api.permission.PermissionService;
import dev.pi.api.placeholder.PlaceholderService;
import dev.pi.api.schedule.Scheduler;
import dev.pi.api.storage.Storage;

public interface ModuleContext {

    PiModule module();

    ModuleConfig config();

    PiLogger logger();

    PermissionService permissions();

    EconomyService economy();

    PlaceholderService placeholders();

    ClaimProvider claims();

    MenuItemService menuItems();

    MessageService messages();

    Storage storage();

    Scheduler scheduler();

    CommandRegistrar commands();

    EventRegistrar events();

    IntegrationRegistry integrations();

    ModuleStatus status();
}