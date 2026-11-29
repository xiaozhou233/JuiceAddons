package cn.xiaozhou233.juiceaddons.module.modules;

import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.mixin.EntityAccessor;
import cn.xiaozhou233.juiceaddons.module.Category;
import cn.xiaozhou233.juiceaddons.module.Module;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Shulker;

/**
 * Makes every shulker in the world glow client-side.
 * <p>
 * Enabled state is the {@code hunting.glowShulker} config field.
 */
@Environment(EnvType.CLIENT)
public class GlowShulker extends Module {
    /** Entity shared flag index used for "currently glowing" (Entity.FLAG_GLOWING). */
    private static final int FLAG_GLOWING = 6;

    /** Whether we flagged any shulker on the previous tick (for the cleanup pass). */
    private boolean applied;

    public GlowShulker() {
        super("Glow Shulker", "Glow Shulker", Category.HUNTING,
                () -> JuiceConfig.get().hunting.glowShulker,
                value -> JuiceConfig.get().hunting.glowShulker = value);
    }

    @Override
    public void tick() {
        boolean enabled = this.isEnabled();

        // Nothing to do when disabled and we already cleared everything.
        if (!enabled && !this.applied) {
            return;
        }

        ClientLevel level = this.mc().level;
        if (level != null) {
            for (Entity entity : level.entitiesForRendering()) {
                if (entity instanceof Shulker shulker) {
                    // Client-side only: flag 6 is what Entity.isCurrentlyGlowing() reads on the client.
                    ((EntityAccessor) shulker).callSetSharedFlag(FLAG_GLOWING, enabled);
                }
            }
        }

        this.applied = enabled;
    }
}
