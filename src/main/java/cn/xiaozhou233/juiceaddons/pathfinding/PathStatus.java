package cn.xiaozhou233.juiceaddons.pathfinding;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/** Public status of a pathfinding request. */
@Environment(EnvType.CLIENT)
public enum PathStatus {
  /** No target or request has not been started. */
  IDLE,
  /** The search is still running. Continue ticking the request. */
  SEARCHING,
  /** A complete path to a loaded target is available. */
  READY,
  /**
   * A known part ending at the loaded-chunk frontier or at the closest reachable node when the
   * target cannot be reached; the estimate may be clipped.
   */
  PARTIAL,
  /** No route was found within the loaded area. */
  NO_PATH,
  /** The target is loaded but has no walkable node nearby. */
  NO_TARGET,
  /** The target is outside the known area. */
  OUTSIDE,
  /** The target exceeds the configured maximum distance. */
  TOO_FAR
}
