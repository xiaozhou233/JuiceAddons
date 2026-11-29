package cn.xiaozhou233.juiceaddons.module;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.GuiConfig;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.modules.AutoFish;
import cn.xiaozhou233.juiceaddons.module.modules.GlowEnderNode;
import cn.xiaozhou233.juiceaddons.module.modules.GlowShulker;
import cn.xiaozhou233.juiceaddons.module.modules.LineToEnderNode;
import cn.xiaozhou233.juiceaddons.module.modules.LineToShulker;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Registry and tick driver for all {@link Module}s.
 * Register new modules in {@link #init()}.
 */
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

        register(new GlowShulker());
        register(new LineToShulker());
        register(new GlowEnderNode());
        register(new LineToEnderNode());
        register(new AutoFish());
    }

    public static <T extends Module> T register(T module) {
        MODULES.add(module);
        return module;
    }

    public static List<Module> getModules() {
        return Collections.unmodifiableList(MODULES);
    }

    public static List<Module> getModules(Category category) {
        List<Module> result = new ArrayList<>();
        for (Module module : MODULES) {
            if (module.getCategory() == category) {
                result.add(module);
            }
        }
        return result;
    }

    public static Module getByName(String name) {
        for (Module module : MODULES) {
            if (module.getName().equalsIgnoreCase(name)) {
                return module;
            }
        }
        return null;
    }

    /** Ticks every module once. Called from the client tick event. */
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

    /**
     * Polls the GLFW keyboard for module keybinds. Using raw key state instead of
     * a registered {@code KeyMapping} keeps the vanilla controls list clean; an
     * edge check (down now, up last tick) makes each press toggle exactly once.
     */
    private static void pollKeybinds() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            KEY_STATES.clear();
            return;
        }

        GuiConfig gui = JuiceConfig.get().gui;
        boolean canToggle = minecraft.gui.screen() == null && minecraft.getWindow() != null;
        Set<Integer> seen = new HashSet<>();

        boolean changed = false;
        for (Module module : MODULES) {
            int key = gui.keybind(module.getName());
            if (key < 0) {
                continue;
            }

            boolean down = InputConstants.isKeyDown(minecraft.getWindow(), key);
            boolean wasDown = KEY_STATES.getOrDefault(key, false);
            if (canToggle && down && !wasDown) {
                module.toggle();
                changed = true;
            }

            KEY_STATES.put(key, down);
            seen.add(key);
        }

        KEY_STATES.keySet().retainAll(seen);

        if (changed) {
            JuiceConfig.save();
        }
    }

    public static Module getModule(Class<? extends Module> clazz) {
        for (Module module : MODULES) {
            if (module.getClass() == clazz) {
                return module;
            }
        }
        return null;
    }
}
