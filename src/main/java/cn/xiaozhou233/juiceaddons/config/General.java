package cn.xiaozhou233.juiceaddons.config;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import dev.isxander.yacl3.api.ButtonOption;
import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.LabelOption;
import dev.isxander.yacl3.api.Option;
import dev.isxander.yacl3.api.OptionDescription;
import dev.isxander.yacl3.api.YetAnotherConfigLib;
import dev.isxander.yacl3.api.controller.BooleanControllerBuilder;
import dev.isxander.yacl3.api.controller.DoubleSliderControllerBuilder;
import dev.isxander.yacl3.api.controller.EnumDropdownControllerBuilder;
import dev.isxander.yacl3.api.controller.IntegerSliderControllerBuilder;
import dev.isxander.yacl3.api.controller.StringControllerBuilder;
import dev.isxander.yacl3.config.v2.api.SerialEntry;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.network.chat.Component;

/**
 * The "General" category.
 * <p>
 * A category is a single file under {@code config/} that holds its own
 * {@link SerialEntry} values (nested inside {@code juiceaddons.json}) and knows
 * how to add itself to the YACL screen via {@link #build}.
 * <p>
 * Add new categories by copying this class and calling its {@code build} from
 * {@link JuiceConfig#build()}.
 */
@Environment(EnvType.CLIENT)
public class General {
    @SerialEntry
    public boolean enabled = true;

    @SerialEntry
    public boolean showWatermark = false;

    @SerialEntry
    public int maxItems = 10;

    @SerialEntry
    public double speed = 1.0D;

    @SerialEntry
    public String greeting = "Hello from JuiceAddons!";

    @SerialEntry
    public LogLevel logLevel = LogLevel.INFO;

    public General() {
    }

    /** Verbosity of the mod's logging. */
    public enum LogLevel {
        DEBUG,
        INFO,
        WARN,
        ERROR
    }

    /**
     * Adds this category as a YACL tab.
     *
     * @param defaults the default config instance, used for "reset to default"
     * @param config   the live config instance whose values get edited
     * @param builder  the YACL builder to append the category to
     */
    public static void build(JuiceConfig defaults, JuiceConfig config, YetAnotherConfigLib.Builder builder) {
        General def = defaults.general;
        General cfg = config.general;

        builder.category(ConfigCategory.createBuilder()
                .name(Component.literal("General"))
                .option(Option.<Boolean>createBuilder()
                        .name(Component.literal("Enabled"))
                        .description(OptionDescription.of(Component.literal("Toggle the whole mod on or off.")))
                        .binding(def.enabled, () -> cfg.enabled, value -> cfg.enabled = value)
                        .controller(BooleanControllerBuilder::create)
                        .build())
                .option(Option.<Boolean>createBuilder()
                        .name(Component.literal("Show watermark"))
                        .description(OptionDescription.of(Component.literal("Draw a watermark on the HUD.")))
                        .binding(def.showWatermark, () -> cfg.showWatermark, value -> cfg.showWatermark = value)
                        .controller(BooleanControllerBuilder::create)
                        .build())
                .option(Option.<Integer>createBuilder()
                        .name(Component.literal("Max items"))
                        .description(OptionDescription.of(Component.literal("How many items to display at once.")))
                        .binding(def.maxItems, () -> cfg.maxItems, value -> cfg.maxItems = value)
                        .controller(option -> IntegerSliderControllerBuilder.create(option).range(1, 100).step(1))
                        .build())
                .option(Option.<Double>createBuilder()
                        .name(Component.literal("Speed multiplier"))
                        .description(OptionDescription.of(Component.literal("Scales movement and animation speed.")))
                        .binding(def.speed, () -> cfg.speed, value -> cfg.speed = value)
                        .controller(option -> DoubleSliderControllerBuilder.create(option).range(0.0D, 5.0D).step(0.1D))
                        .build())
                .option(Option.<String>createBuilder()
                        .name(Component.literal("Greeting"))
                        .description(OptionDescription.of(Component.literal("Message shown to the player on join.")))
                        .binding(def.greeting, () -> cfg.greeting, value -> cfg.greeting = value)
                        .controller(StringControllerBuilder::create)
                        .build())
                .option(Option.<LogLevel>createBuilder()
                        .name(Component.literal("Log level"))
                        .description(OptionDescription.of(Component.literal("Verbosity of the mod's logging.")))
                        .binding(def.logLevel, () -> cfg.logLevel, value -> cfg.logLevel = value)
                        .controller(option -> EnumDropdownControllerBuilder.create(option))
                        .build())
                .option(LabelOption.create(Component.literal("JuiceAddons - a simple Fabric example mod.")))
                .option(ButtonOption.createBuilder()
                        .name(Component.literal("Print config"))
                        .text(Component.literal("Print to console"))
                        .description(OptionDescription.of(Component.literal("Logs the current values.")))
                        .action((screen, option) -> JuiceAddons.LOGGER.info(
                                "General: enabled={}, watermark={}, maxItems={}, speed={}, greeting='{}', logLevel={}",
                                cfg.enabled, cfg.showWatermark, cfg.maxItems, cfg.speed, cfg.greeting, cfg.logLevel))
                        .build())
                .build());
    }
}
