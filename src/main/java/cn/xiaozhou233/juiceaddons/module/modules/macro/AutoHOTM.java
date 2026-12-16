package cn.xiaozhou233.juiceaddons.module.modules.macro;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.mixin.KeyMappingAccessor;
import cn.xiaozhou233.juiceaddons.mixin.MinecraftAccessor;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.ModuleManager;
import cn.xiaozhou233.juiceaddons.module.modules.debug.AutoWalk;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.module.setting.EnumDisplayName;
import cn.xiaozhou233.juiceaddons.network.listener.AntiCheckTrigger;
import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import cn.xiaozhou233.juiceaddons.util.RotationManager;
import cn.xiaozhou233.juiceaddons.util.RotationUtils;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import lombok.Getter;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Clicks the NPC of an HOTM area after walking to the area's standing spot.
 *
 * <p>This module exposes the route as an API instead of a setting: other modules call {@link
 * #start(Location)} with one of the {@link Location} constants. The module then paths to the
 * location's {@code P} block through {@link AutoWalk}, stops AutoWalk on arrival and left-clicks the
 * player NPC standing on the location's {@code Player} block up to three times, until a container
 * screen opens. Clicks go through the same {@link KeyMapping} entry point the mouse handler uses, so
 * vanilla runs its own attack logic instead of the module building packets by hand.
 *
 * <p>The {@code Auto Path} switch reads the tab list commissions, selects a supported commission
 * and paths to a random mining point of its area. Area commissions use the area from their name;
 * generic commissions use the nearest area. Points with another player within two blocks are
 * skipped. On arrival Nuker is enabled with the Mithril + Titanium block type.
 */
@Environment(EnvType.CLIENT)
public class AutoHOTM extends Module {
  /** Minimum delay before re-aiming when the crosshair did not land on the NPC. */
  private static final long REAIM_COOLDOWN_MS = 300L;

  /** Delay between two simulated clicks. */
  private static final long CLICK_INTERVAL_MS = 1500L;

  /** Maximum number of clicks per run. */
  private static final int MAX_CLICKS = 3;

  /** Tab list line that starts the commission section. */
  private static final String COMMISSIONS_HEADER = "Commissions:";

  /** Number of commission lines below the header. */
  private static final int COMMISSION_SLOTS = 3;

  /** Placeholder for the area name of an area commission, e.g. {@code Cliffside Veins Mithril}. */
  private static final String AREA_PREFIX = "[Area] ";

  /** Matches the vanilla tab list: tab order first, then spectators, then name. */
  private static final Comparator<PlayerInfo> TAB_LIST_ORDER =
      Comparator.<PlayerInfo>comparingInt(info -> -info.getTabListOrder())
          .thenComparingInt(info -> info.getGameMode() == GameType.SPECTATOR ? 1 : 0)
          .thenComparing(info -> info.getProfile().name(), String::compareToIgnoreCase);

  /**
   * Known commission names. Area commissions are named {@code <area> <ore>} in the tab list, so
   * only the ore part is matched and the longest template wins: "Mithril Miner" beats "[Area]
   * Mithril", and "Lucky Raffle" beats "Raffle".
   */
  private static final List<String> COMMISSION_TEMPLATES =
      List.of(
          "Glacite Walker Slayer",
          "Goblin Slayer",
          "Mithril Miner",
          "[Area] Mithril",
          "Titanium Miner",
          "[Area] Titanium",
          "Treasure Hoarder Puncher",
          "Goblin Raid",
          "Goblin Raid Slayer",
          "Golden Goblin Slayer",
          "Raffle",
          "Lucky Raffle",
          "Star Sentry Puncher",
          "2x Mithril Powder Collector");

  /** Radius around a mining point that counts as occupied by another player. */
  private static final double PLAYER_CHECK_RADIUS = 2.0D;

  /** Distance from the target at which the occupancy check starts. */
  private static final double APPROACH_DISTANCE = 3.0D;

  /** How often to retry reading the tab list while no commission is visible. */
  private static final long COMMISSION_RETRY_MS = 1000L;

  /** How often to poll the tab list for a DONE commission. */
  private static final long COMPLETION_CHECK_MS = 500L;

  /** Chat text of a completed commission. */
  private static final String COMMISSION_COMPLETE_MESSAGE = "Commission Complete!";

  /** Chat text that tells the player to visit the King. */
  private static final String COMMISSION_CLAIM_MESSAGE = "Visit the King to claim your rewards!";

  /** Slots at the end of every container menu that belong to the player inventory. */
  private static final int PLAYER_INVENTORY_SLOTS = 36;

  /** Maximum clicks on one reward slot before it is skipped. */
  private static final int MAX_CLAIM_ATTEMPTS = 3;

  /** Minimum and maximum random delay before each reward click. */
  private static final long CLAIM_MIN_DELAY_MS = 1000L;

  private static final long CLAIM_MAX_DELAY_MS = 3000L;

  /** Time to wait after a click before scanning the container again. */
  private static final long CLAIM_RESCAN_MS = 500L;

  /** Safety cap for one reward menu, so a stuck click cannot keep the menu open forever. */
  private static final long CLAIM_TIMEOUT_MS = 30000L;

  /** Minimum and maximum random delay before closing the reward menu. */
  private static final long CLAIM_CLOSE_MIN_DELAY_MS = 2000L;

  private static final long CLAIM_CLOSE_MAX_DELAY_MS = 5000L;

  /** Delay before scanning the tab list again after a reward menu is closed. */
  private static final long CLAIM_TAB_SCAN_DELAY_MS = 3000L;

  /** Tooltip line that marks a claimable reward. */
  private static final String CLAIM_TOOLTIP = "COMPLETED";

  private static AutoHOTM instance;

  private State state = State.IDLE;
  private Location location;
  private AbstractClientPlayer target;
  private int clicks;
  private boolean clickQueued;
  private long lastClickAt;
  private long lastAimAt;

  private final BooleanSetting autoPath =
      addSetting(
          new BooleanSetting(
              "autoPath",
              "Auto Path",
              "Read the tab list commissions and path to a mining point when enabled.",
              "Settings",
              false));

  private final BooleanSetting antiCheckEnabled =
      addSetting(
          new BooleanSetting(
              "antiCheckEnabled",
              "Enabled",
              "Master switch for AntiCheck packet detection.",
              "AntiCheck",
              true));

  private final BooleanSetting heldSlotSet =
      addSetting(
          new BooleanSetting(
              "heldSlotSet",
              "Held Slot Set",
              "Disable when the server sets the held slot while AutoHOTM is active.",
              "AntiCheck",
              true));

  private final BooleanSetting lookAtSet =
      addSetting(
          new BooleanSetting(
              "lookAtSet",
              "Look At Set",
              "Disable when the server forces a look-at rotation while AutoHOTM is active.",
              "AntiCheck",
              true));

  private final BooleanSetting rotationSet =
      addSetting(
          new BooleanSetting(
              "rotationSet",
              "Rotation Set",
              "Disable when the server sets the player rotation while AutoHOTM is active.",
              "AntiCheck",
              true));

  private final BooleanSetting onTeleport =
      addSetting(
          new BooleanSetting(
              "onTeleport",
              "On Teleport",
              "Disable when the server teleports the player while AutoHOTM is active.",
              "AntiCheck",
              true));

  private boolean pathActive;
  private boolean pathBlocked;
  private boolean nukerOwned;
  private boolean completionPending;
  private boolean completionRoute;
  private String pendingCompletionName;
  private final Set<String> handledCompletions = new HashSet<>();
  private long nextCommissionReadAt;
  private long nextCompletionCheckAt;
  private long tabScanBlockedUntil;
  private int claimContainerId = -1;
  private long claimStartedAt;
  private long claimCloseAt;
  private boolean claimClaimedAny;
  private long claimClickAt;
  private long claimRescanAt;
  private int claimSlotIndex = -1;
  private int claimAttempts;
  private ItemStack claimLastStack = ItemStack.EMPTY;
  private final Set<Integer> claimSkippedSlots = new HashSet<>();
  private Location miningArea;
  private BlockPos miningTarget;
  private final Set<BlockPos> triedMiningPoints = new HashSet<>();

  public AutoHOTM() {
    super(
        "AutoHOTM",
        "HOTM helper: paths to mining points and clicks area NPCs.",
        ModuleCategory.MACRO,
        false);

    instance = this;
    this.autoPath.onChange(this::onAutoPathChanged);
    ClientReceiveMessageEvents.GAME.register(AutoHOTM::onGameMessage);
  }

  public static AutoHOTM get() {
    return instance;
  }

  /** Called by {@link ClientReceiveMessageEvents#GAME} for chat and action bar messages. */
  public static void onGameMessage(Component message, boolean overlay) {
    AutoHOTM module = instance;
    if (module == null) {
      return;
    }

    try {
      module.handleGameMessage(message);
    } catch (RuntimeException exception) {
      JuiceAddons.LOGGER.error("[AutoHOTM] failed to inspect chat message", exception);
    }
  }

  private void handleGameMessage(Component message) {
    if (!this.isEnabled() || !this.autoPath.get()) {
      return;
    }

    String text = ChatFormatting.stripFormatting(message.getString());
    if (!text.contains(COMMISSION_COMPLETE_MESSAGE)
        || !text.contains(COMMISSION_CLAIM_MESSAGE)) {
      return;
    }

    int end = text.indexOf(COMMISSION_COMPLETE_MESSAGE);
    String name = end > 0 ? text.substring(0, end).trim() : "";

    if (!name.isEmpty() && this.handledCompletions.contains(name)) {
      return;
    }

    this.pendingCompletionName = name;
    this.completionPending = true;
  }

  /** Called by the network listeners when a server correction packet arrives. */
  public static void onAntiCheck(AntiCheckTrigger trigger) {
    AutoHOTM module = instance;
    if (module == null) {
      return;
    }

    try {
      module.handleAntiCheck(trigger);
    } catch (RuntimeException exception) {
      JuiceAddons.LOGGER.error("[AutoHOTM] failed to handle AntiCheck packet", exception);
    }
  }

  private void handleAntiCheck(AntiCheckTrigger trigger) {
    if (!this.isEnabled() || !this.antiCheckEnabled.get()) {
      return;
    }

    // Drop stale ownership when Nuker was disabled elsewhere, for example by
    // its own world-change guard.
    boolean ownsNuker = this.nukerOwned;
    if (ownsNuker) {
      Nuker nuker = ModuleManager.getModule(Nuker.class);
      if (nuker == null || !nuker.isEnabled()) {
        this.nukerOwned = false;
        ownsNuker = false;
      }
    }

    // Only react while AutoHOTM is actually doing something; an idle module
    // waiting for commissions must not be disabled by unrelated packets.
    if (!this.isRunning() && !ownsNuker) {
      return;
    }

    boolean triggerEnabled =
        switch (trigger) {
          case HELD_SLOT -> this.heldSlotSet.get();
          case LOOK_AT -> this.lookAtSet.get();
          case ROTATION -> this.rotationSet.get();
          case TELEPORT -> this.onTeleport.get();
        };
    if (!triggerEnabled) {
      return;
    }

    LocalPlayer player = this.mc().player;
    if (player == null) {
      return;
    }

    JuiceAddons.LOGGER.info("[AutoHOTM] AntiCheck triggered by {}", trigger);
    Component message =
        Component.literal(
                Prefix.PREFIX
                    + Lang.tr(
                        "msg.autohotm.anti_check",
                        "[AutoHOTM] AntiCheck detected — AutoHOTM has been disabled to avoid "
                            + "server checks. If this is a false positive, please report it."))
            .withStyle(ChatFormatting.RED);
    for (int i = 0; i < 5; i++) {
      player.sendSystemMessage(message);
      player.sendSystemMessage(Component.literal(trigger.name()).withStyle(ChatFormatting.GREEN));
    }
    this.setEnabled(false);
  }

  /**
   * Starts the route for {@code location}, enabling the module if needed. Must be called on the
   * client thread.
   *
   * @return false when there is no world or pathfinding is unavailable, so nothing was started
   */
  public boolean start(Location location) {
    return this.start(location, false);
  }

  private boolean start(Location location, boolean completionRoute) {
    Minecraft minecraft = this.mc();
    AutoWalk autoWalk = AutoWalk.get();

    if (location == null || minecraft.player == null || autoWalk == null) {
      return false;
    }

    this.cancelMiningRun();
    this.abort();
    this.completionRoute = completionRoute;
    this.location = location;
    this.target = null;
    this.clicks = 0;
    this.clickQueued = false;
    this.lastClickAt = 0L;
    this.lastAimAt = 0L;
    this.state = State.WALKING;

    if (!this.isEnabled()) {
      this.setEnabled(true);
    }

    autoWalk.start(location.walkPos());
    return true;
  }

  /** Cancels the current route without sending a failure message. */
  public void cancel() {
    this.cancelMiningRun();
    this.pathBlocked = this.autoPath.get();
    this.abort();
  }

  public boolean isRunning() {
    return this.state == State.WALKING
        || this.state == State.CLICKING
        || this.state == State.MINING_WALKING
        || this.state == State.CLAIMING;
  }

  public State status() {
    return this.state;
  }

  /** The route that is running, finished or failed, or null before the first start. */
  public Location getLocation() {
    return this.miningArea != null ? this.miningArea : this.location;
  }

  /** Reads the three commission slots below the tab list's {@code Commissions:} header. */
  public static List<Commission> readCommissions() {
    Minecraft minecraft = Minecraft.getInstance();
    ClientPacketListener connection = minecraft.getConnection();

    if (connection == null) {
      return List.of();
    }

    List<PlayerInfo> players = new ArrayList<>(connection.getListedOnlinePlayers());
    players.sort(TAB_LIST_ORDER);

    List<String> displayNames = new ArrayList<>(players.size());
    for (PlayerInfo info : players) {
      Component displayName = info.getTabListDisplayName();
      displayNames.add(displayName == null ? "" : displayName.getString());
    }

    int header = -1;
    for (int index = 0; index < displayNames.size(); index++) {
      if (displayNames.get(index).contains(COMMISSIONS_HEADER)) {
        header = index;
        break;
      }
    }

    if (header < 0) {
      return List.of();
    }

    List<Commission> commissions = new ArrayList<>(COMMISSION_SLOTS);
    for (int index = header + 1;
        index < displayNames.size() && commissions.size() < COMMISSION_SLOTS;
        index++) {
      String displayName = displayNames.get(index);
      String name = cleanCommission(displayName);
      commissions.add(
          new Commission(name, matchCommission(name), isCommissionDone(displayName)));
    }

    return List.copyOf(commissions);
  }

  /** True when the progress suffix after the last colon is {@code DONE}. */
  private static boolean isCommissionDone(String displayName) {
    String text = displayName.trim();

    if (text.endsWith(")")) {
      text = text.substring(0, text.length() - 1).trim();
    }

    int progress = text.lastIndexOf(':');
    if (progress < 0) {
      return false;
    }

    return text.substring(progress + 1).trim().equals("DONE");
  }

  /** Picks the highest-priority commission that Nuker can mine, or null when none is supported. */
  public static Commission selectCommission(List<Commission> commissions) {
    for (CommissionType type : CommissionType.values()) {
      if (type == CommissionType.TREASURE_HOARDER_PUNCHER
          || type == CommissionType.GLACITE_WALKER_SLAYER) {
        continue;
      }

      for (Commission commission : commissions) {
        if (commission.done()) {
          continue;
        }

        if (type.template().equals(commission.template())) {
          return commission;
        }
      }
    }

    return null;
  }

  /** Strips the brackets and the progress suffix, e.g. {@code ( Lucky Raffle: 0%)}. */
  private static String cleanCommission(String displayName) {
    String name = displayName.trim();

    if (name.startsWith("(")) {
      name = name.substring(1).trim();
    }

    if (name.endsWith(")")) {
      name = name.substring(0, name.length() - 1).trim();
    }

    int progress = name.lastIndexOf(':');
    if (progress >= 0) {
      name = name.substring(0, progress).trim();
    }

    return name;
  }

  /** Returns the longest matching template, or null when the commission is unknown. */
  private static String matchCommission(String name) {
    String best = null;
    int bestLength = 0;

    for (String template : COMMISSION_TEMPLATES) {
      String keyword =
          template.startsWith(AREA_PREFIX)
              ? template.substring(AREA_PREFIX.length()).split(" ")[0]
              : template;

      if (keyword.length() > bestLength && name.contains(keyword)) {
        best = template;
        bestLength = keyword.length();
      }
    }

    return best;
  }

  /** Dispatches a selected commission to its branch. */
  public void runCommission(Commission commission) {
    CommissionType type = CommissionType.fromTemplate(commission.template());
    if (type == null) {
      return;
    }

    switch (type) {
      case AREA_MITHRIL -> this.runAreaMithril(commission);
      case AREA_TITANIUM -> this.runAreaTitanium(commission);
      case MITHRIL_MINER -> this.runMithrilMiner(commission);
      case TITANIUM_MINER -> this.runTitaniumMiner(commission);
      case TREASURE_HOARDER_PUNCHER -> this.runTreasureHoarderPuncher(commission);
      case GLACITE_WALKER_SLAYER -> this.runGlaciteWalkerSlayer(commission);
      case MITHRIL_POWDER_COLLECTOR -> this.runMithrilPowderCollector(commission);
    }
  }

  // Branch entry points. Every branch currently starts the same mining route; area commissions
  // resolve their area from the commission name, generic commissions pick a random enabled area.

  private void runAreaMithril(Commission commission) {
    this.startMining(commission);
  }

  private void runAreaTitanium(Commission commission) {
    this.startMining(commission);
  }

  private void runMithrilMiner(Commission commission) {
    this.startMining(commission);
  }

  private void runTitaniumMiner(Commission commission) {
    this.startMining(commission);
  }

  private void runTreasureHoarderPuncher(Commission commission) {
    this.startMining(commission);
  }

  private void runGlaciteWalkerSlayer(Commission commission) {
    this.startMining(commission);
  }

  private void runMithrilPowderCollector(Commission commission) {
    this.startMining(commission);
  }

  /** Starts a mining route for a commission selected from the tab list. */
  private void startMining(Commission commission) {
    Location area = this.resolveArea(commission);

    if (area == null) {
      this.pathBlocked = true;
      this.sendMessage(
          ChatFormatting.RED,
          "msg.autohotm.no_area",
          "[AutoHOTM] No enabled mining area for {}.",
          commission.name());
      return;
    }

    this.startMining(area);
  }

  /** Picks a free mining point in {@code area} and starts AutoWalk. */
  private void startMining(Location area) {
    if (this.mc().player == null || this.mc().level == null || area == null) {
      return;
    }

    this.miningArea = area;
    BlockPos point = this.pickMiningPoint(area);

    if (point == null) {
      this.pathBlocked = true;
      this.sendMessage(
          ChatFormatting.RED,
          "msg.autohotm.no_free_point",
          "[AutoHOTM] No free mining point in {}.",
          area.displayName());
      return;
    }

    AutoWalk autoWalk = AutoWalk.get();
    if (autoWalk == null) {
      this.pathBlocked = true;
      this.sendMessage(
          ChatFormatting.RED, "msg.autohotm.unavailable", "[AutoHOTM] AutoWalk is not available.");
      return;
    }

    this.abort();
    this.miningTarget = point;
    this.triedMiningPoints.clear();
    this.pathActive = true;
    this.pathBlocked = false;
    this.state = State.MINING_WALKING;

    if (!this.isEnabled()) {
      this.setEnabled(true);
    }

    autoWalk.start(point);

    JuiceAddons.LOGGER.info("AutoHOTM path -> {} ({})", area.displayName(), format(point));

    this.sendMessage(
        ChatFormatting.AQUA,
        "msg.autohotm.path_start",
        "[AutoHOTM] Heading to {} ({}).",
        area.displayName(),
        format(point));
  }

  /** Area commissions use their own area; generic commissions use the nearest area. */
  private Location resolveArea(Commission commission) {
    CommissionType type = CommissionType.fromTemplate(commission.template());

    if (type == null) {
      return null;
    }

    if (type == CommissionType.AREA_MITHRIL || type == CommissionType.AREA_TITANIUM) {
      for (Location area : Location.values()) {
        String name = area.displayName();
        if (commission.name().regionMatches(true, 0, name, 0, name.length())) {
          return area;
        }
      }

      return null;
    }

    return this.nearestArea();
  }

  /** Nearest area by the closest mining point to the player. */
  private Location nearestArea() {
    LocalPlayer player = this.mc().player;
    if (player == null) {
      return null;
    }

    Location best = null;
    double bestDistance = Double.MAX_VALUE;
    Vec3 position = player.position();

    for (Location area : Location.values()) {
      for (BlockPos point : area.miningPoints()) {
        double distance = position.distanceToSqr(Vec3.atBottomCenterOf(point));
        if (distance < bestDistance) {
          bestDistance = distance;
          best = area;
        }
      }
    }

    return best;
  }

  /** Random point in {@code area} that was not marked as occupied or unreachable. */
  private BlockPos pickMiningPoint(Location area) {
    List<BlockPos> candidates = new ArrayList<>();

    for (BlockPos point : area.miningPoints()) {
      if (!this.triedMiningPoints.contains(point)) {
        candidates.add(point);
      }
    }

    if (candidates.isEmpty()) {
      return null;
    }

    return candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
  }

  /** Starts a commission route when the Auto Path switch is on. */
  private void tickAutoPath() {
    if (!this.autoPath.get()) {
      if (this.pathActive || this.nukerOwned || this.completionRoute) {
        this.cancelMiningRun();
      }
      return;
    }

    if (this.pathActive || this.pathBlocked) {
      return;
    }

    if (this.state == State.WALKING
        || this.state == State.CLICKING
        || this.state == State.CLAIMING) {
      return;
    }

    long now = Util.getMillis();
    if (now < this.tabScanBlockedUntil) {
      return;
    }
    if (now < this.nextCommissionReadAt) {
      return;
    }
    this.nextCommissionReadAt = now + COMMISSION_RETRY_MS;

    List<Commission> commissions = readCommissions();
    if (commissions.isEmpty()) {
      return;
    }

    Commission selected = selectCommission(commissions);
    if (selected == null) {
      this.pathBlocked = true;
      this.outputNoCommission();
      return;
    }

    this.runCommission(selected);
  }

  /** Called when the Auto Path switch is toggled; turning it off cancels the route. */
  private void onAutoPathChanged(Boolean enabled) {
    if (Boolean.TRUE.equals(enabled)) {
      this.pathBlocked = false;
      this.completionPending = false;
      this.pendingCompletionName = null;
      this.completionRoute = false;
      this.handledCompletions.clear();
      this.resetClaimState();
      this.nextCommissionReadAt = 0L;
      this.nextCompletionCheckAt = 0L;
      this.tabScanBlockedUntil = 0L;

      if (this.mc().player != null && this.mc().level != null) {
        if (!this.isEnabled()) {
          this.setEnabled(true);
        }

        this.tickCompletion();
        this.tickAutoPath();
      }
      return;
    }

    this.completionPending = false;
    this.pendingCompletionName = null;
    this.cancelMiningRun();
  }

  /** Triggers the claim route when a commission completion is detected. */
  private void tickCompletion() {
    if (!this.autoPath.get() || this.state == State.CLAIMING) {
      return;
    }

    if (Util.getMillis() < this.tabScanBlockedUntil) {
      return;
    }

    if (this.completionPending) {
      List<Commission> commissions = readCommissions();
      if (!commissions.isEmpty()) {
        this.pruneHandledCompletions(commissions);
      }

      String name = this.pendingCompletionName;
      this.completionPending = false;
      this.pendingCompletionName = null;
      this.startCompletionRoute(name, commissions);
      return;
    }

    long now = Util.getMillis();
    if (now < this.nextCompletionCheckAt) {
      return;
    }
    this.nextCompletionCheckAt = now + COMPLETION_CHECK_MS;

    List<Commission> commissions = readCommissions();
    if (!commissions.isEmpty()) {
      this.pruneHandledCompletions(commissions);
    }

    for (Commission commission : commissions) {
      if (commission.done() && !this.handledCompletions.contains(commission.name())) {
        this.startCompletionRoute(commission.name(), commissions);
        return;
      }
    }
  }

  private void pruneHandledCompletions(List<Commission> commissions) {
    Set<String> doneNames = new HashSet<>();

    for (Commission commission : commissions) {
      if (commission.done()) {
        doneNames.add(commission.name());
      }
    }

    this.handledCompletions.retainAll(doneNames);
  }

  /** Paths to the nearest area NPC and opens its menu. */
  private void startCompletionRoute(String name, List<Commission> commissions) {
    if (name != null && !name.isBlank()) {
      this.handledCompletions.add(name);
    }

    for (Commission commission : commissions) {
      if (commission.done()) {
        this.handledCompletions.add(commission.name());
      }
    }

    this.completionPending = false;
    this.pendingCompletionName = null;

    Minecraft minecraft = this.mc();
    LocalPlayer player = minecraft.player;
    Screen screen = minecraft.gui.screen();
    if (player != null
        && screen instanceof AbstractContainerScreen<?> container
        && this.isTargetContainerOpen(minecraft, player)) {
      this.startClaiming(container.getMenu());
      return;
    }

    Location npc = this.nearestNpc();
    if (npc == null) {
      this.pathBlocked = true;
      this.sendMessage(
          ChatFormatting.RED,
          "msg.autohotm.completion_npc_missing",
          "[AutoHOTM] No area NPC available to claim the commission.");
      return;
    }

    this.sendMessage(
        ChatFormatting.GREEN,
        "msg.autohotm.completion_claim",
        "[AutoHOTM] Commission complete; heading to {}.",
        npc.displayName());

    if (!this.start(npc, true)) {
      this.pathBlocked = true;
      this.sendMessage(
          ChatFormatting.RED,
          "msg.autohotm.completion_failed",
          "[AutoHOTM] Could not start the claim route.");
    }
  }

  /** Switches the open container into the reward-claiming state. */
  private void startClaiming(AbstractContainerMenu menu) {
    this.state = State.CLAIMING;
    this.completionRoute = false;
    this.claimContainerId = menu.containerId;
    this.claimStartedAt = Util.getMillis();
    this.claimCloseAt = 0L;
    this.claimClaimedAny = false;
    this.claimClickAt = 0L;
    this.claimRescanAt = 0L;
    this.claimSlotIndex = -1;
    this.claimAttempts = 0;
    this.claimLastStack = ItemStack.EMPTY;
    this.claimSkippedSlots.clear();

    for (Commission commission : readCommissions()) {
      if (commission.done()) {
        this.handledCompletions.add(commission.name());
      }
    }

    JuiceAddons.LOGGER.info("[AutoHOTM] Claiming container {}", menu.containerId);

    this.sendMessage(
        ChatFormatting.GREEN, "msg.autohotm.claim_start", "[AutoHOTM] Claiming rewards...");
  }

  private void tickClaiming(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
    Screen screen = minecraft.gui.screen();
    if (!(screen instanceof AbstractContainerScreen<?> container)
        || !this.isTargetContainerOpen(minecraft, player)) {
      this.finishClaiming(false);
      return;
    }

    AbstractContainerMenu menu = container.getMenu();
    if (menu.containerId != this.claimContainerId) {
      // A claim button can open a second container. Adopt it instead of
      // leaving it open, then either claim from it or close it below.
      this.claimContainerId = menu.containerId;
      this.claimSlotIndex = -1;
      this.claimAttempts = 0;
      this.claimClickAt = 0L;
      this.claimRescanAt = 0L;
      this.claimLastStack = ItemStack.EMPTY;
      this.claimSkippedSlots.clear();
    }

    long now = Util.getMillis();

    if (now - this.claimStartedAt >= CLAIM_TIMEOUT_MS) {
      this.finishClaiming(true);
      return;
    }

    if (this.claimRescanAt > 0L) {
      if (now < this.claimRescanAt) {
        return;
      }
      this.claimRescanAt = 0L;
    }

    Slot slot = this.findCompletedSlot(menu, player, level);
    if (slot == null) {
      if (this.claimCloseAt == 0L) {
        this.claimCloseAt =
            now
                + ThreadLocalRandom.current()
                    .nextLong(CLAIM_CLOSE_MIN_DELAY_MS, CLAIM_CLOSE_MAX_DELAY_MS + 1L);
      }

      if (now < this.claimCloseAt) {
        return;
      }

      this.finishClaiming(true);
      return;
    }

    this.claimCloseAt = 0L;

    if (this.claimSlotIndex != slot.index) {
      this.claimSlotIndex = slot.index;
      this.claimAttempts = 0;
      this.claimClickAt = 0L;
      this.claimLastStack = ItemStack.EMPTY;
    } else if (!ItemStack.matches(slot.getItem(), this.claimLastStack)) {
      this.claimAttempts = 0;
    }

    if (this.claimAttempts >= MAX_CLAIM_ATTEMPTS) {
      this.claimSkippedSlots.add(slot.index);
      this.claimSlotIndex = -1;
      this.claimAttempts = 0;
      this.claimClickAt = 0L;
      this.claimLastStack = ItemStack.EMPTY;
      return;
    }

    if (this.claimClickAt == 0L) {
      this.claimClickAt =
          now
              + ThreadLocalRandom.current()
                  .nextLong(CLAIM_MIN_DELAY_MS, CLAIM_MAX_DELAY_MS + 1L);
    }

    if (now < this.claimClickAt) {
      return;
    }

    this.claimClickAt = 0L;
    this.claimAttempts++;
    this.claimClaimedAny = true;
    this.claimLastStack = slot.getItem().copy();
    this.clickSlot(minecraft, menu, slot);
    this.claimRescanAt = now + CLAIM_RESCAN_MS;
  }

  private Slot findCompletedSlot(
      AbstractContainerMenu menu, LocalPlayer player, ClientLevel level) {
    int end = Math.max(0, menu.slots.size() - PLAYER_INVENTORY_SLOTS);
    Item.TooltipContext context = Item.TooltipContext.of(level);

    for (int index = 0; index < end; index++) {
      Slot slot = menu.slots.get(index);
      if (this.claimSkippedSlots.contains(slot.index)) {
        continue;
      }

      ItemStack stack = slot.getItem();
      if (stack.isEmpty()) {
        continue;
      }

      for (Component line : stack.getTooltipLines(context, player, TooltipFlag.NORMAL)) {
        if (line.getString().contains(CLAIM_TOOLTIP)) {
          return slot;
        }
      }
    }

    return null;
  }

  private void clickSlot(Minecraft minecraft, AbstractContainerMenu menu, Slot slot) {
    if (minecraft.gameMode == null || minecraft.player == null) {
      return;
    }

    minecraft.gameMode.handleContainerInput(
        menu.containerId, slot.index, 0, ContainerInput.PICKUP, minecraft.player);
  }

  private void finishClaiming(boolean close) {
    Minecraft minecraft = this.mc();
    LocalPlayer player = minecraft.player;
    boolean claimed = this.claimClaimedAny;

    JuiceAddons.LOGGER.info(
        "[AutoHOTM] finishClaiming(close={}, screen={})", close, minecraft.gui.screen());

    if (close && player != null) {
      Screen screen = minecraft.gui.screen();
      if (screen instanceof AbstractContainerScreen<?>) {
        // Same path as pressing ESC: sends the close packet and removes the screen.
        screen.onClose();
      } else if (this.isTargetContainerOpen(minecraft, player)) {
        player.closeContainer();
      }

      if (minecraft.gui.screen() instanceof AbstractContainerScreen<?>) {
        minecraft.gui.setScreen(null);
      }
    }

    if (close && claimed && player != null) {
      ClientPacketListener connection = minecraft.getConnection();
      if (connection != null) {
        connection.sendCommand("warpforge");
        JuiceAddons.LOGGER.info("[AutoHOTM] Sent /warpforge");
      }
    }

    this.resetClaimState();
    this.completionRoute = false;
    this.state = State.IDLE;
    this.pathBlocked = false;

    long now = Util.getMillis();
    this.tabScanBlockedUntil = now + CLAIM_TAB_SCAN_DELAY_MS;
    this.nextCommissionReadAt = this.tabScanBlockedUntil;
    this.nextCompletionCheckAt = this.tabScanBlockedUntil;

    if (close) {
      this.sendMessage(
          ChatFormatting.GREEN,
          "msg.autohotm.claim_done",
          "[AutoHOTM] Closing reward menu; resuming mining.");
    }

    JuiceAddons.LOGGER.info("[AutoHOTM] Reward claiming finished");
  }

  private void resetClaimState() {
    this.claimContainerId = -1;
    this.claimStartedAt = 0L;
    this.claimCloseAt = 0L;
    this.claimClaimedAny = false;
    this.claimClickAt = 0L;
    this.claimRescanAt = 0L;
    this.claimSlotIndex = -1;
    this.claimAttempts = 0;
    this.claimLastStack = ItemStack.EMPTY;
    this.claimSkippedSlots.clear();
  }

  /** Nearest area NPC by the distance from the player to its standing spot. */
  private Location nearestNpc() {
    LocalPlayer player = this.mc().player;
    if (player == null) {
      return null;
    }

    Location best = null;
    double bestDistance = Double.MAX_VALUE;
    Vec3 position = player.position();

    for (Location area : Location.values()) {
      double distance = position.distanceToSqr(Vec3.atBottomCenterOf(area.walkPos()));
      if (distance < bestDistance) {
        bestDistance = distance;
        best = area;
      }
    }

    return best;
  }

  private void tickMiningWalking(LocalPlayer player, ClientLevel level) {
    AutoWalk autoWalk = AutoWalk.get();
    if (autoWalk == null) {
      this.failMining("msg.autohotm.unavailable", "[AutoHOTM] AutoWalk is not available.");
      return;
    }

    AutoWalk.State walkState = autoWalk.status().state();

    switch (walkState) {
      case ARRIVED -> this.onMiningArrived(player, level);
      case NO_PATH -> this.rerollMiningPoint(false);
      case CANCELLED, IDLE ->
          this.failMining(
              "msg.autohotm.walk_cancelled", "[AutoHOTM] AutoWalk stopped before arriving.");
      default -> {
        if (this.isApproaching(player) && this.isMiningPointOccupied(level, player)) {
          this.rerollMiningPoint(true);
        }
      }
    }
  }

  private void onMiningArrived(LocalPlayer player, ClientLevel level) {
    if (this.isMiningPointOccupied(level, player)) {
      this.rerollMiningPoint(true);
      return;
    }

    AutoWalk autoWalk = AutoWalk.get();
    if (autoWalk != null) {
      autoWalk.stop();
    }

    this.pathActive = false;
    this.pathBlocked = true;
    this.state = State.DONE;

    JuiceAddons.LOGGER.info("AutoHOTM arrived at mining point {}", this.miningTarget);

    this.sendMessage(
        ChatFormatting.GREEN,
        "msg.autohotm.mining_arrived",
        "[AutoHOTM] Arrived at mining point ({}).",
        format(this.miningTarget));

    this.enableNuker();
  }

  /** Enables Nuker with the Mithril + Titanium target, tracking whether AutoHOTM owns it. */
  private void enableNuker() {
    Nuker nuker = ModuleManager.getModule(Nuker.class);
    if (nuker == null) {
      return;
    }

    this.nukerOwned = nuker.startMithrilTitaniumMining();

    JuiceAddons.LOGGER.info(
        "AutoHOTM enabled Nuker at {} (owned={})", this.miningTarget, this.nukerOwned);

    this.sendMessage(
        ChatFormatting.GREEN,
        "msg.autohotm.nuker_started",
        "[AutoHOTM] Nuker enabled for Mithril + Titanium.");
  }

  /** Closes Nuker only when AutoHOTM was the one that enabled it. */
  private void disableOwnedNuker() {
    if (!this.nukerOwned) {
      return;
    }

    this.nukerOwned = false;
    Nuker nuker = ModuleManager.getModule(Nuker.class);
    if (nuker != null && nuker.isEnabled()) {
      nuker.setEnabled(false);
    }
  }

  /** Marks the current point as used and starts AutoWalk to another point in the same area. */
  private void rerollMiningPoint(boolean occupied) {
    if (this.miningTarget != null) {
      this.triedMiningPoints.add(this.miningTarget);
    }

    BlockPos next =
        this.miningArea == null ? null : this.pickMiningPoint(this.miningArea);

    if (next == null) {
      this.failMining(
          "msg.autohotm.no_free_point",
          "[AutoHOTM] No free mining point in {}.",
          this.miningArea == null ? "?" : this.miningArea.displayName());
      return;
    }

    AutoWalk autoWalk = AutoWalk.get();
    if (autoWalk == null) {
      this.failMining("msg.autohotm.unavailable", "[AutoHOTM] AutoWalk is not available.");
      return;
    }

    this.miningTarget = next;
    autoWalk.start(next);

    this.sendMessage(
        ChatFormatting.YELLOW,
        occupied ? "msg.autohotm.mining_occupied" : "msg.autohotm.mining_no_path",
        occupied
            ? "[AutoHOTM] Point occupied, switching to ({})."
            : "[AutoHOTM] No path, trying another point ({}).",
        format(next));
  }

  private boolean isApproaching(LocalPlayer player) {
    if (this.miningTarget == null) {
      return false;
    }

    return player.position().distanceToSqr(Vec3.atBottomCenterOf(this.miningTarget))
        <= APPROACH_DISTANCE * APPROACH_DISTANCE;
  }

  private boolean isMiningPointOccupied(ClientLevel level, LocalPlayer player) {
    if (this.miningTarget == null) {
      return false;
    }

    Vec3 center = Vec3.atBottomCenterOf(this.miningTarget);
    double radiusSqr = PLAYER_CHECK_RADIUS * PLAYER_CHECK_RADIUS;

    for (AbstractClientPlayer candidate : level.players()) {
      if (candidate == player || candidate.isRemoved() || !candidate.isAlive()) {
        continue;
      }

      if (candidate.position().distanceToSqr(center) <= radiusSqr) {
        return true;
      }
    }

    return false;
  }

  private void failMining(String key, String fallback, Object... args) {
    this.pathActive = false;
    this.pathBlocked = true;
    this.fail(key, fallback, args);
  }

  private void cancelMiningRun() {
    boolean wasClaiming = this.state == State.CLAIMING;
    if (wasClaiming) {
      this.finishClaiming(true);
    }

    boolean wasActive = this.pathActive || this.completionRoute || wasClaiming;

    this.pathActive = false;
    this.pathBlocked = false;
    this.completionRoute = false;
    this.miningArea = null;
    this.miningTarget = null;
    this.triedMiningPoints.clear();
    this.disableOwnedNuker();

    if (wasActive) {
      this.abort();
    }
  }

  private void outputNoCommission() {
    JuiceAddons.LOGGER.info("No supported commission among the read slots");

    this.sendMessage(
        ChatFormatting.GRAY,
        "msg.autohotm.no_commission",
        "[AutoHOTM] No supported commission.");
  }

  private static String format(BlockPos pos) {
    return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
  }

  @Override
  public void tick() {
    Minecraft minecraft = this.mc();
    LocalPlayer player = minecraft.player;
    ClientLevel level = minecraft.level;

    if (!this.isEnabled()
        || player == null
        || level == null
        || minecraft.gameMode == null) {
      this.abort();
      return;
    }

    this.tickCompletion();
    this.tickAutoPath();

    if (this.state == State.CLAIMING) {
      this.tickClaiming(minecraft, player, level);
      return;
    }

    if (this.state == State.MINING_WALKING) {
      this.tickMiningWalking(player, level);
      return;
    }

    if (this.state == State.IDLE || this.state == State.DONE || this.state == State.FAILED
        || this.state == State.CANCELLED) {
      return;
    }

    if (this.state == State.WALKING) {
      this.tickWalking();
      return;
    }

    // Checked before the screen guard below, otherwise the container that was just
    // opened would be treated as "screen open, pause" instead of success. The player's
    // own inventory (survival and creative) is explicitly ignored.
    if (this.isTargetContainerOpen(minecraft, player)) {
      this.succeed();
      return;
    }

    if (RotationManager.isContainerScreen(minecraft.gui.screen())) {
      return;
    }

    this.tickClicking(minecraft, player, level);
  }

  private void tickWalking() {
    AutoWalk autoWalk = AutoWalk.get();
    if (autoWalk == null) {
      this.abort();
      return;
    }

    AutoWalk.State walkState = autoWalk.status().state();
    switch (walkState) {
      case ARRIVED -> this.onArrived();
      case NO_PATH, CANCELLED, IDLE -> this.abort();
      default -> {
        // SEARCHING / WALKING / WAITING / PAUSED: keep waiting.
      }
    }
  }

  /** Stops AutoWalk and switches to clicking the NPC. */
  private void onArrived() {
    AutoWalk autoWalk = AutoWalk.get();
    if (autoWalk != null) {
      autoWalk.stop();
    }

    this.state = State.CLICKING;
    this.clicks = 0;
    this.clickQueued = false;
    this.lastClickAt = 0L;
    this.lastAimAt = 0L;
    this.target = null;
  }

  private void tickClicking(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
    AbstractClientPlayer npc = this.findNpc(level, player);
    if (npc == null) {
      this.fail(
          "msg.autohotm.npc_not_found",
          "[AutoHOTM] No NPC at the Player position of {}.",
          this.location.displayName());
      return;
    }

    if (npc != this.target) {
      this.target = npc;
      this.lastAimAt = 0L;
    }

    if (JuiceAddons.getRotationManager().isRotating()) {
      return;
    }

    long now = Util.getMillis();

    if (this.clickQueued) {
      if (now - this.lastClickAt < CLICK_INTERVAL_MS) {
        return;
      }

      this.clickQueued = false;
      if (this.clicks >= MAX_CLICKS) {
        this.fail(
            "msg.autohotm.no_container",
            "[AutoHOTM] No container opened after {} clicks.",
            MAX_CLICKS);
        return;
      }
    }

    // Only click once the crosshair actually rests on the NPC and it is within
    // vanilla's attack range. A miss is retried after a short cooldown.
    if (minecraft.hitResult instanceof EntityHitResult hit
        && hit.getEntity() == this.target
        && player.isWithinEntityInteractionRange(this.target, 0.0D)) {
      this.simulateAttackClick(minecraft);
      this.clicks++;
      this.clickQueued = true;
      this.lastClickAt = now;
      return;
    }

    if (now - this.lastAimAt < REAIM_COOLDOWN_MS) {
      return;
    }

    this.lastAimAt = now;
    Vec3 aimPoint = this.target.getBoundingBox().getCenter();
    float[] angles = RotationUtils.getRotation(player.getEyePosition(), aimPoint);
    JuiceAddons.getRotationManager().rotateToUrgent(angles[0], angles[1]);
  }

  /**
   * True only for a container screen that is not the player's own inventory (survival or creative).
   */
  private boolean isTargetContainerOpen(Minecraft minecraft, LocalPlayer player) {
    Screen screen = minecraft.gui.screen();
    if (!(screen instanceof AbstractContainerScreen<?> container)) {
      return false;
    }

    if (screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) {
      return false;
    }

    return container.getMenu() != player.inventoryMenu;
  }

  /** The player whose feet sit exactly on the active location's Player block. */
  private AbstractClientPlayer findNpc(ClientLevel level, LocalPlayer player) {
    if (this.location == null) {
      return null;
    }

    BlockPos npcPos = this.location.npcPos();
    for (AbstractClientPlayer candidate : level.players()) {
      if (candidate == player || candidate.isRemoved() || !candidate.isAlive()) {
        continue;
      }

      if (BlockPos.containing(candidate.position()).equals(npcPos)) {
        return candidate;
      }
    }

    return null;
  }

  /**
   * Feeds a single left-click through the same entry point the mouse handler uses. When a
   * non-container screen is open, vanilla skips {@code handleKeybinds}, so the attack is invoked
   * directly with the same {@code startAttack} logic.
   */
  private void simulateAttackClick(Minecraft minecraft) {
    Screen screen = minecraft.gui.screen();
    if (screen != null && !RotationManager.isContainerScreen(screen)) {
      MinecraftAccessor accessor = (MinecraftAccessor) minecraft;
      accessor.juiceaddons$setMissTime(0);
      accessor.juiceaddons$startAttack();
      return;
    }

    KeyMapping mapping = minecraft.options.keyAttack;
    InputConstants.Key key = ((KeyMappingAccessor) mapping).juiceaddons$getKey();
    boolean wasDown = mapping.isDown();

    KeyMapping.set(key, true);
    KeyMapping.click(key);
    KeyMapping.set(key, wasDown);
  }

  private void succeed() {
    this.stopRun();

    JuiceAddons.LOGGER.info(
        "[AutoHOTM] Container opened (completionRoute={})", this.completionRoute);

    if (this.completionRoute || this.autoPath.get()) {
      Screen screen = this.mc().gui.screen();
      if (screen instanceof AbstractContainerScreen<?> container) {
        this.startClaiming(container.getMenu());
        return;
      }
    }

    this.state = State.DONE;
    this.sendMessage(
        ChatFormatting.GREEN, "msg.autohotm.container_opened", "[AutoHOTM] Container opened.");
  }

  private void fail(String key, String fallback, Object... args) {
    this.stopRun();
    this.state = State.FAILED;

    if (this.completionRoute) {
      this.completionRoute = false;
      this.pathBlocked = true;
    }

    this.sendMessage(ChatFormatting.RED, key, fallback, args);
  }

  /** Stops everything this run owns. */
  private void stopRun() {
    AutoWalk autoWalk = AutoWalk.get();
    if ((this.state == State.WALKING || this.state == State.MINING_WALKING)
        && autoWalk != null
        && autoWalk.getTarget() != null) {
      autoWalk.stop();
    }

    if (this.target != null && JuiceAddons.getRotationManager().isRotating()) {
      JuiceAddons.getRotationManager().stop();
    }

    this.target = null;
    this.clicks = 0;
    this.clickQueued = false;
  }

  /** Cancels an active run quietly. */
  private void abort() {
    if (this.state == State.IDLE
        || this.state == State.DONE
        || this.state == State.FAILED
        || this.state == State.CANCELLED) {
      return;
    }

    this.stopRun();
    this.state = State.CANCELLED;
  }

  private void sendMessage(ChatFormatting color, String key, String fallback, Object... args) {
    LocalPlayer player = this.mc().player;
    if (player == null) {
      return;
    }

    player.sendSystemMessage(
        Component.literal(Prefix.PREFIX + Lang.tr(key, fallback, args)).withStyle(color));
  }

  @Override
  protected void onDisable() {
    this.cancelMiningRun();
    this.abort();
  }

  /** Result of the last or current run. */
  public enum State {
    IDLE,
    MINING_WALKING,
    WALKING,
    CLICKING,
    CLAIMING,
    DONE,
    FAILED,
    CANCELLED
  }

  public enum Location implements EnumDisplayName {
    RAMPART_QUARRY(
        "Rampart's Quarry",
        new BlockPos(-73, 153, -11),
        new BlockPos(-74, 153, -10),
        new BlockPos(-85, 148, -14),
        new BlockPos(-118, 151, -32),
        new BlockPos(-81, 153, -20)),
    CLIFFSIDE_VEINS(
        "Cliffside Veins",
        new BlockPos(42, 134, 22),
        new BlockPos(42, 134, 20),
        new BlockPos(26, 129, 25),
        new BlockPos(45, 127, 21),
        new BlockPos(45, 135, 10)),
    UPPER_MINES(
        "Upper Mines",
        new BlockPos(-133, 174, -51),
        new BlockPos(-131, 174, -51),
        new BlockPos(-111, 167, -74),
        new BlockPos(-129, 174, -74),
        new BlockPos(-78, 189, -75)),
    LAVA_SPRINGS(
        "Lava Springs",
        new BlockPos(58, 198, -9),
        new BlockPos(58, 198, -10),
        new BlockPos(43, 198, -18),
        new BlockPos(40, 198, -13),
        new BlockPos(51, 198, -24)),
    ROYAL_MINES(
        "Royal Mines",
        new BlockPos(171, 150, 31),
        new BlockPos(170, 150, 33),
        new BlockPos(145, 151, 26),
        new BlockPos(177, 152, 22),
        new BlockPos(166, 149, 91),
        new BlockPos(110, 148, 97));

    @Getter private final String name;
    private final BlockPos npcPos;
    private final BlockPos walkPos;
    private final List<BlockPos> miningPoints;

    Location(String name, BlockPos npcPos, BlockPos walkPos, BlockPos... miningPoints) {
      this.name = name;
      this.npcPos = npcPos;
      this.walkPos = walkPos;
      this.miningPoints = List.of(miningPoints);
    }

    /** Player NPC position; the module matches the NPC's feet block exactly. */
    public BlockPos npcPos() {
      return this.npcPos;
    }

    /** Pathfinding destination used before aiming at the NPC. */
    public BlockPos walkPos() {
      return this.walkPos;
    }

    /** Candidate mining points between the {@code M} markers. */
    public List<BlockPos> miningPoints() {
      return this.miningPoints;
    }

    @Override
    public String displayName() {
      return this.name;
    }
  }

  /**
   * One commission slot below the tab list's {@code Commissions:} header.
   *
   * @param name the commission text without brackets and progress, e.g. {@code Cliffside Veins
   *     Mithril}; empty for an unused slot
   * @param template the matching entry of {@link #COMMISSION_TEMPLATES}, or {@code null} when the
   *     commission is unknown
   * @param done true when the progress suffix is {@code DONE}
   */
  public record Commission(String name, String template, boolean done) {}

  /** Commission types with a dedicated branch, in selection priority order. */
  public enum CommissionType {
    AREA_MITHRIL("[Area] Mithril", "Area Mithril"),
    AREA_TITANIUM("[Area] Titanium", "Area Titanium"),
    MITHRIL_MINER("Mithril Miner", "Mithril Miner"),
    TITANIUM_MINER("Titanium Miner", "Titanium Miner"),
    TREASURE_HOARDER_PUNCHER("Treasure Hoarder Puncher", "Treasure Hoarder Puncher"),
    GLACITE_WALKER_SLAYER("Glacite Walker Slayer", "Glacite Walker Slayer"),
    MITHRIL_POWDER_COLLECTOR("2x Mithril Powder Collector", "2x Mithril Powder Collector");

    private final String template;
    private final String label;

    CommissionType(String template, String label) {
      this.template = template;
      this.label = label;
    }

    /** Template string as stored in {@link Commission#template()}. */
    public String template() {
      return this.template;
    }

    /** Name used in the branch output. */
    public String label() {
      return this.label;
    }

    /** The type for a matched template, or null when the commission has no branch. */
    public static CommissionType fromTemplate(String template) {
      for (CommissionType type : values()) {
        if (type.template.equals(template)) {
          return type;
        }
      }

      return null;
    }
  }
}
