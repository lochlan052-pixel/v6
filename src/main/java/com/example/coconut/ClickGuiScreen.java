package com.example.coconut;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Coconut Hub: floating glass panel, rail navigation, module cards and a slide-out settings drawer. */
public class ClickGuiScreen extends Screen {
    private interface Action {
        void run(int button, double mx, double my);
    }

    private interface DragFn {
        void drag(double mx, double my);
    }

    private record Hit(float x1, float y1, float x2, float y2, Action action) {
    }

    private record AK(Object o, String t) {
    }

    private enum Page { HOME, CATEGORY, BLOCKS, KEYBINDS, HUD, THEMES, STATS, NOTIFS, LIBRARY }

    private record Nav(String label, int color, String letter, Page page, int cat) {
    }

    private static final class Field {
        String text = "";
        final String hint;
        final int max;

        Field(String hint, int max) {
            this.hint = hint;
            this.max = max;
        }
    }

    private static final Feature.Category[] CATS = Feature.Category.values();
    private static final List<Nav> NAV = new ArrayList<>();

    static {
        NAV.add(new Nav("Home", 0xFF7B5CFF, "H", Page.HOME, -1));
        for (int i = 0; i < CATS.length; i++) {
            NAV.add(new Nav(CATS[i].label, CATS[i].color, CATS[i].label.substring(0, 1), Page.CATEGORY, i));
        }
        NAV.add(new Nav("Block ESP", 0xFF5CE1E6, "B", Page.BLOCKS, -1));
        NAV.add(new Nav("Keybinds", 0xFFFFC857, "K", Page.KEYBINDS, -1));
        NAV.add(new Nav("HUD Editor", 0xFF6CB6FF, "E", Page.HUD, -1));
        NAV.add(new Nav("Themes", 0xFFFF6FB5, "T", Page.THEMES, -1));
        NAV.add(new Nav("Statistics", 0xFF3DDC97, "S", Page.STATS, -1));
        NAV.add(new Nav("Notifications", 0xFFFF9F43, "N", Page.NOTIFS, -1));
        NAV.add(new Nav("Library", 0xFFB26BFF, "L", Page.LIBRARY, -1));
    }

    private static final int RAIL = 176;
    private static final int DRAWER = 310;
    private static final int[][] PALETTE = {{123, 92, 255}, {255, 111, 181}, {61, 220, 151}, {77, 163, 255}, {255, 159, 67},
            {255, 200, 87}, {255, 77, 109}, {92, 225, 230}, {230, 230, 240}, {150, 150, 170}};

    private static int navIndex = 0;
    private static int filter = 0;

    private final List<Hit> hits = new ArrayList<>();
    private final Map<AK, Float> anims = new HashMap<>();
    private DragFn dragFn;
    private float u = 1f, vw, vh, dt = 0.016f;
    private long lastNs = System.nanoTime();
    private float px, py, pw, ph, bodyTop, bodyBot, cx0, cx1;
    private float scrollT, scrollS, drawerT, drawerS;
    private float clipT = -10000, clipB = 10000;
    private float slide = 1f;

    private Feature selected;
    private Feature binding;
    private Feature pendingBind;
    private String hoverDesc = "";
    private String status = "";
    private long statusUntil;
    private int profile = 1;

    private final Field search = new Field("Search...", 40);
    private final Field[] macroF = new Field[4];
    private Field focus;

    private List<Block> allBlocks;
    private List<Block> shownBlocks = new ArrayList<>();
    private String shownQuery;

    private record Fx(double x, double y, long t) {
    }

    private final List<Fx> fx = new ArrayList<>();
    private final long openTime = System.currentTimeMillis();
    private boolean closing;
    private long closeTime;
    private static final double ANIM_MS = 200;

    // star field
    private static final int STARS = 170;
    private final float[] sx = new float[STARS];
    private final float[] sy = new float[STARS];
    private final float[] sd = new float[STARS];
    private final float[] sp = new float[STARS];
    private double shootStart = -100;
    private double shootNext = 3;
    private float shootX, shootY;
    private final Random rnd = new Random();

