package cn.xiaozhou233.juiceaddons.config;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.LinkedHashMap;
import java.util.Map;

@Environment(EnvType.CLIENT)
public final class ModulesConfig {
    public Map<String, Boolean> enabled = new LinkedHashMap<>();

    public ModulesConfig() {
    }

    public boolean isEnabled(String name, boolean fallback) {
        Boolean value = this.enabled.get(name);
        return value == null ? fallback : value;
    }

    public void setEnabled(String name, boolean value) {
        this.enabled.put(name, value);
    }

    void normalize() {
        if (this.enabled == null) {
            this.enabled = new LinkedHashMap<>();
        }
    }
}
