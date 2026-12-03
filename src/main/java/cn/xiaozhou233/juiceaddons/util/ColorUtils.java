package cn.xiaozhou233.juiceaddons.util;

import java.awt.Color;

public class ColorUtils {

  private static final long DEFAULT_RAINBOW_CYCLE = 5000L;
  private static final long DEFAULT_RAINBOW_OFFSET = 100L;

  public static int getRainbowColor(int index) {
    return getRainbowColor(
        System.currentTimeMillis(), index, DEFAULT_RAINBOW_CYCLE, DEFAULT_RAINBOW_OFFSET);
  }

  public static int getRainbowColor(int index, long rainbowCycle, long rainbowOffset) {
    return getRainbowColor(System.currentTimeMillis(), index, rainbowCycle, rainbowOffset);
  }

  public static int getRainbowColor(long currentTime, int index, long rainbowCycle, long rainbowOffset) {
    if (rainbowCycle <= 0 || rainbowOffset < 0) {
      throw new IllegalArgumentException("Invalid rainbow configuration");
    }

    long offset = (long) index * rainbowOffset;

    float hue = Math.floorMod(currentTime + offset, rainbowCycle) / (float) rainbowCycle;

    return Color.HSBtoRGB(hue, 0.9f, 1.0f);
  }
}
