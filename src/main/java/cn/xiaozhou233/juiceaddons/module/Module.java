package cn.xiaozhou233.juiceaddons.module;

import cn.xiaozhou233.juiceaddons.module.setting.Setting;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Base class for every feature module.
 * <p>
 * A module has no lifecycle besides {@link #tick()}: its on/off state is bound
 * directly to a config field (getter/setter passed in the constructor), so
 * toggling the option in the config screen is what enables/disables it.
 */
@Environment(EnvType.CLIENT)
public abstract class Module {
    private final String name;
    private final String description;
    private final Category category;
    private final Supplier<Boolean> enabledGetter;
    private final Consumer<Boolean> enabledSetter;
    private final List<Setting<?>> settings = new ArrayList<>();

    protected Module(String name, String description, Category category,
                     Supplier<Boolean> enabledGetter, Consumer<Boolean> enabledSetter) {
        this.name = name;
        this.description = description;
        this.category = category;
        this.enabledGetter = enabledGetter;
        this.enabledSetter = enabledSetter;
    }

    public String getName() {
        return this.name;
    }

    public String getDescription() {
        return this.description;
    }

    public Category getCategory() {
        return this.category;
    }

    /** Reads the bound config field. */
    public boolean isEnabled() {
        return this.enabledGetter.get();
    }

    /** Writes the bound config field. */
    public void setEnabled(boolean enabled) {
        boolean previous = this.isEnabled();
        this.enabledSetter.accept(enabled);

        if (previous != enabled) {
            this.onToggled(enabled);
        }
    }

    /** Hook for feedback (chat message, sound, ...) when the module is toggled. */
    protected void onToggled(boolean enabled) {
    }

    public void toggle() {
        this.setEnabled(!this.isEnabled());
    }

    /** Values rendered as sliders/toggles inside this module's ClickGUI popup. */
    public List<Setting<?>> getSettings() {
        return Collections.unmodifiableList(this.settings);
    }

    protected <S extends Setting<?>> S addSetting(S setting) {
        this.settings.add(setting);
        return setting;
    }

    /**
     * Called every client tick, whether the module is enabled or not.
     * Implementations should check {@link #isEnabled()} themselves; this allows
     * a module to run a final cleanup pass on the tick it gets disabled.
     */
    public void tick() {
    }

    protected Minecraft mc() {
        return Minecraft.getInstance();
    }
}
