package cn.xiaozhou233.juiceaddons;

import cn.xiaozhou233.juiceaddons.account.AccountManager;
import cn.xiaozhou233.juiceaddons.command.CommandManager;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.ModuleManager;
import cn.xiaozhou233.juiceaddons.module.modules.misc.IRC;
import cn.xiaozhou233.juiceaddons.network.HttpClient;
import cn.xiaozhou233.juiceaddons.network.WsClient;
import cn.xiaozhou233.juiceaddons.util.RotationManager;
import cn.xiaozhou233.juiceaddons.util.UpdateUtils;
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
  public static final String MOD_VERSION = "1.4.0";
  @Getter public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
  @Getter private static final RotationManager rotationManager = new RotationManager();
  @Setter private static Screen pendingScreen;

  public static Identifier id(String path) {
    return Identifier.fromNamespaceAndPath(MOD_ID, path);
  }

  @Override
  public void onInitializeClient() {
    LOGGER.info("JuiceAddons Init");

    JuiceConfig.load();
    ModuleManager.init();
    AccountManager.init();
    UpdateUtils.checkUpdate();
    WsClient.start();
    ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
      WsClient.shutdown();
      IRC.shutdown();
      HttpClient.shutdown();
    });

    ClientTickEvents.END_CLIENT_TICK.register(client -> {
      ModuleManager.tick();
      WsClient.tick();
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
}
