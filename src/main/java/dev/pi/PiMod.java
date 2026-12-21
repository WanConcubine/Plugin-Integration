package dev.pi;

import dev.pi.api.PiLogger;
import dev.pi.core.command.HelpCommands;
import dev.pi.core.command.PiCommands;
import dev.pi.core.config.ConfigService;
import dev.pi.core.module.ModuleManagerImpl;
import dev.pi.core.service.Services;
import dev.pi.module.PiModules;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

@Mod(PiMod.MOD_ID)
public final class PiMod {

    public static final String MOD_ID = "pi";

    private final Services services;
    private final ConfigService config;
    private final ModuleManagerImpl modules;

    public PiMod(IEventBus modBus, ModContainer container) {
        this.services = new Services();
        PiLogger logger = services.logger("core");
        this.config = new ConfigService(FMLPaths.CONFIGDIR.get().resolve("pi"), logger);
        this.modules = new ModuleManagerImpl(config, services,
                PiModules.all(services.economyRegistry, services.claimRegistry, services.menuItemRegistry));

        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);

        this.modules.registerAll();
        logger.info("PI Suite skeleton loaded: {} modules", modules.statuses().size());
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        PiCommands.register(event.getDispatcher(), modules, services);
        HelpCommands.register(event.getDispatcher(), config.moduleConfig("commands"), services.messages);
    }

    private void onServerStarted(ServerStartedEvent event) {
        modules.onServerStarted(event.getServer());
    }

    private void onServerStopping(ServerStoppingEvent event) {
        modules.onServerStopping();
        services.shutdown();
    }
}