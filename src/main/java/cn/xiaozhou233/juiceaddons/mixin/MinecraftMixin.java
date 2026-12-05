package cn.xiaozhou233.juiceaddons.mixin;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoFish;
import cn.xiaozhou233.juiceaddons.module.modules.macro.Nuker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks the current client tick as "the player already right-clicked".
 * <p>
 * Auto Fish uses this to avoid firing a second use-item in the same tick as
 * a manual click. Simulated clicks also go through this hook, which is fine:
 * the auto actions are guarded before the click is issued.
 */
@Mixin(Minecraft.class)
public class MinecraftMixin {
    /**
     * Rotation is applied once per frame, not once per tick, so that the view
     * moves as smoothly as real mouse input does.
     */
    @Inject(method = "runTick", at = @At("HEAD"))
    private void juiceaddons$updateRotation(boolean advanceGameTime, CallbackInfo ci) {
        JuiceAddons.getRotationManager().frame();
    }

    @Inject(method = "startUseItem", at = @At("HEAD"))
    private void juiceaddons$onStartUseItem(CallbackInfo ci) {
        AutoFish.onManualUse();
    }

    /**
     * Vanilla calls {@code continueAttack(false)} every tick while the attack
     * key is up. When Nuker auto-mines without it, that call would abort the
     * block break we just started, so skip it while Nuker owns the destroy.
     */
    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void juiceaddons$keepNukerMining(boolean leftClick, CallbackInfo ci) {
        if (!leftClick && Nuker.shouldKeepMining()) {
            ci.cancel();
        }
    }
}
