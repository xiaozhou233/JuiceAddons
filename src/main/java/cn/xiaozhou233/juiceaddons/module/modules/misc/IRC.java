package cn.xiaozhou233.juiceaddons.module.modules.misc;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.network.IrcClient;
import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

import java.util.Optional;

public class IRC extends Module implements IrcClient.Listener {
    public static final Identifier HINT_DISMISS_ID = JuiceAddons.id("irc_hint_dismiss");

    private static IRC instance;

    private static final long SEND_HINT_INTERVAL_MS = 5000L;
    private static final long CONNECTION_STATUS_INTERVAL_MS = 30000L;
    private static final long ENABLE_DEBOUNCE_MS = 3000L;

    private boolean connectionFailureReported;
    private boolean worldEntered;
    private long connectNotBefore;
    private long nextSendHintAt;
    private long nextConnectionStatusAt;
    private String selfUuid;

    private final BooleanSetting showChat = addSetting(new BooleanSetting("showChat",
            "Show Chat", "Show IRC chat messages in the chat HUD.", "Display", true));
    private final BooleanSetting showJoinLeave = addSetting(new BooleanSetting("showJoinLeave",
            "Show Join / Leave", "Show IRC users joining and leaving.", "Display", true));
    private final BooleanSetting showConnection = addSetting(new BooleanSetting("showConnection",
            "Show Connection", "Show connection status, reconnects and the MOTD.", "Display", true));
    private final BooleanSetting showErrors = addSetting(new BooleanSetting("showErrors",
            "Show Errors", "Show IRC server errors such as rate limits.", "Display", true));
    private final BooleanSetting showSendHint = addSetting(new BooleanSetting("showSendHint",
            "Show /jac Hint", "Show a one-time hint about /jac when receiving IRC messages.", "Display", true));

    public IRC() {
        super("IRC", "Global IRC chat. Send messages with /jac <message>.", ModuleCategory.MISC, true);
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

    public static void dismissSendHint() {
        IRC current = instance;
        if (current != null && current.showSendHint.get()) {
            current.showSendHint.set(false);
            JuiceConfig.save();
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null) {
            minecraft.getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));

            LocalPlayer player = minecraft.player;
            if (player != null) {
                player.sendSystemMessage(Component.literal(
                        Prefix.PREFIX + Lang.tr("msg.irc.hint_dismissed", "[IRC] Hint dismissed."))
                        .withStyle(ChatFormatting.GRAY));
            }
        }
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

        if (!isEnabled()) {
            IrcClient.setEnabled(false);
            return;
        }

        if (System.currentTimeMillis() < this.connectNotBefore) {
            IrcClient.setEnabled(false);
            return;
        }

