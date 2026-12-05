package cn.xiaozhou233.juiceaddons.command;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.modules.misc.IRC;
import cn.xiaozhou233.juiceaddons.network.IrcClient;
import cn.xiaozhou233.juiceaddons.ui.accountswitcher.AccountSwitcherScreen;
import cn.xiaozhou233.juiceaddons.ui.clickgui.ClickGUIScreen;
import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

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

            dispatcher.register(
                    ClientCommands.literal("jac")
                            .executes(CommandManager::ircUsage)
                            .then(ClientCommands.argument("message", StringArgumentType.greedyString())
                                    .executes(CommandManager::sendIrcMessage))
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

    private static int ircUsage(CommandContext<FabricClientCommandSource> context) {
        context.getSource().sendFeedback(Component.literal(Prefix.PREFIX
                + Lang.tr("msg.command.irc_usage", "[IRC] Usage: /jac <message>")));
        return Command.SINGLE_SUCCESS;
    }

    private static int sendIrcMessage(CommandContext<FabricClientCommandSource> context) {
        String message = StringArgumentType.getString(context, "message");
        IrcClient.SendResult result = IRC.sendMessage(message);

        switch (result) {
            case SENT -> {
                return Command.SINGLE_SUCCESS;
            }
            case QUEUED -> context.getSource().sendFeedback(Component.literal(
                    Prefix.PREFIX + Lang.tr("msg.command.irc_queued", "[IRC] Message queued.")));
            case DISABLED -> context.getSource().sendError(Component.literal(
                    Prefix.PREFIX + Lang.tr("msg.command.irc_disabled", "[IRC] Enable the IRC module first.")));
            case RECONNECT_REQUIRED -> context.getSource().sendError(Component.literal(
                    Prefix.PREFIX + Lang.tr("msg.command.irc_session_replaced",
                            "[IRC] Session replaced by another connection. Toggle the module to reconnect.")));
            case INVALID_MESSAGE -> context.getSource().sendError(Component.literal(
                    Prefix.PREFIX + Lang.tr("msg.command.irc_empty", "[IRC] Message cannot be empty.")));
            case TOO_LONG -> context.getSource().sendError(Component.literal(
                    Prefix.PREFIX + Lang.tr("msg.command.irc_too_long",
                            "[IRC] Message is too long (max 256 characters).")));
            case QUEUE_FULL -> context.getSource().sendError(Component.literal(
                    Prefix.PREFIX + Lang.tr("msg.command.irc_queue_full",
                            "[IRC] The message queue is full. Try again after connecting.")));
        }

        return result == IrcClient.SendResult.QUEUED ? Command.SINGLE_SUCCESS : 0;
    }
}
