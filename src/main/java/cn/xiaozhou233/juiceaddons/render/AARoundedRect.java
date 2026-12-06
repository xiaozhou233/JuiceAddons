package cn.xiaozhou233.juiceaddons.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import cn.xiaozhou233.juiceaddons.util.ColorUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;

/**
 * Anti-aliased rounded rectangles rendered from pre-computed quarter-circle
 * masks.
 *
 * <p>Each mask is generated once with 4x4 supersampling, uploaded as a
 * mip-free dynamic texture and sampled with linear filtering. A filled rounded
 * rectangle uses three solid fills plus four corner blits, so there is no
 * per-row CPU drawing and no jagged vertical edge.</p>
 */
public final class AARoundedRect {
    private static final int SUPERSAMPLE = 4;
    private static final Logger LOGGER = LoggerFactory.getLogger("juiceaddons/aa-rect");
    private static final Map<Key, Corners> CACHE = new HashMap<>();

    private AARoundedRect() {
    }

    public static void fill(GuiGraphicsExtractor graphics,
                            int x, int y, int width, int height,
                            int radius, int color) {
        if (width <= 0 || height <= 0 || (color >>> 24) == 0) {
            return;
        }

        int r = clampRadius(width, height, radius);
        if (r <= 0) {
            graphics.fill(x, y, x + width, y + height, color);
            return;
        }

        Corners corners = corners(r, 0);
        if (corners == null) {
            graphics.fill(x, y, x + width, y + height, color);
            return;
        }

        int innerWidth = width - r * 2;
        int innerHeight = height - r * 2;

        if (innerWidth > 0) {
            graphics.fill(x + r, y, x + r + innerWidth, y + height, color);
        }
        if (innerHeight > 0) {
            graphics.fill(x, y + r, x + r, y + r + innerHeight, color);
            graphics.fill(x + width - r, y + r, x + width, y + r + innerHeight, color);
        }

        blit(graphics, corners.topLeft(), x, y, r, color);
        blit(graphics, corners.topRight(), x + width - r, y, r, color);
        blit(graphics, corners.bottomLeft(), x, y + height - r, r, color);
        blit(graphics, corners.bottomRight(), x + width - r, y + height - r, r, color);
    }

    public static void outline(GuiGraphicsExtractor graphics,
                               int x, int y, int width, int height,
                               int radius, int thickness, int color) {
        if (width <= 0 || height <= 0 || thickness <= 0 || (color >>> 24) == 0) {
            return;
        }

        int t = Math.min(thickness, Math.min(width, height));
        int r = clampRadius(width, height, radius);
        if (r <= 0 || t >= r) {
            Render2D.outlineRect(graphics, x, y, width, height, t, color);
            return;
        }

        Corners corners = corners(r, t);
        if (corners == null) {
            Render2D.outlineRect(graphics, x, y, width, height, t, color);
            return;
        }

        graphics.fill(x + r, y, x + width - r, y + t, color);
        graphics.fill(x + r, y + height - t, x + width - r, y + height, color);
        graphics.fill(x, y + r, x + t, y + height - r, color);
        graphics.fill(x + width - t, y + r, x + width, y + height - r, color);

        blit(graphics, corners.topLeft(), x, y, r, color);
        blit(graphics, corners.topRight(), x + width - r, y, r, color);
        blit(graphics, corners.bottomLeft(), x, y + height - r, r, color);
        blit(graphics, corners.bottomRight(), x + width - r, y + height - r, r, color);
    }

    /** Layered soft shadow. The layers keep the edge anti-aliased without a blur pass. */
    public static void shadow(GuiGraphicsExtractor graphics,
                              int x, int y, int width, int height,
                              int radius, int spread, int color) {
        int baseAlpha = color >>> 24;
        if (baseAlpha <= 0 || spread <= 0) {
            return;
        }

        for (int layer = spread; layer >= 1; layer -= 2) {
            float factor = (float) (spread - layer + 1) / (spread + 1);
            int alpha = Math.max(1, Math.round(baseAlpha * factor * 0.45F));
            fill(graphics, x - layer, y - layer + 2,
                    width + layer * 2, height + layer * 2,
                    radius + layer, ColorUtils.withAlpha(color, alpha));
        }
    }

    /** Drops cached GPU textures, for example after a resource reload. */
    public static void invalidate() {
        for (Corners corners : CACHE.values()) {
            corners.close();
        }
        CACHE.clear();
    }

