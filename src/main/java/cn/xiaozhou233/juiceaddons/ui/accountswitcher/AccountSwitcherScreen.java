package cn.xiaozhou233.juiceaddons.ui.accountswitcher;

import cn.xiaozhou233.juiceaddons.account.Account;
import cn.xiaozhou233.juiceaddons.account.AccountManager;
import cn.xiaozhou233.juiceaddons.account.MicrosoftAuthService;
import cn.xiaozhou233.juiceaddons.ui.clickgui.GuiText;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Native account list with add / edit / delete / use buttons.
 * <p>
 * Single click selects a row, double click applies the account. All controls are
 * vanilla widgets so text fields, buttons and scrolling use the normal input path.
 */
@Environment(EnvType.CLIENT)
public class AccountSwitcherScreen extends Screen {
    private static final int LIST_TOP = 38;
    private static final int FOOTER_HEIGHT = 56;
    private static final int ROW_HEIGHT = 32;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_GAP = 8;

    private final Screen parent;
    private final List<Account> accounts = new ArrayList<>();

    private AccountList list;
    private Button addButton;
    private Button loginButton;
    private Button editButton;
    private Button deleteButton;
    private Button useButton;
    private Button doneButton;

    private Account pendingSelection;
    private String status = "";
    private boolean busy;

    public AccountSwitcherScreen() {
        this(null);
    }

