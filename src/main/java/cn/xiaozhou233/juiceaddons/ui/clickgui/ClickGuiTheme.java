package cn.xiaozhou233.juiceaddons.ui.clickgui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * Flat dark theme shared by every ClickGUI component.
 */
@Environment(EnvType.CLIENT)
public final class ClickGuiTheme {
    public static final int PANEL_WIDTH = 150;
    public static final int HEADER_HEIGHT = 18;
    public static final int ROW_HEIGHT = 16;
    public static final int GROUP_HEIGHT = 12;
    public static final int PANEL_GAP = 8;
    public static final int SETTING_INDENT = 10;
    public static final int SEARCH_WIDTH = 200;
    public static final int SEARCH_HEIGHT = 18;

    public static final int BACKDROP = 0x8C000000;
    public static final int PANEL = 0xFF151515;
    public static final int PANEL_BORDER = 0xFF2C2C2C;
    public static final int HEADER = 0xFF1D1D1D;
    public static final int HEADER_HOVER = 0xFF262626;
    public static final int ROW_HOVER = 0xFF232323;
    public static final int ROW_ENABLED = 0xFF2A2A2A;
    public static final int SUBTLE = 0xFF242424;
    public static final int ACCENT = 0xFFFFFFFF;
    public static final int TEXT = 0xFFE6E6E6;
    public static final int TEXT_DIM = 0xFF8C8C8C;
    public static final int TEXT_MUTED = 0xFF6E6E6E;
    public static final int TRACK = 0xFF2E2E2E;
    public static final int BORDER_LIGHT = 0xFF3A3A3A;
    public static final int CONFLICT = 0xFFE06A6A;
    public static final int SEARCH_BG = 0xFF101010;
    public static final int SCROLLBAR = 0xFF3A3A3A;

    private ClickGuiTheme() {
    }
}
