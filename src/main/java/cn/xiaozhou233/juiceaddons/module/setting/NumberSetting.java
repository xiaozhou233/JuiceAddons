package cn.xiaozhou233.juiceaddons.module.setting;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Numeric setting rendered as a slider. Values are always stored as doubles and
 * snapped to {@code step} (1 for integer fields).
 */
@Environment(EnvType.CLIENT)
public final class NumberSetting extends Setting<Double> {
    private final double min;
    private final double max;
    private final double step;
    private final boolean integer;
    private final DoubleSupplier getter;
    private final DoubleConsumer setter;

    public NumberSetting(String name, String description, String group,
                         double defaultValue, double min, double max, double step, boolean integer,
                         DoubleSupplier getter, DoubleConsumer setter) {
        super(name, description, group, defaultValue);
        this.min = min;
        this.max = max;
        this.step = step;
        this.integer = integer;
        this.getter = getter;
        this.setter = setter;
    }

    public static NumberSetting integer(String name, String description, String group,
                                        int defaultValue, int min, int max,
                                        IntSupplier getter, IntConsumer setter) {
        return new NumberSetting(name, description, group, defaultValue, min, max, 1.0D, true,
                () -> getter.getAsInt(),
                value -> setter.accept((int) Math.round(value)));
    }

    public double getMin() {
        return this.min;
    }

    public double getMax() {
        return this.max;
    }

    public double getStep() {
        return this.step;
    }

    public boolean isInteger() {
        return this.integer;
    }

    @Override
    public Double get() {
        return this.getter.getAsDouble();
    }

    @Override
    public void set(Double value) {
        if (value == null) {
            return;
        }

        double clamped = Math.max(this.min, Math.min(this.max, value));
        if (this.step > 0.0D) {
            double snapped = Math.round((clamped - this.min) / this.step) * this.step + this.min;
            clamped = Math.max(this.min, Math.min(this.max, snapped));
        }

        this.setter.accept(clamped);
    }

    /** Current value as a 0..1 fraction, used by the slider. */
    public double fraction() {
        if (this.max <= this.min) {
            return 0.0D;
        }
        return (this.get() - this.min) / (this.max - this.min);
    }

    public String format() {
        double value = this.get();
        if (this.integer) {
            return Integer.toString((int) Math.round(value));
        }
        if (this.step >= 0.1D) {
            return String.format(Locale.ROOT, "%.1f", value);
        }
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
