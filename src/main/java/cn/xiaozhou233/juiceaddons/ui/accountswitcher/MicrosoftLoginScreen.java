package cn.xiaozhou233.juiceaddons.ui.accountswitcher;

import cn.xiaozhou233.juiceaddons.account.Account;
import cn.xiaozhou233.juiceaddons.account.AccountManager;
import cn.xiaozhou233.juiceaddons.account.MicrosoftAuthService;
import cn.xiaozhou233.juiceaddons.render.Render2D;
import cn.xiaozhou233.juiceaddons.ui.clickgui.GuiText;
import cn.xiaozhou233.juiceaddons.util.Lang;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.raphimc.minecraftauth.msa.model.MsaDeviceCode;

import java.util.concurrent.CancellationException;

/**
 * Microsoft device-code login. The code is shown in-game and the browser is
 * opened automatically; the token polling continues on a background thread.
 */
@Environment(EnvType.CLIENT)
public final class MicrosoftLoginScreen extends Screen {
    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_GAP = 8;

    private final AccountSwitcherScreen parent;

    private MicrosoftAuthService.LoginSession session;
    private MsaDeviceCode deviceCode;
    private String status = Lang.tr("mslogin.requesting", "Requesting login code...");
    private String error;
    private boolean openedBrowser;
    private boolean finished;
    private int generation;

    private Button openButton;
    private Button copyButton;
    private Button retryButton;
    private Button closeButton;

    public MicrosoftLoginScreen(AccountSwitcherScreen parent) {
        super(Component.literal(Lang.tr("mslogin.title", "Microsoft Login")));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.openButton = this.addRenderableWidget(Button.builder(
                Component.literal(Lang.tr("mslogin.open_browser", "Open Browser")),
                button -> this.openBrowser()
        ).bounds(0, 0, 100, BUTTON_HEIGHT).build());

        this.copyButton = this.addRenderableWidget(Button.builder(
                Component.literal(Lang.tr("mslogin.copy_code", "Copy Code")),
                button -> this.copyCode()
        ).bounds(0, 0, 100, BUTTON_HEIGHT).build());

        this.retryButton = this.addRenderableWidget(Button.builder(
                Component.literal(Lang.tr("mslogin.retry", "Retry")),
                button -> this.startLogin()
        ).bounds(0, 0, 100, BUTTON_HEIGHT).build());

        this.closeButton = this.addRenderableWidget(Button.builder(
                Component.literal(Lang.tr("mslogin.cancel", "Cancel")),
                button -> this.onClose()
        ).bounds(0, 0, 100, BUTTON_HEIGHT).build());

        this.layout();
        this.startLogin();
    }

