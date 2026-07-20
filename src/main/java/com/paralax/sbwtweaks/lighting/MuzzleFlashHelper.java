package com.paralax.sbwtweaks.lighting;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.init.ModItems;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.phys.Vec3;

/**
 * Utility helper to calculate and spawn directional muzzle flash lighting effects
 * based on weapon statistics, attachments, and firing entities.
 */
@SuppressWarnings("null")
public final class MuzzleFlashHelper {

    private MuzzleFlashHelper() {}

    public record FlashParams(int maxLevel, int minLevel, int duration) {}

    /**
     * Spawns a directional flash along the barrel using multiple points of diminishing intensity.
     */
    public static void spawnFlashDirectional(Vec3 origin, Vec3 direction, FlashParams params) {
        if (params.maxLevel() <= 0) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        LevelLightEngine engine = mc.level.getLightEngine();

        Vec3 dir = direction.normalize();

        // Offsets along the barrel direction and corresponding light scaling factors
        double[] offsets     = { 0.5, 1.0, 1.5, 2.5, 3.5, 5.0 };
        double[] multipliers = { 1.0, 0.9, 0.75, 0.55, 0.3, 0.15 };

        for (int i = 0; i < offsets.length; i++) {
            Vec3 point = origin.add(dir.scale(offsets[i]));
            BlockPos bp = BlockPos.containing(point.x, point.y, point.z);

            int scaledMax = Math.max(1, (int) Math.round(params.maxLevel() * multipliers[i]));
            int scaledMin = Math.max(1, (int) Math.round(params.minLevel() * multipliers[i]));

            LightPositionRegistry.putSpark(bp.asLong(), scaledMax, scaledMin, params.duration());
            engine.checkBlock(bp);
        }
    }

    /**
     * Calculates flash parameters from a weapon's GunData, factoring in active attachments.
     */
    public static FlashParams calculateFromGunData(GunData data) {
        int barrelType = data.attachment.get(AttachmentType.BARREL);
        return calculateFromStats(
            data.get(GunProp.DAMAGE),
            data.get(GunProp.RPM),
            data.get(GunProp.BOLT_ACTION_TIME),
            barrelType == 2,  // Silencer / Suppressor
            barrelType == 1   // Flash hider
        );
    }

    /**
     * Calculates flash parameters based on raw weapon attributes and attachments.
     */
    public static FlashParams calculateFromStats(
            double damage, double rpm, int boltActionTime,
            boolean isSilenced, boolean isFlashHider) {

        int maxLevel, minLevel, duration;

        if (damage >= 30) {
            maxLevel = 15; minLevel = 9; duration = 4;
        } else if (damage >= 15) {
            maxLevel = 12; minLevel = 7; duration = 3;
        } else if (damage >= 8) {
            maxLevel = 9;  minLevel = 4; duration = 3;
        } else {
            maxLevel = 7;  minLevel = 3; duration = 2;
        }

        // Bolt action weapons produce slightly dampened flashes
        if (boltActionTime > 0) {
            maxLevel = Math.min(maxLevel, 11);
            minLevel = Math.min(minLevel, 6);
            duration = Math.max(duration - 1, 2);
        }

        // Attachments
        if (isSilenced) {
            maxLevel = Math.min(maxLevel, 4);
            minLevel = 1;
            duration = 1;
        } else if (isFlashHider) {
            maxLevel = Math.max(maxLevel * 2 / 3, 3);
            minLevel = Math.max(minLevel / 2, 1);
        }

        // High RPM weapons have slightly shorter individual flash durations
        if (rpm > 600 && !isSilenced) {
            duration = Math.max(duration - 1, 1);
        }

        return new FlashParams(maxLevel, minLevel, duration);
    }

    /**
     * Calculates flash parameters from an ItemStack, returns null if not applicable.
     */
    public static FlashParams calculateFromStack(ItemStack stack) {
        if (!(stack.getItem() instanceof GunItem)) return null;

        // Blacklist weapons with no muzzle flash
        if (stack.is(ModItems.BOCEK.get())
            || stack.is(ModItems.TASER.get())
            || stack.is(ModItems.REPAIR_TOOL.get())) {
            return null;
        }

        return calculateFromGunData(GunData.from(stack));
    }

    /**
     * Helper to calculate flash parameters from the entity's main hand item.
     */
    public static FlashParams calculateFromOwner(LivingEntity owner) {
        return calculateFromStack(owner.getMainHandItem());
    }
}