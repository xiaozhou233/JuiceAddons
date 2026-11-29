package cn.xiaozhou233.juiceaddons.render;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;

import com.mojang.blaze3d.platform.Window;

import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector4f;

@Environment(EnvType.CLIENT)
public final class Render2D {

    private Render2D() {
    }

    public static void fillRect(GuiGraphicsExtractor g,
                                int x, int y, int width, int height, int color) {
        if (width <= 0 || height <= 0) {
            return;
        }
        g.fill(x, y, x + width, y + height, color);
    }

    public static void outlineRect(GuiGraphicsExtractor g,
                                   int x, int y, int width, int height,
                                   int thickness, int color) {
        if (width <= 0 || height <= 0) {
            return;
        }

        int t = Math.max(1, thickness);
        int tw = Math.min(t, width);
        int th = Math.min(t, height);

        g.fill(x, y, x + width, y + th, color);
        g.fill(x, y + height - th, x + width, y + height, color);
        g.fill(x, y + th, x + tw, y + height - th, color);
        g.fill(x + width - tw, y + th, x + width, y + height - th, color);
    }

    public static void fillRoundedRect(GuiGraphicsExtractor g,
                                       int x, int y, int width, int height,
                                       int radius, int color) {
        if (width <= 0 || height <= 0) {
            return;
        }

        int r = clampRadius(width, height, radius);
        if (r == 0) {
            fillRect(g, x, y, width, height, color);
            return;
        }

        g.fill(x + r, y, x + width - r, y + height, color);
        g.fill(x, y + r, x + r, y + height - r, color);
        g.fill(x + width - r, y + r, x + width, y + height - r, color);

        for (int j = 0; j < r; j++) {
            double dy = r - (j + 0.5D);
            double dx = Math.sqrt(Math.max(0.0D, (double) r * r - dy * dy));

            hSpanAA(g, (float) (x + r - dx), x + r, y + j, color);
            hSpanAA(g, x + width - r, (float) (x + width - r + dx), y + j, color);
            hSpanAA(g, (float) (x + r - dx), x + r, y + height - 1 - j, color);
            hSpanAA(g, x + width - r, (float) (x + width - r + dx), y + height - 1 - j, color);
        }
    }

    public static void outlineRoundedRect(GuiGraphicsExtractor g,
                                          int x, int y, int width, int height,
                                          int radius, int thickness, int color) {
        if (width <= 0 || height <= 0) {
            return;
        }

        int t = Math.max(1, thickness);
        int r = clampRadius(width, height, radius);
        if (r == 0) {
            outlineRect(g, x, y, width, height, t, color);
            return;
        }

        int tw = Math.min(t, width);
        int th = Math.min(t, height);

        g.fill(x + r, y, x + width - r, y + th, color);
        g.fill(x + r, y + height - th, x + width - r, y + height, color);
        g.fill(x, y + r, x + tw, y + height - r, color);
        g.fill(x + width - tw, y + r, x + width, y + height - r, color);

        int innerR = r - t;
        for (int j = 0; j < r; j++) {
            double dy = r - (j + 0.5D);
            double outer = Math.sqrt(Math.max(0.0D, (double) r * r - dy * dy));
            double inner = (innerR > 0 && dy < innerR)
                    ? Math.sqrt((double) innerR * innerR - dy * dy)
                    : 0.0D;

            hSpanAA(g, (float) (x + r - outer), (float) (x + r - inner), y + j, color);
            hSpanAA(g, (float) (x + width - r + inner), (float) (x + width - r + outer), y + j, color);
            hSpanAA(g, (float) (x + r - outer), (float) (x + r - inner), y + height - 1 - j, color);
            hSpanAA(g, (float) (x + width - r + inner), (float) (x + width - r + outer),
                    y + height - 1 - j, color);
        }
    }

    public static void line(GuiGraphicsExtractor g,
                            float x1, float y1, float x2, float y2,
                            float width, int color) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float length = (float) Math.sqrt(dx * dx + dy * dy);

        if (length < 0.01F) {
            return;
        }

        float angle = (float) Math.atan2(dy, dx);
        int half = Math.max(1, Math.round(width / 2.0F));

