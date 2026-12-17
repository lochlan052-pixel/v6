package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Draws boxes around blocks you pick in the "Block ESP" tab. It only uses blocks your client has
 * already been sent, so it shows exactly what the server loaded for you.
 */
public class BlockEsp extends Feature {
    private final Setting chunks = num("Chunks", 4, 1, 12, 1);
    private final Setting interval = num("Scan Interval (ticks)", 20, 5, 100, 5);
    private final Setting maxBoxes = num("Max Boxes", 300, 20, 1500, 20);
    private final Setting fill = num("Fill", 0.2, 0.0, 0.6, 0.05);
    private final Setting outline = bool("Outline", true);
    private final Setting tracers = bool("Tracers", false);
    private final Setting colour = mode("Colour", 0, "Per Block", "Custom");
    private final Setting cr = num("Custom R", 80, 0, 255, 5);
    private final Setting cg = num("Custom G", 220, 0, 255, 5);
    private final Setting cb = num("Custom B", 255, 0, 255, 5);
    private final Setting exposed = bool("Only Exposed To Air", false);
    private final Setting minY = num("Min Y", -64, -64, 320, 4);
    private final Setting maxY = num("Max Y", 320, -64, 320, 4);

    private record Hit(BlockPos pos, float[] col) {
    }

    private static boolean dirty = true;
    private static final Set<Block> SET = new HashSet<>();
    private final List<Hit> hits = new ArrayList<>();

    public BlockEsp() {
        super("BlockESP", Category.RENDER, "Boxes around any blocks you choose in the Block ESP tab.");
    }

    /** Call after the block list changes. */
    static void refresh() {
        dirty = true;
    }

    private static void rebuild() {
        SET.clear();
        Set<String> ids = new HashSet<>(CoconutClient.CONFIG.blockEsp);
        for (Block b : BuiltInRegistries.BLOCK) {
            if (ids.contains(BuiltInRegistries.BLOCK.getKey(b).toString())) SET.add(b);
        }
        dirty = false;
    }

    private float[] colorFor(Block b) {
        if (colour.asInt() == 1) return new float[]{cr.asInt() / 255f, cg.asInt() / 255f, cb.asInt() / 255f};
        String id = BuiltInRegistries.BLOCK.getKey(b).toString();
        float hue = (Math.abs(id.hashCode()) % 360) / 360f;
        int rgb = Mth.hsvToRgb(hue, 0.7f, 1f);
        return new float[]{((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f};
    }

    @Override
    public void onDisable() {
        hits.clear();
    }

    @Override
    public void onTick(Minecraft c) {
        if (c.player.tickCount % interval.asInt() != 0) return;
        if (dirty) rebuild();
        List<Hit> found = new ArrayList<>();
        if (!SET.isEmpty()) {
            int cap = maxBoxes.asInt();
            int lo = minY.asInt();
            int hi = maxY.asInt();
            boolean ex = exposed.on();
            Scan.blocks(c, chunks.asInt(), st -> SET.contains(st.getBlock()), (pos, st) -> {
                if (found.size() >= cap || pos.getY() < lo || pos.getY() > hi) return;
                if (ex) {
                    boolean open = false;
                    for (Direction d : Direction.values()) {
                        if (c.level.getBlockState(pos.relative(d)).isAir()) {
                            open = true;
                            break;
                        }
                    }
                    if (!open) return;
                }
                found.add(new Hit(pos, colorFor(st.getBlock())));
            });
        }
        hits.clear();
        hits.addAll(found);
    }

    @Override
    public void onRender(Minecraft c) {
        Vec3 from = c.player.getEyePosition().add(c.player.getLookAngle().scale(0.6));
        for (Hit h : hits) {
            AABB bb = new AABB(h.pos()).inflate(0.002);
            if (fill.value > 0) Draw.box(bb, h.col(), (float) fill.value);
            if (outline.on()) Draw.outline(bb, h.col(), 0.95f);
            if (tracers.on()) Draw.line(from, bb.getCenter(), h.col()[0], h.col()[1], h.col()[2], 0.7f);
        }
    }
}
