package cn.xiaozhou233.juiceaddons.module;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.modules.AutoFish;
import cn.xiaozhou233.juiceaddons.module.modules.GlowEnderNode;
import cn.xiaozhou233.juiceaddons.module.modules.GlowShulker;
import cn.xiaozhou233.juiceaddons.module.modules.LineToEnderNode;
import cn.xiaozhou233.juiceaddons.module.modules.LineToShulker;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Registry and tick driver for all {@link Module}s.
 * Register new modules in {@link #init()}.
 */
@Environment(EnvType.CLIENT)
public final class ModuleManager {
    private static final List<Module> MODULES = new ArrayList<>();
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
