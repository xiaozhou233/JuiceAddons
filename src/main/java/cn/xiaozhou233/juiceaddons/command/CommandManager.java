package cn.xiaozhou233.juiceaddons.command;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.ModuleManager;
import cn.xiaozhou233.juiceaddons.module.modules.debug.AutoWalk;
import cn.xiaozhou233.juiceaddons.module.modules.debug.PathFinding;
import cn.xiaozhou233.juiceaddons.module.modules.misc.IRC;
import cn.xiaozhou233.juiceaddons.network.IrcClient;
import cn.xiaozhou233.juiceaddons.pathfinding.PathPlanner;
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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class CommandManager {

  public static void register() {
    ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
      var accounts = ClientCommands.literal("accounts").executes(CommandManager::openAccounts);

      var path =
          ClientCommands.literal("path")
              .executes(CommandManager::pathUsage)
              .then(ClientCommands.literal("clear").executes(CommandManager::clearPath))
              .then(
                  ClientCommands.argument("x", StringArgumentType.word())
                      .then(
                          ClientCommands.argument("y", StringArgumentType.word())
                              .then(
                                  ClientCommands.argument("z", StringArgumentType.word())
                                      .executes(CommandManager::setPathTarget))));

      var walk =
          ClientCommands.literal("walk")
              .executes(CommandManager::walkUsage)
              .then(ClientCommands.literal("clear").executes(CommandManager::clearWalk))
              .then(
                  ClientCommands.argument("x", StringArgumentType.word())
                      .then(
                          ClientCommands.argument("y", StringArgumentType.word())
                              .then(
                                  ClientCommands.argument("z", StringArgumentType.word())
                                      .executes(CommandManager::setWalkTarget))));

      var main =
          dispatcher.register(
              ClientCommands.literal("juiceaddons")
                  .executes(CommandManager::execute)
                  .then(accounts)
                  .then(path)
                  .then(walk));

      dispatcher.register(
          ClientCommands.literal("ja").executes(CommandManager::execute).redirect(main));
      dispatcher.register(
          ClientCommands.literal("JuiceAddons").executes(CommandManager::execute).redirect(main));

      dispatcher.register(
          ClientCommands.literal("jac")
              .executes(CommandManager::ircUsage)
              .then(
                  ClientCommands.argument("message", StringArgumentType.greedyString())
                      .executes(CommandManager::sendIrcMessage)));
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

  private static int pathUsage(CommandContext<FabricClientCommandSource> context) {
    context
        .getSource()
        .sendFeedback(
            Component.literal(
                Prefix.PREFIX
                    + Lang.tr(
                        "msg.path.usage",
                        "[Path] Usage: /ja path <x> <y> <z> | /ja path clear  (~ for relative coordinates)")));
    return Command.SINGLE_SUCCESS;
  }

  private static int clearPath(CommandContext<FabricClientCommandSource> context) {
    PathPlanner.get().clearTarget();
    context
        .getSource()
        .sendFeedback(
            Component.literal(
                Prefix.PREFIX + Lang.tr("msg.path.target_cleared", "[Path] Target cleared.")));
    return Command.SINGLE_SUCCESS;
  }

  private static int setPathTarget(CommandContext<FabricClientCommandSource> context) {
    FabricClientCommandSource source = context.getSource();
    LocalPlayer player = source.getPlayer();

    if (player == null) {
      source.sendError(
          Component.literal(
              Prefix.PREFIX + Lang.tr("msg.path.no_world", "[Path] Not in a world.")));
      return 0;
    }

    double x;
    double y;
    double z;

    try {
      x = parseCoordinate(StringArgumentType.getString(context, "x"), player.getX());
      y = parseCoordinate(StringArgumentType.getString(context, "y"), player.getY());
      z = parseCoordinate(StringArgumentType.getString(context, "z"), player.getZ());
    } catch (NumberFormatException exception) {
      source.sendError(
          Component.literal(
              Prefix.PREFIX + Lang.tr("msg.path.invalid_coord", "[Path] Invalid coordinate.")));
      return 0;
    }

    BlockPos target = BlockPos.containing(x, y, z);
    PathPlanner.get().setTarget(target);
    ModuleManager.setEnabled(PathFinding.class, true);

    source.sendFeedback(
        Component.literal(
            Prefix.PREFIX
                + Lang.tr(
                    "msg.path.target_set",
                    "[Path] Target set to ({}, {}, {}).",
                    target.getX(),
                    target.getY(),
                    target.getZ())));
    return Command.SINGLE_SUCCESS;
  }

  private static int walkUsage(CommandContext<FabricClientCommandSource> context) {
    context
        .getSource()
        .sendFeedback(
            Component.literal(
                Prefix.PREFIX
                    + Lang.tr(
                        "msg.walk.usage",
                        "[Walk] Usage: /ja walk <x> <y> <z> | /ja walk clear  (~ for relative coordinates)")));
    return Command.SINGLE_SUCCESS;
  }

  private static int clearWalk(CommandContext<FabricClientCommandSource> context) {
    AutoWalk walker = AutoWalk.get();
    if (walker != null) {
      if (walker.syncsPathRenderer()) {
        PathPlanner.get().clearTarget();
      }
      walker.clearTarget();
    }

    context
        .getSource()
        .sendFeedback(
            Component.literal(
                Prefix.PREFIX + Lang.tr("msg.walk.target_cleared", "[Walk] Target cleared.")));
    return Command.SINGLE_SUCCESS;
  }

  private static int setWalkTarget(CommandContext<FabricClientCommandSource> context) {
    FabricClientCommandSource source = context.getSource();
    LocalPlayer player = source.getPlayer();

    if (player == null) {
      source.sendError(
          Component.literal(
              Prefix.PREFIX + Lang.tr("msg.walk.no_world", "[Walk] Not in a world.")));
      return 0;
    }

    double x;
    double y;
    double z;

    try {
      x = parseCoordinate(StringArgumentType.getString(context, "x"), player.getX());
      y = parseCoordinate(StringArgumentType.getString(context, "y"), player.getY());
      z = parseCoordinate(StringArgumentType.getString(context, "z"), player.getZ());
    } catch (NumberFormatException exception) {
      source.sendError(
          Component.literal(
              Prefix.PREFIX + Lang.tr("msg.walk.invalid_coord", "[Walk] Invalid coordinate.")));
      return 0;
    }

    AutoWalk walker = AutoWalk.get();
    if (walker == null) {
      source.sendError(
          Component.literal(
              Prefix.PREFIX
                  + Lang.tr("msg.walk.unavailable", "[Walk] AutoWalk module is not available.")));
      return 0;
    }

    BlockPos target = BlockPos.containing(x, y, z);
    walker.setTarget(target);
    ModuleManager.setEnabled(AutoWalk.class, true);

    if (walker.syncsPathRenderer()) {
      PathPlanner.get().setTarget(target);
      ModuleManager.setEnabled(PathFinding.class, true);
    }

    source.sendFeedback(
        Component.literal(
            Prefix.PREFIX
                + Lang.tr(
                    "msg.walk.target_set",
                    "[Walk] Target set to ({}, {}, {}).",
                    target.getX(),
                    target.getY(),
                    target.getZ())));
    return Command.SINGLE_SUCCESS;
  }

  /** Parses an absolute coordinate or a {@code ~}/{@code ~offset} relative one. */
  private static double parseCoordinate(String raw, double base) {
    if (raw.startsWith("~")) {
      if (raw.length() == 1) {
        return base;
      }

      double offset = Double.parseDouble(raw.substring(1));
      if (!Double.isFinite(offset)) {
        throw new NumberFormatException(raw);
      }
      return base + offset;
    }

    double value = Double.parseDouble(raw);
    if (!Double.isFinite(value)) {
      throw new NumberFormatException(raw);
    }
    return value;
  }

  private static int ircUsage(CommandContext<FabricClientCommandSource> context) {
    context
        .getSource()
        .sendFeedback(
            Component.literal(
                Prefix.PREFIX + Lang.tr("msg.command.irc_usage", "[IRC] Usage: /jac <message>")));
    return Command.SINGLE_SUCCESS;
  }

  private static int sendIrcMessage(CommandContext<FabricClientCommandSource> context) {
    String message = StringArgumentType.getString(context, "message");
    IrcClient.SendResult result = IRC.sendMessage(message);

    switch (result) {
      case SENT -> {
        return Command.SINGLE_SUCCESS;
      }
      case QUEUED ->
          context
              .getSource()
              .sendFeedback(
                  Component.literal(
                      Prefix.PREFIX + Lang.tr("msg.command.irc_queued", "[IRC] Message queued.")));
      case DISABLED ->
          context
              .getSource()
              .sendError(
                  Component.literal(
                      Prefix.PREFIX
                          + Lang.tr(
                              "msg.command.irc_disabled", "[IRC] Enable the IRC module first.")));
      case RECONNECT_REQUIRED ->
          context
              .getSource()
              .sendError(
                  Component.literal(
                      Prefix.PREFIX
                          + Lang.tr(
                              "msg.command.irc_session_replaced",
                              "[IRC] Session replaced by another connection. Toggle the module to reconnect.")));
      case INVALID_MESSAGE ->
          context
              .getSource()
              .sendError(
                  Component.literal(
                      Prefix.PREFIX
                          + Lang.tr("msg.command.irc_empty", "[IRC] Message cannot be empty.")));
      case TOO_LONG ->
          context
              .getSource()
              .sendError(
                  Component.literal(
                      Prefix.PREFIX
                          + Lang.tr(
                              "msg.command.irc_too_long",
                              "[IRC] Message is too long (max 256 characters).")));
      case QUEUE_FULL ->
          context
              .getSource()
              .sendError(
                  Component.literal(
                      Prefix.PREFIX
                          + Lang.tr(
                              "msg.command.irc_queue_full",
                              "[IRC] The message queue is full. Try again after connecting.")));
    }

    return result == IrcClient.SendResult.QUEUED ? Command.SINGLE_SUCCESS : 0;
  }
}
