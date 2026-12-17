package com.example.coconut;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

import java.util.EnumMap;
import java.util.Map;

/** Smooth UI text (the bundled Inter font) and a few drawing helpers. */
final class Ui {
    enum F {
        REG("ui"), BOLD("ui_bold"), SMALL("ui_small"), H2("ui_h2"), TITLE("ui_title");

        final String id;

        F(String id) {
            this.id = id;
        }
    }

    private static final Map<F, FontDescription> FONTS = new EnumMap<>(F.class);

    private Ui() {
    }

    private static FontDescription desc(F f) {
        return FONTS.computeIfAbsent(f, k -> new FontDescription.Resource(Identifier.fromNamespaceAndPath("coconut", k.id)));
    }

    static boolean smooth() {
        return Theme.num("Smooth Font", 1) >= 0.5;
    }

    static Component comp(String s, F f) {
        if (!smooth()) return Component.literal(s);
        FontDescription d = desc(f);
        return Component.literal(s).withStyle(st -> st.withFont(d));
    }

    static int w(Font font, String s, F f) {
        return font.width(comp(s, f));
    }

    static void text(GuiGraphics g, Font font, String s, int x, int y, int color, F f) {
        g.drawString(font, comp(s, f), x, y, color, false);
    }

    /** Soft drop shadow under a rounded box. */
    static void shadow(GuiGraphics g, int x1, int y1, int x2, int y2, int r, int color, int spread) {
        int base = (color >>> 24) & 255;
        for (int i = spread; i >= 1; i--) {
            int a = (int) (base * (1.0 - (double) i / (spread + 1)) * 0.35);
            Gfx.rrect(g, x1 - i, y1 - i + 3, x2 + i, y2 + i + 3, r + i, Gfx.alpha(color, a));
        }
    }

    /** Coloured glow around a rounded box. */
    static void glow(GuiGraphics g, int x1, int y1, int x2, int y2, int r, int color, int spread, float strength) {
        for (int i = spread; i >= 1; i--) {
            int a = (int) (110 * strength * (1.0 - (double) i / (spread + 1)) * 0.5);
            Gfx.rrect(g, x1 - i, y1 - i, x2 + i, y2 + i, r + i, Gfx.alpha(color, a));
        }
    }
}
