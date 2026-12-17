package com.example.coconut;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public final class CombatFeatures {
    private CombatFeatures() {
    }

    public static class KillAura extends Feature {
        private final Setting range = num("Range", 4.0, 2.0, 6.0, 0.5);
        private final Setting players = bool("Players", true);
        private final Setting mobs = bool("Mobs", false);
        private final Setting waitCd = bool("Wait Cooldown", true);

        public KillAura() {
            super("KillAura", Category.COMBAT, "Attacks nearby targets when your weapon is charged.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null) return;
            if (waitCd.on() && p.getAttackStrengthScale(0f) < 1f) return;
            if (!waitCd.on() && p.tickCount % 2 != 0) return;
            LivingEntity t = Targets.nearest(c, range.value, players.on(), mobs.on());
            if (t == null) return;
            Combat.attack(c, t);
        }
    }

    public static class TriggerBot extends Feature {
        private final Setting players = bool("Players", true);
        private final Setting mobs = bool("Mobs", true);

        public TriggerBot() {
            super("TriggerBot", Category.COMBAT, "Attacks whatever your crosshair is on.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null) return;
            if (p.getAttackStrengthScale(0f) < 1f) return;
            if (c.hitResult instanceof EntityHitResult hit
                    && hit.getEntity() instanceof LivingEntity t
                    && Targets.valid(p, t, 6.0, players.on(), mobs.on())) {
                Combat.attack(c, t);
            }
        }
    }

    public static class AimAssist extends Feature {
        private final Setting range = num("Range", 5.0, 2.0, 8.0, 0.5);
        private final Setting speed = num("Speed", 6.0, 1.0, 20.0, 1.0);
        private final Setting players = bool("Players", true);
        private final Setting mobs = bool("Mobs", false);

        public AimAssist() {
            super("AimAssist", Category.COMBAT, "Nudges your aim toward the nearest target while you hold attack.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || !c.options.keyAttack.isDown()) return;
            LivingEntity t = Targets.nearest(c, range.value, players.on(), mobs.on());
            if (t == null) return;

            Vec3 eye = p.getEyePosition();
            Vec3 target = t.getBoundingBox().getCenter();
            double dx = target.x - eye.x;
            double dy = target.y - eye.y;
            double dz = target.z - eye.z;
            float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
            float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));

            float max = (float) speed.value;
            float dYaw = Mth.clamp(Mth.wrapDegrees(yaw - p.getYRot()), -max, max);
            float dPitch = Mth.clamp(Mth.wrapDegrees(pitch - p.getXRot()), -max, max);
            p.setYRot(p.getYRot() + dYaw);
            p.setXRot(Mth.clamp(p.getXRot() + dPitch, -90f, 90f));
        }
    }

    public static class AutoTotem extends Feature {
        private final Setting delay = num("Delay (ticks)", 4, 1, 20, 1);
        private final Setting minHealth = num("Min Health", 20, 1, 20, 1);

        public AutoTotem() {
            super("AutoTotem", Category.COMBAT, "Keeps a Totem of Undying in your off hand.");
        }

        @Override
        public void onTick(Minecraft c) {
            LocalPlayer p = c.player;
            if (c.screen != null || c.gameMode == null || p.tickCount % delay.asInt() != 0) return;
            if (p.getHealth() > minHealth.value) return;
            if (p.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) return;

            Inventory inv = p.getInventory();
            for (int i = 0; i < 36; i++) {
                if (inv.getItem(i).is(Items.TOTEM_OF_UNDYING)) {
                    int menuSlot = i < 9 ? i + 36 : i;
                    c.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, menuSlot, 40, ClickType.SWAP, p);
                    return;
                }
            }
        }
    }
}
