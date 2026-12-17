package com.example.coconut;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

final class Gfx {
    private Gfx() {
    }

    static void circle(GuiGraphics g, int cx, int cy, int r, int argb) {
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.sqrt((double) r * r - (double) dy * dy);
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, argb);
        }
    }

    /** Filled rounded rectangle. */
    static void rrect(GuiGraphics g, int x1, int y1, int x2, int y2, int r, int argb) {
        int w = x2 - x1;
        int h = y2 - y1;
        if (w <= 0 || h <= 0) return;
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        if (r == 0) {
            g.fill(x1, y1, x2, y2, argb);
            return;
        }
        for (int i = 0; i < r; i++) {
            double d = r - i - 0.5;
            int dx = r - (int) Math.round(Math.sqrt((double) r * r - d * d));
            g.fill(x1 + dx, y1 + i, x2 - dx, y1 + i + 1, argb);
            g.fill(x1 + dx, y2 - i - 1, x2 - dx, y2 - i, argb);
        }
        g.fill(x1, y1 + r, x2, y2 - r, argb);
    }

    static int alpha(int color, int a) {
        return ((Math.max(0, Math.min(255, a)) & 0xFF) << 24) | (color & 0xFFFFFF);
    }

    static int lerp(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int aa = (int) Mth.lerp(t, (a >>> 24) & 0xFF, (b >>> 24) & 0xFF);
        int r = (int) Mth.lerp(t, (a >> 16) & 0xFF, (b >> 16) & 0xFF);
        int g = (int) Mth.lerp(t, (a >> 8) & 0xFF, (b >> 8) & 0xFF);
        int bl = (int) Mth.lerp(t, a & 0xFF, b & 0xFF);
        return (aa << 24) | (r << 16) | (g << 8) | bl;
    }

    static int rainbow(float offset) {
        float hue = ((System.currentTimeMillis() % 4000L) / 4000f + offset) % 1f;
        return 0xFF000000 | Mth.hsvToRgb(hue, 0.6f, 1f);
    }
}
