package cn.xiaozhou233.juiceaddons.module.modules.misc;

import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.network.IrcClient;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

public class IRC extends Module implements IrcClient.Listener {
    private static IRC instance;

    private boolean connectionFailureReported;
    private boolean disablingAfterTimeout;
    private boolean worldEntered;
    private String selfUuid;

    private final BooleanSetting showChat = addSetting(new BooleanSetting("showChat",
            "Show Chat", "Show IRC chat messages in the chat HUD.", "Display", true));
    private final BooleanSetting showJoinLeave = addSetting(new BooleanSetting("showJoinLeave",
            "Show Join / Leave", "Show IRC users joining and leaving.", "Display", true));
    private final BooleanSetting showConnection = addSetting(new BooleanSetting("showConnection",
            "Show Connection", "Show connection status, reconnects and the MOTD.", "Display", true));
    private final BooleanSetting showErrors = addSetting(new BooleanSetting("showErrors",
            "Show Errors", "Show IRC server errors such as rate limits.", "Display", true));

    public IRC() {
        super("IRC", "Global IRC chat. Send messages with /jac <message>.", ModuleCategory.MISC, false);
        instance = this;
        IrcClient.setListener(this);
    }

    public static IrcClient.SendResult sendMessage(String message) {
        IRC current = instance;
        if (current == null || !current.isEnabled()) {
            return IrcClient.SendResult.DISABLED;
        }
        return IrcClient.sendMessage(message);
    }

    public static void shutdown() {
        IrcClient.shutdown();
    }

    @Override
    public void tick() {
        Minecraft minecraft = this.mc();
        boolean inWorld = minecraft != null && minecraft.level != null && minecraft.player != null;

        if (!this.worldEntered) {
            if (!inWorld) {
                IrcClient.setEnabled(false);
                return;
            }
            this.worldEntered = true;
        }

        IrcClient.setEnabled(isEnabled());
        IrcClient.tick();
    }

    @Override
    protected void onEnable() {
        this.connectionFailureReported = false;
        if (this.worldEntered) {
            IrcClient.setEnabled(true);
            IrcClient.connectNow();
        }
    }

    @Override
    protected void onDisable() {
        IrcClient.setEnabled(false);
        if (this.showConnection.get() && !this.disablingAfterTimeout) {
            this.muted("Disconnected");
        }
    }

    @Override
    public void onConnecting() {
    }

    @Override
    public void onWelcome(IrcClient.Welcome welcome) {
        this.connectionFailureReported = false;
        this.selfUuid = welcome.uuid();

        if (!this.showConnection.get()) {
            return;
        }

        String rank = blankToEmpty(welcome.rank());
        String rankText = rank.isEmpty() ? "" : " (" + rank + ")";
        String channel = blankToEmpty(welcome.channel());
        String channelText = channel.isEmpty() ? "" : " in " + channel;
        this.info("Connected as " + blankToEmpty(welcome.username()) + rankText + channelText);

        String motd = welcome.motd();
        if (motd != null && !motd.isBlank()) {
            this.muted(motd.replaceAll("\\R+", " ").trim());
        }
    }

    @Override
    public void onChat(IrcClient.ChatMessage message) {
        if (!this.showChat.get() || message.message() == null) {
            return;
        }

        String rankPrefix = blankToEmpty(message.rankPrefix());
        String author = blankToEmpty(message.username());
        String prefix = rankPrefix.isEmpty() ? author : rankPrefix + " " + author;
        this.send(Component.literal(Prefix.PREFIX + "[IRC] " + prefix + ": " + message.message()));
    }

    @Override
    public void onUserJoined(IrcClient.UserEvent event) {
        if (isSelf(event) || !this.showJoinLeave.get()) {
            return;
        }

        this.muted(userEventText(event, "joined"));
    }

    @Override
    public void onUserLeft(IrcClient.UserEvent event) {
        if (isSelf(event) || !this.showJoinLeave.get()) {
            return;
        }

        this.muted(userEventText(event, "left"));
    }

    @Override
    public void onError(String code, String message) {
        if (this.showErrors.get()) {
            this.error("Error [" + code + "]: " + blankToEmpty(message));
        }
    }

    @Override
    public void onDisconnected(int statusCode, String reason, boolean reconnecting, long retryDelayMs) {
        if (statusCode == 4001) {
            if (this.showErrors.get() || this.showConnection.get()) {
                this.error("Session replaced by another connection. Toggle the IRC module to reconnect.");
            }
            return;
        }

        if (!this.showConnection.get() || this.connectionFailureReported) {
            return;
        }

        this.connectionFailureReported = true;
        if (reconnecting) {
            this.muted("Disconnected. Retrying in the background.");
        } else {
            this.muted("Disconnected.");
        }
    }

    @Override
    public void onConnectFailed(String error, boolean reconnecting, long retryDelayMs) {
        if (!this.showConnection.get() || this.connectionFailureReported) {
            return;
        }

        this.connectionFailureReported = true;
        if (reconnecting) {
            this.muted("Unable to connect. Retrying in the background.");
        } else {
            this.muted("Unable to connect.");
        }
    }

    @Override
    public void onConnectTimeout() {
        if (!this.isEnabled()) {
            return;
        }

        String message = "Unable to connect within 30 seconds. IRC has been disabled.";
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft == null ? null : minecraft.player;
        if (player != null) {
            player.sendSystemMessage(Component.literal(Prefix.PREFIX + "[IRC] " + message)
                    .withStyle(ChatFormatting.RED));
        } else if (minecraft != null && minecraft.gui != null) {
            SystemToast.add(
                    minecraft.gui.toastManager(),
                    new SystemToast.SystemToastId(5000L),
                    Component.literal("JuiceAddons IRC"),
                    Component.literal(message)
            );
        }

        this.disablingAfterTimeout = true;
        this.setEnabled(false);
        this.disablingAfterTimeout = false;
    }

    private boolean isSelf(IrcClient.UserEvent event) {
        return this.selfUuid != null && this.selfUuid.equalsIgnoreCase(event.uuid());
    }

    private static String userEventText(IrcClient.UserEvent event, String action) {
        String rankPrefix = blankToEmpty(event.rankPrefix());
        String username = blankToEmpty(event.username());
        String prefix = rankPrefix.isEmpty() ? username : rankPrefix + " " + username;
        String channel = blankToEmpty(event.channel());
        String channelText = channel.isEmpty() ? "" : " " + channel;
        return prefix + " " + action + channelText;
    }

    private void info(String text) {
        this.send(Component.literal(Prefix.PREFIX + "[IRC] " + text));
    }

    private void muted(String text) {
        this.send(Component.literal(Prefix.PREFIX + "[IRC] " + text).withStyle(ChatFormatting.GRAY));
    }

    private void error(String text) {
        this.send(Component.literal(Prefix.PREFIX + "[IRC] " + text).withStyle(ChatFormatting.RED));
    }

    private void send(Component component) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft == null ? null : minecraft.player;
        if (player != null) {
            player.sendSystemMessage(component);
        }
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
