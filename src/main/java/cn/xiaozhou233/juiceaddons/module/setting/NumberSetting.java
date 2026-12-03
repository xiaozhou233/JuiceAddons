package cn.xiaozhou233.juiceaddons.module.setting;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.Locale;

@Environment(EnvType.CLIENT)
public final class NumberSetting extends Setting<Double> {
    private final double min;
    private final double max;
    private final double step;
    private final boolean integer;

    public NumberSetting(String id, String name, String description, String group,
                         double defaultValue, double min, double max, double step, boolean integer) {
        super(id, name, description, group, defaultValue);
        this.min = min;
        this.max = max;
        this.step = step;
        // A fractional step can never be an integer setting. Treat contradictory
        // declarations as decimal so the ClickGUI still accepts a decimal point.
        this.integer = integer && step >= 1.0D;
    }

    public static NumberSetting integer(String id, String name, String description, String group,
                                        int defaultValue, int min, int max) {
        return new NumberSetting(id, name, description, group, defaultValue, min, max, 1.0D, true);
    }

    public static NumberSetting decimal(String id, String name, String description, String group,
                                        double defaultValue, double min, double max, double step) {
        return new NumberSetting(id, name, description, group, defaultValue, min, max, step, false);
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

    public double fraction() {
        if (this.max <= this.min) {
            return 0.0D;
        }
        return (this.get() - this.min) / (this.max - this.min);
    }

    @Override
    public String displayValue() {
        return this.format();
    }

    public String format() {
        double value = this.get();
        if (this.integer) {
            return Integer.toString((int) Math.round(value));
        }
        return String.format(Locale.ROOT, "%." + decimals(this.step) + "f", value);
    }

    private static int decimals(double step) {
        if (!(step > 0.0D) || step >= 1.0D) {
            return 0;
        }

        int decimals = 0;
        double scaled = step;
        while (decimals < 4 && Math.abs(scaled - Math.rint(scaled)) > 1.0E-9D) {
            scaled *= 10.0D;
            decimals++;
        }
        return Math.max(1, decimals);
    }

    @Override
    protected Double normalize(Double value) {
        double clamped = Math.max(this.min, Math.min(this.max, value));

        if (this.step > 0.0D) {
            double snapped = Math.round((clamped - this.min) / this.step) * this.step + this.min;
            clamped = Math.max(this.min, Math.min(this.max, snapped));
        }

        return clamped;
    }

    @Override
    protected Double parse(Object raw) {
        return raw instanceof Number value ? value.doubleValue() : null;
    }

    @Override
    protected Object toConfigValue() {
        if (this.integer) {
            return (int) Math.round(this.get());
        }
        return this.get();
    }
}
