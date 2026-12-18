package me.micahcode.hqtiers.client.leaderboard;

import me.micahcode.soloconfiglib.api.Theme;
import me.micahcode.soloconfiglib.api.gui.Draw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** What the leaderboard, stats and compare screens have in common. */
final class ScreenStyle {
    static final int HEADER_TOP = 8;
    static final int HEADER_BOTTOM = HEADER_TOP + 40;
    static final int FACE = 24;
    private static final int MAX_WIDTH = 540;

    private ScreenStyle() {}

    static int panelWidth(int screenWidth) {
        return Math.min(MAX_WIDTH, Math.max(1, screenWidth - 16));
    }

    static Draw draw(GuiGraphicsExtractor ctx) {
        return new Draw(ctx, Minecraft.getInstance().font, Theme.GOLD);
    }

    static void background(GuiGraphicsExtractor ctx, int width, int height) {
        ctx.fill(0, 0, width, height, 0xF0100C05);
    }

    static void header(GuiGraphicsExtractor ctx, int left, int right) {
        ctx.fillGradient(left, HEADER_TOP, right, HEADER_BOTTOM, 0xEE33260F, 0xDD2A1E0C);
        ctx.fill(left, HEADER_BOTTOM - 1, right, HEADER_BOTTOM, 0x66D4AF37);
        ctx.fill(left, HEADER_TOP, right, HEADER_TOP + 1, 0xFFD4AF37);
    }
}
