package cn.xiaozhou233.juiceaddons.render;

import cn.xiaozhou233.juiceaddons.mixin.FontManagerAccessor;
import cn.xiaozhou233.juiceaddons.mixin.MinecraftAccessor;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * TTF font access for the custom UI layer.
 *
 * <p>Font definitions live in {@code assets/juiceaddons/font}. Montserrat is
 * used for Latin text and Noto Sans SC is the CJK fallback. The vanilla font is
 * used when a font set cannot be loaded.</p>
 *
 * <p>Sizes passed to this class are design pixels. They are multiplied by
 * {@link #FONT_SIZE_SCALE} so the reference layout does not look oversized in
 * Minecraft's GUI coordinate space.</p>
 */
@Environment(EnvType.CLIENT)
public final class FontRenderer {
    public static final float BASE_SIZE = 24.0F;
    public static final float FONT_SIZE_SCALE = 0.82F;
    /** Positive values move text down; this compensates for the TTF ascent. */
    public static final float BASELINE_OFFSET = 0.04F;

    private static final Logger LOGGER = LoggerFactory.getLogger("juiceaddons/gui-font");
    private static final Identifier REGULAR_ID = Identifier.fromNamespaceAndPath("juiceaddons", "ui_regular");
    private static final Identifier MEDIUM_ID = Identifier.fromNamespaceAndPath("juiceaddons", "ui_medium");
    private static final Identifier BOLD_ID = Identifier.fromNamespaceAndPath("juiceaddons", "ui_bold");

    private static boolean initialized;
    private static Font regular;
    private static Font medium;
    private static Font bold;

    private FontRenderer() {
    }

    public enum Weight {
        REGULAR,
        MEDIUM,
        BOLD
    }

    public static Font get(Weight weight) {
        ensureInitialized();
        return switch (weight) {
            case REGULAR -> regular;
            case MEDIUM -> medium;
            case BOLD -> bold;
        };
    }

    public static Font regular() {
        return get(Weight.REGULAR);
    }

    public static Font medium() {
        return get(Weight.MEDIUM);
    }

    public static Font bold() {
        return get(Weight.BOLD);
    }

    public static void invalidate() {
        initialized = false;
        regular = null;
        medium = null;
        bold = null;
    }

    public static float scale(Font font, float designSize) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean vanilla = minecraft != null && font == minecraft.font;
        float base = vanilla ? 9.0F : BASE_SIZE;
        float factor = vanilla ? 1.0F : FONT_SIZE_SCALE;
        return designSize * factor / base;
    }

    public static int lineHeight(Font font, float designSize) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean vanilla = minecraft != null && font == minecraft.font;
        float factor = vanilla ? 1.0F : FONT_SIZE_SCALE;
        return Math.max(1, Math.round(designSize * factor));
    }

    public static int width(Font font, String text, float designSize) {
        if (font == null || text == null || text.isEmpty()) {
            return 0;
        }
        return Math.round(font.width(text) * scale(font, designSize));
    }

    public static float centeredY(Font font, float top, float height, float designSize) {
        return top + (height - lineHeight(font, designSize)) / 2.0F;
    }

    public static void draw(GuiGraphicsExtractor graphics, Font font, String text,
                            float x, float y, float designSize, int color,
                            boolean shadow) {
        if (font == null || text == null || text.isEmpty()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        float offset = minecraft != null && font == minecraft.font
                ? 0.0F : designSize * BASELINE_OFFSET;
        float textScale = scale(font, designSize);

        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y + offset);
        graphics.pose().scale(textScale, textScale);
        graphics.text(font, text, 0, 0, color, shadow);
        graphics.pose().popMatrix();
    }

    public static void drawCentered(GuiGraphicsExtractor graphics, Font font, String text,
                                    float centerX, float y, float designSize,
                                    int color, boolean shadow) {
        int width = width(font, text, designSize);
        draw(graphics, font, text, centerX - width / 2.0F, y,
                designSize, color, shadow);
    }

    public static void drawRight(GuiGraphicsExtractor graphics, Font font, String text,
                                 float rightX, float y, float designSize,
                                 int color, boolean shadow) {
        int width = width(font, text, designSize);
        draw(graphics, font, text, rightX - width, y, designSize, color, shadow);
    }

    /** Shortens text so it fits the given design-pixel width. */
    public static String trim(Font font, String text, float maxWidth, float designSize) {
        if (text == null || maxWidth <= 0.0F) {
            return "";
        }
        if (width(font, text, designSize) <= maxWidth) {
            return text;
        }

        String ellipsis = "...";
        float budget = maxWidth - width(font, ellipsis, designSize);
        if (budget <= 0.0F) {
            return "";
        }

        int end = text.length();
        while (end > 0 && width(font, text.substring(0, end), designSize) > budget) {
            end--;
        }
        return text.substring(0, end) + ellipsis;
    }

    private static void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;

        Minecraft minecraft = Minecraft.getInstance();
        Font fallback = minecraft == null ? null : minecraft.font;
        if (minecraft == null) {
            regular = fallback;
            medium = fallback;
            bold = fallback;
            return;
        }

        try {
            FontManagerAccessor manager = (FontManagerAccessor)
                    ((MinecraftAccessor) minecraft).juiceaddons$getFontManager();
            regular = load(manager, REGULAR_ID, fallback);
            medium = load(manager, MEDIUM_ID, fallback);
            bold = load(manager, BOLD_ID, fallback);
        } catch (Throwable throwable) {
            LOGGER.warn("Custom fonts are unavailable, using the vanilla font", throwable);
            regular = fallback;
            medium = fallback;
            bold = fallback;
        }
    }

    private static Font load(FontManagerAccessor manager, Identifier id, Font fallback) {
        FontSet set = manager.juiceaddons$getFontSets().get(id);
        if (set == null) {
            LOGGER.warn("Missing font set {}, using the vanilla font", id);
            return fallback;
        }
        return new Font(new SetProvider(set));
    }

    private record SetProvider(FontSet set) implements Font.Provider {
        @Override
        public GlyphSource glyphs(FontDescription description) {
            return this.set.source(false);
        }

        @Override
        public EffectGlyph effect() {
            return this.set.whiteGlyph();
        }
    }
}