    private void startLogin() {
        if (this.session != null) {
            this.session.cancel();
        }

        int loginGeneration = ++this.generation;
        this.deviceCode = null;
        this.error = null;
        this.openedBrowser = false;
        this.finished = false;
        this.status = Lang.tr("mslogin.requesting", "Requesting login code...");
        this.updateButtons();

        MicrosoftAuthService.LoginSession login = MicrosoftAuthService.login(code -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null) {
                minecraft.execute(() -> this.handleDeviceCode(loginGeneration, code));
            }
        });
        this.session = login;

        login.future().whenComplete((account, throwable) -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null) {
                minecraft.execute(() -> this.handleLoginResult(loginGeneration, account, throwable));
            }
        });
    }

    private void handleDeviceCode(int loginGeneration, MsaDeviceCode code) {
        if (loginGeneration != this.generation || this.finished) {
            return;
        }

        this.deviceCode = code;
        this.status = Lang.tr("mslogin.waiting_browser",
                "Please complete the Microsoft login in your browser...");
        this.updateButtons();

        if (!this.openedBrowser) {
            this.openedBrowser = true;
            this.openBrowser();
        }
    }

    private void handleLoginResult(int loginGeneration, Account account, Throwable throwable) {
        if (loginGeneration != this.generation) {
            return;
        }

        if (throwable != null) {
            if (isCancellation(throwable)) {
                return;
            }

            this.session = null;
            this.error = MicrosoftAuthService.describe(throwable);
            this.status = Lang.tr("mslogin.failed", "Login failed");
            this.updateButtons();
            return;
        }

        if (account == null) {
            this.session = null;
            this.error = Lang.tr("mslogin.no_account",
                    "Login returned no account information. Please retry.");
            this.status = Lang.tr("mslogin.failed", "Login failed");
            this.updateButtons();
            return;
        }

        AccountManager.addOrUpdate(account);
        this.finished = true;
        this.session = null;
        this.status = Lang.tr("mslogin.success", "Login successful: {}", account.name);
        this.error = null;
        this.updateButtons();

        this.parent.handleLoginSuccess(account);
        this.minecraft.gui.setScreen(this.parent);
    }

    private void openBrowser() {
        if (this.deviceCode == null) {
            return;
        }

        Util.getPlatform().openUri(this.deviceCode.getDirectVerificationUri());
    }

    private void copyCode() {
        if (this.deviceCode == null) {
            return;
        }

        this.minecraft.keyboardHandler.setClipboard(this.deviceCode.getUserCode());
        this.status = Lang.tr("mslogin.copied", "Device code copied to clipboard");
        this.updateButtons();
    }

    private void updateButtons() {
        if (this.openButton == null) {
            return;
        }

        boolean waiting = !this.finished && this.error == null;
        this.openButton.active = waiting && this.deviceCode != null;
        this.copyButton.active = waiting && this.deviceCode != null;
        this.retryButton.active = this.error != null;
        this.closeButton.active = true;
    }

    private void layout() {
        if (this.openButton == null) {
            return;
        }

        int columnWidth = Math.min(380, this.width - 40);
        int x = (this.width - columnWidth) / 2;
        int buttonWidth = Math.min(100, (columnWidth - BUTTON_GAP * 3) / 4);
        int totalWidth = buttonWidth * 4 + BUTTON_GAP * 3;
        int startX = (this.width - totalWidth) / 2;
        int y = this.height - 32;

        Button[] buttons = {this.openButton, this.copyButton, this.retryButton, this.closeButton};
        for (int index = 0; index < buttons.length; index++) {
            Button button = buttons[index];
            button.setX(startX + index * (buttonWidth + BUTTON_GAP));
            button.setY(y);
            button.setWidth(buttonWidth);
            button.setHeight(BUTTON_HEIGHT);
        }
    }

    @Override
    protected void repositionElements() {
        this.layout();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        int color = this.error != null ? 0xFFE06A6A : 0xFFFFFFFF;
        graphics.centeredText(this.font, this.title, this.width / 2, 22, 0xFFFFFFFF);
        graphics.centeredText(this.font, Component.literal(this.status), this.width / 2, 44, color);

        if (this.deviceCode != null && this.error == null) {
            graphics.centeredText(this.font, Component.literal(Lang.tr("mslogin.enter_code",
                            "Enter the code below in your browser")),
                    this.width / 2, 76, 0xFFAAAAAA);

            String code = this.deviceCode.getUserCode();
            int codeWidth = Math.max(80, this.font.width(code) + 28);
            Render2D.fillRect(graphics, (this.width - codeWidth) / 2, 90, codeWidth, 26, 0xFF202020);
            Render2D.outlineRect(graphics, (this.width - codeWidth) / 2, 90, codeWidth, 26, 1, 0xFF3A3A3A);
            graphics.centeredText(this.font, Component.literal(code), this.width / 2, 99, 0xFFFFFFFF);

            String uri = GuiText.trim(this.font, this.deviceCode.getVerificationUri(),
                    Math.max(80, this.width - 40));
            graphics.centeredText(this.font, Component.literal(uri), this.width / 2, 126, 0xFF8C8C8C);
            graphics.centeredText(this.font, Component.literal(Lang.tr("mslogin.browser_opened",
                            "The browser was opened automatically; if not, click the button below")),
                    this.width / 2, 140, 0xFF8C8C8C);
            graphics.centeredText(this.font, Component.literal(Lang.tr("mslogin.direct_link",
                            "Direct link:")),
                    this.width / 2, 158, 0xFF6E6E6E);
            graphics.centeredText(this.font, Component.literal(GuiText.trim(this.font,
                            this.deviceCode.getDirectVerificationUri(), Math.max(80, this.width - 40))),
                    this.width / 2, 170, 0xFF6E6E6E);
        } else if (this.error == null) {
            graphics.centeredText(this.font, Component.literal(Lang.tr("mslogin.requesting_code",
                            "Requesting a login code from Microsoft...")),
                    this.width / 2, 76, 0xFF8C8C8C);
        }

        if (this.error != null) {
            graphics.centeredText(this.font,
                    Component.literal(GuiText.trim(this.font, this.error, Math.max(80, this.width - 40))),
                    this.width / 2, 84, 0xFFE06A6A);
            graphics.centeredText(this.font, Component.literal(Lang.tr("mslogin.retry_hint",
                            "Click \"Retry\" to request a new login code")),
                    this.width / 2, 104, 0xFF8C8C8C);
        }

        super.extractRenderState(graphics, mouseX, mouseY, a);
    }

    private static boolean isCancellation(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof CancellationException
                    || current instanceof InterruptedException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    @Override
    public void onClose() {
        this.generation++;
        if (this.session != null) {
            this.session.cancel();
            this.session = null;
        }
        this.minecraft.gui.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
