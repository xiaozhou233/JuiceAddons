package cn.xiaozhou233.juiceaddons.mixin;

import cn.xiaozhou233.juiceaddons.module.modules.debug.Test;
import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoFish;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes every particle the client is about to spawn. The hook is shared by
 * server packets and locally spawned particles, so debug modules can inspect the
 * actual position instead of reconstructing it from packet spread values.
 */
@Mixin(ClientLevel.class)
public class ClientLevelMixin {
    @Inject(method = "doAddParticle", at = @At("HEAD"))
    private void juiceaddons$onParticle(ParticleOptions particle, boolean force, boolean alwaysShow,
                                        double x, double y, double z,
                                        double xDist, double yDist, double zDist,
                                        CallbackInfo ci) {
        Test.onParticle(particle, x, y, z);
        AutoFish.onParticle(particle, x, y, z);
    }
}
