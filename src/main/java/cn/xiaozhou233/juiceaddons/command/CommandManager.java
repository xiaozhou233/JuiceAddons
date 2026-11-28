package cn.xiaozhou233.juiceaddons.command;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.vehicle.minecart.Minecart;

public class CommandManager {

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {

            var main = dispatcher.register(
                    ClientCommands.literal("juiceaddons")
                            .executes(CommandManager::execute)
            );

            dispatcher.register(
                    ClientCommands.literal("ja")
                            .executes(CommandManager::execute)
                            .redirect(main)
            );
            dispatcher.register(
                    ClientCommands.literal("JuiceAddons")
                            .executes(CommandManager::execute)
                            .redirect(main)
            );

        });
    }

    private static int execute(CommandContext<FabricClientCommandSource> context) {
        JuiceAddons.setPendingScreen(JuiceConfig.createScreen(null));
        return Command.SINGLE_SUCCESS;
    }
}