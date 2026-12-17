package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

final class Targets {
    private Targets() {
    }

    static boolean isFriend(Entity e) {
        String name = e.getName().getString();
        for (String f : CoconutClient.CONFIG.friends) {
            if (f.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    static boolean valid(LocalPlayer me, LivingEntity e, double range, boolean players, boolean mobs) {
        if (e == me || !e.isAlive() || e.isSpectator() || me.distanceTo(e) > range) return false;
        if (e instanceof Player) return players && !isFriend(e);
        return mobs && e instanceof Enemy;
    }

    static LivingEntity nearest(Minecraft c, double range, boolean players, boolean mobs) {
        LocalPlayer me = c.player;
        if (me == null || c.level == null) return null;
        AABB box = me.getBoundingBox().inflate(range);
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : c.level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (!valid(me, e, range, players, mobs)) continue;
            double d = me.distanceToSqr(e);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        return best;
    }
}
