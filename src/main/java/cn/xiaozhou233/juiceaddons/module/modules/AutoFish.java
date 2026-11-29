package cn.xiaozhou233.juiceaddons.module.modules;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.Fishing;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.mixin.FishingHookAccessor;
import cn.xiaozhou233.juiceaddons.mixin.MinecraftAccessor;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.module.setting.NumberSetting;
import cn.xiaozhou233.juiceaddons.util.Clock;
import cn.xiaozhou233.juiceaddons.ui.hud.FishTimerHud;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.regex.Pattern;

/**
 * Client-side auto fisher.
 * <p>
 * The module keeps a tiny state machine around the vanilla bobber:
 *
 * <pre>
 *   THROW  --right click-->  WAITING_JOIN  --hook appears-->  IDLE
 *   IDLE   --bite/sound/timer-->  CATCH  --right click-->  WAITING_DEAD
 *   WAITING_DEAD  --hook disappears-->  IDLE  --(delay)-->  THROW
 * </pre>
 * <p>
 * Bite detection supports vanilla {@code FishingHook} state as well as the
 * three channels used by Hypixel SkyBlock: the note block "Fishing Sound", a
 * splash close to the bobber, and the fishing timer hologram changing to
 * {@code !!!}.
 */
@Environment(EnvType.CLIENT)
public class AutoFish extends Module {
    private static final double TIMER_SCAN_RADIUS = 8.0D;
    private static final long JOIN_TIMEOUT_MS = 3000L;
    private static final long DEAD_TIMEOUT_MS = 3000L;
    private static final Pattern TIMER_PATTERN = Pattern.compile("\\d+(\\.\\d+)?s?");
    private static AutoFish instance;

    /** Set by the {@code startUseItem} mixin for both manual and simulated clicks. */
    private static volatile boolean manualUseThisTick;
    /** Set by the sound mixin, consumed on the next client tick. */
    private static volatile boolean pendingCatch;
    /** Current fishing timer text, read by the HUD. */
    private static volatile String timerText;

    private final Clock catchClock = new Clock();
    private final Clock throwClock = new Clock();
    private final Clock throwFirstClock = new Clock();

    private ClientLevel lastLevel;
    private boolean heldRod;
    private boolean wasEnabled;
    private boolean pausedByContainer;
    private HookWaitingState waiting;
    private ArmorStand timer;
    private FishingHook trackedHook;
    private int timerScanCooldown;
    private int scanTicker;

    public AutoFish() {
        super("Auto Fish", "Automatically throws and retrieves the fishing rod.", ModuleCategory.FISHING, false);
        instance = this;

        ClientTickEvents.START_CLIENT_TICK.register(client -> manualUseThisTick = false);

        this.registerSettings();

        FishTimerHud.sync(JuiceConfig.get().fishing.showFishTimerHud);
    }

