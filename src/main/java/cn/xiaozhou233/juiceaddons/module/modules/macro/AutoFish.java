package cn.xiaozhou233.juiceaddons.module.modules.macro;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.mixin.FishingHookAccessor;
import cn.xiaozhou233.juiceaddons.mixin.MinecraftAccessor;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.module.setting.NumberSetting;
import cn.xiaozhou233.juiceaddons.network.listener.AntiCheckTrigger;
import cn.xiaozhou233.juiceaddons.util.Clock;
import cn.xiaozhou233.juiceaddons.ui.hud.FishTimerHud;
import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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
    private static final double DUST_RANGE = 1.0D;
    private static final long DUST_OBSERVATION_GAP_MS = 50L;
    private static final long DUST_RESET_MS = 3000L;
    private static final int DUST_MIN_OBSERVATIONS = 2;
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
    private long dustFirstSeenAt;
    private long dustLastSeenAt;
    private long dustLastObservedAt;
    private int dustObservations;
    private boolean dustRethrowTriggered;
    private boolean rethrowPending;
    private Entity hookedEntity;
    private long hookedEntitySince;

    private final BooleanSetting autoDisabled = addSetting(new BooleanSetting("autoDisabled",
            "Auto Disabled", "Disable the module when world change.", "Settings", true));
    private final BooleanSetting autoThrow = addSetting(new BooleanSetting("autoThrow",
            "Auto Throw", "Throw the rod again after a catch (or when no hook is out).", "Throw", true));
    private final NumberSetting autoThrowDelay = addSetting(NumberSetting.integer("autoThrowDelay",
            "Auto Throw Delay (ms)", "Minimum time between a catch and the next throw.", "Throw", 100, 0, 60000));
    private final NumberSetting autoThrowFirstDelay = addSetting(NumberSetting.integer("autoThrowFirstDelay",
            "Auto Throw First Delay (ms)", "Delay after switching to a fishing rod before the first throw.", "Throw", 500, 0, 60000));
    private final BooleanSetting doNotWaitHookDead = addSetting(new BooleanSetting("doNotWaitHookDead",
            "Do Not Wait Hook Dead", "Throw immediately instead of waiting for the old bobber to disappear.", "Throw", false));
    private final BooleanSetting dustRethrow = addSetting(new BooleanSetting("dustRethrow",
            "Dust Rethrow", "Re-throw when a dust particle stays near the hook.", "Throw", false));
    private final NumberSetting dustRethrowDelay = addSetting(NumberSetting.integer("dustRethrowDelay",
            "Dust Rethrow Delay (ms)", "How long the dust particle must stay near the hook before re-throwing.",
            "Throw", 5000, 100, 60000));
    private final BooleanSetting entityRethrow = addSetting(new BooleanSetting("entityRethrow",
            "Entity Rethrow", "Re-throw when the hook is attached to a living entity.", "Throw", false));
    private final NumberSetting entityRethrowDelay = addSetting(NumberSetting.integer("entityRethrowDelay",
            "Entity Rethrow Delay (ms)", "How long the hook must stay attached to an entity before re-throwing.",
            "Throw", 3000, 0, 60000));

    private final BooleanSetting autoCatch = addSetting(new BooleanSetting("autoCatch",
            "Auto Catch", "Retrieve the rod automatically when a fish bites.", "Catch", true));
    private final NumberSetting autoCatchDelay = addSetting(NumberSetting.integer("autoCatchDelay",
            "Auto Catch Delay (ms)", "Minimum time between a throw and the next catch.", "Catch", 0, 0, 60000));
    private final BooleanSetting useBiteCheck = addSetting(new BooleanSetting("useBiteCheck",
            "Use Bobber Bite Check", "Use the vanilla bobber bite state (FishingHook.DATA_BITING).", "Catch", true));
    private final BooleanSetting useNoteSoundCheck = addSetting(new BooleanSetting("useNoteSoundCheck",
            "Use Note Sound Check", "SkyBlock 'Fishing Sound': note block pling at 100% volume and pitch.", "Catch", true));
    private final BooleanSetting useSwimSoundCheck = addSetting(new BooleanSetting("useSwimSoundCheck",
            "Use Player Swim Sound Check", "Treat a player splash very close to the bobber as a bite.", "Catch", false));
    private final NumberSetting expandSwimSoundCheckRange = addSetting(new NumberSetting("expandSwimSoundCheckRange",
            "Expand Swim Sound Check Range", "How far a splash may be from the bobber and still count.",
            "Catch", 0.01D, 0.0D, 4.0D, 0.01D, false));
    private final BooleanSetting useFishTimerCheck = addSetting(new BooleanSetting("useFishTimerCheck",
            "Use Fish Timer Check", "SkyBlock 'Fishing Timer': catch when the hologram above the bobber shows '!!!'.", "Catch", true));

    private final BooleanSetting showFishTimerHud = addSetting(new BooleanSetting("showFishTimerHud",
            "Show Fish Timer HUD", "Show the value of the SkyBlock fishing timer on screen.", "HUD / Debug", true));
    private final BooleanSetting verbose = addSetting(new BooleanSetting("verbose",
            "Verbose", "Log every throw, catch and detected sound to the game log.", "HUD / Debug", false));

    private final BooleanSetting antiCheckEnabled = addSetting(new BooleanSetting("antiCheckEnabled",
            "Enabled", "Master switch for AntiCheck packet detection.", "AntiCheck", true));
    private final BooleanSetting heldSlotSet = addSetting(new BooleanSetting("heldSlotSet",
            "Held Slot Set", "Disable when the server sets the held slot while holding a fishing rod.",
            "AntiCheck", true));
    private final BooleanSetting lookAtSet = addSetting(new BooleanSetting("lookAtSet",
            "Look At Set", "Disable when the server forces a look-at rotation while holding a fishing rod.",
            "AntiCheck", true));
    private final BooleanSetting rotationSet = addSetting(new BooleanSetting("rotationSet",
            "Rotation Set", "Disable when the server sets the player rotation while holding a fishing rod.",
            "AntiCheck", true));
    private final BooleanSetting onTeleport = addSetting(new BooleanSetting("onTeleport",
            "On Teleport", "Disable when the server teleports the player while holding a fishing rod.",
            "AntiCheck", true));

    public AutoFish() {
        super("Auto Fish", "Automatically throws and retrieves the fishing rod.", ModuleCategory.MACRO, false);
        instance = this;

        ClientTickEvents.START_CLIENT_TICK.register(client -> manualUseThisTick = false);
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register(((client, level) -> {
            if(isEnabled() && autoDisabled.get()) {
                if (client.player != null) {
                    client.player.sendSystemMessage(Component.literal(
                                    Prefix.PREFIX + Lang.tr("msg.autofish.world_change",
                                            "[AutoFish] World Change! Disabled AutoFish."))
                            .withStyle(ChatFormatting.RED));
                }
                setEnabled(false);
            }
        }));

        this.showFishTimerHud.onChange(value -> FishTimerHud.sync(value));
        FishTimerHud.sync(this.showFishTimerHud.get());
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
                        Prefix.PREFIX + Lang.tr(enabled ? "msg.autofish.enabled" : "msg.autofish.disabled",
                                enabled ? "[AutoFish] Enabled" : "[AutoFish] Disabled"))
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

    /** Called by the network listeners when a server correction packet arrives. */
    public static void onAntiCheck(AntiCheckTrigger trigger) {
        AutoFish module = instance;
        if (module == null) {
            return;
        }

        try {
            module.handleAntiCheck(trigger);
        } catch (RuntimeException exception) {
            JuiceAddons.LOGGER.error("[AutoFish] failed to handle AntiCheck packet", exception);
        }
    }

    private void handleAntiCheck(AntiCheckTrigger trigger) {
        if (!this.isEnabled() || !this.antiCheckEnabled.get()) {
            return;
        }

        boolean triggerEnabled = switch (trigger) {
            case HELD_SLOT -> this.heldSlotSet.get();
            case LOOK_AT -> this.lookAtSet.get();
            case ROTATION -> this.rotationSet.get();
            case TELEPORT -> this.onTeleport.get();
        };
        if (!triggerEnabled) {
            return;
        }

        LocalPlayer player = this.mc().player;
        if (player == null || !(player.getMainHandItem().getItem() instanceof FishingRodItem)) {
            return;
        }

        JuiceAddons.LOGGER.info("[AutoFish] AntiCheck triggered by {}", trigger);
        Component message = Component.literal(Prefix.PREFIX
                        + Lang.tr("msg.autofish.anti_check",
                        "[AutoFish] AntiCheck detected — AutoFish has been disabled to avoid "
                                + "server checks. If this is a false positive, please report it."))
                .withStyle(ChatFormatting.RED);
        for (int i = 0; i < 5; i++) {
            player.sendSystemMessage(message);
            player.sendSystemMessage(Component.literal(trigger.name()).withStyle(ChatFormatting.GREEN));
        }
        this.setEnabled(false);
    }

    /** Called by the {@code ClientLevelMixin} particle hook. */
    public static void onParticle(ParticleOptions particle, double x, double y, double z) {
        AutoFish module = instance;
        if (module == null || !module.isEnabled() || !module.dustRethrow.get()) {
            return;
        }
        if (particle.getType() != ParticleTypes.DUST) {
            return;
        }

        try {
            module.handleDustParticle(x, y, z);
        } catch (RuntimeException exception) {
            JuiceAddons.LOGGER.error("[AutoFish] failed to inspect dust particle", exception);
        }
    }

    private void handleDustParticle(double x, double y, double z) {
        FishingHook hook = this.trackedHook;
        if (!isUsable(hook)) {
            LocalPlayer player = this.mc().player;
            hook = player == null ? null : player.fishing;
        }
        if (!isUsable(hook)) {
            return;
        }

        if (Math.abs(x - hook.getX()) > DUST_RANGE
                || Math.abs(y - hook.getY()) > DUST_RANGE
                || Math.abs(z - hook.getZ()) > DUST_RANGE) {
            return;
        }

        long now = Util.getMillis();
        if (this.dustFirstSeenAt == 0L) {
            this.dustFirstSeenAt = now;
        }
        // Count separate appearances instead of every particle in one burst.
        if (now - this.dustLastObservedAt >= DUST_OBSERVATION_GAP_MS) {
            this.dustObservations++;
            this.dustLastObservedAt = now;
        }
        this.dustLastSeenAt = now;
    }

    /**
     * Retrieves the rod when the dust particle has been near the hook for long
     * enough. The normal throw path then casts again once the old bobber is gone.
     */
    private boolean handleDustRethrow(FishingHook hook, long now) {
        if (!this.dustRethrow.get() || this.dustRethrowTriggered) {
            return false;
        }
        if (hook == null || !this.heldRod || this.waiting != null || manualUseThisTick) {
            return false;
        }
        if (this.dustFirstSeenAt == 0L) {
            return false;
        }

        if (now - this.dustLastSeenAt > DUST_RESET_MS) {
            this.resetDust();
            return false;
        }

        if (this.dustObservations < DUST_MIN_OBSERVATIONS) {
            return false;
        }

        if (now - this.dustFirstSeenAt < Math.round(this.dustRethrowDelay.get())) {
            return false;
        }

        this.resetDust();
        this.dustRethrowTriggered = true;
        this.startRethrow("dust");
        return true;
    }

    /** Retrieves the rod when the bobber has been attached to a living entity long enough. */
    private boolean handleEntityRethrow(FishingHook hook, LocalPlayer player, long now) {
        if (!this.entityRethrow.get()) {
            this.resetEntityRethrow();
            return false;
        }
        if (hook == null || !this.heldRod) {
            this.resetEntityRethrow();
            return false;
        }
        if (this.waiting != null || manualUseThisTick) {
            return false;
        }

        Entity hooked = hook.getHookedIn();
        if (!(hooked instanceof LivingEntity)
                || hooked instanceof ArmorStand
                || hooked == player
                || hooked.isRemoved()) {
            this.resetEntityRethrow();
            return false;
        }

        if (hooked != this.hookedEntity) {
            this.hookedEntity = hooked;
            this.hookedEntitySince = now;
        }

        if (now - this.hookedEntitySince < Math.round(this.entityRethrowDelay.get())) {
            return false;
        }

        this.resetEntityRethrow();
        this.resetDust();
        this.startRethrow("entity");
        return true;
    }

    private void resetEntityRethrow() {
        this.hookedEntity = null;
        this.hookedEntitySince = 0L;
    }

    private void startRethrow(String reason) {
        this.rethrowPending = true;

        if (this.verbose.get()) {
            JuiceAddons.LOGGER.info("[AutoFish] rethrow ({})", reason);
        }

        this.rightClick();
        this.waiting = HookWaitingState.WAITING_DEAD;
        this.throwClock.update();
    }

    private void resetDust() {
        this.dustFirstSeenAt = 0L;
        this.dustLastSeenAt = 0L;
        this.dustLastObservedAt = 0L;
        this.dustObservations = 0;
        this.dustRethrowTriggered = false;
    }

    @Override
    public void tick() {
        Minecraft minecraft = this.mc();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;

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

        if (!this.dustRethrow.get()) {
            this.resetDust();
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
                player.sendSystemMessage(Component.literal(Prefix.PREFIX
                                + Lang.tr("msg.autofish.paused", "[AutoFish] Paused - container screen open"))
                        .withStyle(ChatFormatting.YELLOW));
            }
            return;
        }

        if (this.pausedByContainer) {
            this.pausedByContainer = false;
            player.sendSystemMessage(Component.literal(Prefix.PREFIX
                            + Lang.tr("msg.autofish.resumed", "[AutoFish] Resumed"))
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
        this.updateTimer(level, hook);

        boolean soundCatch = pendingCatch;
        pendingCatch = false;

        if (this.autoCatch.get() && soundCatch) {
            this.doCatch(hook, "sound");
        }

        if (this.autoCatch.get() && this.useBiteCheck.get() && hook != null
                && ((FishingHookAccessor) hook).juiceaddons$isBiting()) {
            this.doCatch(hook, "bite");
        }

        if (this.autoCatch.get() && this.useFishTimerCheck.get()
                && timerText != null && timerText.endsWith("!!!")) {
            this.doCatch(hook, "timer");
        }

        long now = Util.getMillis();
        if (this.handleEntityRethrow(hook, player, now)) {
            return;
        }

        if (this.handleDustRethrow(hook, now)) {
            return;
        }

        this.doThrow(hook);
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

    private void updateTimer(ClientLevel level, FishingHook hook) {
        if (!this.useFishTimerCheck.get() && !this.showFishTimerHud.get()) {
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
        if (!this.isEnabled() || !this.autoCatch.get()) {
            return;
        }

        Identifier id = packet.getSound().value().location();
        String path = id.getPath();

        if (this.useNoteSoundCheck.get()
                && isNotePling(path)
                && almostOne(packet.getPitch())
                && almostOne(packet.getVolume())) {
            this.markSoundCandidate("note");
            return;
        }

        if (this.useBiteCheck.get()
                && "entity.fishing_bobber.splash".equals(path)
                && this.nearHook(packet.getX(), packet.getY(), packet.getZ(), 4.0D)) {
            this.markSoundCandidate("bobber splash");
            return;
        }

        if (this.useSwimSoundCheck.get()
                && isPlayerSplash(path)
                && this.nearHook(packet.getX(), packet.getY(), packet.getZ(),
                this.expandSwimSoundCheckRange.get())) {
            this.markSoundCandidate("player splash");
        }
    }

    private void markSoundCandidate(String reason) {
        pendingCatch = true;
        if (this.verbose.get()) {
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

    private void doCatch(FishingHook hook, String reason) {
        if (!this.autoCatch.get()
                || manualUseThisTick
                || !this.heldRod
                || hook == null
                || this.waiting != null
                || !this.catchClock.ended(Math.round(this.autoCatchDelay.get()))) {
            return;
        }

        if (this.verbose.get()) {
            JuiceAddons.LOGGER.info("[AutoFish] catch ({})", reason);
        }

        this.rightClick();
        this.waiting = HookWaitingState.WAITING_DEAD;
        this.throwClock.update();
        this.resetDust();
        this.resetEntityRethrow();
    }

    private void doThrow(FishingHook hook) {
        if ((!this.autoThrow.get() && !this.rethrowPending)
                || manualUseThisTick
                || !this.heldRod
                || this.waiting == HookWaitingState.WAITING_JOIN
                || (hook != null && !(this.doNotWaitHookDead.get()
                        && this.waiting == HookWaitingState.WAITING_DEAD))
                || !this.throwClock.ended(Math.round(this.autoThrowDelay.get()))
                || !this.throwFirstClock.ended(Math.round(this.autoThrowFirstDelay.get()))) {
            return;
        }

        if (this.verbose.get()) {
            JuiceAddons.LOGGER.info("[AutoFish] throw");
        }

        this.rightClick();
        this.waiting = HookWaitingState.WAITING_JOIN;
        this.catchClock.update();
        this.rethrowPending = false;
        this.resetDust();
        this.resetEntityRethrow();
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
        this.rethrowPending = false;
        this.resetDust();
        this.resetEntityRethrow();
        timerText = null;
        pendingCatch = false;
    }

    private enum HookWaitingState {
        WAITING_JOIN,
        WAITING_DEAD
    }
}
