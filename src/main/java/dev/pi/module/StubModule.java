package dev.pi.module;

import dev.pi.api.module.ModuleContext;
import dev.pi.api.module.PiModule;

public final class StubModule implements PiModule {

    private final String id;

    public StubModule(String id) {
        this.id = id;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public void onRegister(ModuleContext ctx) {
        ctx.logger().info("module {} registered", id);
    }

    @Override
    public void onEnable(ModuleContext ctx) {
        ctx.logger().info("module {} enabled", id);
    }

    @Override
    public void onDisable(ModuleContext ctx) {
        ctx.logger().info("module {} disabled", id);
    }
}