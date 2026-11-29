package cn.xiaozhou233.juiceaddons.config;

import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.Option;
import dev.isxander.yacl3.api.OptionDescription;
import dev.isxander.yacl3.api.YetAnotherConfigLib;
import dev.isxander.yacl3.api.controller.BooleanControllerBuilder;
import dev.isxander.yacl3.config.v2.api.SerialEntry;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.network.chat.Component;

@Environment(EnvType.CLIENT)
public class Ender {
    @SerialEntry
    public boolean glowEnderNode = false;
    @SerialEntry
    public boolean lineToEnderNode = false;
    public static void build(JuiceConfig defaults, JuiceConfig config, YetAnotherConfigLib.Builder builder) {
        Ender def = defaults.ender;
        Ender cfg = config.ender;

        builder.category(ConfigCategory.createBuilder()
                .name(Component.literal("Ender"))
                .option(Option.<Boolean>createBuilder()
                        .name(Component.literal("Glow EnderNode"))
                        .description(OptionDescription.of(Component.literal("Glow EnderNode")))
                        .binding(def.glowEnderNode, () -> cfg.glowEnderNode, value -> cfg.glowEnderNode = value)
                        .controller(BooleanControllerBuilder::create)
                        .build())
                .option(Option.<Boolean>createBuilder()
                        .name(Component.literal("Line to EnderNode"))
                        .description(OptionDescription.of(Component.literal("Line to EnderNode")))
                        .binding(def.lineToEnderNode, () -> cfg.lineToEnderNode, value -> cfg.lineToEnderNode = value)
                        .controller(BooleanControllerBuilder::create)
                        .build())
                .build());
    }
}