    private static Corners corners(int radius, int thickness) {
        Key key = new Key(radius, thickness);
        Corners cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return null;
        }

        try {
            int size = Math.max(4, radius * SUPERSAMPLE);
            NativeImage topLeft = createMask(size, radius, thickness);
            NativeImage topRight = mirror(topLeft, true, false);
            NativeImage bottomLeft = mirror(topLeft, false, true);
            NativeImage bottomRight = mirror(topLeft, true, true);

            Corners corners = new Corners(
                    register(radius, thickness, "tl", topLeft),
                    register(radius, thickness, "tr", topRight),
                    register(radius, thickness, "bl", bottomLeft),
                    register(radius, thickness, "br", bottomRight));
            CACHE.put(key, corners);
            return corners;
        } catch (Throwable throwable) {
            LOGGER.warn("Failed to build rounded-rectangle masks", throwable);
            return null;
        }
    }

    private static NativeImage createMask(int size, int radius, int thickness) {
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, size, size, true);
        float outer = radius;
        float inner = Math.max(0.0F, radius - thickness);

        for (int py = 0; py < size; py++) {
            for (int px = 0; px < size; px++) {
                int covered = 0;
                for (int sy = 0; sy < SUPERSAMPLE; sy++) {
                    for (int sx = 0; sx < SUPERSAMPLE; sx++) {
                        float designX = (px + (sx + 0.5F) / SUPERSAMPLE) / SUPERSAMPLE;
                        float designY = (py + (sy + 0.5F) / SUPERSAMPLE) / SUPERSAMPLE;
                        float dx = designX - radius;
                        float dy = designY - radius;
                        float distance = (float) Math.sqrt(dx * dx + dy * dy);

                        boolean insideOuter = distance <= outer;
                        boolean insideInner = thickness > 0 && distance < inner;
                        if (insideOuter && !insideInner) {
                            covered++;
                        }
                    }
                }

                int alpha = Math.round(255.0F * covered / (SUPERSAMPLE * SUPERSAMPLE));
                image.setPixel(px, py, alpha == 0 ? 0 : (alpha << 24) | 0x00FFFFFF);
            }
        }

        return image;
    }

    private static NativeImage mirror(NativeImage source, boolean horizontal, boolean vertical) {
        int size = source.getWidth();
        NativeImage result = new NativeImage(NativeImage.Format.RGBA, size, size, true);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int srcX = horizontal ? size - 1 - x : x;
                int srcY = vertical ? size - 1 - y : y;
                result.setPixel(x, y, source.getPixel(srcX, srcY));
            }
        }
        return result;
    }

    private static AbstractTexture register(int radius, int thickness,
                                            String corner, NativeImage image) {
        Minecraft minecraft = Minecraft.getInstance();
        Identifier id = Identifier.fromNamespaceAndPath("juiceaddons",
                "gui/aa/" + radius + "_" + thickness + "_" + corner);
        MaskTexture texture = new MaskTexture(id.toString(), image);
        minecraft.getTextureManager().register(id, texture);
        return texture;
    }

    private static void blit(GuiGraphicsExtractor graphics, AbstractTexture texture,
                             int x, int y, int size, int color) {
        if (!(graphics instanceof GuiGraphicsExt ext)) {
            return;
        }

        ext.juiceaddons$blitTextured(RenderPipelines.GUI_TEXTURED,
                texture.getTextureView(), texture.getSampler(),
                x, y, x + size, y + size,
                0.0F, 1.0F, 0.0F, 1.0F, color);
    }

    private static int clampRadius(int width, int height, int radius) {
        return Math.max(0, Math.min(radius, Math.min(width, height) / 2));
    }

    private record Key(int radius, int thickness) {
    }

    private record Corners(AbstractTexture topLeft, AbstractTexture topRight,
                           AbstractTexture bottomLeft, AbstractTexture bottomRight) {
        private void close() {
            this.topLeft.close();
            this.topRight.close();
            this.bottomLeft.close();
            this.bottomRight.close();
        }
    }

    private static final class MaskTexture extends DynamicTexture {
        private MaskTexture(String label, NativeImage image) {
            super(() -> label, image);
            try {
                this.sampler = RenderSystem.getSamplerCache().getSampler(
                        AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                        FilterMode.LINEAR, FilterMode.LINEAR, false);
            } catch (Throwable ignored) {
                // The default sampler is still usable; custom samplers are just smoother.
            }
        }
    }
}
