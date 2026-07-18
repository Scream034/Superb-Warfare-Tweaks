package com.paralax.sbwtweaks.core;

import com.atsuishio.superbwarfare.entity.projectile.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.phys.Vec3;

public final class ProjectileLightHelper {

    private ProjectileLightHelper() {}

    // Дистанция от игрока — дальше не считаем свет
    private static final double TRAIL_CULL_DIST_SQ  = 64.0 * 64.0;   // 64 блока
    private static final double EXPLODE_CULL_DIST_SQ = 96.0 * 96.0;  // 96 блоков

    public record TrailLight(int level, int minLevel, int ttl) {}

    // =============================================
    //  Параметры свечения в полёте
    // =============================================
    public static TrailLight getTrailLight(Entity entity) {
        // Управляемые ракеты — яркий двигатель, долгий хвост
        if (entity instanceof MissileProjectile) {
            return new TrailLight(14, 10, 6);
        }
        // Неуправляемые ракеты
        if (entity instanceof MediumRocketEntity
                || entity instanceof RpgRocketStandardEntity
                || entity instanceof RpgRocketTBGEntity) {
            return new TrailLight(13, 9, 6);
        }
        // Малые ракеты
        if (entity instanceof SmallRocketEntity) {
            return new TrailLight(12, 7, 5);
        }
        // Пушечные снаряды — раскалённый металл
        if (entity instanceof CannonShellEntity) {
            return new TrailLight(11, 6, 4);
        }
        if (entity instanceof SmallCannonShellEntity) {
            return new TrailLight(9, 5, 3);
        }
        // Миномётная мина
        if (entity instanceof MortarShellEntity) {
            return new TrailLight(10, 6, 5);
        }
        // Подствольная граната
        if (entity instanceof GunGrenadeEntity) {
            return new TrailLight(7, 3, 2);
        }
        // Обычные пули — слабый трассер
        if (entity instanceof ProjectileEntity) {
            return new TrailLight(8, 4, 1);
        }
        return null;
    }

    // =============================================
    //  Вспышка при запуске снаряда
    // =============================================
    public static MuzzleFlashHelper.FlashParams getLaunchFlash(Entity entity) {
        if (entity instanceof MissileProjectile) {
            return new MuzzleFlashHelper.FlashParams(15, 10, 5);
        }
        if (entity instanceof MediumRocketEntity
                || entity instanceof RpgRocketStandardEntity
                || entity instanceof RpgRocketTBGEntity) {
            return new MuzzleFlashHelper.FlashParams(15, 9, 4);
        }
        if (entity instanceof SmallRocketEntity) {
            return new MuzzleFlashHelper.FlashParams(13, 7, 3);
        }
        if (entity instanceof CannonShellEntity) {
            return new MuzzleFlashHelper.FlashParams(15, 10, 4);
        }
        if (entity instanceof MortarShellEntity) {
            return new MuzzleFlashHelper.FlashParams(13, 8, 3);
        }
        return null;
    }

    // =============================================
    //  Свечение снаряда в полёте (каждый тик)
    // =============================================
    public static void emitTrailLight(Entity entity) {
        TrailLight trail = getTrailLight(entity);
        if (trail == null) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        // Дистанционный каллинг
        LocalPlayer player = mc.player;
        if (player != null) {
            Vec3 pos = entity.position();
            if (player.distanceToSqr(pos.x, pos.y, pos.z) > TRAIL_CULL_DIST_SQ) return;
        }

        BlockPos bp = entity.blockPosition();
        LightPositionRegistry.putSpark(bp.asLong(), trail.level(), trail.minLevel(), trail.ttl());
        mc.level.getLightEngine().checkBlock(bp);
    }

    // =============================================
    //  Шаровая вспышка взрыва
    // =============================================

    public static int getExplosionFlashRadius(Entity entity) {
        if (entity instanceof MissileProjectile)       return 7;
        if (entity instanceof MediumRocketEntity
         || entity instanceof RpgRocketStandardEntity
         || entity instanceof RpgRocketTBGEntity)      return 6;
        if (entity instanceof SmallRocketEntity)       return 4;
        if (entity instanceof CannonShellEntity)       return 5;
        if (entity instanceof SmallCannonShellEntity)  return 3;
        if (entity instanceof MortarShellEntity)       return 5;
        if (entity instanceof GunGrenadeEntity)        return 3;
        if (entity instanceof HandGrenadeEntity)       return 4;
        if (entity instanceof ProjectileEntity)        return 2;
        return 0;
    }

    public static int getExplosionFlashDuration(Entity entity) {
        if (entity instanceof MissileProjectile)       return 8;
        if (entity instanceof MediumRocketEntity
         || entity instanceof RpgRocketStandardEntity
         || entity instanceof RpgRocketTBGEntity)      return 7;
        if (entity instanceof SmallRocketEntity)       return 5;
        if (entity instanceof CannonShellEntity
         || entity instanceof MortarShellEntity)       return 6;
        if (entity instanceof SmallCannonShellEntity)  return 4;
        if (entity instanceof GunGrenadeEntity
         || entity instanceof HandGrenadeEntity)       return 5;
        if (entity instanceof ProjectileEntity)        return 3;
        return 0;
    }

    public static void emitExplosionFlash(Entity entity, Vec3 center) {
        int radius   = getExplosionFlashRadius(entity);
        int duration = getExplosionFlashDuration(entity);
        if (radius <= 0 || duration <= 0) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        // Дистанционный каллинг взрыва
        LocalPlayer player = mc.player;
        if (player == null) return;

        double distSq = player.distanceToSqr(center.x, center.y, center.z);
        if (distSq > EXPLODE_CULL_DIST_SQ) return;

        // Уменьшаем радиус на расстоянии 48–96 блоков
        if (distSq > 48.0 * 48.0) {
            // Линейно: на 48 → 100%, на 96 → 0% (уже отсекли выше)
            double factor = 1.0 - (Math.sqrt(distSq) - 48.0) / 48.0;
            radius = Math.max(1, (int) Math.round(radius * factor));
        }

        LevelLightEngine engine = mc.level.getLightEngine();
        BlockPos centerPos = BlockPos.containing(center.x, center.y, center.z);
        double radiusSq = (double) radius * radius;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    double dSq = dx * dx + dy * dy + dz * dz;
                    if (dSq > radiusSq) continue;

                    // Квадратичное затухание от центра
                    double falloff  = 1.0 - (dSq / radiusSq);
                    int level    = Math.max(1, (int) Math.round(15.0 * falloff));
                    int minLevel = Math.max(1, (int) Math.round(7.0  * falloff));

                    BlockPos bp = centerPos.offset(dx, dy, dz);
                    LightPositionRegistry.putSpark(bp.asLong(), level, minLevel, duration);
                    engine.checkBlock(bp);
                }
            }
        }
    }
}