        g.pose().pushMatrix();
        g.pose().translate(x1, y1);
        g.pose().rotate(angle);
        g.fill(0, -half, Math.round(length), half, color);
        g.pose().popMatrix();
    }

    public static void fillCircle(GuiGraphicsExtractor g,
                                  int cx, int cy, int radius, int color) {
        if (radius <= 0) {
            return;
        }

        for (int dy = -radius; dy <= radius; dy++) {
            double dx = Math.sqrt(Math.max(0.0D, (double) radius * radius - (double) dy * dy));
            hSpanAA(g, (float) (cx - dx), (float) (cx + dx), cy + dy, color);
        }
    }

    public static void outlineCircle(GuiGraphicsExtractor g,
                                     int cx, int cy, int radius,
                                     int thickness, int color) {
        if (radius <= 0) {
            return;
        }

        int t = Math.max(1, Math.min(thickness, radius));
        int innerR = radius - t;

        for (int dy = -radius; dy <= radius; dy++) {
            double dx = Math.sqrt(Math.max(0.0D, (double) radius * radius - (double) dy * dy));
            double inner = (innerR > 0 && Math.abs(dy) < innerR)
                    ? Math.sqrt((double) innerR * innerR - (double) dy * dy)
                    : 0.0D;

            hSpanAA(g, (float) (cx - dx), (float) (cx - inner), cy + dy, color);
            hSpanAA(g, (float) (cx + inner), (float) (cx + dx), cy + dy, color);
        }
    }

    public static Vector2f worldToScreen(double worldX, double worldY, double worldZ) {
        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = minecraft.gameRenderer.mainCamera();

        if (camera == null || !camera.isInitialized()) {
            return null;
        }

        Vec3 cameraPos = camera.position();

        Matrix4f matrix = camera.getViewRotationProjectionMatrix(new Matrix4f());
        Vector4f vec = new Vector4f(
                (float) (worldX - cameraPos.x),
                (float) (worldY - cameraPos.y),
                (float) (worldZ - cameraPos.z),
                1.0F
        );
        matrix.transform(vec);

        if (vec.w <= 0.0F) {
            return null;
        }

        float ndcX = vec.x / vec.w;
        float ndcY = vec.y / vec.w;

        Window window = minecraft.getWindow();
        float screenX = (ndcX * 0.5F + 0.5F) * window.getGuiScaledWidth();
        float screenY = (0.5F - ndcY * 0.5F) * window.getGuiScaledHeight();

        return new Vector2f(screenX, screenY);
    }

    public static Vector2f worldToScreen(Vec3 world) {
        return worldToScreen(world.x, world.y, world.z);
    }

    public static void text(GuiGraphicsExtractor g, Font font,
                            String text, int x, int y, int color) {
        g.text(font, text, x, y, color);
    }

    public static void text(GuiGraphicsExtractor g, Font font,
                            String text, int x, int y, int color, boolean dropShadow) {
        g.text(font, text, x, y, color, dropShadow);
    }

    public static void textCentered(GuiGraphicsExtractor g, Font font,
                                    String text, int centerX, int y, int color) {
        g.centeredText(font, text, centerX, y, color);
    }

    public static void textRight(GuiGraphicsExtractor g, Font font,
                                 String text, int rightX, int y, int color) {
        g.text(font, text, rightX - font.width(text), y, color);
    }

    public static void textRight(GuiGraphicsExtractor g, Font font,
                                 String text, int rightX, int y, int color, boolean dropShadow) {
        g.text(font, text, rightX - font.width(text), y, color, dropShadow);
    }

    public static void textWithBackground(GuiGraphicsExtractor g, Font font,
                                          String text, int x, int y, int color,
                                          int background, int padding) {
        int textWidth = font.width(text);
        int textHeight = font.lineHeight;

        fillRect(g, x - padding, y - padding,
                textWidth + padding * 2, textHeight + padding * 2, background);
        g.text(font, text, x, y, color);
    }

    private static void hSpanAA(GuiGraphicsExtractor g, float x1, float x2, int y, int color) {
        if (x2 - x1 <= 0.0F) {
            return;
        }

        int fullStart = (int) Math.ceil(x1);
        int fullEnd = (int) Math.floor(x2);

        if (fullEnd < fullStart) {
            int pixel = (int) Math.floor(x1);
            g.fill(pixel, y, pixel + 1, y + 1, withCoverage(color, x2 - x1));
            return;
        }

        float left = fullStart - x1;
        if (left > 0.004F) {
            g.fill(fullStart - 1, y, fullStart, y + 1, withCoverage(color, left));
        }

        float right = x2 - fullEnd;
        if (right > 0.004F) {
            g.fill(fullEnd, y, fullEnd + 1, y + 1, withCoverage(color, right));
        }

        if (fullEnd > fullStart) {
            g.fill(fullStart, y, fullEnd, y + 1, color);
        }
    }

    private static int withCoverage(int color, float coverage) {
        int alpha = color >>> 24;
        int scaled = Math.round(alpha * Math.max(0.0F, Math.min(1.0F, coverage)));
        return (scaled << 24) | (color & 0x00FFFFFF);
    }

    private static int clampRadius(int width, int height, int radius) {
        return Math.max(0, Math.min(radius, Math.min(width, height) / 2));
    }
}