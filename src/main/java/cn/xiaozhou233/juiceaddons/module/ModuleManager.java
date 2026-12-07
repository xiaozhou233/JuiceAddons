package cn.xiaozhou233.juiceaddons.module;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.GuiConfig;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.modules.debug.PathFinding;
import cn.xiaozhou233.juiceaddons.module.modules.debug.Test;
import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoFish;
import cn.xiaozhou233.juiceaddons.module.modules.macro.HideonleafCatch;
import cn.xiaozhou233.juiceaddons.module.modules.macro.Nuker;
import cn.xiaozhou233.juiceaddons.module.modules.macro.PathWalker;
import cn.xiaozhou233.juiceaddons.module.modules.misc.IRC;
import cn.xiaozhou233.juiceaddons.module.modules.render.*;
import cn.xiaozhou233.juiceaddons.module.setting.Setting;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Environment(EnvType.CLIENT)
public final class ModuleManager {
    private static final List<Module> MODULES = new ArrayList<>();
    private static final Map<Integer, Boolean> KEY_STATES = new HashMap<>();
    private static boolean initialized;

    private ModuleManager() {
    }

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        register(new ShulkerESP());
        register(new EnderNodeESP());
        register(new LavaESP());
        register(new WaterESP());
        register(new DynamicIslandModule());
        register(new AutoFish());
        register(new Nuker());
        register(new HideonleafCatch());
        register(new PathWalker());
        register(new IRC());
        register(new Test());
        register(new PathFinding());

        for (Module module : MODULES) {
            module.loadSettings(JuiceConfig.get().modules.settingsFor(module.getName()));
        }
    }

    public static <T extends Module> T register(T module) {
        for (Module existing : MODULES) {
            if (existing == module || existing.getClass() == module.getClass()) {
                throw new IllegalArgumentException("Module already registered: " + module.getName());
            }
            if (existing.getName().equalsIgnoreCase(module.getName())) {
                throw new IllegalArgumentException("Duplicate module name: " + module.getName());
            }
        }

        MODULES.add(module);
        return module;
    }

    public static List<Module> getModules() {
        return List.copyOf(MODULES);
    }

    public static List<Module> getModules(ModuleCategory category) {
        List<Module> result = new ArrayList<>();

        for (Module module : MODULES) {
            if (module.getCategory() == category) {
                result.add(module);
            }
        }

        return List.copyOf(result);
    }

    public static List<Module> getEnabledModules() {
        List<Module> result = new ArrayList<>();

        for (Module module : MODULES) {
            if (module.isEnabled()) {
                result.add(module);
            }
        }

        return List.copyOf(result);
    }

    public static Module getModule(String name) {
        for (Module module : MODULES) {
            if (module.getName().equalsIgnoreCase(name)) {
                return module;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public static <T extends Module> T getModule(Class<T> type) {
        for (Module module : MODULES) {
            if (type.isInstance(module)) {
                return (T) module;
            }
        }
        return null;
    }

    public static boolean isEnabled(String name) {
        Module module = getModule(name);
        return module != null && module.isEnabled();
    }

    public static boolean isEnabled(Class<? extends Module> type) {
        Module module = getModule(type);
        return module != null && module.isEnabled();
    }

    public static boolean setEnabled(String name, boolean enabled) {
        Module module = getModule(name);
        if (module == null) {
            return false;
        }

        module.setEnabled(enabled);
        return true;
    }

    public static boolean setEnabled(Class<? extends Module> type, boolean enabled) {
        Module module = getModule(type);
        if (module == null) {
            return false;
        }

        module.setEnabled(enabled);
        return true;
    }

    public static boolean toggle(String name) {
        Module module = getModule(name);
        if (module == null) {
            return false;
        }

        module.toggle();
        return true;
    }

    public static boolean toggle(Class<? extends Module> type) {
        Module module = getModule(type);
        if (module == null) {
            return false;
        }

        module.toggle();
        return true;
    }

    public static List<Setting<?>> getSettings() {
        List<Setting<?>> result = new ArrayList<>();

        for (Module module : MODULES) {
            result.addAll(module.getSettings());
        }

        return List.copyOf(result);
    }

    public static Setting<?> getSetting(Module module, String settingName) {
        if (module == null) {
            return null;
        }

        for (Setting<?> setting : module.getSettings()) {
            if (setting.getId().equalsIgnoreCase(settingName)
                    || setting.getName().equalsIgnoreCase(settingName)) {
                return setting;
            }
        }
        return null;
    }

    public static Setting<?> getSetting(String moduleName, String settingName) {
        return getSetting(getModule(moduleName), settingName);
    }

    public static void resetAllSettings() {
        for (Module module : MODULES) {
            for (Setting<?> setting : module.getSettings()) {
                setting.reset();
            }
        }

        JuiceConfig.save();
    }

    public static void disableAll() {
        for (Module module : getEnabledModules()) {
            module.setEnabled(false);
        }
    }

    public static void tick() {
        for (Module module : MODULES) {
            try {
                module.tick();
            } catch (Exception exception) {
                JuiceAddons.LOGGER.error("Module {} threw while ticking", module.getName(), exception);
            }
        }

        pollKeybinds();
    }

    private static void pollKeybinds() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            KEY_STATES.clear();
            return;
        }

        GuiConfig gui = JuiceConfig.get().gui;
        boolean canToggle = minecraft.gui.screen() == null && minecraft.getWindow() != null;
        Set<Integer> seen = new HashSet<>();

        for (Module module : MODULES) {
            int key = gui.keybind(module.getName());
            if (key < 0) {
                continue;
            }

            boolean down = InputConstants.isKeyDown(minecraft.getWindow(), key);
            boolean wasDown = KEY_STATES.getOrDefault(key, false);
            if (canToggle && down && !wasDown) {
                module.toggle();
            }

            KEY_STATES.put(key, down);
            seen.add(key);
        }

        KEY_STATES.keySet().retainAll(seen);
    }
}