    public ClickGuiScreen() {
        super(Component.literal("Coconut Client"));
        Random r = new Random(1337);
        for (int i = 0; i < STARS; i++) {
            sx[i] = r.nextFloat();
            sy[i] = r.nextFloat();
            sd[i] = 0.2f + r.nextFloat() * 0.8f;
            sp[i] = r.nextFloat() * 6.28f;
        }
        for (int i = 0; i < 4; i++) {
            macroF[i] = new Field("Text or /command", 200);
            macroF[i].text = CoconutClient.CONFIG.macros.get(i);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void removed() {
        Features.save();
    }

    // ================================================================ helpers

    private static int ri(float v) {
        return Math.round(v);
    }

    private float an(Object o, String t, float target, float k) {
        if (anims.size() > 6000) anims.clear();
        AK key = new AK(o, t);
        float v = anims.getOrDefault(key, target);
        v += (target - v) * (1f - (float) Math.exp(-k * dt));
        if (Math.abs(target - v) < 0.003f) v = target;
        anims.put(key, v);
        return v;
    }

    private void box(GuiGraphics g, float x1, float y1, float x2, float y2, int r, int col) {
        Gfx.rrect(g, ri(x1), ri(y1), ri(x2), ri(y2), r, col);
    }

    private void tx(GuiGraphics g, String s, float x, float y, int col, Ui.F f) {
        Ui.text(g, this.font, s, ri(x), ri(y), col, f);
    }

    private int tw(String s, Ui.F f) {
        return Ui.w(this.font, s, f);
    }

    private void txc(GuiGraphics g, String s, float cx, float y, int col, Ui.F f) {
        tx(g, s, cx - tw(s, f) / 2f, y, col, f);
    }

    private String fit(String s, float maxW, Ui.F f) {
        if (tw(s, f) <= maxW) return s;
        while (s.length() > 1 && tw(s + "...", f) > maxW) s = s.substring(0, s.length() - 1);
        return s + "...";
    }

    private void clip(GuiGraphics g, float x1, float y1, float x2, float y2) {
        var ps = g.pose();
        ps.pushMatrix();
        ps.identity();
        g.enableScissor(ri(x1 * u), ri(y1 * u), ri(x2 * u), ri(y2 * u));
        ps.popMatrix();
    }

    private void unclip(GuiGraphics g) {
        g.disableScissor();
    }

    private void hit(float x1, float y1, float x2, float y2, float top, float bottom, Action a) {
        float a1 = Math.max(y1, top);
        float a2 = Math.min(y2, bottom);
        if (a2 > a1) hits.add(new Hit(x1, a1, x2, a2, a));
    }

    private void hit(float x1, float y1, float x2, float y2, Action a) {
        hits.add(new Hit(x1, y1, x2, y2, a));
    }

    private boolean over(float mx, float my, float x1, float y1, float x2, float y2) {
        return mx >= x1 && mx < x2 && my >= y1 && my < y2;
    }

    private static List<Feature.Setting> vis(Feature f) {
        boolean expert = Theme.num("Expert Mode", 0) >= 0.5;
        List<Feature.Setting> out = new ArrayList<>();
        for (Feature.Setting st : f.settings) if (!st.advanced) out.add(st);
        if (expert) for (Feature.Setting st : f.settings) if (st.advanced) out.add(st);
        return out;
    }

    private String q() {
        return search.text.toLowerCase().trim();
    }

    private boolean matches(Feature f) {
        String q = q();
        return q.isEmpty() || f.name.toLowerCase().contains(q) || f.description.toLowerCase().contains(q);
    }

    private void setStatus(String s) {
        status = s;
        statusUntil = System.currentTimeMillis() + 3000;
    }

    private int accent(float off) {
        return Theme.accent(off);
    }

    // ================================================================ input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x() / u;
        double my = event.y() / u;
        int btn = event.button();
        focus = null;
        binding = null;
        pendingBind = null;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (mx >= h.x1 && mx < h.x2 && my >= h.y1 && my < h.y2) {
                h.action.run(btn, mx, my);
                if (pendingBind != null) binding = pendingBind;
                clickFx(event.x(), event.y());
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragFn != null) {
            dragFn.drag(event.x() / u, event.y() / u);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragFn = null;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        double mx = x / u;
        if (selected != null && mx > px + pw - DRAWER) drawerT = Math.max(0, drawerT - (float) scrollY * 34f);
        else scrollT = Math.max(0, scrollT - (float) scrollY * 40f);
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (focus != null) {
            int cp = event.codepoint();
            if (cp >= 32 && cp != 127 && focus.text.length() < focus.max) {
                focus.text += new String(Character.toChars(cp));
                fieldChanged();
            }
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int k = event.key();
        if (binding != null) {
            if (k == GLFW.GLFW_KEY_BACKSPACE || k == GLFW.GLFW_KEY_DELETE) bindKey(binding, -1);
            else if (k != GLFW.GLFW_KEY_ESCAPE) bindKey(binding, k);
            binding = null;
            return true;
        }
        if (focus != null) {
            if (k == GLFW.GLFW_KEY_BACKSPACE) {
                if (!focus.text.isEmpty()) focus.text = focus.text.substring(0, focus.text.length() - 1);
                fieldChanged();
            } else if (k == GLFW.GLFW_KEY_ENTER || k == GLFW.GLFW_KEY_KP_ENTER || k == GLFW.GLFW_KEY_ESCAPE) {
                focus = null;
            } else if (k == GLFW.GLFW_KEY_V && (event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0) {
                String clip = this.minecraft.keyboardHandler.getClipboard();
                if (clip != null) {
                    String add = clip.replace("\n", " ").replace("\r", "");
                    int room = focus.max - focus.text.length();
                    focus.text += add.substring(0, Math.min(room, add.length()));
                    fieldChanged();
                }
            }
            return true;
        }
        if (k == GLFW.GLFW_KEY_ESCAPE && selected != null) {
            selected = null;
            return true;
        }
        if (k == GLFW.GLFW_KEY_RIGHT_SHIFT) {
            onClose();
            return true;
        }
        if (k == GLFW.GLFW_KEY_F && (event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0) {
            focus = search;
            return true;
        }
        return super.keyPressed(event);
    }

    private void fieldChanged() {
        for (int i = 0; i < 4; i++) {
            if (focus == macroF[i]) CoconutClient.CONFIG.macros.set(i, macroF[i].text);
        }
        if (focus == search) scrollT = 0;
    }

    private void bindKey(Feature f, int code) {
        KeyMapping km = CoconutClient.KEYS.get(f);
        if (km == null) return;
        km.setKey(code < 0 ? InputConstants.UNKNOWN : InputConstants.Type.KEYSYM.getOrCreate(code));
        KeyMapping.resetMapping();
        this.minecraft.options.save();
        setStatus(f.name + " key: " + keyLabel(f));
    }

    private String keyLabel(Feature f) {
        KeyMapping km = CoconutClient.KEYS.get(f);
        if (km == null || km.isUnbound()) return "None";
        return km.getTranslatedKeyMessage().getString();
    }

    private boolean conflict(Feature f) {
        KeyMapping km = CoconutClient.KEYS.get(f);
        if (km == null || km.isUnbound()) return false;
        for (Map.Entry<Feature, KeyMapping> en : CoconutClient.KEYS.entrySet()) {
            if (en.getKey() != f && km.same(en.getValue())) return true;
        }
        return false;
    }

    private float openAmount() {
        if (Theme.num("Open Animation", 1) < 0.5) return 1f;
        long now = System.currentTimeMillis();
        double t = closing ? 1 - (now - closeTime) / ANIM_MS : (now - openTime) / ANIM_MS;
        t = Math.max(0, Math.min(1, t));
        return (float) (t * (2 - t));
    }

    @Override
    public void onClose() {
        if (!closing && Theme.num("Open Animation", 1) >= 0.5) {
            closing = true;
            closeTime = System.currentTimeMillis();
        } else {
            super.onClose();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (closing && System.currentTimeMillis() - closeTime >= ANIM_MS) super.onClose();
    }

    private void clickFx(double x, double y) {
        if (Theme.num("Click Effects", 1) >= 0.5) {
            fx.add(new Fx(x, y, System.currentTimeMillis()));
            while (fx.size() > 24) fx.remove(0);
        }
        if (Theme.num("UI Sounds", 0) >= 0.5 && this.minecraft != null) {
            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
        }
    }

    private void drawFx(GuiGraphics g) {
        long now = System.currentTimeMillis();
        fx.removeIf(f -> now - f.t() > 500);
        for (Fx f : fx) {
            double age = (now - f.t()) / 500.0;
            int cx = (int) f.x();
            int cy = (int) f.y();
            int rad = (int) ((3 + age * 24) * Math.max(1f, u * 1.5f));
            Gfx.circle(g, cx, cy, rad, Gfx.alpha(Theme.accent(0.4f), (int) (100 * (1 - age))));
            for (int k = 0; k < 8; k++) {
                double ang = k * 0.785 + (f.t() % 100) / 16.0;
                int sxp = (int) (cx + Math.cos(ang) * age * 34 * u * 1.5);
                int syp = (int) (cy + Math.sin(ang) * age * 34 * u * 1.5);
                g.fill(sxp, syp, sxp + 2, syp + 2, Gfx.alpha(0xFFFFFFFF, (int) (230 * (1 - age))));
            }
        }
    }

    // ================================================================ render

    @Override
    public void render(GuiGraphics g, int rmx, int rmy, float delta) {
        long now = System.nanoTime();
        dt = Math.min(0.1f, (now - lastNs) / 1.0e9f);
        lastNs = now;
        hits.clear();
        hoverDesc = "";

        double t = now / 1.0e9;
        drawSpace(g, t);

        float uiScale = (float) Theme.num("UI Scale", 1.0);
        float targetH = 470f / uiScale;
        u = this.height / targetH;
        vw = this.width / u;
        vh = this.height / u;
        float mx = rmx / u;
        float my = rmy / u;

        pw = Math.min(vw - 24, 860);
        ph = Math.min(vh - 24, 450);
        px = (vw - pw) / 2f;
        py = (vh - ph) / 2f;

        var ps = g.pose();
        ps.pushMatrix();
        ps.scale(u, u);
        drawPanel(g, mx, my);
        ps.popMatrix();

        drawFx(g);
        float open = openAmount();
        if (open < 1f) g.fill(0, 0, this.width, this.height, Gfx.alpha(themeTop(), (int) ((1 - open) * 255)));
    }

    private int themeTop() {
        return switch ((int) Theme.num("Theme", 0)) {
            case 1 -> 0xFF0B0221;
            case 2 -> 0xFF03120F;
            case 3 -> 0xFF140505;
            default -> 0xFF04061A;
        };
    }

    private int themeBottom() {
        return switch ((int) Theme.num("Theme", 0)) {
            case 1 -> 0xFF3A0B3F;
            case 2 -> 0xFF0B3A4A;
            case 3 -> 0xFF4A1A05;
            default -> 0xFF1B0B3A;
        };
    }

    private void drawSpace(GuiGraphics g, double t) {
        int w = this.width;
        int h = this.height;
        boolean stars = Theme.num("Stars", 1) >= 0.5;
        boolean planets = Theme.num("Planets", 1) >= 0.5;
        boolean shooting = Theme.num("Shooting Stars", 1) >= 0.5;
        double speed = Theme.num("Star Speed", 1.0);
        g.fillGradient(0, 0, w, h, themeTop(), themeBottom());
        Gfx.circle(g, (int) (w * 0.2), (int) (h * 0.3), (int) (h * 0.35), Gfx.alpha(Theme.accent1(), 0x14));
        Gfx.circle(g, (int) (w * 0.8), (int) (h * 0.75), (int) (h * 0.4), Gfx.alpha(Theme.accent2(), 0x14));
        if (planets) {
            int py2 = (int) (h * 0.82 + Math.sin(t * 0.3) * 3);
            int pr = h / 9;
            Gfx.circle(g, (int) (w * 0.06), py2, pr, 0xFF5B3FD6);
            Gfx.circle(g, (int) (w * 0.06) - pr / 4, py2 - pr / 4, pr * 2 / 3, 0x407F6BFF);
            Gfx.circle(g, (int) (w * 0.06) + pr / 3, py2 + pr / 3, pr / 2, 0x55120A3A);
            int py3 = (int) (h * 0.18 + Math.cos(t * 0.25) * 3);
            int pr2 = h / 18;
            Gfx.circle(g, (int) (w * 0.95), py3, pr2, 0xFFE8803A);
            Gfx.circle(g, (int) (w * 0.95) - pr2 / 4, py3 - pr2 / 4, pr2 * 2 / 3, 0x40FFD9A0);
        }
        if (stars) {
            for (int i = 0; i < STARS; i++) {
                double fx2 = (sx[i] + t * 0.004 * speed * sd[i]) % 1.0;
                int x = (int) (fx2 * w);
                int y = (int) (sy[i] * h);
                double tw = Math.sin(t * 2.0 + sp[i]);
                int a = (int) (90 + 160 * sd[i] * (0.5 + 0.5 * tw * tw));
                int col = Gfx.alpha(0xFFFFFFFF, Math.min(255, a));
                int sz = sd[i] > 0.7f ? 2 : 1;
                g.fill(x, y, x + sz, y + sz, col);
            }
        }
        if (shooting) {
            if (t > shootNext) {
                shootStart = t;
                shootNext = t + 3 + rnd.nextDouble() * 5;
                shootX = rnd.nextFloat() * w * 0.7f;
                shootY = rnd.nextFloat() * h * 0.4f;
            }
            double k = (t - shootStart) / 0.9;
            if (k >= 0 && k <= 1) {
                for (int i = 0; i < 16; i++) {
                    double kk = k - i * 0.012;
                    if (kk < 0) break;
                    int x = (int) (shootX + kk * w * 0.45);
                    int y = (int) (shootY + kk * h * 0.3);
                    int a = (int) (255 * (1 - i / 16.0) * (1 - k * 0.5));
                    g.fill(x, y, x + 2, y + 2, Gfx.alpha(0xFFDDEEFF, a));
                }
            }
        }
    }

    // ================================================================ panel

    private void drawPanel(GuiGraphics g, float mx, float my) {
        float opacity = (float) Theme.num("Panel Opacity", 0.82);
        int r = 14;
        Ui.shadow(g, ri(px), ri(py), ri(px + pw), ri(py + ph), r, 0xFF000000, 14);
        box(g, px - 1, py - 1, px + pw + 1, py + ph + 1, r + 1, Gfx.alpha(0xFFFFFFFF, 0x26));
        box(g, px, py, px + pw, py + ph, r, Gfx.alpha(0xFF0B0D1E, (int) (opacity * 255)));
        // accent line along the top edge
        for (int i = 0; i < (int) pw - 2 * r; i += 3) {
            g.fill(ri(px + r + i), ri(py), ri(px + r + i + 3), ri(py + 1), Gfx.alpha(accent(i / pw), 0xC0));
        }

        drawRail(g, mx, my);

        cx0 = px + RAIL + 16;
        cx1 = px + pw - 16;
        float footerH = 26;
        bodyBot = py + ph - footerH - 4;

        Nav nav = NAV.get(navIndex);
        // slide-in for page changes
        slide += (0f - slide) * (1f - (float) Math.exp(-14 * dt));
        if (Math.abs(slide) < 0.2f) slide = 0f;
        float ox = slide;

        clipT = -10000;
        clipB = 10000;
        drawHeader(g, nav, mx, my, ox);
        bodyTop = py + 66;
        clipT = bodyTop;
        clipB = bodyBot;

        float contentH = 0;
        clip(g, cx0 - 2, bodyTop, cx1 + 2, bodyBot);
        float y0 = bodyTop - scrollS;
        float bx = cx0 + ox;
        float bw = cx1 - cx0;
        switch (nav.page) {
            case HOME -> contentH = pageHome(g, bx, y0, bw, mx, my);
            case CATEGORY -> contentH = pageCategory(g, nav.cat, bx, y0, bw, mx, my);
            case BLOCKS -> contentH = pageBlocks(g, bx, y0, bw, mx, my);
            case KEYBINDS -> contentH = pageKeybinds(g, bx, y0, bw, mx, my);
            case HUD -> {
                unclip(g);
                pageHud(g, bx, bodyTop, bw, bodyBot - bodyTop, mx, my);
                clip(g, cx0 - 2, bodyTop, cx1 + 2, bodyBot);
            }
            case THEMES -> contentH = pageThemes(g, bx, y0, bw, mx, my);
            case STATS -> contentH = pageStats(g, bx, y0, bw, mx, my);
            case NOTIFS -> contentH = pageNotifs(g, bx, y0, bw, mx, my);
            case LIBRARY -> contentH = pageLibrary(g, bx, y0, bw, mx, my);
        }
        unclip(g);

        float maxScroll = Math.max(0, contentH - (bodyBot - bodyTop));
        if (scrollT > maxScroll) scrollT = maxScroll;
        scrollS += (scrollT - scrollS) * (1f - (float) Math.exp(-16 * dt));
        if (Math.abs(scrollT - scrollS) < 0.2f) scrollS = scrollT;
        if (maxScroll > 0) {
            float trackH = bodyBot - bodyTop;
            float knobH = Math.max(24, trackH * trackH / (trackH + maxScroll));
            float ky = bodyTop + (trackH - knobH) * (scrollS / maxScroll);
            box(g, cx1 + 6, ky, cx1 + 9, ky + knobH, 1, Gfx.alpha(accent(0.5f), 0x90));
        }

        clipT = -10000;
        clipB = 10000;
        drawDrawer(g, mx, my);
        drawFooter(g);
    }

    // ---------------------------------------------------------------- rail

    private void drawRail(GuiGraphics g, float mx, float my) {
        float rx = px + 8;
        float ry = py + 8;
        float rw = RAIL - 8;
        float rh = ph - 16;
        box(g, rx, ry, rx + rw, ry + rh, 10, 0x40000000);
        box(g, rx, ry, rx + rw, ry + rh, 10, Gfx.alpha(0xFF050612, 0x50));

        // logo
        float lx = rx + 14;
        float ly = ry + 14;
        Ui.glow(g, ri(lx), ri(ly), ri(lx + 26), ri(ly + 26), 8, accent(0f), 6, 0.8f);
        box(g, lx, ly, lx + 26, ly + 26, 8, accent(0f));
        for (int i = 0; i < 26; i += 2) {
            // subtle gradient sheen
            g.fill(ri(lx + 2), ri(ly + 2 + i / 2), ri(lx + 24), ri(ly + 3 + i / 2), Gfx.alpha(accent(1f), 0x28));
        }
        txc(g, "C", lx + 13, ly + 5, 0xFFFFFFFF, Ui.F.H2);
        tx(g, "Coconut", lx + 36, ly - 1, 0xFFFFFFFF, Ui.F.H2);
        tx(g, "CLIENT 2.2", lx + 36, ly + 14, 0xFF7C84B0, Ui.F.SMALL);

        float y = ry + 56;
        float itemH = 19;
        int onTotal = 0;
        for (Feature f : Features.ALL) if (f.isEnabled()) onTotal++;

        // sliding highlight
        float selY = railY(ry + 56, navIndex);
        float pillY = an(this, "pill", selY, 18);
        box(g, rx + 8, pillY, rx + rw - 8, pillY + itemH, 6, Gfx.alpha(accent(0.3f), 0x3A));
        box(g, rx + 8, pillY + 4, rx + 11, pillY + itemH - 4, 1, accent(0.2f));

        for (int i = 0; i < NAV.size(); i++) {
            final int idx = i;
            Nav n = NAV.get(i);
            if (i == 1) {
                tx(g, "MODULES", rx + 16, y + 4, 0xFF5E6488, Ui.F.SMALL);
                y += 16;
            }
            if (i == 1 + CATS.length) {
                y += 4;
                tx(g, "TOOLS", rx + 16, y + 4, 0xFF5E6488, Ui.F.SMALL);
                y += 16;
            }
            boolean sel = i == navIndex;
            boolean ov = over(mx, my, rx + 8, y, rx + rw - 8, y + itemH);
            float hv = an(n, "h", ov ? 1f : 0f, 18);
            if (hv > 0.02f && !sel) box(g, rx + 8, y, rx + rw - 8, y + itemH, 6, Gfx.alpha(0xFFFFFFFF, (int) (hv * 0x16)));
            box(g, rx + 16, y + 3, rx + 29, y + 16, 4, Gfx.alpha(n.color, sel ? 0xFF : 0xA0));
            txc(g, n.letter, rx + 22.5f, y + 5, 0xFFFFFFFF, Ui.F.SMALL);
            tx(g, n.label, rx + 37, y + 5, sel ? 0xFFFFFFFF : 0xFFB8BCD6, sel ? Ui.F.BOLD : Ui.F.REG);
            if (n.page == Page.CATEGORY) {
                int on = 0;
                int tot = 0;
                for (Feature f : Features.in(CATS[n.cat])) {
                    tot++;
                    if (f.isEnabled()) on++;
                }
                String c = on + "/" + tot;
                tx(g, c, rx + rw - 14 - tw(c, Ui.F.SMALL), y + 6, on > 0 ? Gfx.alpha(n.color, 0xFF) : 0xFF5E6488, Ui.F.SMALL);
            }
            hit(rx + 8, y, rx + rw - 8, y + itemH, (b, a, c) -> {
                if (navIndex != idx) {
                    navIndex = idx;
                    scrollT = 0;
                    scrollS = 0;
                    slide = 18f;
                    selected = null;
                    focus = null;
                }
            });
            y += itemH;
        }

        String foot = onTotal + " modules on";
        tx(g, foot, rx + 16, ry + rh - 16, 0xFF7C84B0, Ui.F.SMALL);
    }

    private float railY(float start, int idx) {
        float y = start + 19f * idx;
        if (idx >= 1) y += 16;
        if (idx >= 1 + CATS.length) y += 20;
        return y;
    }

    // ---------------------------------------------------------------- header / footer

    private void drawHeader(GuiGraphics g, Nav nav, float mx, float my, float ox) {
        String title = nav.label;
        String sub = "";
        boolean showSearch = false;
        switch (nav.page) {
            case HOME -> {
                title = "Home";
                sub = "Your pinned and recent modules";
                showSearch = true;
            }
            case CATEGORY -> {
                int on = 0;
                List<Feature> l = Features.in(CATS[nav.cat]);
                for (Feature f : l) if (f.isEnabled()) on++;
                sub = l.size() + " modules, " + on + " enabled";
                showSearch = true;
            }
            case BLOCKS -> {
                sub = CoconutClient.CONFIG.blockEsp.size() + " blocks picked. Search to find any block in the game.";
                showSearch = true;
            }
            case KEYBINDS -> {
                sub = "Click a key box, then press a key. Right click clears.";
                showSearch = true;
            }
            case HUD -> sub = "Drag widgets to place them. Right click turns one on or off.";
            case THEMES -> sub = "Colours, gradients, shape, effects";
            case STATS -> sub = "Stored on this computer only";
            case NOTIFS -> sub = Notifications.HISTORY.size() + " saved";
            case LIBRARY -> sub = "Profiles, waypoints, macros, import and export";
        }
        tx(g, title, cx0 + ox, py + 16, 0xFFFFFFFF, Ui.F.TITLE);
        tx(g, sub, cx0 + ox, py + 38, 0xFF8088AD, Ui.F.REG);

        if (showSearch) {
            float sw = 210;
            float sxp = cx1 - sw;
            float syp = py + 18;
            boolean foc = focus == search;
            float fa = an(search, "f", foc ? 1f : 0f, 16);
            box(g, sxp - 1, syp - 1, sxp + sw + 1, syp + 25, 9, Gfx.alpha(accent(0.3f), (int) (fa * 0xC0)));
            box(g, sxp, syp, sxp + sw, syp + 24, 8, 0xFF11142B);
            tx(g, "o", sxp + 9, syp + 8, 0xFF6F7599, Ui.F.REG);
            String shown = search.text;
            float maxW = sw - 40;
            while (shown.length() > 1 && tw(shown, Ui.F.REG) > maxW) shown = shown.substring(1);
            if (search.text.isEmpty() && !foc) tx(g, search.hint, sxp + 24, syp + 8, 0xFF5E6488, Ui.F.REG);
            else tx(g, shown, sxp + 24, syp + 8, 0xFFFFFFFF, Ui.F.REG);
            if (foc && (System.currentTimeMillis() / 500) % 2 == 0) {
                int cxp = ri(sxp + 24 + tw(shown, Ui.F.REG));
                g.fill(cxp, ri(syp + 6), cxp + 1, ri(syp + 18), 0xFFFFFFFF);
            }
            if (!search.text.isEmpty()) {
                tx(g, "x", sxp + sw - 14, syp + 8, 0xFF8088AD, Ui.F.REG);
                hit(sxp + sw - 22, syp, sxp + sw, syp + 24, (b, a, c) -> {
                    search.text = "";
                    scrollT = 0;
                });
            }
            hit(sxp, syp, sxp + sw - 22, syp + 24, (b, a, c) -> focus = search);

            if (nav.page == Page.CATEGORY) {
                String[] opts = {"All", "On", "Off"};
                segmented(g, "filter", opts, filter, sxp - 150, syp, 140, 24, mx, my, i -> {
                    filter = i;
                    scrollT = 0;
                });
            }
        }
        g.fill(ri(cx0), ri(py + 60), ri(cx1), ri(py + 61), 0x18FFFFFF);
    }

    private void drawFooter(GuiGraphics g) {
        float fy = py + ph - 28;
        g.fill(ri(px + RAIL + 8), ri(fy), ri(px + pw - 12), ri(fy + 1), 0x14FFFFFF);
        String text = System.currentTimeMillis() < statusUntil ? status : hoverDesc;
        if (text.isEmpty()) text = "Click a card to toggle. Right click for settings. Middle click to pin.";
        tx(g, fit(text, pw - RAIL - 200, Ui.F.SMALL), cx0, fy + 10, 0xFF9AA2C8, Ui.F.SMALL);
        String r = "Esc or Right Shift to close";
        tx(g, r, cx1 - tw(r, Ui.F.SMALL), fy + 10, 0xFF5E6488, Ui.F.SMALL);
    }

    // ================================================================ widgets

    private void segmented(GuiGraphics g, Object key, String[] opts, int sel, float x, float y, float w, float h,
                           float mx, float my, java.util.function.IntConsumer onSel) {
        box(g, x, y, x + w, y + h, 8, 0xFF11142B);
        float segW = (w - 4) / opts.length;
        float pos = an(key, "seg", sel, 18);
        box(g, x + 2 + pos * segW, y + 2, x + 2 + pos * segW + segW, y + h - 2, 6, Gfx.alpha(accent(0.3f), 0xB0));
        for (int i = 0; i < opts.length; i++) {
            final int k = i;
            float sxp = x + 2 + i * segW;
            txc(g, fit(opts[i], segW - 4, Ui.F.REG), sxp + segW / 2, y + (h - 9) / 2f, i == sel ? 0xFFFFFFFF : 0xFF9AA2C8, Ui.F.REG);
            hit(sxp, y, sxp + segW, y + h, clipT, clipB, (b, a, c) -> onSel.accept(k));
        }
    }

    private void toggleSwitch(GuiGraphics g, float x, float y, float t) {
        Ui.glow(g, ri(x), ri(y), ri(x + 28), ri(y + 14), 7, accent(0.3f), 5, t * 0.7f);
        box(g, x, y, x + 28, y + 14, 7, Gfx.lerp(0xFF2A2E4A, accent(0.3f), t));
        float kx = x + 2 + t * 14;
        box(g, kx, y + 2, kx + 10, y + 12, 5, 0xFFFFFFFF);
    }

    private void button(GuiGraphics g, float x, float y, float w, float h, String label, float mx, float my, Runnable r) {
        boolean ov = over(mx, my, x, y, x + w, y + h);
        float hv = an(label + x + y, "b", ov ? 1f : 0f, 18);
        box(g, x, y, x + w, y + h, 7, Gfx.lerp(Gfx.alpha(accent(0.2f), 0x70), Gfx.alpha(accent(0.2f), 0xE0), hv));
        txc(g, fit(label, w - 8, Ui.F.BOLD), x + w / 2, y + (h - 9) / 2f, 0xFFFFFFFF, Ui.F.BOLD);
        hit(x, y, x + w, y + h, clipT, clipB, (b, a, c) -> {
            if (b == 0) r.run();
        });
    }

    private void ghostButton(GuiGraphics g, float x, float y, float w, float h, String label, float mx, float my, Runnable r) {
        boolean ov = over(mx, my, x, y, x + w, y + h);
        float hv = an(label + x + y, "gb", ov ? 1f : 0f, 18);
        box(g, x, y, x + w, y + h, 7, Gfx.alpha(0xFFFFFFFF, (int) (0x14 + hv * 0x26)));
        txc(g, fit(label, w - 8, Ui.F.REG), x + w / 2, y + (h - 9) / 2f, Gfx.lerp(0xFFB8BCD6, 0xFFFFFFFF, hv), Ui.F.REG);
        hit(x, y, x + w, y + h, clipT, clipB, (b, a, c) -> {
            if (b == 0) r.run();
        });
    }

    private float section(GuiGraphics g, String label, float x, float y) {
        tx(g, label.toUpperCase(), x, y + 4, 0xFF6F7599, Ui.F.SMALL);
        return y + 20;
    }

    // ================================================================ module cards

    /** Draws a grid of module cards; returns the y below the grid. */
    private float cards(GuiGraphics g, List<Feature> list, float x, float y, float w, float mx, float my, String emptyHint) {
        if (list.isEmpty()) {
            tx(g, emptyHint, x, y + 6, 0xFF5E6488, Ui.F.REG);
            return y + 30;
        }
        int cols = w >= 600 ? 3 : (w >= 380 ? 2 : 1);
        float gap = 10;
        float cw = (w - gap * (cols - 1)) / cols;
        float ch = 58;
        for (int i = 0; i < list.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            float cx = x + col * (cw + gap);
            float cy = y + row * (ch + gap);
            if (cy + ch < bodyTop - 4 || cy > bodyBot + 4) continue;
            drawCard(g, list.get(i), cx, cy, cw, ch, mx, my, i / (float) Math.max(1, list.size() - 1));
        }
        int rows = (list.size() + cols - 1) / cols;
        return y + rows * (ch + gap);
    }

    private void drawCard(GuiGraphics g, Feature f, float x, float y, float w, float h, float mx, float my, float pos) {
        boolean on = f.isEnabled();
        boolean ov = over(mx, my, x, y, x + w, y + h) && over(mx, my, cx0, bodyTop, cx1, bodyBot) && !drawerCovers(mx);
        float glow = an(f, "glow", on ? 1f : 0f, 12);
        float hov = an(f, "hov", ov ? 1f : 0f, 16);
        int acc = accent(pos);
        float lift = hov * 1.5f;
        float yy = y - lift;
        if (glow > 0.02f) Ui.glow(g, ri(x), ri(yy), ri(x + w), ri(yy + h), 9, acc, 7, glow * 0.8f);
        box(g, x - 1, yy - 1, x + w + 1, yy + h + 1, 10, Gfx.alpha(acc, (int) (glow * 0xA0)));
        box(g, x, yy, x + w, yy + h, 9, Gfx.lerp(0xFF121530, Gfx.lerp(0xFF121530, acc, 0.22f), glow));
        if (hov > 0.02f) box(g, x, yy, x + w, yy + h, 9, Gfx.alpha(0xFFFFFFFF, (int) (hov * 0x14)));

        tx(g, fit(f.name, w - 70, Ui.F.BOLD), x + 14, yy + 10, 0xFFFFFFFF, Ui.F.BOLD);
        tx(g, fit(f.description, w - 28, Ui.F.SMALL), x + 14, yy + 25, 0xFF8F97BD, Ui.F.SMALL);
        toggleSwitch(g, x + w - 42, yy + 10, glow);

        // bottom row: key badge, pin, settings
        String key = keyLabel(f);
        float by = yy + h - 17;
        if (!key.equals("None")) {
            float kw = tw(key, Ui.F.SMALL) + 10;
            box(g, x + 14, by, x + 14 + kw, by + 12, 4, 0x22FFFFFF);
            tx(g, key, x + 19, by + 2, 0xFFC9CDE8, Ui.F.SMALL);
        } else {
            box(g, x + 14, by + 3, x + 18, by + 7, 2, Gfx.alpha(f.category.color, 0xFF));
            tx(g, f.category.label, x + 23, by + 2, 0xFF6F7599, Ui.F.SMALL);
        }
        boolean fav = Features.isFav(f);
        float starX = x + w - 64;
        float sh = an(f, "star", fav ? 1f : 0f, 14);
        tx(g, "*", starX, by - 1, Gfx.lerp(0xFF4A5075, 0xFFFFC857, sh), Ui.F.H2);
        String st = "Settings";
        float stw = tw(st, Ui.F.SMALL);
        boolean sov = over(mx, my, x + w - stw - 18, by - 2, x + w - 6, by + 14);
        tx(g, st, x + w - stw - 12, by + 2, sov ? 0xFFFFFFFF : 0xFF8F97BD, Ui.F.SMALL);

        if (ov) hoverDesc = f.name + ": " + f.description;

        final Feature ff = f;
        hit(x, y, x + w, y + h, bodyTop, bodyBot, (b, a, c) -> {
            if (b == 0) ff.toggle();
            else if (b == 1) openDrawer(ff);
            else if (b == 2) Features.toggleFav(ff);
        });
        hit(starX - 4, by - 4, starX + 12, by + 14, bodyTop, bodyBot, (b, a, c) -> Features.toggleFav(ff));
        hit(x + w - stw - 18, by - 4, x + w - 4, by + 14, bodyTop, bodyBot, (b, a, c) -> openDrawer(ff));
    }

    private boolean drawerCovers(float mx) {
        return selected != null && mx > px + pw - DRAWER;
    }

    private void openDrawer(Feature f) {
        selected = f;
        drawerT = 0;
        drawerS = 0;
    }

    // ================================================================ pages

    private float pageHome(GuiGraphics g, float x, float y, float w, float mx, float my) {
        float cy = y;
        List<Feature> fav = new ArrayList<>();
        for (Feature f : Features.ALL) if (Features.isFav(f) && matches(f)) fav.add(f);
        cy = section(g, "Pinned (middle click a card to pin)", x, cy);
        cy = cards(g, fav, x, cy, w, mx, my, "Nothing pinned yet. Click the star on any module card.");
        cy += 10;
        List<Feature> rec = new ArrayList<>();
        for (String id : CoconutClient.CONFIG.recent) {
            Feature f = Features.get(id);
            if (f != null && matches(f)) rec.add(f);
        }
        cy = section(g, "Recently used", x, cy);
        cy = cards(g, rec, x, cy, w, mx, my, "Modules you switch on will show up here.");
        return cy - y;
    }

    private float pageCategory(GuiGraphics g, int cat, float x, float y, float w, float mx, float my) {
        List<Feature> list = new ArrayList<>();
        for (Feature f : Features.in(CATS[cat])) {
            if (!matches(f)) continue;
            if (filter == 1 && !f.isEnabled()) continue;
            if (filter == 2 && f.isEnabled()) continue;
            list.add(f);
        }
        float cy = cards(g, list, x, y, w, mx, my, "No modules match.");
        return cy - y;
    }

    // ---------------------------------------------------------------- block esp

    private static final String[] ORES = {"coal_ore", "deepslate_coal_ore", "iron_ore", "deepslate_iron_ore", "copper_ore",
            "deepslate_copper_ore", "gold_ore", "deepslate_gold_ore", "redstone_ore", "deepslate_redstone_ore", "lapis_ore",
            "deepslate_lapis_ore", "diamond_ore", "deepslate_diamond_ore", "emerald_ore", "deepslate_emerald_ore",
            "nether_quartz_ore", "nether_gold_ore", "ancient_debris"};
    private static final String[] VALUABLES = {"diamond_ore", "deepslate_diamond_ore", "emerald_ore", "deepslate_emerald_ore",
            "ancient_debris", "spawner", "beacon", "diamond_block", "emerald_block", "netherite_block", "enchanting_table"};
    private static final String[] STORAGE = {"chest", "trapped_chest", "barrel", "ender_chest", "shulker_box", "hopper"};

    private void setBlocks(String[] names) {
        List<String> l = CoconutClient.CONFIG.blockEsp;
        l.clear();
        for (String n : names) l.add("minecraft:" + n);
        BlockEsp.refresh();
    }

    private void ensureBlocks() {
        if (allBlocks == null) {
            allBlocks = new ArrayList<>();
            for (Block b : BuiltInRegistries.BLOCK) {
                String id = BuiltInRegistries.BLOCK.getKey(b).getPath();
                if (id.equals("air") || id.equals("cave_air") || id.equals("void_air")) continue;
                allBlocks.add(b);
            }
            allBlocks.sort(Comparator.comparing((Block b) -> b.getName().getString()));
        }
        String q = q();
        if (!q.equals(shownQuery)) {
            shownQuery = q;
            shownBlocks = new ArrayList<>();
            for (Block b : allBlocks) {
                if (q.isEmpty() || b.getName().getString().toLowerCase().contains(q)
                        || BuiltInRegistries.BLOCK.getKey(b).getPath().contains(q)) shownBlocks.add(b);
            }
        }
    }

    private float pageBlocks(GuiGraphics g, float x, float y, float w, float mx, float my) {
        ensureBlocks();
        List<String> sel = CoconutClient.CONFIG.blockEsp;
        Feature mod = Features.get("blockesp");

        // control strip
        box(g, x, y, x + w, y + 40, 10, 0xFF121530);
        if (mod != null) {
            float t = an(mod, "glow", mod.isEnabled() ? 1f : 0f, 12);
            tx(g, "Block ESP", x + 14, y + 8, 0xFFFFFFFF, Ui.F.BOLD);
            tx(g, mod.isEnabled() ? "Running" : "Off", x + 14, y + 22, mod.isEnabled() ? 0xFF3DDC97 : 0xFF8F97BD, Ui.F.SMALL);
            toggleSwitch(g, x + 86, y + 13, t);
            hit(x + 80, y + 6, x + 120, y + 34, bodyTop, bodyBot, (b, a, c) -> mod.toggle());
        }
        String[] names = {"Ores", "Valuables", "Storage", "Clear", "Add shown"};
        float bx = x + 136;
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            float bw2 = i == 4 ? 74 : 58;
            ghostButton(g, bx, y + 8, bw2, 24, names[i], mx, my, () -> {
                switch (k) {
                    case 0 -> setBlocks(ORES);
                    case 1 -> setBlocks(VALUABLES);
                    case 2 -> setBlocks(STORAGE);
                    case 3 -> setBlocks(new String[0]);
                    default -> {
                        int added = 0;
                        for (Block b : shownBlocks) {
                            String id = BuiltInRegistries.BLOCK.getKey(b).toString();
                            if (!sel.contains(id) && added < 300) {
                                sel.add(id);
                                added++;
                            }
                        }
                        BlockEsp.refresh();
                    }
                }
            });
            bx += bw2 + 6;
        }
        if (mod != null) {
            button(g, x + w - 92, y + 8, 82, 24, "ESP settings", mx, my, () -> openDrawer(mod));
        }

        float ly = y + 52;
        int cols = w >= 560 ? 2 : 1;
        float gap = 8;
        float cw = (w - gap * (cols - 1)) / cols;
        float rowH = 26;
        int rows = (shownBlocks.size() + cols - 1) / cols;
        int firstRow = Math.max(0, (int) ((bodyTop - ly) / (rowH + 4)) - 1);
        int lastRow = Math.min(rows, (int) ((bodyBot - ly) / (rowH + 4)) + 2);
        java.util.Set<String> selSet = new java.util.HashSet<>(sel);
        for (int r = firstRow; r < lastRow; r++) {
            for (int c2 = 0; c2 < cols; c2++) {
                int i = r * cols + c2;
                if (i >= shownBlocks.size()) break;
                Block b = shownBlocks.get(i);
                String id = BuiltInRegistries.BLOCK.getKey(b).toString();
                String path = BuiltInRegistries.BLOCK.getKey(b).getPath();
                boolean on = selSet.contains(id);
                float rx = x + c2 * (cw + gap);
                float ry = ly + r * (rowH + 4);
                boolean ov = over(mx, my, rx, ry, rx + cw, ry + rowH) && over(mx, my, cx0, bodyTop, cx1, bodyBot) && !drawerCovers(mx);
                float t = an(id, "sel", on ? 1f : 0f, 16);
                float hv = an(id, "hov", ov ? 1f : 0f, 18);
                box(g, rx, ry, rx + cw, ry + rowH, 8, Gfx.lerp(0xFF121530, Gfx.lerp(0xFF121530, accent(0.3f), 0.25f), t));
                if (hv > 0.02f) box(g, rx, ry, rx + cw, ry + rowH, 8, Gfx.alpha(0xFFFFFFFF, (int) (hv * 0x14)));
                // checkbox
                box(g, rx + 10, ry + 7, rx + 22, ry + 19, 4, Gfx.lerp(0xFF2A2E4A, accent(0.3f), t));
                if (t > 0.5f) {
                    g.fill(ri(rx + 13), ri(ry + 13), ri(rx + 15), ri(ry + 15), 0xFFFFFFFF);
                    g.fill(ri(rx + 15), ri(ry + 14), ri(rx + 19), ri(ry + 12), 0xFFFFFFFF);
                    g.fill(ri(rx + 15), ri(ry + 12), ri(rx + 19), ri(ry + 13), 0xFFFFFFFF);
                }
                tx(g, fit(b.getName().getString(), cw * 0.5f, Ui.F.REG), rx + 32, ry + 8, on ? 0xFFFFFFFF : 0xFFC9CDE8, Ui.F.REG);
                String sp2 = fit(path, cw * 0.36f, Ui.F.SMALL);
                tx(g, sp2, rx + cw - 12 - tw(sp2, Ui.F.SMALL), ry + 9, 0xFF6F7599, Ui.F.SMALL);
                hit(rx, ry, rx + cw, ry + rowH, bodyTop, bodyBot, (btn, a, c) -> {
                    if (!sel.remove(id)) sel.add(id);
                    BlockEsp.refresh();
                });
            }
        }
        if (shownBlocks.isEmpty()) tx(g, "No blocks match your search.", x, ly + 6, 0xFF5E6488, Ui.F.REG);
        hoverDesc = "Click blocks to add or remove them. Then switch Block ESP on.";
        return (ly - y) + rows * (rowH + 4);
    }

    // ---------------------------------------------------------------- keybinds

    private float pageKeybinds(GuiGraphics g, float x, float y, float w, float mx, float my) {
        List<Feature> list = new ArrayList<>();
        for (Feature f : Features.ALL) if (matches(f)) list.add(f);
        ghostButton(g, x + w - 110, y, 110, 24, "Unbind all", mx, my, () -> {
            for (Feature f : Features.ALL) {
                KeyMapping km = CoconutClient.KEYS.get(f);
                if (km != null) km.setKey(InputConstants.UNKNOWN);
            }
            KeyMapping.resetMapping();
            this.minecraft.options.save();
            setStatus("All module keys cleared");
        });
        float ly = y + 34;
        float rowH = 28;
        int first = Math.max(0, (int) ((bodyTop - ly) / rowH) - 1);
        int last = Math.min(list.size(), (int) ((bodyBot - ly) / rowH) + 2);
        for (int i = first; i < last; i++) {
            Feature f = list.get(i);
            float ry = ly + i * rowH;
            boolean bind = binding == f;
            boolean cf = conflict(f);
            boolean ov = over(mx, my, x, ry, x + w, ry + rowH - 3);
            float hv = an(f, "kh", ov ? 1f : 0f, 18);
            box(g, x, ry, x + w, ry + rowH - 3, 8, Gfx.alpha(0xFFFFFFFF, (int) (0x0E + hv * 0x12)));
            box(g, x + 10, ry + 9, x + 14, ry + 13, 2, f.category.color);
            tx(g, f.name, x + 22, ry + 7, f.isEnabled() ? 0xFFFFFFFF : 0xFFB8BCD6, Ui.F.REG);
            tx(g, f.category.label, x + 190, ry + 8, 0xFF6F7599, Ui.F.SMALL);
            float bx = x + w - 150;
            float bt = an(f, "kb", bind ? 1f : 0f, 16);
            box(g, bx, ry + 3, bx + 140, ry + rowH - 6, 7, Gfx.lerp(0x24FFFFFF, Gfx.alpha(accent(0.3f), 0xC0), bt));
            String lab = bind ? "Press a key..." : keyLabel(f);
            txc(g, lab, bx + 70, ry + 8, cf ? 0xFFFF6B81 : 0xFFFFFFFF, Ui.F.REG);
            if (cf) tx(g, "conflict", bx - 46, ry + 8, 0xFFFF6B81, Ui.F.SMALL);
            final Feature ff = f;
            hit(bx, ry, bx + 140, ry + rowH, bodyTop, bodyBot, (b, a, c) -> {
                if (b == 0) pendingBind = ff;
                else if (b == 1) bindKey(ff, -1);
            });
        }
        return (ly - y) + list.size() * rowH;
    }

    // ---------------------------------------------------------------- HUD editor

    private void pageHud(GuiGraphics g, float x, float y, float w, float h, float mx, float my) {
        float sc = Math.min(w / this.width, (h - 4) / this.height);
        float cw = this.width * sc;
        float chh = this.height * sc;
        float cx = x + (w - cw) / 2f;
        float cy = y + 2;
        box(g, cx - 1, cy - 1, cx + cw + 1, cy + chh + 1, 6, Gfx.alpha(accent(0.5f), 0x60));
        box(g, cx, cy, cx + cw, cy + chh, 6, 0xFF080A18);
        for (int i = 1; i < 8; i++) {
            g.fill(ri(cx + cw * i / 8f), ri(cy), ri(cx + cw * i / 8f) + 1, ri(cy + chh), 0x0AFFFFFF);
            g.fill(ri(cx), ri(cy + chh * i / 8f), ri(cx + cw), ri(cy + chh * i / 8f) + 1, 0x0AFFFFFF);
        }
        g.fill(ri(cx + cw / 2f), ri(cy + chh / 2f - 4), ri(cx + cw / 2f) + 1, ri(cy + chh / 2f + 5), 0x40FFFFFF);
        g.fill(ri(cx + cw / 2f - 4), ri(cy + chh / 2f), ri(cx + cw / 2f + 5), ri(cy + chh / 2f) + 1, 0x40FFFFFF);
        txc(g, "Your screen", cx + cw / 2f, cy + chh - 14, 0xFF3A4066, Ui.F.SMALL);

        for (Feature f : Features.ALL) {
            int[] bxs = f.hudBox();
            if (bxs == null) continue;
            final Feature ff = f;
            float wx = cx + (float) f.s("X").value * sc;
            float wy = cy + (float) f.s("Y").value * sc;
            float ww = Math.max(26, bxs[0] * sc);
            float wh = Math.max(14, bxs[1] * sc);
            boolean on = f.isEnabled();
            boolean ov = over(mx, my, wx, wy, wx + ww, wy + wh);
            float hv = an(f, "hud", ov ? 1f : 0f, 18);
            int col = on ? accent(0.4f) : 0xFF6A7090;
            box(g, wx - 1, wy - 1, wx + ww + 1, wy + wh + 1, 5, Gfx.alpha(col, (int) (0x90 + hv * 0x6F)));
            box(g, wx, wy, wx + ww, wy + wh, 5, Gfx.alpha(on ? Gfx.lerp(0xFF0B0D1E, accent(0.4f), 0.25f) : 0xFF0B0D1E, 0xF0));
            tx(g, fit(f.name, ww - 6, Ui.F.SMALL), wx + 4, wy + Math.max(2, (wh - 8) / 2f), on ? 0xFFFFFFFF : 0xFF8F97BD, Ui.F.SMALL);
            hit(wx, wy, wx + ww, wy + wh, (b, a, c) -> {
                if (b == 0) {
                    final double sx0 = a;
                    final double sy0 = c;
                    final double ox = ff.s("X").value;
                    final double oy = ff.s("Y").value;
                    dragFn = (m, n) -> {
                        ff.s("X").set(ox + (m - sx0) / sc);
                        ff.s("Y").set(oy + (n - sy0) / sc);
                    };
                } else if (b == 1) {
                    ff.toggle();
                }
            });
        }
        hoverDesc = "HUD positions are saved when you close the menu.";
    }

    // ---------------------------------------------------------------- themes

    private void preset(String name, int theme, int[] a, int[] b) {
        Feature gui = Features.get("clickgui");
        if (gui == null) return;
        gui.s("Theme").set(theme);
        String[] n1 = {"Accent R", "Accent G", "Accent B"};
        String[] n2 = {"Accent 2 R", "Accent 2 G", "Accent 2 B"};
        for (int i = 0; i < 3; i++) {
            gui.s(n1[i]).set(a[i]);
            gui.s(n2[i]).set(b[i]);
        }
        setStatus("Theme: " + name);
    }

    private float pageThemes(GuiGraphics g, float x, float y, float w, float mx, float my) {
        Feature gui = Features.get("clickgui");
        if (gui == null) return 0;
        float cy = y;
        // live preview
        int pwid = (int) w;
        box(g, x - 1, cy - 1, x + w + 1, cy + 29, 9, Gfx.alpha(0xFFFFFFFF, 0x18));
        for (int i = 0; i < pwid; i += 2) {
            g.fill(ri(x + i), ri(cy + 2), ri(x + i + 2), ri(cy + 26), accent(i / (float) pwid));
        }
        box(g, x, cy, x + w, cy + 28, 8, 0x00000000);
        cy += 42;

        cy = section(g, "Presets", x, cy);
        String[] names = {"Cosmos", "Nebula", "Aurora", "Solar", "Mono"};
        int[][][] cols = {
                {{123, 92, 255}, {255, 111, 181}}, {{200, 80, 255}, {80, 200, 255}},
                {{60, 220, 160}, {80, 160, 255}}, {{255, 160, 60}, {255, 80, 80}}, {{230, 230, 240}, {130, 130, 150}}};
        int[] themes = {0, 1, 2, 3, 0};
        float gap = 8;
        float cw = (w - gap * 4) / 5f;
        for (int i = 0; i < 5; i++) {
            final int k = i;
            float cx = x + i * (cw + gap);
            boolean ov = over(mx, my, cx, cy, cx + cw, cy + 46);
            float hv = an(names[i], "p", ov ? 1f : 0f, 18);
            box(g, cx, cy - hv * 1.5f, cx + cw, cy + 46 - hv * 1.5f, 9, 0xFF121530);
            int c1 = 0xFF000000 | (cols[i][0][0] << 16) | (cols[i][0][1] << 8) | cols[i][0][2];
            int c2 = 0xFF000000 | (cols[i][1][0] << 16) | (cols[i][1][1] << 8) | cols[i][1][2];
            for (int px2 = 0; px2 < (int) cw - 12; px2++) {
                g.fill(ri(cx + 6 + px2), ri(cy + 6 - hv * 1.5f), ri(cx + 7 + px2), ri(cy + 22 - hv * 1.5f), Gfx.lerp(c1, c2, px2 / Math.max(1f, cw - 12)));
            }
            txc(g, names[i], cx + cw / 2f, cy + 29 - hv * 1.5f, 0xFFFFFFFF, Ui.F.REG);
            hit(cx, cy, cx + cw, cy + 46, bodyTop, bodyBot, (b, a, c) -> preset(names[k], themes[k], cols[k][0], cols[k][1]));
        }
        cy += 60;

        ghostButton(g, x, cy, 130, 26, "Copy theme code", mx, my, () -> {
            String code = (int) gui.s("Accent R").value + "," + (int) gui.s("Accent G").value + "," + (int) gui.s("Accent B").value + ";"
                    + (int) gui.s("Accent 2 R").value + "," + (int) gui.s("Accent 2 G").value + "," + (int) gui.s("Accent 2 B").value;
            this.minecraft.keyboardHandler.setClipboard(code);
            setStatus("Theme code copied: " + code);
        });
        ghostButton(g, x + 138, cy, 130, 26, "Paste theme code", mx, my, () -> {
            try {
                String[] parts = this.minecraft.keyboardHandler.getClipboard().trim().split(";");
                String[] a = parts[0].split(",");
                String[] b = parts[1].split(",");
                String[] n1 = {"Accent R", "Accent G", "Accent B"};
                String[] n2 = {"Accent 2 R", "Accent 2 G", "Accent 2 B"};
                for (int i = 0; i < 3; i++) {
                    gui.s(n1[i]).set(Integer.parseInt(a[i].trim()));
                    gui.s(n2[i]).set(Integer.parseInt(b[i].trim()));
                }
                setStatus("Theme code applied");
            } catch (Exception e) {
                setStatus("Clipboard does not hold a theme code");
            }
        });
        ghostButton(g, x + 276, cy, 110, 26, "Reset theme", mx, my, () -> {
            gui.resetSettings();
            setStatus("Theme reset");
        });
        cy += 40;
        cy = section(g, "Customise", x, cy);
        cy += drawControls(g, vis(gui), x, cy, Math.min(w, 520), bodyTop, bodyBot, mx, my);
        return cy - y;
    }

    // ---------------------------------------------------------------- stats / notifications / library

    private float pageStats(GuiGraphics g, float x, float y, float w, float mx, float my) {
        int on = 0;
        for (Feature f : Features.ALL) if (f.isEnabled()) on++;
        String[][] cards = {
                {"Total playtime", Stats.time(Stats.get("playTicks"))},
                {"This session", Stats.time(Stats.sessionTicks)},
                {"Sessions", String.valueOf((int) Stats.get("sessions"))},
                {"Modules on", on + " of " + Features.ALL.size()}};
        float gap = 10;
        float cw = (w - gap * 3) / 4f;
        for (int i = 0; i < 4; i++) {
            float cx = x + i * (cw + gap);
            box(g, cx, y, cx + cw, y + 54, 10, 0xFF121530);
            tx(g, cards[i][0], cx + 12, y + 10, 0xFF8F97BD, Ui.F.SMALL);
            tx(g, cards[i][1], cx + 12, y + 26, accent(i / 4f), Ui.F.H2);
        }
        float cy = y + 70;
        tx(g, "MOST USED MODULES", x, cy, 0xFF6F7599, Ui.F.SMALL);
        ghostButton(g, x + w - 110, cy - 6, 110, 22, "Reset usage", mx, my, () -> {
            Stats.clearUsage();
            setStatus("Module usage cleared");
        });
        cy += 24;
        List<Map.Entry<String, Double>> usage = new ArrayList<>();
        for (Map.Entry<String, Double> en : Stats.all().entrySet()) {
            if (en.getKey().startsWith("usage.") && en.getValue() > 0) usage.add(en);
        }
        usage.sort(Comparator.comparingDouble((Map.Entry<String, Double> e) -> e.getValue()).reversed());
        double best = usage.isEmpty() ? 1 : usage.get(0).getValue();
        int i = 0;
        for (Map.Entry<String, Double> en : usage) {
            Feature f = Features.get(en.getKey().substring(6));
            String name = f != null ? f.name : en.getKey().substring(6);
            tx(g, name, x, cy + 3, 0xFFE4E6F5, Ui.F.REG);
            float bx = x + 150;
            float bw = w - 150 - 80;
            box(g, bx, cy + 6, bx + bw, cy + 12, 3, 0x18FFFFFF);
            float fill = (float) (bw * (en.getValue() / best));
            float anim = an(name, "bar", fill, 10);
            box(g, bx, cy + 6, bx + Math.max(5, anim), cy + 12, 3, accent(i / 12f));
            String tm = Stats.time(en.getValue());
            tx(g, tm, x + w - tw(tm, Ui.F.SMALL), cy + 4, 0xFF9AA2C8, Ui.F.SMALL);
            cy += 20;
            i++;
        }
        if (usage.isEmpty()) tx(g, "Turn some modules on and your usage will show up here.", x, cy + 4, 0xFF5E6488, Ui.F.REG);
        return cy + 24 - y;
    }

    private float pageNotifs(GuiGraphics g, float x, float y, float w, float mx, float my) {
        ghostButton(g, x + w - 90, y, 90, 24, "Clear all", mx, my, Notifications.HISTORY::clear);
        float cy = y + 34;
        long now = System.currentTimeMillis();
        for (Notifications.Note n : Notifications.HISTORY) {
            if (cy + 34 > bodyTop - 4 && cy < bodyBot + 4) {
                box(g, x, cy, x + w, cy + 32, 9, 0xFF121530);
                box(g, x, cy + 6, x + 3, cy + 26, 1, n.color());
                tx(g, n.title(), x + 14, cy + 6, 0xFFFFFFFF, Ui.F.BOLD);
                tx(g, fit(n.msg(), w - 120, Ui.F.SMALL), x + 14, cy + 19, 0xFF8F97BD, Ui.F.SMALL);
                String ago = Stats.time((now - n.time()) / 50.0) + " ago";
                tx(g, ago, x + w - 12 - tw(ago, Ui.F.SMALL), cy + 12, 0xFF6F7599, Ui.F.SMALL);
            }
            cy += 38;
        }
        if (Notifications.HISTORY.isEmpty()) tx(g, "Nothing yet. Toggle a module or run a scanner.", x, cy + 4, 0xFF5E6488, Ui.F.REG);
        return cy + 10 - y;
    }

    private void textField(GuiGraphics g, Field f, float x, float y, float w, float h) {
        boolean foc = focus == f;
        float fa = an(f, "f", foc ? 1f : 0f, 16);
        box(g, x - 1, y - 1, x + w + 1, y + h + 1, 8, Gfx.alpha(accent(0.3f), (int) (fa * 0xC0)));
        box(g, x, y, x + w, y + h, 7, 0xFF11142B);
        String shown = f.text;
        while (shown.length() > 1 && tw(shown, Ui.F.REG) > w - 20) shown = shown.substring(1);
        if (f.text.isEmpty() && !foc) tx(g, f.hint, x + 10, y + (h - 9) / 2f, 0xFF5E6488, Ui.F.REG);
        else tx(g, shown, x + 10, y + (h - 9) / 2f, 0xFFFFFFFF, Ui.F.REG);
        if (foc && (System.currentTimeMillis() / 500) % 2 == 0) {
            int cxp = ri(x + 10 + tw(shown, Ui.F.REG));
            g.fill(cxp, ri(y + 5), cxp + 1, ri(y + h - 5), 0xFFFFFFFF);
        }
        hit(x, y, x + w, y + h, bodyTop, bodyBot, (b, a, c) -> focus = f);
    }

    private float pageLibrary(GuiGraphics g, float x, float y, float w, float mx, float my) {
        float cy = section(g, "Profiles", x, y);
        float gap = 8;
        float cw = (w - gap * 4) / 5f;
        for (int i = 1; i <= 5; i++) {
            final int n = i;
            float cx = x + (i - 1) * (cw + gap);
            boolean exists = Features.profileExists(n);
            boolean cur = profile == n;
            float t = an("prof" + n, "s", cur ? 1f : 0f, 14);
            box(g, cx - 1, cy - 1, cx + cw + 1, cy + 71, 10, Gfx.alpha(accent(n / 5f), (int) (t * 0xA0)));
            box(g, cx, cy, cx + cw, cy + 70, 9, Gfx.lerp(0xFF121530, Gfx.lerp(0xFF121530, accent(n / 5f), 0.2f), t));
            tx(g, "Profile " + n, cx + 10, cy + 8, 0xFFFFFFFF, Ui.F.BOLD);
            tx(g, exists ? "saved" : "empty", cx + 10, cy + 22, exists ? 0xFF3DDC97 : 0xFF6F7599, Ui.F.SMALL);
            hit(cx, cy, cx + cw, cy + 40, bodyTop, bodyBot, (b, a, c) -> profile = n);
            button(g, cx + 8, cy + 42, (cw - 22) / 2f, 20, "Save", mx, my, () -> {
                profile = n;
                setStatus(Features.saveProfile(n) ? "Saved profile " + n : "Could not save profile " + n);
            });
            ghostButton(g, cx + 14 + (cw - 22) / 2f, cy + 42, (cw - 22) / 2f, 20, "Load", mx, my, () -> {
                profile = n;
                setStatus(Features.loadProfile(n) ? "Loaded profile " + n : "Profile " + n + " is empty");
            });
        }
        cy += 84;
        button(g, x, cy, 170, 26, "Export setup to clipboard", mx, my, () -> {
            this.minecraft.keyboardHandler.setClipboard(Features.exportCode());
            setStatus("Setup copied. A friend can use Import.");
        });
        ghostButton(g, x + 178, cy, 170, 26, "Import setup from clipboard", mx, my, () -> {
            boolean ok = Features.importCode(this.minecraft.keyboardHandler.getClipboard());
            setStatus(ok ? "Imported setup" : "Clipboard does not hold a Coconut setup");
        });
        cy += 44;

        cy = section(g, "Macros (bind the keys in the Keybinds tab)", x, cy);
        for (int i = 0; i < 4; i++) {
            tx(g, "M" + (i + 1), x, cy + 9, 0xFF8F97BD, Ui.F.BOLD);
            textField(g, macroF[i], x + 32, cy, Math.min(w - 32, 520), 26);
            cy += 34;
        }
        cy += 10;
        List<ModConfig.Waypoint> wps = CoconutClient.CONFIG.waypoints;
        cy = section(g, "Waypoints (" + wps.size() + ")", x, cy);
        ghostButton(g, x + w - 100, cy - 24, 100, 22, "Add here", mx, my, () -> {
            if (this.minecraft.player != null && this.minecraft.level != null) Waypoints.addHere(this.minecraft);
        });
        for (int i = 0; i < wps.size(); i++) {
            ModConfig.Waypoint wp = wps.get(i);
            final int idx = i;
            if (cy + 30 > bodyTop - 4 && cy < bodyBot + 4) {
                box(g, x, cy, x + w, cy + 28, 8, 0xFF121530);
                tx(g, wp.name, x + 12, cy + 9, 0xFFFFFFFF, Ui.F.BOLD);
                tx(g, wp.x + "  " + wp.y + "  " + wp.z, x + 130, cy + 10, 0xFF9AA2C8, Ui.F.REG);
                boolean ov = over(mx, my, x + w - 64, cy + 4, x + w - 8, cy + 24);
                box(g, x + w - 64, cy + 4, x + w - 8, cy + 24, 6, Gfx.alpha(0xFFFF6B81, ov ? 0xB0 : 0x50));
                txc(g, "Delete", x + w - 36, cy + 8, 0xFFFFFFFF, Ui.F.SMALL);
                hit(x + w - 64, cy + 4, x + w - 8, cy + 24, bodyTop, bodyBot, (b, a, c) -> {
                    if (idx < wps.size()) wps.remove(idx);
                });
            }
            cy += 34;
        }
        if (wps.isEmpty()) tx(g, "No waypoints yet. Press B in game or use Add here.", x, cy + 2, 0xFF5E6488, Ui.F.REG);
        return cy + 30 - y;
    }

    // ================================================================ settings controls

    private static boolean isColourGroup(List<Feature.Setting> l, int i) {
        if (i + 2 >= l.size()) return false;
        String n = l.get(i).name;
        if (!n.endsWith(" R")) return false;
        String base = n.substring(0, n.length() - 2);
        return l.get(i + 1).name.equals(base + " G") && l.get(i + 2).name.equals(base + " B");
    }

    /** Draws setting controls top to bottom; returns the height used. */
    private float drawControls(GuiGraphics g, List<Feature.Setting> list, float x, float y, float w,
                               float top, float bottom, float mx, float my) {
        float cy = y;
        boolean advStarted = false;
        for (int i = 0; i < list.size(); i++) {
            Feature.Setting s = list.get(i);
            if (s.advanced && !advStarted) {
                advStarted = true;
                cy += 6;
                tx(g, "ADVANCED", x, cy + 2, 0xFF6F7599, Ui.F.SMALL);
                cy += 18;
            }
            if (isColourGroup(list, i)) {
                cy += colourGroup(g, list.get(i), list.get(i + 1), list.get(i + 2), x, cy, w, top, bottom, mx, my);
                i += 2;
            } else if (s.bool) {
                cy += boolRow(g, s, x, cy, w, top, bottom, mx, my);
            } else if (s.options != null) {
                cy += modeRow(g, s, x, cy, w, top, bottom, mx, my);
            } else {
                cy += sliderRow(g, s, x, cy, w, top, bottom, mx, my);
            }
        }
        return cy - y;
    }

    private float boolRow(GuiGraphics g, Feature.Setting s, float x, float y, float w, float top, float bottom, float mx, float my) {
        boolean ov = over(mx, my, x, y, x + w, y + 28) && my >= top && my < bottom && !blocked(mx);
        float hv = an(s, "h", ov ? 1f : 0f, 18);
        if (y + 28 < top || y > bottom) return 30;
        box(g, x, y, x + w, y + 28, 8, Gfx.alpha(0xFFFFFFFF, (int) (0x0C + hv * 0x14)));
        tx(g, fit(s.name, w - 70, Ui.F.REG), x + 12, y + 9, 0xFFE4E6F5, Ui.F.REG);
        float t = an(s, "v", s.on() ? 1f : 0f, 16);
        toggleSwitch(g, x + w - 42, y + 7, t);
        if (ov) hoverDesc = s.name + (s.def >= 0.5 ? " (default on)" : " (default off)");
        hit(x, y, x + w, y + 28, top, bottom, (b, a, c) -> s.raise());
        return 30;
    }

    private boolean blocked(float mx) {
        return false;
    }

    private float modeRow(GuiGraphics g, Feature.Setting s, float x, float y, float w, float top, float bottom, float mx, float my) {
        float h = 52;
        if (y + h < top || y > bottom) return h + 2;
        box(g, x, y, x + w, y + h, 8, 0x0CFFFFFF);
        tx(g, s.name, x + 12, y + 7, 0xFFE4E6F5, Ui.F.REG);
        boolean seg = s.options.length <= 4;
        if (seg) {
            float tot = 0;
            for (String o : s.options) tot += tw(o, Ui.F.REG) + 16;
            seg = tot <= w - 24;
        }
        if (seg) {
            segmented(g, s, s.options, s.asInt(), x + 10, y + 22, w - 20, 24, mx, my, i -> s.set(i));
        } else {
            float bx = x + 10;
            float bw = w - 20;
            boolean ov = over(mx, my, bx, y + 22, bx + bw, y + 46);
            float hv = an(s, "h", ov ? 1f : 0f, 18);
            box(g, bx, y + 22, bx + bw, y + 46, 8, Gfx.alpha(0xFF11142B, 0xFF));
            if (hv > 0.02f) box(g, bx, y + 22, bx + bw, y + 46, 8, Gfx.alpha(0xFFFFFFFF, (int) (hv * 0x14)));
            tx(g, "<", bx + 10, y + 30, 0xFF8F97BD, Ui.F.BOLD);
            tx(g, ">", bx + bw - 16, y + 30, 0xFF8F97BD, Ui.F.BOLD);
            txc(g, s.display(), bx + bw / 2f, y + 30, 0xFFFFFFFF, Ui.F.REG);
            hit(bx, y + 22, bx + bw, y + 46, top, bottom, (b, a, c) -> {
                if (b == 1 || a < bx + bw / 2) s.lower();
                else s.raise();
            });
        }
        return h + 2;
    }

    private void track(GuiGraphics g, Feature.Setting s, float x, float y, float w, float h, float top, float bottom) {
        s.shown += (s.value - s.shown) * (1f - Math.exp(-18 * dt));
        double frac = (s.shown - s.min) / (s.max - s.min);
        frac = Math.max(0, Math.min(1, frac));
        float fillW = (float) (w * frac);
        box(g, x, y, x + w, y + h, (int) (h / 2), 0x24FFFFFF);
        if (fillW > 1) {
            for (int i = 0; i < (int) fillW; i++) {
                g.fill(ri(x + i), ri(y + 1), ri(x + i + 1), ri(y + h - 1), accent(i / Math.max(1f, w)));
            }
        }
        float kx = x + fillW;
        Ui.glow(g, ri(kx - 4), ri(y + h / 2 - 4), ri(kx + 4), ri(y + h / 2 + 4), 4, accent((float) frac), 4, 0.8f);
        box(g, kx - 5, y + h / 2 - 5, kx + 5, y + h / 2 + 5, 5, 0xFFFFFFFF);
        final float fx0 = x;
        final float fw = w;
        hit(x - 6, y - 6, x + w + 6, y + h + 6, top, bottom, (b, a, c) -> {
            if (b == 0) {
                dragFn = (m, n) -> applySlider(s, m, fx0, fw);
                applySlider(s, a, fx0, fw);
            } else if (b == 1) {
                s.value = s.def;
            }
        });
    }

    private static void applySlider(Feature.Setting s, double mx, float x, float w) {
        double f = Math.max(0, Math.min(1, (mx - x) / Math.max(1, w)));
        s.set(s.min + f * (s.max - s.min));
    }

    private float sliderRow(GuiGraphics g, Feature.Setting s, float x, float y, float w, float top, float bottom, float mx, float my) {
        float h = 40;
        if (y + h < top || y > bottom) return h + 2;
        boolean ov = over(mx, my, x, y, x + w, y + h) && my >= top && my < bottom;
        float hv = an(s, "h", ov ? 1f : 0f, 18);
        box(g, x, y, x + w, y + h, 8, Gfx.alpha(0xFFFFFFFF, (int) (0x0C + hv * 0x10)));
        tx(g, fit(s.name, w - 90, Ui.F.REG), x + 12, y + 7, 0xFFE4E6F5, Ui.F.REG);
        String v = s.display();
        tx(g, v, x + w - 12 - tw(v, Ui.F.BOLD), y + 7, 0xFFFFFFFF, Ui.F.BOLD);
        track(g, s, x + 14, y + 27, w - 28, 6, top, bottom);
        if (ov) hoverDesc = s.name + ": " + fmt(s.min) + " to " + fmt(s.max) + ", default " + fmt(s.def) + ". Right click resets.";
        return h + 2;
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.2f", v);
    }

    private float colourGroup(GuiGraphics g, Feature.Setting r, Feature.Setting gr, Feature.Setting b,
                              float x, float y, float w, float top, float bottom, float mx, float my) {
        float h = 112;
        if (y + h < top || y > bottom) return h + 2;
        String base = r.name.substring(0, r.name.length() - 2);
        box(g, x, y, x + w, y + h, 8, 0x0CFFFFFF);
        tx(g, base + " colour", x + 12, y + 8, 0xFFE4E6F5, Ui.F.REG);
        int col = 0xFF000000 | (r.asInt() << 16) | (gr.asInt() << 8) | b.asInt();
        Ui.glow(g, ri(x + w - 52), ri(y + 6), ri(x + w - 12), ri(y + 22), 5, col, 5, 0.8f);
        box(g, x + w - 52, y + 6, x + w - 12, y + 22, 5, col);
        // palette
        float pxl = x + 12;
        float sw = (w - 24 - 9 * 5) / 10f;
        for (int i = 0; i < PALETTE.length; i++) {
            final int[] c = PALETTE[i];
            float sx2 = pxl + i * (sw + 5);
            int pc = 0xFF000000 | (c[0] << 16) | (c[1] << 8) | c[2];
            boolean ov = over(mx, my, sx2, y + 28, sx2 + sw, y + 28 + sw);
            float hv = an(base + i + r.name, "p", ov ? 1f : 0f, 18);
            box(g, sx2 - hv, y + 28 - hv, sx2 + sw + hv, y + 28 + sw + hv, 5, pc);
            hit(sx2, y + 28, sx2 + sw, y + 28 + sw, top, bottom, (btn, a, cc) -> {
                r.set(c[0]);
                gr.set(c[1]);
                b.set(c[2]);
            });
        }
        float ty = y + 28 + sw + 10;
        Feature.Setting[] ch = {r, gr, b};
        String[] lab = {"R", "G", "B"};
        for (int i = 0; i < 3; i++) {
            tx(g, lab[i], x + 14, ty - 3 + i * 18, 0xFF8F97BD, Ui.F.SMALL);
            track(g, ch[i], x + 30, ty + i * 18, w - 30 - 48, 5, top, bottom);
            String val = String.valueOf(ch[i].asInt());
            tx(g, val, x + w - 12 - tw(val, Ui.F.SMALL), ty - 3 + i * 18, 0xFFC9CDE8, Ui.F.SMALL);
        }
        return h + 2;
    }

    // ================================================================ drawer

    private void drawDrawer(GuiGraphics g, float mx, float my) {
        float t = an(this, "drawer", selected != null ? 1f : 0f, 14);
        if (t < 0.01f) return;
        Feature f = selected;
        if (f == null) return; // closing: nothing to draw once cleared
        float dx = px + pw - DRAWER + (1 - t) * (DRAWER + 20);
        float dy = py + 8;
        float dw = DRAWER - 8;
        float dh = ph - 16;

        // scrim over the page: a click on it closes the drawer
        float sx0 = px + RAIL;
        g.fill(ri(px + RAIL + 4), ri(py + 6), ri(px + pw - 6), ri(py + ph - 6), Gfx.alpha(0xFF000000, (int) (t * 0x70)));
        hit(px + RAIL, py, px + pw - DRAWER, py + ph, (b, a, c) -> selected = null);
        Ui.shadow(g, ri(dx), ri(dy), ri(dx + dw), ri(dy + dh), 12, 0xFF000000, 10);
        box(g, dx - 1, dy - 1, dx + dw + 1, dy + dh + 1, 12, Gfx.alpha(accent(0.5f), 0x70));
        box(g, dx, dy, dx + dw, dy + dh, 12, 0xFF0D1024);
        hit(dx, dy, dx + dw, dy + dh, (b, a, c) -> {
        });

        // header
        tx(g, f.name, dx + 18, dy + 16, 0xFFFFFFFF, Ui.F.H2);
        boolean xo = over(mx, my, dx + dw - 34, dy + 10, dx + dw - 10, dy + 34);
        box(g, dx + dw - 34, dy + 10, dx + dw - 10, dy + 34, 8, Gfx.alpha(0xFFFFFFFF, xo ? 0x30 : 0x14));
        txc(g, "x", dx + dw - 22, dy + 17, 0xFFFFFFFF, Ui.F.BOLD);
        hit(dx + dw - 34, dy + 10, dx + dw - 10, dy + 34, (b, a, c) -> selected = null);

        // description (wrap into two lines)
        String d = f.description;
        String l1 = d;
        String l2 = "";
        float maxW = dw - 36;
        if (tw(d, Ui.F.SMALL) > maxW) {
            int cut = d.length();
            while (cut > 1 && tw(d.substring(0, cut), Ui.F.SMALL) > maxW) cut--;
            int sp2 = d.lastIndexOf(' ', cut);
            if (sp2 > 8) cut = sp2;
            l1 = d.substring(0, cut);
            l2 = fit(d.substring(cut).trim(), maxW, Ui.F.SMALL);
        }
        tx(g, l1, dx + 18, dy + 40, 0xFF8F97BD, Ui.F.SMALL);
        if (!l2.isEmpty()) tx(g, l2, dx + 18, dy + 51, 0xFF8F97BD, Ui.F.SMALL);

        // enable + pin + key
        float row = dy + 70;
        float on = an(f, "glow", f.isEnabled() ? 1f : 0f, 12);
        tx(g, "Enabled", dx + 18, row + 3, 0xFFE4E6F5, Ui.F.REG);
        toggleSwitch(g, dx + 76, row, on);
        hit(dx + 14, row - 4, dx + 110, row + 20, (b, a, c) -> f.toggle());
        boolean fav = Features.isFav(f);
        ghostDrawer(g, dx + 124, row - 4, 62, 22, fav ? "Pinned" : "Pin", mx, my, () -> Features.toggleFav(f));
        boolean bind = binding == f;
        float bt = an(f, "dkb", bind ? 1f : 0f, 16);
        float kx = dx + 192;
        float kw = dw - 192 - 14 + 8;
        boolean kov = over(mx, my, kx, row - 4, kx + kw, row + 18);
        box(g, kx, row - 4, kx + kw, row + 18, 7, Gfx.lerp(Gfx.alpha(0xFFFFFFFF, kov ? 0x2A : 0x16), Gfx.alpha(accent(0.3f), 0xC0), bt));
        txc(g, bind ? "Press a key" : "Key: " + keyLabel(f), kx + kw / 2f, row + 1, conflict(f) ? 0xFFFF6B81 : 0xFFFFFFFF, Ui.F.SMALL);
        hit(kx, row - 4, kx + kw, row + 18, (b, a, c) -> {
            if (b == 0) pendingBind = f;
            else if (b == 1) bindKey(f, -1);
        });

        g.fill(ri(dx + 14), ri(row + 28), ri(dx + dw - 14), ri(row + 29), 0x18FFFFFF);

        // settings list
        float top = row + 36;
        float bottom = dy + dh - 50;
        List<Feature.Setting> list = vis(f);
        clip(g, dx + 6, top, dx + dw - 6, bottom);
        clipT = top;
        clipB = bottom;
        float y = top - drawerS;
        float used = drawControls(g, list, dx + 14, y, dw - 28 - 8, top, bottom, mx, my);
        unclip(g);
        clipT = -10000;
        clipB = 10000;
        float maxScroll = Math.max(0, used - (bottom - top));
        if (drawerT > maxScroll) drawerT = maxScroll;
        drawerS += (drawerT - drawerS) * (1f - (float) Math.exp(-16 * dt));
        if (Math.abs(drawerT - drawerS) < 0.2f) drawerS = drawerT;
        if (maxScroll > 0) {
            float trackH = bottom - top;
            float knobH = Math.max(20, trackH * trackH / (trackH + maxScroll));
            float ky = top + (trackH - knobH) * (drawerS / maxScroll);
            box(g, dx + dw - 8, ky, dx + dw - 5, ky + knobH, 1, Gfx.alpha(accent(0.5f), 0x90));
        }
        if (list.isEmpty()) tx(g, "This module has no extra settings.", dx + 18, top + 4, 0xFF5E6488, Ui.F.REG);

        // footer buttons
        float fy = dy + dh - 40;
        g.fill(ri(dx + 14), ri(fy - 6), ri(dx + dw - 14), ri(fy - 5), 0x18FFFFFF);
        ghostDrawer(g, dx + 14, fy, (dw - 36) / 2f, 26, "Reset module", mx, my, () -> {
            f.resetSettings();
            setStatus(f.name + " reset to defaults");
        });
        boolean expert = Theme.num("Expert Mode", 0) >= 0.5;
        ghostDrawer(g, dx + 22 + (dw - 36) / 2f, fy, (dw - 36) / 2f, 26, expert ? "Expert: on" : "Expert: off", mx, my, () -> {
            Feature gui = Features.get("clickgui");
            if (gui != null) gui.s("Expert Mode").raise();
        });
    }

    private void ghostDrawer(GuiGraphics g, float x, float y, float w, float h, String label, float mx, float my, Runnable r) {
        boolean ov = over(mx, my, x, y, x + w, y + h);
        float hv = an(label + x + y, "gd", ov ? 1f : 0f, 18);
        box(g, x, y, x + w, y + h, 7, Gfx.alpha(0xFFFFFFFF, (int) (0x14 + hv * 0x26)));
        txc(g, label, x + w / 2, y + (h - 9) / 2f, Gfx.lerp(0xFFB8BCD6, 0xFFFFFFFF, hv), Ui.F.REG);
        hit(x, y, x + w, y + h, (b, a, c) -> {
            if (b == 0) r.run();
        });
    }
}
