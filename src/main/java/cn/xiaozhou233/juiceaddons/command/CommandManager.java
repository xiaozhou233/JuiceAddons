package cn.xiaozhou233.juiceaddons.command;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.ui.accountswitcher.AccountSwitcherScreen;
import cn.xiaozhou233.juiceaddons.ui.clickgui.ClickGUIScreen;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

public class CommandManager {

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {

            var accounts = ClientCommands.literal("accounts")
                    .executes(CommandManager::openAccounts);

            var main = dispatcher.register(
                    ClientCommands.literal("juiceaddons")
                            .executes(CommandManager::execute)
                            .then(accounts)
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
        JuiceAddons.setPendingScreen(new ClickGUIScreen());
        return Command.SINGLE_SUCCESS;
    }

    private static int openAccounts(CommandContext<FabricClientCommandSource> context) {
        JuiceAddons.setPendingScreen(new AccountSwitcherScreen(new ClickGUIScreen()));
        return Command.SINGLE_SUCCESS;
    }
}
