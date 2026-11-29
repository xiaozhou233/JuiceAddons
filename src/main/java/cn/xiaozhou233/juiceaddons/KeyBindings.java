
package cn.xiaozhou233.juiceaddons;

import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleManager;
import cn.xiaozhou233.juiceaddons.module.modules.AutoFish;
import cn.xiaozhou233.juiceaddons.ui.clickgui.ClickGUIScreen;
import com.mojang.blaze3d.platform.InputConstants;
import lombok.Getter;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public final class KeyBindings {
    public static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(
                    Identifier.fromNamespaceAndPath("juiceaddons", "main")
            );
    @Getter
    public static KeyMapping OPEN_GUI;
    @Getter
    public static KeyMapping TOGGLE_AUTO_FISH;

    public static void register() {
        OPEN_GUI = KeyMappingHelper.registerKeyMapping(
                new KeyMapping(
                        "key.juiceaddons.open_gui",
                        InputConstants.Type.KEYSYM,
                        GLFW.GLFW_KEY_GRAVE_ACCENT,
                        CATEGORY
                )
        );

        TOGGLE_AUTO_FISH = KeyMappingHelper.registerKeyMapping(
                new KeyMapping(
                        "key.juiceaddons.toggle_auto_fish",
                        InputConstants.Type.KEYSYM,
                        GLFW.GLFW_KEY_UNKNOWN,
                        CATEGORY
                )
        );

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (OPEN_GUI.consumeClick()) {
                if (client.player == null) {
                    continue;
                }

                // Open the mod's ClickGUI instead of a generated config screen.
                JuiceAddons.setPendingScreen(new ClickGUIScreen());
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (TOGGLE_AUTO_FISH.consumeClick()) {
                if (client.player == null) {
                    continue;
                }

                Module autoFish = ModuleManager.getModule(AutoFish.class);
                if (autoFish == null) {
                    continue;
                }

                autoFish.toggle();
                JuiceConfig.save();
            }
        });
    }
}
