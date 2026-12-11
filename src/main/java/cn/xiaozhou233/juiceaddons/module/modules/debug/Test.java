package cn.xiaozhou233.juiceaddons.module.modules.debug;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import java.util.Locale;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.projectile.FishingHook;

/**
 * Debug helper: reports every particle spawned near the local player's fishing hook.
 *
 * <p>Particle detection happens in {@code ClientLevelMixin#doAddParticle}, which is the single
 * client-side entry point for both server-sent particles and particles spawned locally by the
 * client.
 */
@Environment(EnvType.CLIENT)
public class Test extends Module {
  private static final double PARTICLE_RANGE = 3.0D;
  private static final long CHAT_INTERVAL_MS = 500L;

  private static Test instance;

  private long lastChatAt;

  public Test() {
    super("Test", "Test Module", ModuleCategory.DEBUG, false);
    instance = this;
  }

  /** Called from the client particle spawn hook. */
  public static void onParticle(ParticleOptions particle, double x, double y, double z) {
    Test module = instance;
    if (module == null || !module.isEnabled()) {
      return;
    }

    module.handleParticle(particle, x, y, z);
  }

  private static String format(double value) {
    return String.format(Locale.ROOT, "%.2f", value);
  }

  private void handleParticle(ParticleOptions particle, double x, double y, double z) {
    Minecraft minecraft = this.mc();
    LocalPlayer player = minecraft.player;
    if (player == null) {
      return;
    }

    FishingHook hook = player.fishing;
    if (hook == null || hook.isRemoved() || !hook.isAlive()) {
      return;
    }

    double dx = x - hook.getX();
    double dy = y - hook.getY();
    double dz = z - hook.getZ();
    double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
    if (distance > PARTICLE_RANGE) {
      return;
    }

    Identifier id = BuiltInRegistries.PARTICLE_TYPE.getKey(particle.getType());
    String name = id == null ? String.valueOf(particle) : id.toString();

    JuiceAddons.LOGGER.info(
        String.format(
            Locale.ROOT,
            "[Test] particle %s at (%.2f, %.2f, %.2f), hook (%.2f, %.2f, %.2f), distance %.2f",
            name,
            x,
            y,
            z,
            hook.getX(),
            hook.getY(),
            hook.getZ(),
            distance));

    long now = Util.getMillis();
    if (now - this.lastChatAt < CHAT_INTERVAL_MS) {
      return;
    }
    this.lastChatAt = now;

    player.sendSystemMessage(
        Component.literal(
            Prefix.PREFIX
                + Lang.tr(
                    "msg.test.particle",
                    "[Test] Particle {} near hook (distance {}), position ({}, {}, {})",
                    name,
                    format(distance),
                    format(x),
                    format(y),
                    format(z))));
  }
}