    public AccountSwitcherScreen(Screen parent) {
        super(Component.literal("账号列表"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.list = new AccountList(this.minecraft, this.width, this.listHeight(), LIST_TOP, ROW_HEIGHT);
        this.addRenderableWidget(this.list);

        this.addButton = this.addRenderableWidget(Button.builder(
                Component.literal("添加"),
                button -> this.openEditor(null)
        ).bounds(0, 0, 80, BUTTON_HEIGHT).build());

        this.loginButton = this.addRenderableWidget(Button.builder(
                Component.literal("微软登录"),
                button -> this.openMicrosoftLogin()
        ).bounds(0, 0, 80, BUTTON_HEIGHT).build());

        this.editButton = this.addRenderableWidget(Button.builder(
                Component.literal("编辑"),
                button -> this.editSelected()
        ).bounds(0, 0, 80, BUTTON_HEIGHT).build());

        this.deleteButton = this.addRenderableWidget(Button.builder(
                Component.literal("删除"),
                button -> this.deleteSelected()
        ).bounds(0, 0, 80, BUTTON_HEIGHT).build());

        this.useButton = this.addRenderableWidget(Button.builder(
                Component.literal("使用"),
                button -> this.useSelected()
        ).bounds(0, 0, 80, BUTTON_HEIGHT).build());

        this.doneButton = this.addRenderableWidget(Button.builder(
                Component.literal("完成"),
                button -> this.onClose()
        ).bounds(0, 0, 80, BUTTON_HEIGHT).build());

        this.layout();
        this.reloadList();
    }

    @Override
    public void added() {
        super.added();
        this.reloadList();
    }

    @Override
    protected void repositionElements() {
        this.layout();
    }

    private int listHeight() {
        return Math.max(20, this.height - LIST_TOP - FOOTER_HEIGHT);
    }

    private void layout() {
        if (this.list != null) {
            this.list.updateSizeAndPosition(this.width, this.listHeight(), LIST_TOP);
        }

        if (this.addButton == null) {
            return;
        }

        int buttonWidth = Math.max(52, Math.min(110,
                (this.width - 40 - BUTTON_GAP * 5) / 6));
        int totalWidth = buttonWidth * 6 + BUTTON_GAP * 5;
        int startX = (this.width - totalWidth) / 2;
        int y = this.height - 30;

        Button[] buttons = {
                this.addButton, this.loginButton, this.editButton, this.deleteButton,
                this.useButton, this.doneButton
        };

        for (int index = 0; index < buttons.length; index++) {
            Button button = buttons[index];
            button.setX(startX + index * (buttonWidth + BUTTON_GAP));
            button.setY(y);
            button.setWidth(buttonWidth);
            button.setHeight(BUTTON_HEIGHT);
        }
    }

    private void reloadList() {
        if (this.list == null) {
            return;
        }

        this.accounts.clear();
        this.accounts.addAll(AccountManager.accounts());

        this.list.clearAccounts();
        for (Account account : this.accounts) {
            this.list.addAccount(account);
        }

        Account selection = this.pendingSelection;
        this.pendingSelection = null;
        if (selection == null) {
            selection = this.defaultSelection();
        }

        AccountList.Entry entry = selection == null ? null : this.list.find(selection);
        if (entry == null && !this.list.children().isEmpty()) {
            entry = this.list.children().getFirst();
        }
        this.list.setSelected(entry);
        this.updateButtons();
    }

    private Account defaultSelection() {
        for (Account account : this.accounts) {
            if (AccountManager.isCurrent(account)) {
                return account;
            }
        }

        Account lastUsed = AccountManager.lastUsed();
        if (lastUsed != null) {
            for (Account account : this.accounts) {
                if (account.profileId().equals(lastUsed.profileId())) {
                    return account;
                }
            }
        }

        return this.accounts.isEmpty() ? null : this.accounts.getFirst();
    }

    private void updateButtons() {
        AccountList.Entry selected = this.list == null ? null : this.list.getSelected();
        boolean hasSelection = selected != null;

        if (this.addButton != null) {
            this.addButton.active = !this.busy;
        }
        if (this.loginButton != null) {
            this.loginButton.active = !this.busy;
        }
        if (this.editButton != null) {
            this.editButton.active = hasSelection && !this.busy;
        }
        if (this.deleteButton != null) {
            this.deleteButton.active = hasSelection && !this.busy;
        }
        if (this.useButton != null) {
            this.useButton.active = hasSelection && selected.account.isUsable() && !this.busy;
        }
        if (this.doneButton != null) {
            this.doneButton.active = !this.busy;
        }
    }

    private void openMicrosoftLogin() {
        this.minecraft.gui.setScreen(new MicrosoftLoginScreen(this));
    }

    void handleLoginSuccess(Account account) {
        this.pendingSelection = account;
        this.status = "已保存微软账号：" + account.name;
    }

    private void openEditor(Account account) {
        int index = account == null ? -1 : this.accounts.indexOf(account);
        this.minecraft.gui.setScreen(new AccountEditScreen(this, index, account));
    }

    private void editSelected() {
        AccountList.Entry selected = this.list == null ? null : this.list.getSelected();
        if (selected != null) {
            this.openEditor(selected.account);
        }
    }

    private void deleteSelected() {
        AccountList.Entry selected = this.list == null ? null : this.list.getSelected();
        if (selected == null) {
            return;
        }

        Account account = selected.account;
        this.minecraft.gui.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed) {
                int index = this.accounts.indexOf(account);
                if (index >= 0) {
                    AccountManager.remove(index);
                }
            }
            this.minecraft.gui.setScreen(this);
        }, Component.literal("删除账号"),
                Component.literal("确定要删除「" + account.name + "」吗？此操作无法撤销。")));
    }

    private void useSelected() {
        AccountList.Entry selected = this.list == null ? null : this.list.getSelected();
        if (selected != null) {
            this.useAccount(selected.account);
        }
    }

    private void useAccount(Account account) {
        if (account == null || this.busy) {
            return;
        }

        if (!account.isUsable()) {
            AccountManager.notify("无法使用该账号",
                    account.type == Account.Type.ONLINE
                            ? "微软登录数据不完整，请重新登录"
                            : "手动在线账号需要填写 Access Token");
            return;
        }

        this.busy = true;
        this.status = account.type == Account.Type.ONLINE
                ? "正在验证微软账号…"
                : "正在切换账号…";
        this.updateButtons();

        AccountManager.useAsync(account).whenComplete((success, throwable) -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null) {
                return;
            }

            minecraft.execute(() -> {
                this.busy = false;
                if (throwable != null) {
                    this.status = "切换失败：" + MicrosoftAuthService.describe(throwable);
                } else if (Boolean.TRUE.equals(success)) {
                    this.pendingSelection = account;
                    this.status = "已切换账号，重新进入服务器后生效";
                    this.reloadList();
                } else {
                    this.status = "无法使用该账号";
                }
                this.updateButtons();
            });
        });
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        String hint = this.status.isEmpty() ? "单击选择 · 双击使用" : this.status;
        int hintColor = this.busy || this.status.startsWith("切换失败") || this.status.startsWith("无法")
                ? 0xFFFFAA00
                : 0xFFA0A0A0;
        graphics.centeredText(this.font,
                Component.literal(GuiText.trim(this.font, hint, Math.max(80, this.width - 40))),
                this.width / 2, 23, hintColor);

        super.extractRenderState(graphics, mouseX, mouseY, a);

        if (this.accounts.isEmpty()) {
            graphics.centeredText(this.font, Component.literal("还没有账号"),
                    this.width / 2, this.height / 2 - 10, 0xFFAAAAAA);
            graphics.centeredText(this.font, Component.literal(GuiText.trim(this.font,
                            "点击「添加」创建离线/手动账号，或点击「微软登录」使用正版账号",
                            Math.max(80, this.width - 40))),
                    this.width / 2, this.height / 2 + 4, 0xFF888888);
        }
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class AccountList extends ObjectSelectionList<AccountList.Entry> {
        private AccountList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        @Override
        public int getRowWidth() {
            return Math.max(120, this.getWidth() - 30);
        }

        private void clearAccounts() {
            this.clearEntries();
        }

        private void addAccount(Account account) {
            this.addEntry(new Entry(account));
        }

        private Entry find(Account account) {
            for (Entry entry : this.children()) {
                if (entry.account == account) {
                    return entry;
                }
            }
            return null;
        }

        @Override
        public void setSelected(Entry entry) {
            super.setSelected(entry);
            AccountSwitcherScreen.this.updateButtons();
        }

        private final class Entry extends ObjectSelectionList.Entry<Entry> {
            private final Account account;

            private Entry(Account account) {
                this.account = account;
            }

            @Override
            public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                       boolean hovered, float a) {
                Font font = AccountSwitcherScreen.this.font;
                int x = this.getContentX();
                int y = this.getContentY();
                int right = this.getContentRight();
                int width = this.getContentWidth();

                String name = GuiText.trim(font, this.account.name, Math.max(20, width - 100));
                graphics.text(font, name, x + 4, y + 3, 0xFFFFFFFF, false);

                String type = this.account.type.getDisplayName();
                int typeX = x + 4 + font.width(name) + 6;
                if (typeX + font.width(type) < right - 40) {
                    graphics.text(font, type, typeX, y + 4, 0xFFAAAAAA, false);
                }

                String detail = switch (this.account.type) {
                    case OFFLINE -> "离线账号 · " + this.account.shortUuid();
                    case ONLINE -> this.account.hasOnlineAuth()
                            ? "微软正版账号 · " + this.account.shortUuid()
                            : "登录数据缺失，请重新登录";
                    case MANUAL_ONLINE -> this.account.shortUuid()
                            + (this.account.hasToken() ? " · Token 已填写" : " · 缺少 Token");
                };
                graphics.text(font, GuiText.trim(font, detail, Math.max(20, width - 20)),
                        x + 4, y + 16,
                        this.account.isUsable() ? 0xFF9A9A9A : 0xFFE06A6A, false);

                if (AccountManager.isCurrent(this.account)) {
                    String current = "当前";
                    graphics.text(font, current, right - font.width(current) - 8, y + 10,
                            0xFF55FF55, false);
                }
            }

            @Override
            public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
                AccountList.this.setSelected(this);
                if (doubleClick) {
                    AccountSwitcherScreen.this.useAccount(this.account);
                }
                return true;
            }

            @Override
            public Component getNarration() {
                return Component.literal(this.account.name + "，"
                        + this.account.type.getDisplayName());
            }
        }
    }

    /**
     * Native add/edit form. Kept in the same file so the whole feature stays together.
     */
    private static final class AccountEditScreen extends Screen {
        private final AccountSwitcherScreen parent;
        private final int editIndex;
        private final Account original;

        private Account.Type type;
        private EditBox nameField;
        private EditBox uuidField;
        private EditBox tokenField;
        private CycleButton<Account.Type> typeButton;
        private Button onlineLoginButton;
        private Button saveButton;
        private Button cancelButton;
        private Component error = Component.empty();

        private AccountEditScreen(AccountSwitcherScreen parent, int editIndex, Account account) {
            super(Component.literal(editIndex < 0 ? "添加账号" : "编辑账号"));
            this.parent = parent;
            this.editIndex = editIndex;
            this.original = account;
            this.type = account == null ? Account.Type.OFFLINE : account.type;
        }

        @Override
        protected void init() {
            int columnWidth = Math.min(300, this.width - 40);
            int x = (this.width - columnWidth) / 2;

            this.typeButton = CycleButton.builder(
                            (Account.Type value) -> Component.literal(value.getDisplayName()),
                            this.type)
                    .withValues(Account.Type.values())
                    .create(x, 40, columnWidth, BUTTON_HEIGHT, Component.literal("账号类型"),
                            (button, value) -> {
                                this.type = value;
                                this.error = Component.empty();
                                this.updateFields();
                            });
            this.typeButton.active = this.editIndex < 0;
            this.addRenderableWidget(this.typeButton);

            this.nameField = new EditBox(this.font, x, 74, columnWidth, BUTTON_HEIGHT,
                    Component.literal("名称"));
            this.nameField.setMaxLength(64);
            this.nameField.setHint(Component.literal("输入账号名称"));
            this.addRenderableWidget(this.nameField);

            this.uuidField = new EditBox(this.font, x, 112, columnWidth, BUTTON_HEIGHT,
                    Component.literal("UUID"));
            this.uuidField.setMaxLength(36);
            this.uuidField.setHint(Component.literal("留空自动生成离线 UUID"));
            this.addRenderableWidget(this.uuidField);

            this.tokenField = new EditBox(this.font, x, 150, columnWidth, BUTTON_HEIGHT,
                    Component.literal("Access Token"));
            this.tokenField.setMaxLength(4096);
            this.tokenField.setHint(Component.literal("粘贴 Access Token"));
            this.addRenderableWidget(this.tokenField);

            this.onlineLoginButton = this.addRenderableWidget(Button.builder(
                    Component.literal("登录 Microsoft 账号"),
                    button -> this.openMicrosoftLogin()
            ).bounds(0, 0, columnWidth, BUTTON_HEIGHT).build());

            this.saveButton = this.addRenderableWidget(Button.builder(
                    Component.literal("保存"),
                    button -> this.save()
            ).bounds(0, 0, 100, BUTTON_HEIGHT).build());

            this.cancelButton = this.addRenderableWidget(Button.builder(
                    Component.literal("取消"),
                    button -> this.onClose()
            ).bounds(0, 0, 100, BUTTON_HEIGHT).build());

            if (this.original != null) {
                this.nameField.setValue(this.original.name);
                this.uuidField.setValue(this.original.uuid);
                this.tokenField.setValue(this.original.accessToken);
            }

            this.layout();
            this.updateFields();
        }

        @Override
        protected void repositionElements() {
            this.layout();
        }

        private void layout() {
            if (this.nameField == null) {
                return;
            }

            int columnWidth = Math.min(300, this.width - 40);
            int x = (this.width - columnWidth) / 2;

            this.typeButton.setX(x);
            this.typeButton.setY(40);
            this.typeButton.setWidth(columnWidth);
            this.typeButton.setHeight(BUTTON_HEIGHT);

            this.nameField.setX(x);
            this.nameField.setY(74);
            this.nameField.setWidth(columnWidth);
            this.nameField.setHeight(BUTTON_HEIGHT);

            this.uuidField.setX(x);
            this.uuidField.setY(112);
            this.uuidField.setWidth(columnWidth);
            this.uuidField.setHeight(BUTTON_HEIGHT);

            this.tokenField.setX(x);
            this.tokenField.setY(150);
            this.tokenField.setWidth(columnWidth);
            this.tokenField.setHeight(BUTTON_HEIGHT);

            this.onlineLoginButton.setX(x);
            this.onlineLoginButton.setY(74);
            this.onlineLoginButton.setWidth(columnWidth);
            this.onlineLoginButton.setHeight(BUTTON_HEIGHT);

            int buttonWidth = Math.min(100, (columnWidth - BUTTON_GAP) / 2);
            int buttonsY = this.height - 32;
            this.saveButton.setX(x);
            this.saveButton.setY(buttonsY);
            this.saveButton.setWidth(buttonWidth);
            this.saveButton.setHeight(BUTTON_HEIGHT);

            this.cancelButton.setX(x + columnWidth - buttonWidth);
            this.cancelButton.setY(buttonsY);
            this.cancelButton.setWidth(buttonWidth);
            this.cancelButton.setHeight(BUTTON_HEIGHT);
        }

        @Override
        protected void setInitialFocus() {
            if (this.nameField != null && this.nameField.isVisible()) {
                this.setInitialFocus(this.nameField);
            } else if (this.typeButton != null) {
                this.setInitialFocus(this.typeButton);
            }
        }

        private void updateFields() {
            boolean offline = this.type == Account.Type.OFFLINE;
            boolean online = this.type == Account.Type.ONLINE;
            boolean manual = this.type == Account.Type.MANUAL_ONLINE;

            this.nameField.setVisible(offline || manual);
            this.uuidField.setVisible(manual);
            this.tokenField.setVisible(manual);
            if (this.onlineLoginButton != null) {
                this.onlineLoginButton.visible = online;
            }

            if (this.saveButton != null) {
                this.saveButton.active = !online;
            }

            if (online && this.onlineLoginButton != null) {
                this.setFocused(this.onlineLoginButton);
            } else if (manual || offline) {
                this.setFocused(this.nameField);
            } else {
                this.setFocused(this.typeButton);
            }
        }

        private void openMicrosoftLogin() {
            this.minecraft.gui.setScreen(new MicrosoftLoginScreen(this.parent));
        }

        private void save() {
            String name = this.nameField.getValue().trim();
            if (name.isEmpty()) {
                this.error = Component.literal("请输入账号名称");
                this.setFocused(this.nameField);
                return;
            }

            String uuid;
            String token = "";
            if (this.type == Account.Type.OFFLINE) {
                uuid = Account.offlineUuidString(name);
            } else if (this.type == Account.Type.MANUAL_ONLINE) {
                token = this.tokenField.getValue().trim();
                if (token.isEmpty()) {
                    this.error = Component.literal("手动在线账号需要 Access Token");
                    this.setFocused(this.tokenField);
                    return;
                }

                String input = this.uuidField.getValue().trim();
                uuid = Account.normalizeUuid(input);
                if (uuid == null && !input.isEmpty()) {
                    this.error = Component.literal("UUID 格式不正确");
                    this.setFocused(this.uuidField);
                    return;
                }
                if (uuid == null) {
                    uuid = Account.offlineUuidString(name);
                }
            } else {
                this.error = Component.literal("请先点击「登录 Microsoft 账号」");
                return;
            }

            Account account = new Account(this.type, name, uuid, token);
            if (this.original != null && this.editIndex >= 0) {
                account.clientId = this.original.clientId;
                account.xuid = this.original.xuid;
                AccountManager.update(this.editIndex, account);
            } else {
                AccountManager.add(account);
            }

            this.parent.pendingSelection = account;
            this.minecraft.gui.setScreen(this.parent);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
            this.drawLabels(graphics);
            super.extractRenderState(graphics, mouseX, mouseY, a);
        }

        private void drawLabels(GuiGraphicsExtractor graphics) {
            int columnWidth = Math.min(300, this.width - 40);
            int x = (this.width - columnWidth) / 2;

            graphics.centeredText(this.font, this.title, this.width / 2, 20, 0xFFFFFFFF);

            if (this.type != Account.Type.ONLINE) {
                graphics.text(this.font, Component.literal("名称"), x, 62, 0xFFAAAAAA, false);
            }

            if (this.type == Account.Type.MANUAL_ONLINE) {
                graphics.text(this.font, Component.literal("UUID"), x, 100, 0xFFAAAAAA, false);
                graphics.text(this.font, Component.literal("Access Token"), x, 138, 0xFFAAAAAA, false);
            } else if (this.type == Account.Type.OFFLINE) {
                graphics.text(this.font, Component.literal("UUID 会根据名称自动生成离线 UUID"),
                        x, 100, 0xFF888888, false);
            } else {
                graphics.centeredText(this.font, Component.literal("使用 Microsoft 账号登录"),
                        this.width / 2, 104, 0xFFFFFFFF);
                graphics.centeredText(this.font, Component.literal("登录后会自动获取名称、UUID 与正版会话数据"),
                        this.width / 2, 120, 0xFF888888);
                graphics.centeredText(this.font, Component.literal("可随时在账号列表中使用或重新登录"),
                        this.width / 2, 134, 0xFF888888);
            }

            if (!this.error.getString().isEmpty()) {
                graphics.text(this.font, this.error, x, this.height - 52, 0xFFE06A6A, false);
            }
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (event.isEscape()) {
                this.onClose();
                return true;
            }
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                if (this.saveButton.active) {
                    this.save();
                }
                return true;
            }
            return super.keyPressed(event);
        }

        @Override
        public void onClose() {
            this.minecraft.gui.setScreen(this.parent);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
