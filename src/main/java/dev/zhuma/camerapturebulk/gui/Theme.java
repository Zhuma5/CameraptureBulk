package dev.zhuma.camerapturebulk.gui;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Colours and two little drawing helpers, so both screens look like they came from the same mod.
 * Everything is the plain grey vanilla container palette: no bevels that don't exist in the game.
 */
final class Theme {
    static final int PANEL = 0xFFC6C6C6;
    static final int SUNKEN = 0xFF8B8B8B;
    static final int TEXT = 0xFF383838;
    static final int MUTED = 0xFF5A5A5A;
    static final int GOOD = 0xFF1F6E1F;
    static final int WARN = 0xFF7A5A00;
    static final int BAD = 0xFF9E2A2A;
    static final int BAR = 0xFF4C9A4C;
    static final int ROW_TINT = 0x12000000;

    private static final int HIGHLIGHT = 0xFFFFFFFF;
    private static final int SHADOW = 0xFF555555;
    private static final int OUTLINE = 0xFF3A3A3A;

    private Theme() {
    }

    /** A raised container panel with a hard outline. */
    static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, OUTLINE);
        graphics.fill(x, y, x + width, y + height, PANEL);
        graphics.hLine(x, x + width - 1, y, HIGHLIGHT);
        graphics.vLine(x, y, y + height - 1, HIGHLIGHT);
        graphics.hLine(x, x + width - 1, y + height - 1, SHADOW);
        graphics.vLine(x + width - 1, y, y + height - 1, SHADOW);
    }

    /** A sunken area, like a container's slot region. */
    static void sunken(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, SUNKEN);
        graphics.hLine(x, x + width - 1, y, SHADOW);
        graphics.vLine(x, y, y + height - 1, SHADOW);
        graphics.hLine(x, x + width - 1, y + height - 1, HIGHLIGHT);
        graphics.vLine(x + width - 1, y, y + height - 1, HIGHLIGHT);
    }
}
