package dev.pi.mixin;

import dev.pi.spike.SpikeWorldRules;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class LevelGameRulesMixin {

    @Inject(method = "getGameRules", at = @At("HEAD"), cancellable = true)
    private void pi$spikeWorldRules(CallbackInfoReturnable<GameRules> cir) {
        if (!Boolean.getBoolean("pi.spike")) {
            return;
        }
        GameRules rules = SpikeWorldRules.rulesFor((Level) (Object) this);
        if (rules != null) {
            cir.setReturnValue(rules);
        }
    }
}