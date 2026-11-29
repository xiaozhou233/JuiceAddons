package cn.xiaozhou233.juiceaddons.module.modules;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.mixin.EntityAccessor;
import cn.xiaozhou233.juiceaddons.module.Category;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.phys.Vec3;

/**
 * Combined shulker ESP.
 * <p>
 * The module toggle is the {@code hunting.shulkerEsp} field; the two sub
 * features (glow and line) are ClickGUI settings stored in their old config
 * fields so existing configs keep working.
 */
@Environment(EnvType.CLIENT)
public class ShulkerESP extends Module {
    /** Entity shared flag index used for "currently glowing" (Entity.FLAG_GLOWING). */
    private static final int FLAG_GLOWING = 6;

    private static final int LINE_COLOR = 0xFFFF5555;
    private static final float LINE_WIDTH = 3.0F;

    /** Whether we flagged any shulker on the previous tick (for the cleanup pass). */
    private boolean applied;

    public ShulkerESP() {
        super("ShulkerESP", "Shulker glow and line ESP.", Category.HUNTING,
                () -> JuiceConfig.get().hunting.shulkerEsp,
                value -> JuiceConfig.get().hunting.shulkerEsp = value);

        this.addSetting(new BooleanSetting("Glow",
                "Outline every shulker through walls.",
                "", false,
                () -> JuiceConfig.get().hunting.glowShulker,
                value -> JuiceConfig.get().hunting.glowShulker = value));
        this.addSetting(new BooleanSetting("Line",
                "Draw a line from the player to every shulker.",
                "", false,
                () -> JuiceConfig.get().hunting.lineToShulker,
                value -> JuiceConfig.get().hunting.lineToShulker = value));

        LevelRenderEvents.BEFORE_GIZMOS.register(context -> this.renderLines());
    }

    @Override
    public void tick() {
        boolean glow = this.isEnabled() && JuiceConfig.get().hunting.glowShulker;

        // Nothing to do when disabled and we already cleared everything.
        if (!glow && !this.applied) {
            return;
        }

        ClientLevel level = this.mc().level;
        if (level != null) {
            for (Entity entity : level.entitiesForRendering()) {
                if (entity instanceof Shulker shulker) {
                    // Client-side only: flag 6 is what Entity.isCurrentlyGlowing() reads on the client.
                    ((EntityAccessor) shulker).callSetSharedFlag(FLAG_GLOWING, glow);
                }
            }
        }

        this.applied = glow;
    }

    private void renderLines() {
        if (!this.isEnabled() || !JuiceConfig.get().hunting.lineToShulker) {
            return;
        }

        ClientLevel level = this.mc().level;
        LocalPlayer player = this.mc().player;
        if (level == null || player == null) {
            return;
        }

        // Use the same interpolation the camera uses, otherwise the line jitters.
        float partialTick = this.mc().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        // Start slightly in front of the camera so the line never sits on the near plane
        // (GizmoFeatureRenderer clips endpoints that are at/behind the camera).
        Vec3 start = player.getEyePosition(partialTick).add(player.getViewVector(partialTick).scale(0.5D));

        try {
            for (Entity entity : level.entitiesForRendering()) {
                if (entity instanceof Shulker shulker) {
                    Vec3 end = shulker.getPosition(partialTick).add(0.0D, shulker.getBbHeight() * 0.5D, 0.0D);
                    Gizmos.line(start, end, LINE_COLOR, LINE_WIDTH).setAlwaysOnTop();
                }
            }
        } catch (Exception exception) {
            JuiceAddons.LOGGER.error("ShulkerESP failed to submit lines", exception);
        }
    }
}
