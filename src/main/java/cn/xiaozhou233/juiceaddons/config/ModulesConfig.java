package cn.xiaozhou233.juiceaddons.config;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.LinkedHashMap;
import java.util.Map;

@Environment(EnvType.CLIENT)
public final class ModulesConfig {
    private static final String ENABLED = "enabled";

    public Map<String, Map<String, Object>> modules = new LinkedHashMap<>();

    public ModulesConfig() {
    }

    public boolean isEnabled(String name, boolean fallback) {
        Map<String, Object> values = this.modules.get(name);
        if (values == null) {
            return fallback;
        }

        Object value = values.get(ENABLED);
        return value instanceof Boolean enabled ? enabled : fallback;
    }

    public void setEnabled(String name, boolean value) {
        this.values(name).put(ENABLED, value);
    }

    public Map<String, Object> settingsFor(String module) {
        Map<String, Object> values = this.modules.get(module);
        return values == null ? Map.of() : values;
    }

    public void setSetting(String module, String id, Object value) {
        this.values(module).put(id, value);
    }

    private Map<String, Object> values(String name) {
        return this.modules.computeIfAbsent(name, key -> new LinkedHashMap<>());
    }

    void normalize() {
        if (this.modules == null) {
            this.modules = new LinkedHashMap<>();
        }

        this.modules.remove("enabled");
        this.modules.remove("settings");
        this.modules.replaceAll((name, values) -> values == null ? new LinkedHashMap<>() : values);
    }
}