    private void registerSettings() {
        // ---- Throw ---------------------------------------------------------
        this.addSetting(new BooleanSetting("Auto Throw",
                "Throw the rod again after a catch (or when no hook is out).",
                "Throw", true,
                () -> JuiceConfig.get().fishing.autoThrow,
                value -> JuiceConfig.get().fishing.autoThrow = value));
        this.addSetting(NumberSetting.integer("Auto Throw Delay (ms)",
                "Minimum time between a catch and the next throw.",
                "Throw", 100, 0, 60000,
                () -> JuiceConfig.get().fishing.autoThrowDelay,
                value -> JuiceConfig.get().fishing.autoThrowDelay = value));
        this.addSetting(NumberSetting.integer("Auto Throw First Delay (ms)",
                "Delay after switching to a fishing rod before the first throw.",
                "Throw", 500, 0, 60000,
                () -> JuiceConfig.get().fishing.autoThrowFirstDelay,
                value -> JuiceConfig.get().fishing.autoThrowFirstDelay = value));
        this.addSetting(new BooleanSetting("Do Not Wait Hook Dead",
                "Throw immediately instead of waiting for the old bobber to disappear.",
                "Throw", false,
                () -> JuiceConfig.get().fishing.doNotWaitHookDead,
                value -> JuiceConfig.get().fishing.doNotWaitHookDead = value));

        // ---- Catch ---------------------------------------------------------
        this.addSetting(new BooleanSetting("Auto Catch",
                "Retrieve the rod automatically when a fish bites.",
                "Catch", true,
                () -> JuiceConfig.get().fishing.autoCatch,
                value -> JuiceConfig.get().fishing.autoCatch = value));
        this.addSetting(NumberSetting.integer("Auto Catch Delay (ms)",
                "Minimum time between a throw and the next catch.",
                "Catch", 0, 0, 60000,
                () -> JuiceConfig.get().fishing.autoCatchDelay,
                value -> JuiceConfig.get().fishing.autoCatchDelay = value));
        this.addSetting(new BooleanSetting("Use Bobber Bite Check",
                "Use the vanilla bobber bite state (FishingHook.DATA_BITING).",
                "Catch", true,
                () -> JuiceConfig.get().fishing.useBiteCheck,
                value -> JuiceConfig.get().fishing.useBiteCheck = value));
        this.addSetting(new BooleanSetting("Use Note Sound Check",
                "SkyBlock 'Fishing Sound': note block pling at 100% volume and pitch.",
                "Catch", true,
                () -> JuiceConfig.get().fishing.useNoteSoundCheck,
                value -> JuiceConfig.get().fishing.useNoteSoundCheck = value));
        this.addSetting(new BooleanSetting("Use Player Swim Sound Check",
                "Treat a player splash very close to the bobber as a bite.",
                "Catch", false,
                () -> JuiceConfig.get().fishing.useSwimSoundCheck,
                value -> JuiceConfig.get().fishing.useSwimSoundCheck = value));
        this.addSetting(new NumberSetting("Expand Swim Sound Check Range",
                "How far a splash may be from the bobber and still count.",
                "Catch", 0.01D, 0.0D, 4.0D, 0.01D, false,
                () -> JuiceConfig.get().fishing.expandSwimSoundCheckRange,
                value -> JuiceConfig.get().fishing.expandSwimSoundCheckRange = value));
        this.addSetting(new BooleanSetting("Use Fish Timer Check",
                "SkyBlock 'Fishing Timer': catch when the hologram above the bobber shows '!!!'.",
                "Catch", true,
                () -> JuiceConfig.get().fishing.useFishTimerCheck,
                value -> JuiceConfig.get().fishing.useFishTimerCheck = value));

        // ---- HUD / Debug ---------------------------------------------------
        this.addSetting(new BooleanSetting("Show Fish Timer HUD",
                "Show the value of the SkyBlock fishing timer on screen.",
                "HUD / Debug", true,
                () -> JuiceConfig.get().fishing.showFishTimerHud,
                value -> {
                    JuiceConfig.get().fishing.showFishTimerHud = value;
                    FishTimerHud.sync(value);
                }));
        this.addSetting(new BooleanSetting("Verbose",
                "Log every throw, catch and detected sound to the game log.",
                "HUD / Debug", false,
                () -> JuiceConfig.get().fishing.verbose,
                value -> JuiceConfig.get().fishing.verbose = value));
    }

    public static String getTimerText() {
        return timerText;
    }

    @Override
    protected void onEnable() {
        this.notifyToggle(true);
    }

    @Override
    protected void onDisable() {
        this.notifyToggle(false);
    }

