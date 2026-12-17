package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class RenderFeatures {
    private RenderFeatures() {
    }

    private static final float[] RED = {1.0f, 0.25f, 0.35f};
    private static final float[] GREEN = {0.25f, 1.0f, 0.5f};
    private static final float[] ORANGE = {1.0f, 0.6f, 0.15f};

    public static class Fullbright extends Feature {
        public Fullbright() {
            super("Fullbright", Category.RENDER, "See in the dark.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.tickCount % 20 == 0) {
                p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 600, 0, false, false, false));
            }
        }

        @Override
        public void onDisable() {
            LocalPlayer p = Minecraft.getInstance().player;
            if (p != null) p.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    public static class PlayerESP extends Feature {
        private final Setting range = num("Range", 128, 16, 512, 16);
        private final Setting fill = num("Fill", 0.2, 0.0, 0.6, 0.05);
        private final Setting outline = bool("Outline", true);

        public PlayerESP() {
            super("PlayerESP", Category.RENDER, "Boxes around other players, through walls. Friends are green.");
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onRender(Minecraft c) {
            for (AbstractClientPlayer p : c.level.players()) {
                if (p == c.player || c.player.distanceTo(p) > range.value) continue;
                float[] col = Targets.isFriend(p) ? GREEN : RED;
                AABB bb = Draw.lerped(p);
                if (fill.value > 0) Draw.box(bb, col, (float) fill.value);
                if (outline.on()) Draw.outline(bb, col, 1.0f);
            }
        }
    }

    public static class MobESP extends Feature {
        private final Setting range = num("Range", 64, 16, 256, 16);
        private final Setting fill = num("Fill", 0.15, 0.0, 0.6, 0.05);
        private final Setting hostileOnly = bool("Hostile Only", false);

        public MobESP() {
            super("MobESP", Category.RENDER, "Boxes around mobs and animals, through walls. Hostile mobs are orange.");
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onRender(Minecraft c) {
            for (Entity e : c.level.entitiesForRendering()) {
                if (!(e instanceof LivingEntity) || e instanceof Player || !e.isAlive()) continue;
                boolean hostile = e instanceof Enemy;
                if (hostileOnly.on() && !hostile) continue;
                if (c.player.distanceTo(e) > range.value) continue;
                float[] col = hostile ? ORANGE : GREEN;
                AABB bb = Draw.lerped(e);
                if (fill.value > 0) Draw.box(bb, col, (float) fill.value);
                Draw.outline(bb, col, 1.0f);
            }
        }
    }

    public static class Tracers extends Feature {
        private final Setting range = num("Range", 256, 16, 512, 16);
        private final Setting mobs = bool("Mobs", false);

        public Tracers() {
            super("Tracers", Category.RENDER, "Lines from your crosshair to other players.");
        }

        @Override
        public void onTick(Minecraft c) {
        }

        @Override
        public void onRender(Minecraft c) {
            LocalPlayer me = c.player;
            Vec3 start = Draw.camera().add(me.getViewVector(1.0f).scale(0.5));

            for (Entity e : c.level.entitiesForRendering()) {
                if (e == me || !(e instanceof LivingEntity) || !e.isAlive()) continue;
                boolean isPlayer = e instanceof Player;
                if (!isPlayer && !(mobs.on() && e instanceof Enemy)) continue;
                if (me.distanceTo(e) > range.value) continue;

                float[] col = isPlayer ? (Targets.isFriend(e) ? GREEN : RED) : ORANGE;
                Vec3 end = Draw.lerped(e).getCenter();
                Draw.line(start, end, col[0], col[1], col[2], 0.9f);
            }
        }
    }

    public static class StorageESP extends Feature {
        private final Setting chunks = num("Chunks", 6, 1, 16, 1);
        private final Setting outline = bool("Outline", true);

        private record Hit(BlockPos pos, float[] color) {}

        private final List<Hit> hits = new ArrayList<>();

        public StorageESP() {
            super("ChestESP", Category.RENDER, "Boxes around chests, barrels, shulkers, ender chests and spawners.");
        }

        private static float[] colorFor(BlockEntity be) {
            if (be instanceof TrappedChestBlockEntity) return new float[]{1.0f, 0.25f, 0.25f};
            if (be instanceof ChestBlockEntity) return new float[]{1.0f, 0.67f, 0.0f};
            if (be instanceof EnderChestBlockEntity) return new float[]{0.67f, 0.25f, 1.0f};
            if (be instanceof BarrelBlockEntity) return new float[]{0.6f, 0.4f, 0.2f};
            if (be instanceof ShulkerBoxBlockEntity) return new float[]{1.0f, 0.47f, 0.8f};
            if (be instanceof SpawnerBlockEntity) return new float[]{0.2f, 0.9f, 1.0f};
            return null;
        }

        @Override
        public void onDisable() {
            hits.clear();
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.tickCount % 10 != 0) return;
            int pcx = p.blockPosition().getX() >> 4;
            int pcz = p.blockPosition().getZ() >> 4;
            int r = chunks.asInt();

            List<Hit> found = new ArrayList<>();
            for (int cx = pcx - r; cx <= pcx + r; cx++) {
                for (int cz = pcz - r; cz <= pcz + r; cz++) {
                    LevelChunk chunk = c.level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        float[] col = colorFor(be);
                        if (col != null) found.add(new Hit(be.getBlockPos(), col));
                    }
                }
            }
            hits.clear();
            hits.addAll(found);
        }

        @Override
        public void onRender(Minecraft c) {
            for (Hit h : hits) {
                BlockPos p = h.pos();
                double e = 0.002;
                Draw.box(p.getX() - e, p.getY() - e, p.getZ() - e, p.getX() + 1 + e, p.getY() + 1 + e, p.getZ() + 1 + e,
                        h.color()[0], h.color()[1], h.color()[2], 0.3f);
                if (outline.on()) {
                    Draw.outline(p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1,
                            h.color()[0], h.color()[1], h.color()[2], 1.0f);
                }
            }
        }
    }

    /** Ore finder: boxes around ores through walls (terrain itself stays solid). */
    public static class XRay extends Feature {
        private static final float[][] COLORS = {
                {0.3f, 0.95f, 1.0f},   // diamond
                {0.2f, 1.0f, 0.4f},    // emerald
                {1.0f, 0.85f, 0.2f},   // gold
                {0.9f, 0.75f, 0.6f},   // iron
                {1.0f, 0.2f, 0.2f},    // redstone
                {0.2f, 0.35f, 1.0f},   // lapis
                {1.0f, 0.5f, 0.25f},   // copper
                {0.4f, 0.4f, 0.4f},    // coal
                {0.75f, 0.4f, 0.2f}    // ancient debris
        };

        private final Setting range = num("Range", 24, 8, 64, 8);
        private final Setting diamond = bool("Diamond", true);
        private final Setting emerald = bool("Emerald", true);
        private final Setting gold = bool("Gold", true);
        private final Setting iron = bool("Iron", false);
        private final Setting redstone = bool("Redstone", false);
        private final Setting lapis = bool("Lapis", false);
        private final Setting copper = bool("Copper", false);
        private final Setting coal = bool("Coal", false);
        private final Setting debris = bool("Ancient Debris", true);
        private final Setting[] flags;

        private record Ore(BlockPos pos, int kind) {}

        private final List<Ore> ores = new ArrayList<>();

        public XRay() {
            super("XRay", Category.RENDER, "Highlights ores through walls (an ore finder; terrain stays solid).");
            flags = new Setting[]{diamond, emerald, gold, iron, redstone, lapis, copper, coal, debris};
        }

        private int kind(BlockState s) {
            if (s.is(BlockTags.DIAMOND_ORES)) return flags[0].on() ? 0 : -1;
            if (s.is(BlockTags.EMERALD_ORES)) return flags[1].on() ? 1 : -1;
            if (s.is(BlockTags.GOLD_ORES)) return flags[2].on() ? 2 : -1;
            if (s.is(BlockTags.IRON_ORES)) return flags[3].on() ? 3 : -1;
            if (s.is(BlockTags.REDSTONE_ORES)) return flags[4].on() ? 4 : -1;
            if (s.is(BlockTags.LAPIS_ORES)) return flags[5].on() ? 5 : -1;
            if (s.is(BlockTags.COPPER_ORES)) return flags[6].on() ? 6 : -1;
            if (s.is(BlockTags.COAL_ORES)) return flags[7].on() ? 7 : -1;
            if (s.is(Blocks.ANCIENT_DEBRIS)) return flags[8].on() ? 8 : -1;
            return -1;
        }

        @Override
        public void onDisable() {
            ores.clear();
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (p.tickCount % 20 != 0) return;
            double limit = range.value * range.value;
            int chunkRadius = (int) Math.ceil(range.value / 16.0);

            List<Ore> found = new ArrayList<>();
            Scan.blocks(c, chunkRadius, s -> kind(s) >= 0, (pos, state) -> {
                if (found.size() >= 2000) return;
                if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= limit) {
                    found.add(new Ore(pos, kind(state)));
                }
            });
            ores.clear();
            ores.addAll(found);
        }

        @Override
        public void onRender(Minecraft c) {
            for (Ore o : ores) {
                BlockPos p = o.pos();
                float[] col = COLORS[o.kind()];
                double e = 0.002;
                Draw.box(p.getX() - e, p.getY() - e, p.getZ() - e, p.getX() + 1 + e, p.getY() + 1 + e, p.getZ() + 1 + e,
                        col[0], col[1], col[2], 0.3f);
                Draw.outline(p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1,
                        col[0], col[1], col[2], 1.0f);
            }
        }
    }

    /** Detached camera. Your body stays where it is while the camera flies around. */
    public static class Freecam extends Feature {
        private final Setting speed = num("Speed", 1.0, 0.2, 5.0, 0.2);
        private Marker cam;
        private double x, y, z;
        private boolean fwd, back, left, right, up, down;

        public Freecam() {
            super("Freecam", Category.RENDER, "Fly a detached camera. Your character stays put.");
        }

        @Override
        public void onPreTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (cam == null || cam.level() != c.level) {
                cam = new Marker(EntityType.MARKER, c.level);
                x = p.getX();
                y = p.getEyeY();
                z = p.getZ();
                cam.setPos(x, y, z);
                cam.setYRot(p.getYRot());
                cam.setXRot(p.getXRot());
                cam.setOldPosAndRot();
                c.setCameraEntity(cam);
            }
            fwd = c.options.keyUp.isDown();
            back = c.options.keyDown.isDown();
            left = c.options.keyLeft.isDown();
            right = c.options.keyRight.isDown();
            up = c.options.keyJump.isDown();
            down = c.options.keyShift.isDown();
            c.options.keyUp.setDown(false);
            c.options.keyDown.setDown(false);
            c.options.keyLeft.setDown(false);
            c.options.keyRight.setDown(false);
            c.options.keyJump.setDown(false);
            c.options.keyShift.setDown(false);
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (cam == null) return;
            float yaw = p.getYRot();
            float pitch = p.getXRot();

            Vec3 look = Vec3.directionFromRotation(pitch, yaw);
            Vec3 side = Vec3.directionFromRotation(0f, yaw + 90f);
            double mx = look.x * ((fwd ? 1 : 0) - (back ? 1 : 0)) + side.x * ((right ? 1 : 0) - (left ? 1 : 0));
            double my = look.y * ((fwd ? 1 : 0) - (back ? 1 : 0)) + ((up ? 1 : 0) - (down ? 1 : 0));
            double mz = look.z * ((fwd ? 1 : 0) - (back ? 1 : 0)) + side.z * ((right ? 1 : 0) - (left ? 1 : 0));
            double len = Math.sqrt(mx * mx + my * my + mz * mz);
            if (len > 1.0e-4) {
                double s = speed.value * 0.5 / len;
                x += mx * s;
                y += my * s;
                z += mz * s;
            }
            cam.setOldPosAndRot();
            cam.setPos(x, y, z);
            cam.setYRot(yaw);
            cam.setXRot(pitch);
        }

        @Override
        public void onDisable() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.setCameraEntity(mc.player);
            }
            cam = null;
        }
    }

    /** Shows names and health over mobs (client-side only). */
    public static class Nametags extends Feature {
        private final Setting range = num("Range", 48, 8, 128, 8);
        private final Map<Integer, Component> originalNames = new HashMap<>();
        private final Map<Integer, Boolean> originalVisible = new HashMap<>();

        public Nametags() {
            super("Nametags", Category.RENDER, "Shows mob names with their health above them.");
        }

        @Override
        public void onTick(Minecraft c) {
            for (Entity e : c.level.entitiesForRendering()) {
                if (!(e instanceof LivingEntity le) || e instanceof Player || !e.isAlive()) continue;
                if (c.player.distanceTo(e) > range.value) continue;
                int id = e.getId();
                if (!originalNames.containsKey(id)) {
                    originalNames.put(id, e.getCustomName());
                    originalVisible.put(id, e.isCustomNameVisible());
                }
                String name = e.getType().getDescription().getString();
                e.setCustomName(Component.literal(name + "  " + Math.round(le.getHealth()) + "/" + Math.round(le.getMaxHealth())));
                e.setCustomNameVisible(true);
            }
        }

        @Override
        public void onDisable() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null) {
                for (Map.Entry<Integer, Component> en : originalNames.entrySet()) {
                    Entity e = mc.level.getEntity(en.getKey());
                    if (e != null) {
                        e.setCustomName(en.getValue());
                        e.setCustomNameVisible(originalVisible.getOrDefault(en.getKey(), false));
                    }
                }
            }
            originalNames.clear();
            originalVisible.clear();
        }
    }

    /** Silhouettes through walls using the game's own glow outline. */
    public static class Chams extends Feature {
        private final Setting players = bool("Players", true);
        private final Setting mobs = bool("Mobs", false);

        public Chams() {
            super("Chams", Category.RENDER, "Glowing outlines on entities, visible through walls.");
        }

        private void apply(Minecraft c, boolean on) {
            if (c.level == null) return;
            for (Entity e : c.level.entitiesForRendering()) {
                if (e == c.player || !(e instanceof LivingEntity)) continue;
                boolean isPlayer = e instanceof Player;
                if ((isPlayer && players.on()) || (!isPlayer && mobs.on()) || !on) {
                    e.setGlowingTag(on);
                }
            }
        }

        @Override
        public void onTick(Minecraft c) {
            apply(c, true);
        }

        @Override
        public void onDisable() {
            apply(Minecraft.getInstance(), false);
        }
    }
}
