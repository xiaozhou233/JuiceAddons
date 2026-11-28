package cn.xiaozhou233.juiceaddons.config;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import dev.isxander.yacl3.api.*;
import dev.isxander.yacl3.api.controller.*;
import dev.isxander.yacl3.config.v2.api.SerialEntry;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.network.chat.Component;

@Environment(EnvType.CLIENT)
public class Hunting {
    @SerialEntry
    public boolean glowShulker = false;
    @SerialEntry
    public boolean lineToShulker = false;

    public static void build(JuiceConfig defaults, JuiceConfig config, YetAnotherConfigLib.Builder builder) {
        Hunting def = defaults.hunting;
        Hunting cfg = config.hunting;

        builder.category(ConfigCategory.createBuilder()
                .name(Component.literal("Hunting"))
                .option(Option.<Boolean>createBuilder()
                        .name(Component.literal("Glow Shulker"))
                        .description(OptionDescription.of(Component.literal("Glow Shulker")))
                        .binding(def.glowShulker, () -> cfg.glowShulker, value -> cfg.glowShulker = value)
                        .controller(BooleanControllerBuilder::create)
                        .build())
                .option(Option.<Boolean>createBuilder()
                        .name(Component.literal("Line to Shulker"))
                        .description(OptionDescription.of(Component.literal("Line to Shulker")))
                        .binding(def.lineToShulker, () -> cfg.lineToShulker, value -> cfg.lineToShulker = value)
                        .controller(BooleanControllerBuilder::create)
                        .build())
                .build());
    }
}
