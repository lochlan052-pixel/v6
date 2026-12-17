package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** More HUD widgets. All have X / Y settings and can be dragged in the HUD Editor. */
public final class HudExtras {
    private HudExtras() {
    }

    public static class TargetHud extends Feature {
        private final Setting x = num("X", 300, 0, 1200, 2);
        private final Setting y = num("Y", 200, 0, 700, 2);
        private final Setting range = num("Range", 10, 3, 30, 1);
        private final Setting smooth = bool("Smooth Health Bar", true);
        private float shown = -1;

        public TargetHud() {
            super("TargetHUD", Category.HUD, "Shows the name and health of the player or mob you are fighting.");
        }

        @Override
        public int[] hudBox() {
            return new int[]{120, 34};
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            LivingEntity t = null;
            Entity pick = c.crosshairPickEntity;
            if (pick instanceof LivingEntity le && le.isAlive()) t = le;
            if (t == null) t = Targets.nearest(c, range.value, true, true);
            if (t == null) {
                shown = -1;
                return;
            }
            float hp = Math.max(0, t.getHealth());
            float max = Math.max(1, t.getMaxHealth());
            if (shown < 0 || !smooth.on()) shown = hp;
            else shown += (hp - shown) * 0.15f;
            int px = x.asInt();
            int py = y.asInt();
            Gfx.rrect(g, px, py, px + 120, py + 34, Theme.radius(), 0xC00A0C1E);
            g.drawString(c.font, t.getName().getString(), px + 6, py + 5, 0xFFFFFFFF);
            String hs = String.format("%.1f", hp);
            g.drawString(c.font, hs, px + 114 - c.font.width(hs), py + 5, 0xFFC9CDE8);
            int bw = 108;
            Gfx.rrect(g, px + 6, py + 20, px + 6 + bw, py + 27, 3, 0x60FFFFFF);
            int fill = (int) (bw * Math.max(0, Math.min(1, shown / max)));
            Gfx.rrect(g, px + 6, py + 20, px + 6 + Math.max(fill, 2), py + 27, 3, Theme.accent());
        }
    }

    public static class ArmorStatus extends Feature {
        private final Setting x = num("X", 4, 0, 1200, 2);
        private final Setting y = num("Y", 200, 0, 700, 2);
        private final Setting bars = bool("Durability Bars", true);

        public ArmorStatus() {
            super("ArmorStatus", Category.HUD, "Shows your armor pieces and their durability.");
        }

        @Override
        public int[] hudBox() {
            return new int[]{20, 72};
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
            int py = y.asInt();
            for (EquipmentSlot es : slots) {
                ItemStack st = c.player.getItemBySlot(es);
                if (!st.isEmpty()) {
                    g.renderItem(st, x.asInt(), py);
                    if (bars.on()) g.renderItemDecorations(c.font, st, x.asInt(), py);
                }
                py += 18;
            }
        }
    }

    public static class PotionEffects extends Feature {
        private final Setting x = num("X", 4, 0, 1200, 2);
        private final Setting y = num("Y", 100, 0, 700, 2);

        public PotionEffects() {
            super("PotionEffects", Category.HUD, "Lists your active potion effects with timers.");
        }

        @Override
        public int[] hudBox() {
            return new int[]{100, 40};
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            int py = y.asInt();
            for (MobEffectInstance e : c.player.getActiveEffects()) {
                String name = e.getEffect().value().getDisplayName().getString();
                if (e.getAmplifier() > 0) name += " " + (e.getAmplifier() + 1);
                String time = e.isInfiniteDuration() ? "inf" : Stats.time(e.getDuration());
                int col = e.getDuration() < 200 && !e.isInfiniteDuration() ? 0xFFFF6B81 : 0xFFE8E8F0;
                g.drawString(c.font, name + "  " + time, x.asInt(), py, col);
                py += 11;
            }
        }
    }

    public static class SessionInfo extends Feature {
        private final Setting x = num("X", 4, 0, 1200, 2);
        private final Setting y = num("Y", 160, 0, 700, 2);

        public SessionInfo() {
            super("SessionInfo", Category.HUD, "Shows time played this session and how many modules are on.");
        }

        @Override
        public int[] hudBox() {
            return new int[]{110, 34};
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            int on = 0;
            for (Feature f : Features.ALL) if (f.isEnabled()) on++;
            Gfx.rrect(g, x.asInt(), y.asInt(), x.asInt() + 110, y.asInt() + 34, Theme.radius(), 0xA00A0C1E);
            g.drawString(c.font, "Session " + Stats.time(Stats.sessionTicks), x.asInt() + 6, y.asInt() + 5, 0xFFE8E8F0);
            g.drawString(c.font, on + " modules on", x.asInt() + 6, y.asInt() + 18, 0xFFB8BCD6);
        }
    }

    public static class PerfMonitor extends Feature {
        private final Setting x = num("X", 4, 0, 1200, 2);
        private final Setting y = num("Y", 40, 0, 700, 2);
        private final Setting graph = bool("FPS Graph", true);
        private final Setting ping = bool("Show Ping", true);
        private final int[] history = new int[60];
        private int head;

        public PerfMonitor() {
            super("PerfMonitor", Category.HUD, "FPS, ping and a small frame-rate graph.");
        }

        @Override
        public int[] hudBox() {
            return new int[]{124, graph.on() ? 52 : 28};
        }

        @Override
        public void onTick(Minecraft c) {
            history[head] = c.getFps();
            head = (head + 1) % history.length;
        }

        @Override
        public void onHud(GuiGraphics g, Minecraft c) {
            int px = x.asInt();
            int py = y.asInt();
            int[] box = hudBox();
            Gfx.rrect(g, px, py, px + box[0], py + box[1], Theme.radius(), 0xA00A0C1E);
            int fps = c.getFps();
            int col = fps >= 60 ? 0xFF3DDC97 : (fps >= 30 ? 0xFFFFC857 : 0xFFFF6B81);
            g.drawString(c.font, fps + " FPS", px + 6, py + 5, col);
            if (ping.on() && c.player != null && c.player.connection != null) {
                var info = c.player.connection.getPlayerInfo(c.player.getUUID());
                if (info != null) {
                    String s = info.getLatency() + " ms";
                    g.drawString(c.font, s, px + box[0] - 6 - c.font.width(s), py + 5, 0xFFC9CDE8);
                }
            }
            if (graph.on()) {
                int max = 60;
                for (int v : history) max = Math.max(max, v);
                for (int i = 0; i < history.length; i++) {
                    int v = history[(head + i) % history.length];
                    int bh = (int) (24.0 * v / max);
                    g.fill(px + 6 + i * 2, py + 46 - bh, px + 8 + i * 2, py + 46, Gfx.alpha(Theme.accent(i / 60f), 0xC0));
                }
            }
        }
    }
}