    private void notifyToggle(boolean enabled) {
        LocalPlayer player = this.mc().player;
        if (player == null) {
            return;
        }

        player.sendSystemMessage(Component.literal(
                        "[AutoFish] " + (enabled ? "Enabled" : "Disabled"))
                .withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED));
    }

    /** Called by the {@code startUseItem} mixin. */
    public static void onManualUse() {
        manualUseThisTick = true;
    }

    /** Called by the {@code ClientPacketListener.handleSoundEvent} mixin. */
    public static void onSound(ClientboundSoundPacket packet) {
        AutoFish module = instance;
        if (module == null) {
            return;
        }

        // An exception here would be thrown while handling a server packet,
        // which disconnects the client. Never let detection do that.
        try {
            module.handleSound(packet);
        } catch (RuntimeException exception) {
            JuiceAddons.LOGGER.error("[AutoFish] failed to inspect sound packet", exception);
        }
    }

    @Override
    public void tick() {
        Minecraft minecraft = this.mc();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        Fishing cfg = JuiceConfig.get().fishing;

        if (player == null || level == null) {
            if (this.lastLevel != null) {
                this.lastLevel = null;
                this.clearRuntime();
            }
            return;
        }

        if (level != this.lastLevel) {
            this.lastLevel = level;
            this.clearRuntime();
        }

        if (!this.isEnabled()) {
            if (this.wasEnabled) {
                this.wasEnabled = false;
                this.clearRuntime();
            }
            pendingCatch = false;
            return;
        }

        if (!this.wasEnabled) {
            this.wasEnabled = true;
            this.throwFirstClock.update();
        }

        // Container screens (inventory, chest, ...) pause the state machine:
        // using an item while a container is open can desync the menu.
        // Other screens, such as the JuiceAddons config GUI, keep fishing.
        if (minecraft.gui.screen() instanceof AbstractContainerScreen<?>) {
            pendingCatch = false;
            if (!this.pausedByContainer) {
                this.pausedByContainer = true;
                player.sendSystemMessage(Component.literal("[AutoFish] Paused - container screen open")
                        .withStyle(ChatFormatting.YELLOW));
            }
            return;
        }

        if (this.pausedByContainer) {
            this.pausedByContainer = false;
            player.sendSystemMessage(Component.literal("[AutoFish] Resumed")
                    .withStyle(ChatFormatting.GREEN));
        }

        ItemStack held = player.getMainHandItem();
        boolean holdingRod = held.getItem() instanceof FishingRodItem;
        if (holdingRod != this.heldRod) {
            this.heldRod = holdingRod;
            this.throwFirstClock.update();
        }

        FishingHook hook = this.findHook(player, level);
        this.trackedHook = hook;
        this.updateWaitingState(hook);
        this.updateTimer(level, hook, cfg);

        boolean soundCatch = pendingCatch;
        pendingCatch = false;

        if (cfg.autoCatch && soundCatch) {
            this.doCatch(cfg, hook, "sound");
        }

        if (cfg.autoCatch && cfg.useBiteCheck && hook != null
                && ((FishingHookAccessor) hook).juiceaddons$isBiting()) {
            this.doCatch(cfg, hook, "bite");
        }

        if (cfg.autoCatch && cfg.useFishTimerCheck
                && timerText != null && timerText.endsWith("!!!")) {
            this.doCatch(cfg, hook, "timer");
        }

        this.doThrow(cfg, hook);
    }

    private void updateWaitingState(FishingHook hook) {
        if (hook != null) {
            if (this.waiting == HookWaitingState.WAITING_JOIN) {
                this.waiting = null;
            }
        } else if (this.waiting == HookWaitingState.WAITING_DEAD) {
            this.waiting = null;
        }

        // Safety net: a failed use-item packet must not lock the state machine.
        if (this.waiting == HookWaitingState.WAITING_JOIN
                && this.catchClock.passed() > JOIN_TIMEOUT_MS) {
            this.waiting = null;
        }
        if (this.waiting == HookWaitingState.WAITING_DEAD
                && this.throwClock.passed() > DEAD_TIMEOUT_MS) {
            this.waiting = null;
        }
    }

    private FishingHook findHook(LocalPlayer player, ClientLevel level) {
        FishingHook hook = player.fishing;
        if (isUsable(hook)) {
            return hook;
        }

        // Usually Player#fishing is enough. During the first ticks after a
        // throw the field can lag behind the entity add packet, so scan
        // occasionally while we are explicitly waiting for a hook to appear.
        if (this.waiting != HookWaitingState.WAITING_JOIN || (this.scanTicker++ & 3) != 0) {
            return null;
        }

        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof FishingHook candidate
                    && isUsable(candidate)
                    && candidate.getPlayerOwner() == player) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isUsable(FishingHook hook) {
        return hook != null && hook.isAlive() && !hook.isRemoved();
    }

    private void updateTimer(ClientLevel level, FishingHook hook, Fishing cfg) {
        if (!cfg.useFishTimerCheck && !cfg.showFishTimerHud) {
            this.clearTimer();
            return;
        }
        if (hook == null) {
            this.clearTimer();
            return;
        }

        if (this.timer != null
                && (this.timer.level() != level || this.timer.isRemoved() || !this.timer.isAlive())) {
            this.timer = null;
        }
        if (this.timer != null && !isTimerName(timerName(this.timer))) {
            this.timer = null;
        }

        if (this.timer == null) {
            if (this.timerScanCooldown > 0) {
                --this.timerScanCooldown;
                timerText = null;
                return;
            }
            this.timerScanCooldown = 5;
            this.timer = this.scanTimer(level, hook.position());
        }

        timerText = this.timer == null ? null : timerName(this.timer);
    }

    private ArmorStand scanTimer(ClientLevel level, Vec3 center) {
        ArmorStand best = null;
        double bestDistance = TIMER_SCAN_RADIUS * TIMER_SCAN_RADIUS;

        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof ArmorStand stand) || stand.isRemoved() || !stand.isAlive()) {
                continue;
            }

            String text = timerName(stand);
            if (!isTimerName(text)) {
                continue;
            }

            double distance = stand.distanceToSqr(center);
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = stand;
            }
        }

        return best;
    }

    private static String timerName(Entity entity) {
        Component name = entity.getCustomName();
        return name == null ? "" : ChatFormatting.stripFormatting(name.getString()).trim();
    }

    private static boolean isTimerName(String text) {
        return text.endsWith("!!!") || TIMER_PATTERN.matcher(text).matches();
    }

    private void clearTimer() {
        this.timer = null;
        this.timerScanCooldown = 0;
        timerText = null;
    }

    private void handleSound(ClientboundSoundPacket packet) {
        Fishing cfg = JuiceConfig.get().fishing;
        if (!this.isEnabled() || !cfg.autoCatch) {
            return;
        }

        Identifier id = packet.getSound().value().location();
        String path = id.getPath();

        if (cfg.useNoteSoundCheck
                && isNotePling(path)
                && almostOne(packet.getPitch())
                && almostOne(packet.getVolume())) {
            this.markSoundCandidate("note");
            return;
        }

        if (cfg.useBiteCheck
                && "entity.fishing_bobber.splash".equals(path)
                && this.nearHook(packet.getX(), packet.getY(), packet.getZ(), 4.0D)) {
            this.markSoundCandidate("bobber splash");
            return;
        }

        if (cfg.useSwimSoundCheck
                && isPlayerSplash(path)
                && this.nearHook(packet.getX(), packet.getY(), packet.getZ(), cfg.expandSwimSoundCheckRange)) {
            this.markSoundCandidate("player splash");
        }
    }

    private void markSoundCandidate(String reason) {
        pendingCatch = true;
        if (JuiceConfig.get().fishing.verbose) {
            JuiceAddons.LOGGER.info("[AutoFish] sound candidate: {}", reason);
        }
    }

    private static boolean isNotePling(String path) {
        return "block.note_block.pling".equals(path)
                || "note.pling".equals(path)
                || path.endsWith(".note.pling");
    }

    private static boolean isPlayerSplash(String path) {
        return "entity.player.splash".equals(path)
                || "entity.player.splash.high_speed".equals(path);
    }

    private static boolean almostOne(float value) {
        return Math.abs(value - 1.0F) < 1.0E-3F;
    }

    private boolean nearHook(double x, double y, double z, double range) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }

        FishingHook hook = player.fishing;
        if (!isUsable(hook)) {
            hook = this.trackedHook;
        }
        if (!isUsable(hook)) {
            return false;
        }

        return Math.abs(x - hook.getX()) <= range
                && Math.abs(y - hook.getY()) <= range
                && Math.abs(z - hook.getZ()) <= range;
    }

    private void doCatch(Fishing cfg, FishingHook hook, String reason) {
        if (!cfg.autoCatch
                || manualUseThisTick
                || !this.heldRod
                || hook == null
                || this.waiting != null
                || !this.catchClock.ended(cfg.autoCatchDelay)) {
            return;
        }

        if (cfg.verbose) {
            JuiceAddons.LOGGER.info("[AutoFish] catch ({})", reason);
        }

        this.rightClick();
        this.waiting = HookWaitingState.WAITING_DEAD;
        this.throwClock.update();
    }

    private void doThrow(Fishing cfg, FishingHook hook) {
        if (!cfg.autoThrow
                || manualUseThisTick
                || !this.heldRod
                || this.waiting == HookWaitingState.WAITING_JOIN
                || (hook != null && !(cfg.doNotWaitHookDead
                        && this.waiting == HookWaitingState.WAITING_DEAD))
                || !this.throwClock.ended(cfg.autoThrowDelay)
                || !this.throwFirstClock.ended(cfg.autoThrowFirstDelay)) {
            return;
        }

        if (cfg.verbose) {
            JuiceAddons.LOGGER.info("[AutoFish] throw");
        }

        this.rightClick();
        this.waiting = HookWaitingState.WAITING_JOIN;
        this.catchClock.update();
    }

    private void rightClick() {
        manualUseThisTick = true;
        ((MinecraftAccessor) this.mc()).juiceaddons$startUseItem();
    }

    private void clearRuntime() {
        this.waiting = null;
        this.timer = null;
        this.timerScanCooldown = 0;
        this.heldRod = false;
        this.trackedHook = null;
        this.pausedByContainer = false;
        timerText = null;
        pendingCatch = false;
    }

    private enum HookWaitingState {
        WAITING_JOIN,
        WAITING_DEAD
    }
}
