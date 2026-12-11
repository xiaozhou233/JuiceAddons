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

  public static int getRainbowColor(
      long currentTime, int index, long rainbowCycle, long rainbowOffset) {
    if (rainbowCycle <= 0 || rainbowOffset < 0) {
      throw new IllegalArgumentException("Invalid rainbow configuration");
    }

    long offset = (long) index * rainbowOffset;

    float hue = Math.floorMod(currentTime + offset, rainbowCycle) / (float) rainbowCycle;

    return Color.HSBtoRGB(hue, 0.9f, 1.0f);
  }

  public static int argb(int alpha, int rgb) {
    return (clamp(alpha) << 24) | (rgb & 0x00FFFFFF);
  }

  public static int withAlpha(int color, int alpha) {
    return argb(alpha, color);
  }

  public static int multiplyAlpha(int color, float factor) {
    int alpha = Math.round((color >>> 24) * clamp(factor, 0.0F, 1.0F));
    return (alpha << 24) | (color & 0x00FFFFFF);
  }

  public static int lerp(int from, int to, float progress) {
    float t = clamp(progress, 0.0F, 1.0F);
    int a = lerpChannel(from >>> 24, to >>> 24, t);
    int r = lerpChannel(from >> 16, to >> 16, t);
    int g = lerpChannel(from >> 8, to >> 8, t);
    int b = lerpChannel(from, to, t);
    return (a << 24) | (r << 16) | (g << 8) | b;
  }

  public static int rgb(int red, int green, int blue) {
    return 0xFF000000 | (clamp(red) << 16) | (clamp(green) << 8) | clamp(blue);
  }

  public static int clamp(int value) {
    return Math.max(0, Math.min(255, value));
  }

  public static float clamp(float value, float min, float max) {
    return Math.max(min, Math.min(max, value));
  }

  private static int lerpChannel(int from, int to, float progress) {
    int a = from & 0xFF;
    int b = to & 0xFF;
    return Math.round(a + (b - a) * progress);
  }
}
