package cn.xiaozhou233.juiceaddons.render;

import com.mojang.blaze3d.platform.Window;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector4f;

/**
 * Shared 2D drawing helpers.
 *
 * <p>Rounded rectangles are anti-aliased texture masks rather than per-row CPU
 * fills. See {@link AARoundedRect}. The rest of the API mirrors the original
 * utility so existing HUD/module code keeps working.</p>
 */
@Environment(EnvType.CLIENT)
public final class Render2D {

    private Render2D() {
    }

    public static void fillRect(GuiGraphicsExtractor g,
                                int x, int y, int width, int height, int color) {
        if (width <= 0 || height <= 0 || (color >>> 24) == 0) {
            return;
        }
        g.fill(x, y, x + width, y + height, color);
    }

    public static void outlineRect(GuiGraphicsExtractor g,
                                   int x, int y, int width, int height,
                                   int thickness, int color) {
        if (width <= 0 || height <= 0 || thickness <= 0 || (color >>> 24) == 0) {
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
        AARoundedRect.fill(g, x, y, width, height, radius, color);
    }

    public static void fillRoundedRect(GuiGraphicsExtractor g,
                                       int x, int y, int width, int height,
                                       int radius, int fill, int border) {
        fillRoundedRect(g, x, y, width, height, radius, fill);
        outlineRoundedRect(g, x, y, width, height, radius, 1, border);
    }

    public static void outlineRoundedRect(GuiGraphicsExtractor g,
                                          int x, int y, int width, int height,
                                          int radius, int thickness, int color) {
        AARoundedRect.outline(g, x, y, width, height, radius, thickness, color);
    }

    public static void shadow(GuiGraphicsExtractor g,
                              int x, int y, int width, int height,
                              int radius, int spread, int color) {
        AARoundedRect.shadow(g, x, y, width, height, radius, spread, color);
    }

    public static void fillGradient(GuiGraphicsExtractor g,
                                    int x, int y, int width, int height,
                                    int topColor, int bottomColor) {
        if (width <= 0 || height <= 0) {
            return;
        }
        g.fillGradient(x, y, x + width, y + height, topColor, bottomColor);
    }

    public static void line(GuiGraphicsExtractor g,
                            float x1, float y1, float x2, float y2,
                            float width, int color) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float length = (float) Math.sqrt(dx * dx + dy * dy);

        if (length < 0.01F || (color >>> 24) == 0) {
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
        fillRoundedRect(g, cx - radius, cy - radius,
                radius * 2, radius * 2, radius, color);
    }

    public static void outlineCircle(GuiGraphicsExtractor g,
                                     int cx, int cy, int radius,
                                     int thickness, int color) {
        if (radius <= 0) {
            return;
        }
        outlineRoundedRect(g, cx - radius, cy - radius,
                radius * 2, radius * 2, radius, thickness, color);
    }

    public static void texture(GuiGraphicsExtractor g, Identifier texture,
                               int x, int y, int width, int height) {
        if (texture == null || width <= 0 || height <= 0) {
            return;
        }
        g.blit(texture, x, y, x + width, y + height,
                0.0F, 1.0F, 0.0F, 1.0F);
    }

    public static void texture(GuiGraphicsExtractor g, Identifier texture,
                               int x0, int y0, int x1, int y1,
                               float u0, float u1, float v0, float v1) {
        if (texture == null || x1 <= x0 || y1 <= y0) {
            return;
        }
        g.blit(texture, x0, y0, x1, y1, u0, u1, v0, v1);
    }

    public static void item(GuiGraphicsExtractor g, ItemStack stack,
                            int centerX, int centerY, float scale) {
        if (stack == null || stack.isEmpty() || scale <= 0.0F) {
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(centerX, centerY);
        g.pose().scale(scale, scale);
        g.fakeItem(stack, -8, -8);
        g.pose().popMatrix();
    }

    public static void enableScissor(GuiGraphicsExtractor g,
                                     int x, int y, int width, int height) {
        g.enableScissor(x, y, x + width, y + height);
    }

    public static void disableScissor(GuiGraphicsExtractor g) {
        g.disableScissor();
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

    public static void invalidateTextures() {
        AARoundedRect.invalidate();
    }
}
