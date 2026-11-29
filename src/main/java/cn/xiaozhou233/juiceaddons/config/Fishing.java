package cn.xiaozhou233.juiceaddons.config;

import cn.xiaozhou233.juiceaddons.module.modules.AutoFish;
import dev.isxander.yacl3.api.ButtonOption;
import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.LabelOption;
import dev.isxander.yacl3.api.Option;
import dev.isxander.yacl3.api.OptionDescription;
import dev.isxander.yacl3.api.YetAnotherConfigLib;
import dev.isxander.yacl3.api.controller.BooleanControllerBuilder;
import dev.isxander.yacl3.api.controller.DoubleSliderControllerBuilder;
import dev.isxander.yacl3.api.controller.IntegerFieldControllerBuilder;
import dev.isxander.yacl3.api.controller.IntegerSliderControllerBuilder;
import dev.isxander.yacl3.config.v2.api.SerialEntry;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Configuration for the Auto Fish module.
 * <p>
 * All values live inside {@code juiceaddons.json} under the {@code fishing}
 * object. The YACL screen is built by {@link #build}.
 */
@Environment(EnvType.CLIENT)
public class Fishing {
    @SerialEntry
    public boolean autoFish = false;

    // ---- throw ------------------------------------------------------------

    @SerialEntry
    public boolean autoThrow = true;

    @SerialEntry
    public int autoThrowDelay = 100;

    @SerialEntry
    public int autoThrowFirstDelay = 500;

    @SerialEntry
    public boolean doNotWaitHookDead = false;

    // ---- catch ------------------------------------------------------------

    @SerialEntry
    public boolean autoCatch = true;

    @SerialEntry
    public int autoCatchDelay = 0;

    @SerialEntry
    public boolean useBiteCheck = true;

    @SerialEntry
    public boolean useNoteSoundCheck = true;

    @SerialEntry
    public boolean useSwimSoundCheck = false;

    @SerialEntry
    public double expandSwimSoundCheckRange = 0.01D;

    @SerialEntry
    public boolean useFishTimerCheck = true;

    // ---- anti afk ---------------------------------------------------------

    @SerialEntry
    public boolean antiAfk = true;

    @SerialEntry
    public double antiAfkRotationYaw = 0.5D;

    @SerialEntry
    public double antiAfkRotationPitch = 0.5D;

    @SerialEntry
    public int antiAfkRotationTime = 50;

    @SerialEntry
    public boolean resetFacingWhenNotFishing = false;

    // ---- hud / debug ------------------------------------------------------

    @SerialEntry
    public boolean showFishTimerHud = true;

    @SerialEntry
    public boolean verbose = false;

    public static void build(JuiceConfig defaults, JuiceConfig config, YetAnotherConfigLib.Builder builder) {
        Fishing def = defaults.fishing;
        Fishing cfg = config.fishing;

        builder.category(ConfigCategory.createBuilder()
                .name(Component.literal("Fishing"))
                .option(boolOption("Auto Fish",
                        "Automatically throws and retrieves the fishing rod.",
                        def.autoFish, () -> cfg.autoFish, value -> cfg.autoFish = value))
                .option(LabelOption.create(Component.literal("--- Throw ---")))
                .option(boolOption("Auto Throw",
                        "Throw the rod again after a catch (or when no hook is out).",
                        def.autoThrow, () -> cfg.autoThrow, value -> cfg.autoThrow = value))
                .option(intOption("Auto Throw Delay (ms)",
                        "Minimum time between a catch and the next throw.",
                        def.autoThrowDelay, 0, 60000,
                        () -> cfg.autoThrowDelay, value -> cfg.autoThrowDelay = value))
                .option(intOption("Auto Throw First Delay (ms)",
                        "Delay after switching to a fishing rod before the first throw.",
                        def.autoThrowFirstDelay, 0, 60000,
                        () -> cfg.autoThrowFirstDelay, value -> cfg.autoThrowFirstDelay = value))
                .option(boolOption("Do Not Wait Hook Dead",
                        "Throw immediately instead of waiting for the old bobber to disappear.",
                        def.doNotWaitHookDead, () -> cfg.doNotWaitHookDead, value -> cfg.doNotWaitHookDead = value))
                .option(LabelOption.create(Component.literal("--- Catch ---")))
                .option(boolOption("Auto Catch",
                        "Retrieve the rod automatically when a fish bites.",
                        def.autoCatch, () -> cfg.autoCatch, value -> cfg.autoCatch = value))
                .option(intOption("Auto Catch Delay (ms)",
                        "Minimum time between a throw and the next catch.",
                        def.autoCatchDelay, 0, 60000,
                        () -> cfg.autoCatchDelay, value -> cfg.autoCatchDelay = value))
                .option(boolOption("Use Bobber Bite Check",
                        "Use the vanilla bobber bite state (FishingHook.DATA_BITING).",
                        def.useBiteCheck, () -> cfg.useBiteCheck, value -> cfg.useBiteCheck = value))
                .option(boolOption("Use Note Sound Check",
                        "SkyBlock 'Fishing Sound': note block pling at 100% volume and pitch.",
                        def.useNoteSoundCheck, () -> cfg.useNoteSoundCheck, value -> cfg.useNoteSoundCheck = value))
                .option(boolOption("Use Player Swim Sound Check",
                        "Treat a player splash very close to the bobber as a bite.",
                        def.useSwimSoundCheck, () -> cfg.useSwimSoundCheck, value -> cfg.useSwimSoundCheck = value))
                .option(doubleSliderOption("Expand Swim Sound Check Range",
                        "How far a splash may be from the bobber and still count.",
                        def.expandSwimSoundCheckRange, 0.0D, 4.0D, 0.01D,
                        () -> cfg.expandSwimSoundCheckRange, value -> cfg.expandSwimSoundCheckRange = value))
                .option(boolOption("Use Fish Timer Check",
                        "SkyBlock 'Fishing Timer': catch when the hologram above the bobber shows '!!!'.",
                        def.useFishTimerCheck, () -> cfg.useFishTimerCheck, value -> cfg.useFishTimerCheck = value))
                .option(LabelOption.create(Component.literal("--- Anti AFK ---")))
                .option(boolOption("Anti AFK",
                        "Apply a tiny random rotation after every catch to look active.",
                        def.antiAfk, () -> cfg.antiAfk, value -> cfg.antiAfk = value))
                .option(doubleSliderOption("Anti AFK Rotation Yaw",
                        "Maximum random yaw offset in degrees.",
                        def.antiAfkRotationYaw, 0.0D, 180.0D, 0.1D,
                        () -> cfg.antiAfkRotationYaw, value -> cfg.antiAfkRotationYaw = value))
                .option(doubleSliderOption("Anti AFK Rotation Pitch",
                        "Maximum random pitch offset in degrees.",
                        def.antiAfkRotationPitch, 0.0D, 90.0D, 0.1D,
                        () -> cfg.antiAfkRotationPitch, value -> cfg.antiAfkRotationPitch = value))
                .option(intSliderOption("Anti AFK Rotation Time (ms)",
                        "How long one rotation takes. Short values are less suspicious.",
                        def.antiAfkRotationTime, 4, 5000,
                        () -> cfg.antiAfkRotationTime, value -> cfg.antiAfkRotationTime = value))
                .option(boolOption("Reset Facing When Not Fishing",
                        "Rotate back to the original facing when the rod is put away.",
                        def.resetFacingWhenNotFishing, () -> cfg.resetFacingWhenNotFishing,
                        value -> cfg.resetFacingWhenNotFishing = value))
                .option(ButtonOption.createBuilder()
                        .name(Component.literal("Anti AFK Rotation Test"))
                        .text(Component.literal("Rotate"))
                        .description(OptionDescription.of(Component.literal(
                                "Runs one anti-AFK rotation so the rotation can be tuned.")))
                        .action((screen, option) -> AutoFish.rotateTest())
                        .build())
                .option(LabelOption.create(Component.literal("--- HUD / Debug ---")))
                .option(boolOption("Show Fish Timer HUD",
                        "Show the value of the SkyBlock fishing timer on screen.",
                        def.showFishTimerHud, () -> cfg.showFishTimerHud, value -> cfg.showFishTimerHud = value))
                .option(boolOption("Verbose",
                        "Log every throw, catch and detected sound to the game log.",
                        def.verbose, () -> cfg.verbose, value -> cfg.verbose = value))
                .option(LabelOption.create(Component.literal(
                        "Auto fishing may violate server rules. Use it at your own risk.")))
                .build());
    }

    private static Option<Boolean> boolOption(String name, String description, boolean defaultValue,
                                              Supplier<Boolean> getter, Consumer<Boolean> setter) {
        return Option.<Boolean>createBuilder()
                .name(Component.literal(name))
                .description(OptionDescription.of(Component.literal(description)))
                .binding(defaultValue, getter, setter)
                .controller(BooleanControllerBuilder::create)
                .build();
    }

    private static Option<Integer> intOption(String name, String description, int defaultValue,
                                             int min, int max,
                                             Supplier<Integer> getter, Consumer<Integer> setter) {
        return Option.<Integer>createBuilder()
                .name(Component.literal(name))
                .description(OptionDescription.of(Component.literal(description)))
                .binding(defaultValue, getter, setter)
                .controller(option -> IntegerFieldControllerBuilder.create(option).range(min, max))
                .build();
    }

    private static Option<Integer> intSliderOption(String name, String description, int defaultValue,
                                                   int min, int max,
                                                   Supplier<Integer> getter, Consumer<Integer> setter) {
        return Option.<Integer>createBuilder()
                .name(Component.literal(name))
                .description(OptionDescription.of(Component.literal(description)))
                .binding(defaultValue, getter, setter)
                .controller(option -> IntegerSliderControllerBuilder.create(option).range(min, max).step(1))
                .build();
    }

    private static Option<Double> doubleSliderOption(String name, String description, double defaultValue,
                                                     double min, double max, double step,
                                                     Supplier<Double> getter, Consumer<Double> setter) {
        return Option.<Double>createBuilder()
                .name(Component.literal(name))
                .description(OptionDescription.of(Component.literal(description)))
                .binding(defaultValue, getter, setter)
                .controller(option -> DoubleSliderControllerBuilder.create(option).range(min, max).step(step))
                .build();
    }
}
