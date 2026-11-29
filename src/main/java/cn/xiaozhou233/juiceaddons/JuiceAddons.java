package cn.xiaozhou233.juiceaddons;

import cn.xiaozhou233.juiceaddons.command.CommandManager;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.ModuleManager;
import cn.xiaozhou233.juiceaddons.ui.hud.DynamicIsland;
import cn.xiaozhou233.juiceaddons.ui.hud.FishTimerHud;
import lombok.Setter;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class JuiceAddons implements ClientModInitializer {
	public static final String MOD_ID = "juiceaddons";
	@Setter
	private static Screen pendingScreen;

	// This logger is used to write text to the console and the log file.
	// It is considered best practice to use your mod id as the logger's name.
	// That way, it's clear which mod wrote info, warnings, and errors.
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitializeClient() {
		// This code runs as soon as Minecraft is in a mod-load-ready state.
		// However, some things (like resources) may still be uninitialized.
		// Proceed with mild caution.

		LOGGER.info("JuiceAddons Init");
		JuiceConfig.HANDLER.load();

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

		DynamicIsland.register();
		FishTimerHud.register();
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
