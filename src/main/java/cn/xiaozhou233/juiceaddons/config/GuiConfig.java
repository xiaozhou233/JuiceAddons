package cn.xiaozhou233.juiceaddons.config;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Everything the ClickGUI itself stores: panel positions, module keybinds and
 * HUD element positions.
 * <p>
 * Keys are plain strings ({@code Category.name()} / {@code Module#getName()}) so
 * this package does not need to depend on the module registry.
 */
@Environment(EnvType.CLIENT)
public final class GuiConfig {
    /** Panel top-left position per category name. */
    public Map<String, PanelPosition> panels = new LinkedHashMap<>();

    /** GLFW key code per module name. Missing entry means "unbound". */
    public Map<String, Integer> keybinds = new LinkedHashMap<>();

    public HudPosition dynamicIsland = new HudPosition(-1, 10);

    public HudPosition fishTimer = new HudPosition(-1, 34);

    public GuiConfig() {
    }

    public int keybind(String moduleName) {
        Integer key = this.keybinds.get(moduleName);
        return key == null ? -1 : key;
    }

    public void setKeybind(String moduleName, int key) {
        if (key < 0) {
            this.keybinds.remove(moduleName);
        } else {
            this.keybinds.put(moduleName, key);
        }
    }

    /** True when another module is bound to the same key. */
    public boolean isConflicting(String moduleName) {
        int key = this.keybind(moduleName);
        if (key < 0) {
            return false;
        }

        int count = 0;
        for (int bound : this.keybinds.values()) {
            if (bound == key) {
                count++;
            }
        }
        return count > 1;
    }

    /** Moves the first bound key from the old module names to the merged module. */
    public void mergeKeybind(String target, String... sourceNames) {
        if (!this.keybinds.containsKey(target)) {
            for (String source : sourceNames) {
                Integer key = this.keybinds.get(source);
                if (key != null) {
                    this.keybinds.put(target, key);
                    break;
                }
            }
        }

        for (String source : sourceNames) {
            this.keybinds.remove(source);
        }
    }

    void normalize() {
        if (this.panels == null) {
            this.panels = new LinkedHashMap<>();
        }
        if (this.keybinds == null) {
            this.keybinds = new LinkedHashMap<>();
        }
        if (this.dynamicIsland == null) {
            this.dynamicIsland = new HudPosition(-1, 10);
        }
        if (this.fishTimer == null) {
            this.fishTimer = new HudPosition(-1, 34);
        }
    }

    @Environment(EnvType.CLIENT)
    public static final class PanelPosition {
        public int x;
        public int y;

        public PanelPosition() {
        }

        public PanelPosition(int x, int y) {
            this.x = x;
            this.y = y;
        }
    }

    @Environment(EnvType.CLIENT)
    public static final class HudPosition {
        /** Negative x means "center horizontally". */
        public int x = -1;
        public int y;

        public HudPosition() {
        }

        public HudPosition(int x, int y) {
            this.x = x;
            this.y = y;
        }
    }
}