        IrcClient.setEnabled(true);
        IrcClient.tick();
    }

    @Override
    protected void onEnable() {
        this.connectNotBefore = System.currentTimeMillis() + ENABLE_DEBOUNCE_MS;
    }

    @Override
    protected void onDisable() {
        this.connectNotBefore = 0L;
        boolean wasConnected = IrcClient.isConnected();
        IrcClient.setEnabled(false);
        if (wasConnected && this.showConnection.get()) {
            this.muted(Lang.tr("msg.irc.disconnected", "Disconnected"));
        }
    }

    @Override
    public void onConnecting() {
    }

    @Override
    public void onWelcome(IrcClient.Welcome welcome) {
        this.connectionFailureReported = false;
        this.selfUuid = welcome.uuid();

        if (!this.isEnabled() || !this.showConnection.get()) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now < this.nextConnectionStatusAt) {
            return;
        }
        this.nextConnectionStatusAt = now + CONNECTION_STATUS_INTERVAL_MS;

        String rank = blankToEmpty(welcome.rank());
        String rankText = rank.isEmpty() ? "" : Lang.tr("msg.irc.rank", " ({})", rank);
        String channel = blankToEmpty(welcome.channel());
        String channelText = channel.isEmpty() ? "" : Lang.tr("msg.irc.in_channel", " in {}", channel);
        this.info(Lang.tr("msg.irc.connected", "Connected as {}", blankToEmpty(welcome.username()))
                + rankText + channelText);

        String motd = welcome.motd();
        if (motd != null && !motd.isBlank()) {
            this.muted(motd.replaceAll("\\R+", " ").trim());
        }
    }

    @Override
    public void onChat(IrcClient.ChatMessage message) {
        if (!this.isEnabled() || !this.showChat.get() || message.message() == null) {
            return;
        }

        String rankPrefix = blankToEmpty(message.rankPrefix());
        String author = blankToEmpty(message.username());
        String prefix = rankPrefix.isEmpty() ? author : rankPrefix + " " + author;

        this.send(Component.literal(Prefix.PREFIX + "[IRC] " + prefix + ": " + message.message()));

        if (!isSelfMessage(message)) {
            this.showSendHintIfDue();
        }
    }

    @Override
    public void onUserJoined(IrcClient.UserEvent event) {
        if (!this.isEnabled() || isSelf(event) || !this.showJoinLeave.get()) {
            return;
        }

        this.muted(userEventText(event, Lang.tr("msg.irc.joined", "joined")));
    }

    @Override
    public void onUserLeft(IrcClient.UserEvent event) {
        if (!this.isEnabled() || isSelf(event) || !this.showJoinLeave.get()) {
            return;
        }

        this.muted(userEventText(event, Lang.tr("msg.irc.left", "left")));
    }

    @Override
    public void onError(String code, String message) {
        if (this.isEnabled() && this.showErrors.get()) {
            this.error(Lang.tr("msg.irc.error", "Error [{}]: {}", code, blankToEmpty(message)));
        }
    }

    @Override
    public void onDisconnected(int statusCode, String reason, boolean reconnecting, long retryDelayMs) {
        if (!this.isEnabled()) {
            return;
        }

        if (statusCode == 4001) {
            if (this.showErrors.get() || this.showConnection.get()) {
                this.error(Lang.tr("msg.irc.session_replaced",
                        "Session replaced by another connection. Toggle the IRC module to reconnect."));
            }
            return;
        }

        if (!this.showConnection.get() || this.connectionFailureReported) {
            return;
        }

        this.connectionFailureReported = true;
        if (reconnecting) {
            this.muted(Lang.tr("msg.irc.retrying", "Disconnected. Retrying in the background."));
        } else {
            this.muted(Lang.tr("msg.irc.disconnected_period", "Disconnected."));
        }
    }

    @Override
    public void onConnectFailed(String error, boolean reconnecting, long retryDelayMs) {
        if (!this.isEnabled() || !this.showConnection.get() || this.connectionFailureReported) {
            return;
        }

        this.connectionFailureReported = true;
        if (reconnecting) {
            this.muted(Lang.tr("msg.irc.connect_failed_retrying", "Unable to connect. Retrying in the background."));
        } else {
            this.muted(Lang.tr("msg.irc.connect_failed", "Unable to connect."));
        }
    }

    private void showSendHintIfDue() {
        if (!this.showSendHint.get()) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now < this.nextSendHintAt) {
            return;
        }
        this.nextSendHintAt = now + SEND_HINT_INTERVAL_MS;

        Component button = Component.literal(Lang.tr("msg.irc.hint_dismiss", "[Got it, don't show again]"))
                .withStyle(style -> style
                .withColor(ChatFormatting.GREEN)
                .withUnderlined(true)
                .withClickEvent(new ClickEvent.Custom(HINT_DISMISS_ID, Optional.empty()))
                .withHoverEvent(new HoverEvent.ShowText(
                        Component.literal(Lang.tr("msg.irc.hint_dismiss_hover", "Don't show this hint again")))));

        this.send(Component.literal(Prefix.PREFIX + Lang.tr("msg.irc.send_hint",
                        "[IRC] Use /jac <message> to send a message "))
                .append(button));
    }

    private boolean isSelf(IrcClient.UserEvent event) {
        return this.selfUuid != null && this.selfUuid.equalsIgnoreCase(event.uuid());
    }

    private boolean isSelfMessage(IrcClient.ChatMessage message) {
        return this.selfUuid != null && this.selfUuid.equalsIgnoreCase(message.uuid());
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
