package me.micahcode.hqtiers.client.leaderboard;

import net.minecraft.util.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class LoadingVisuals {
    private LoadingVisuals() {}

    static long now() {
        return Util.getMillis();
    }

    static String dots() {
        return ".".repeat((int) (now() / 320 % 4));
    }

    static float ease(long elapsed, long duration) {
        if (elapsed <= 0) return 0f;
        if (elapsed >= duration) return 1f;
        float t = 1f - (float) elapsed / duration;
        return 1f - t * t * t;
    }

    static int fade(int argb, float alpha) {
        int a = Math.round((argb >>> 24) * Math.clamp(alpha, 0f, 1f));
        return a << 24 | argb & 0xFFFFFF;
    }

    private static final int[][] RING = {{0, 0}, {1, 0}, {2, 0}, {2, 1}, {2, 2}, {1, 2}, {0, 2}, {0, 1}};
    private static final float[] TRAIL = {1f, 0.7f, 0.45f, 0.25f, 0.12f, 0.12f, 0.12f, 0.12f};

    static void spinner(GuiGraphicsExtractor ctx, int cx, int cy, int color) {
        long step = now() / 85;
        int left = cx - 4;
        int top = cy - 4;
        for (int i = 0; i < RING.length; i++) {
            int age = (int) Math.floorMod(step - i, (long) RING.length);
            int x = left + RING[i][0] * 3;
            int y = top + RING[i][1] * 3;
            ctx.fill(x, y, x + 2, y + 2, fade(color, TRAIL[age]));
        }
        float pulse = 0.25f + 0.25f * (float) Math.sin(now() / 260.0);
        ctx.fill(left + 3, top + 3, left + 5, top + 5, fade(color, pulse));
    }

    static void marquee(GuiGraphicsExtractor ctx, int x1, int y, int x2, int color) {
        int width = x2 - x1;
        if (width <= 8) return;
        double phase = now() % 1600L / 1600.0 * Math.PI * 2;
        float position = 0.5f - 0.5f * (float) Math.cos(phase);
        int direction = Math.sin(phase) >= 0 ? 1 : -1;
        int head = x1 + Math.round((width - 3) * position);
        ctx.fill(x1, y, x2, y + 1, fade(color, 0.12f));
        for (int i = 9; i >= 0; i--) {
            int x = head - direction * i * 3;
            if (x < x1 || x + 3 > x2) continue;
            ctx.fill(x, y, x + 3, y + 1, fade(color, 1f - i / 10f));
        }
    }

    static void message(GuiGraphicsExtractor ctx, Font font, String text, int cx, int y, int color) {
        int textWidth = font.width(text + "...");
        int x = cx - (textWidth + 14) / 2 + 14;
        spinner(ctx, x - 8, y + 4, color);
        ctx.text(font, text + dots(), x, y, color, true);
    }

    static void panel(GuiGraphicsExtractor ctx, Font font, String text, int cx, int cy) {
        int half = (font.width(text + "...") + 34) / 2;
        ctx.fill(cx - half - 1, cy - 12, cx + half + 1, cy + 12, 0xFF6B5520);
        ctx.fill(cx - half, cy - 11, cx + half, cy + 11, 0xF215120D);
        ctx.fill(cx - half, cy - 11, cx + half, cy - 10, 0xFFD4AF37);
        message(ctx, font, text, cx, cy - 3, 0xFFFFD86B);
    }

    static void shimmer(GuiGraphicsExtractor ctx, int x1, int y1, int x2, int y2, int base, long offset) {
        if (x2 <= x1 || y2 <= y1) return;
        ctx.fill(x1, y1, x2, y2, base);
        int width = x2 - x1;
        int band = Math.max(16, width / 3);
        int pos = (int) Math.floorMod((now() + offset) / 5, (long) width + band * 2L) - band;
        for (int s = 0; s < band; s += 2) {
            int x = x1 + pos + s;
            if (x + 2 <= x1 || x >= x2) continue;
            float strength = 1f - Math.abs(s - band / 2f) / (band / 2f);
            ctx.fill(Math.max(x1, x), y1, Math.min(x2, x + 2), y2, fade(0x2CFFF4CC, strength));
        }
    }
}
