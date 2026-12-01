package cn.xiaozhou233.juiceaddons;

import cn.xiaozhou233.juiceaddons.command.CommandManager;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.ModuleManager;
import cn.xiaozhou233.juiceaddons.util.RotationManager;
import lombok.Getter;
import lombok.Setter;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.UUID;

public class JuiceAddons implements ClientModInitializer {
	public static final String MOD_ID = "juiceaddons";
	@Setter
	private static Screen pendingScreen;
	@Getter
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	@Getter
	private static final RotationManager rotationManager = new RotationManager();
	@Override
	public void onInitializeClient() {
		LOGGER.info("JuiceAddons Init");

		JuiceConfig.load();
		ModuleManager.init();

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ModuleManager.tick();
			if (pendingScreen != null) {
				client.setScreenAndShow(pendingScreen);
				pendingScreen = null;
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			rotationManager.tick();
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
