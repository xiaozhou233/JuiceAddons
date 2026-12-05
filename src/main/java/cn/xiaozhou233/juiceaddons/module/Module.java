package cn.xiaozhou233.juiceaddons.module;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.setting.Setting;
import cn.xiaozhou233.juiceaddons.util.Lang;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Environment(EnvType.CLIENT)
public abstract class Module {
    private final String name;
    private final String description;
    private final ModuleCategory category;
    private final boolean defaultEnabled;
    private final List<Setting<?>> settings = new ArrayList<>();

    private boolean enabled;

    protected Module(String name, String description, ModuleCategory category, boolean defaultEnabled) {
        this.name = name;
        this.description = description == null ? "" : description;
        this.category = category;
        this.defaultEnabled = defaultEnabled;
        this.enabled = JuiceConfig.get().modules.isEnabled(name, defaultEnabled);
    }

    public String getName() {
        return this.name;
    }

    /** Stable id derived from the English name, used for translation lookups. */
    public String getId() {
        return Lang.slug(this.name);
    }

    public String getDisplayName() {
        return Lang.moduleName(this.getId(), this.name);
    }

    public String getDescription() {
        return this.description;
    }

    public String getDisplayDescription() {
        return Lang.moduleDescription(this.getId(), this.description);
    }

    /** True when the query matches the English/localized name, description or category. */
    public boolean matchesSearch(String query) {
        String filter = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (filter.isEmpty()) {
            return true;
        }

        return this.name.toLowerCase(Locale.ROOT).contains(filter)
                || getDisplayName().toLowerCase(Locale.ROOT).contains(filter)
                || this.description.toLowerCase(Locale.ROOT).contains(filter)
                || getDisplayDescription().toLowerCase(Locale.ROOT).contains(filter)
                || this.category.matchesSearch(filter);
    }

    public ModuleCategory getCategory() {
        return this.category;
    }

    public boolean isDefaultEnabled() {
        return this.defaultEnabled;
    }

    public boolean isEnabled() {
        return this.enabled;
    }

    public void setEnabled(boolean enabled) {
        if (this.enabled == enabled) {
            return;
        }

        this.enabled = enabled;
        JuiceConfig.get().modules.setEnabled(this.name, enabled);
        JuiceConfig.save();

        try {
            if (enabled) {
                this.onEnable();
            } else {
                this.onDisable();
            }
        } catch (Exception exception) {
            JuiceAddons.LOGGER.error("Module {} threw in {}", this.name,
                    enabled ? "onEnable" : "onDisable", exception);
        }
    }

    public void toggle() {
        this.setEnabled(!this.enabled);
    }

    public List<Setting<?>> getSettings() {
        return Collections.unmodifiableList(this.settings);
    }

    protected <S extends Setting<?>> S addSetting(S setting) {
        for (Setting<?> existing : this.settings) {
            if (existing.getId().equals(setting.getId())) {
                throw new IllegalArgumentException("Duplicate setting id '" + setting.getId()
                        + "' in module " + this.name);
            }
        }

        setting.attach(this.name);
        this.settings.add(setting);
        return setting;
    }

    public void loadSettings(Map<String, Object> stored) {
        if (stored == null || stored.isEmpty()) {
            return;
        }

        for (Setting<?> setting : this.settings) {
            Object raw = stored.get(setting.getId());
            if (raw != null) {
                setting.applyStored(raw);
            }
        }
    }

    public void tick() {
    }

    protected void onEnable() {
    }

    protected void onDisable() {
    }

    protected Minecraft mc() {
        return Minecraft.getInstance();
    }
}
