package cn.xiaozhou233.juiceaddons;

import baritone.api.IBaritone;
import cn.xiaozhou233.juiceaddons.command.CommandManager;
import cn.xiaozhou233.juiceaddons.compat.BaritoneCompat;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.ModuleManager;
import lombok.Getter;
import lombok.Setter;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class JuiceAddons implements ClientModInitializer {
	public static final String MOD_ID = "juiceaddons";
	@Setter
	private static Screen pendingScreen;

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Getter
	private static IBaritone baritone;

	@Override
	public void onInitializeClient() {
		LOGGER.info("JuiceAddons Init");

		if (BaritoneCompat.isLoaded()) {
			// Initialize Baritone and make sure its workers are stopped before Minecraft's shutdown watchdog fires.
			baritone = BaritoneCompat.getBaritone();
			ClientLifecycleEvents.CLIENT_STOPPING.register(client -> BaritoneCompat.shutdownExecutors());
		}

		JuiceConfig.load();
		ModuleManager.init();

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ModuleManager.tick();
			if (pendingScreen != null) {
				client.setScreenAndShow(pendingScreen);
				pendingScreen = null;
			}
		});

		// Register Commands
		CommandManager.register();
		// Register KeyBindings
		KeyBindings.register();
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
