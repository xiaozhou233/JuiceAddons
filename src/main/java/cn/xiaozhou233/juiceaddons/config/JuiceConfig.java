package cn.xiaozhou233.juiceaddons.config;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import dev.isxander.yacl3.api.YetAnotherConfigLib;
import dev.isxander.yacl3.config.v2.api.ConfigClassHandler;
import dev.isxander.yacl3.config.v2.api.SerialEntry;
import dev.isxander.yacl3.config.v2.api.serializer.GsonConfigSerializerBuilder;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Top level configuration.
 * <p>
 * Holds one field per category (each category is its own class under
 * {@code config/}) and owns the YACL {@link ConfigClassHandler} that persists
 * everything into {@code config/juiceaddons.json}.
 */
@Environment(EnvType.CLIENT)
public class JuiceConfig {
    public static final ConfigClassHandler<JuiceConfig> HANDLER = ConfigClassHandler
            .createBuilder(JuiceConfig.class)
            .id(Identifier.fromNamespaceAndPath(JuiceAddons.MOD_ID, "config"))
            .serializer(handler -> GsonConfigSerializerBuilder.create(handler)
                    .setPath(FabricLoader.getInstance().getConfigDir().resolve("juiceaddons.json"))
                    .build())
            .build();

    @SerialEntry
    public General general = new General();

    @SerialEntry
    public Hunting hunting = new Hunting();

    @SerialEntry
    public Ender ender = new Ender();

    @SerialEntry
    public Fishing fishing = new Fishing();

    public JuiceConfig() {
    }

    /** Builds the whole screen by asking every category to add itself. */
    public static YetAnotherConfigLib build() {
        return YetAnotherConfigLib.create(HANDLER, (defaults, config, builder) -> {
            builder.title(Component.literal("JuiceAddons"));

            General.build(defaults, config, builder);
            Hunting.build(defaults, config, builder);
            Ender.build(defaults, config, builder);
            Fishing.build(defaults, config, builder);

            return builder;
        });
    }

    /** Entry point used by ModMenu. */
    public static Screen createScreen(Screen parent) {
        return build().generateScreen(parent);
    }

    public static JuiceConfig get() {
        return HANDLER.instance();
    }
}
