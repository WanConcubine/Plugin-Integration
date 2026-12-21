package dev.pi.module.worlds;

import dev.pi.api.module.ModuleContext;
import dev.pi.api.module.PiModule;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

public final class WorldsModule implements PiModule {

    private volatile ModuleContext ctx;
    private volatile WorldsConfig config;
    private volatile MinecraftServer server;
    private volatile boolean enabled;
    private dev.pi.api.schedule.Scheduler.RepeatingTask syncTask;

    @Override
    public String id() {
        return "worlds";
    }

    public dev.pi.api.message.MessageService messages() {
        return ctx.messages();
    }

    @Override
    public void onRegister(ModuleContext ctx) {
        this.ctx = ctx;
        this.config = WorldsConfig.load(configFile());
        ctx.commands().registerSubcommand(this, "pi", WorldsCommands.piRoot(this));
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        this.ctx = ctx;
        this.config = WorldsConfig.load(configFile());
        this.server = ServerLifecycleHooks.getCurrentServer();
        WorldRulesService.setEnabled(true);
        WorldRulesService.apply(server, config.allRules());
        syncTask = ctx.scheduler().repeatOnServer(this, 20, () -> WorldRulesService.sync(server));
        enabled = true;
        ctx.logger().info("worlds rules enabled (dimensions with overrides={})",
                config.allRules().size());
    }

    @Override
    public void onDisable(ModuleContext ctx) {
        enabled = false;
        if (syncTask != null) {
            syncTask.cancel();
            syncTask = null;
        }
        WorldRulesService.setEnabled(false);
    }

    @Override
    public void reloadConfig(ModuleContext ctx) {
        this.config = WorldsConfig.load(configFile());
        if (server != null) {
            WorldRulesService.apply(server, config.allRules());
        }
        ctx.logger().info("worlds rules reloaded (dimensions with overrides={})",
                config.allRules().size());
    }

    public boolean setRule(String dimension, String rule, String value, UUID actor) {
        ResourceKey<Level> key = key(dimension);
        if (key == null || server == null) {
            return false;
        }
        if (!WorldRulesService.setRule(server, key, rule, value, actor)) {
            return false;
        }
        config.setRule(key.location().toString(), rule, value);
        config.save();
        return true;
    }

    public void resetRule(String dimension, String rule, UUID actor) {
        ResourceKey<Level> key = key(dimension);
        if (key == null || server == null) {
            return;
        }
        if (rule == null) {
            WorldRulesService.detach(key);
            config.clearRules(key.location().toString());
        } else {
            WorldRulesService.resetRule(server, key, rule, actor);
            config.resetRule(key.location().toString(), rule);
        }
        config.save();
    }

    public ResourceKey<Level> key(String dimension) {
        ResourceLocation id = ResourceLocation.tryParse(dimension);
        return id == null ? null : ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION, id);
    }

    public WorldsConfig config() {
        return config;
    }

    public MinecraftServer server() {
        return server;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void reload() {
        if (ctx != null) {
            reloadConfig(ctx);
        }
    }

    private Path configFile() {
        return FMLPaths.CONFIGDIR.get().resolve("pi").resolve("worlds.yml");
    }
}