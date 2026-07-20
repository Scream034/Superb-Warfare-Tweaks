package com.paralax.sbwtweaks.artillery;

import com.atsuishio.superbwarfare.entity.projectile.MortarShellEntity;
import com.atsuishio.superbwarfare.init.ModEntities;
import com.paralax.sbwtweaks.SbwTweaks;
import com.paralax.sbwtweaks.artillery.pattern.StrikeConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Server-side shell scheduling and spawning engine.
 *
 * <p>This class is purely the "backend" — it schedules shells and spawns them.
 * All player interaction logic lives in {@link StrikeDesignatorItem}.
 * Command-triggered strikes use {@link com.paralax.sbwtweaks.artillery.command.StrikeCommand}.
 */
@Mod.EventBusSubscriber(modid = SbwTweaks.MOD_ID)
public final class ArtilleryStrikeHandler {

    private ArtilleryStrikeHandler() {
    }

    private static final class PendingShell {
        @Nonnull final ServerLevel level;
        final double x, y, z;
        final double vx, vy, vz;
        final float damage, expDmg, expRad;
        final long spawnTick;
        @Nullable final UUID ownerUUID;
        @Nonnull final UUID strikeUUID;
        final boolean isLast;

        PendingShell(@Nonnull ServerLevel level,
                     double x, double y, double z,
                     double vx, double vy, double vz,
                     float damage, float expDmg, float expRad,
                     long spawnTick, @Nullable UUID ownerUUID,
                     @Nonnull UUID strikeUUID, boolean isLast) {
            this.level = level; this.x = x; this.y = y; this.z = z;
            this.vx = vx; this.vy = vy; this.vz = vz;
            this.damage = damage; this.expDmg = expDmg; this.expRad = expRad;
            this.spawnTick = spawnTick; this.ownerUUID = ownerUUID;
            this.strikeUUID = strikeUUID; this.isLast = isLast;
        }
    }

    private static final List<PendingShell> PENDING = new ArrayList<>(512);
    private static long serverTick = 0L;

    /**
     * Returns the current server tick for external use (cooldown, tracker).
     */
    public static long getServerTick() {
        return serverTick;
    }

    /**
     * Schedules a fixed-interval barrage.
     *
     * <p>Caller must have already called {@link StrikeRegistry#tryAcquire}.
     */
    public static void scheduleFixedIntervalStrike(
            @Nonnull ServerLevel level,
            @Nonnull Vec3 target,
            @Nullable Entity owner,
            @Nonnull StrikeConfig cfg,
            int intervalTicks,
            @Nonnull UUID strikeUUID) {

        Random rng = new Random();
        UUID ownerUUID = (owner != null) ? owner.getUUID() : null;
        List<Vec3> offsets = cfg.pattern().generate(cfg.shellCount(), cfg.spread(), rng);
        int total = offsets.size();

        StrikeTracker.register(strikeUUID, ownerUUID, total, intervalTicks, serverTick);

        for (int i = 0; i < total; i++) {
            Vec3 off = offsets.get(i);
            long delay = (long) i * intervalTicks;
            double height = cfg.spawnHeightMin()
                    + rng.nextDouble() * (cfg.spawnHeightMax() - cfg.spawnHeightMin());
            double drift = 0.012;

            PENDING.add(new PendingShell(level,
                    target.x + off.x, target.y + height, target.z + off.z,
                    -off.x * drift + (rng.nextDouble() - 0.5) * 0.12,
                    -(1.0 + rng.nextDouble() * 1.2),
                    -off.z * drift + (rng.nextDouble() - 0.5) * 0.12,
                    lerp(cfg.damageMin(), cfg.damageMax(), rng),
                    lerp(cfg.explosionDamageMin(), cfg.explosionDamageMax(), rng),
                    lerp(cfg.explosionRadiusMin(), cfg.explosionRadiusMax(), rng),
                    serverTick + delay, ownerUUID, strikeUUID, i == total - 1));
        }

        PENDING.sort(Comparator.comparingLong(sh -> sh.spawnTick));

        SbwTweaks.LOGGER.info(
                "[SBW Tweaks] Scheduled {} shells over {}t at ({},{},{}) pattern={} uuid={}",
                total, (long) Math.max(0, total - 1) * intervalTicks,
                (int) target.x, (int) target.y, (int) target.z,
                cfg.pattern().name(), strikeUUID);
    }

    /**
     * Cancels all pending shells for a specific strike UUID.
     */
    public static void cancelStrikeByUUID(@Nonnull UUID strikeUUID) {
        int removed = 0;
        boolean hadLast = false;

        Iterator<PendingShell> it = PENDING.iterator();
        while (it.hasNext()) {
            PendingShell shell = it.next();
            if (shell.strikeUUID.equals(strikeUUID)) {
                if (shell.isLast) hadLast = true;
                it.remove();
                removed++;
            }
        }

        StrikeTracker.clearByUUID(strikeUUID);
        if (hadLast || removed > 0) StrikeRegistry.release();

        SbwTweaks.LOGGER.info(
                "[SBW Tweaks] Cancelled strike UUID={} ({} shells removed)", strikeUUID, removed);
    }

    /**
     * Cancels all active strikes.
     */
    public static void cancelAll() {
        int count = PENDING.size();
        PENDING.clear();
        StrikeTracker.clear();
        StrikeRegistry.reset();
        SbwTweaks.LOGGER.info("[SBW Tweaks] All strikes cancelled ({} shells removed)", count);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        serverTick++;
        if (PENDING.isEmpty()) return;

        Iterator<PendingShell> it = PENDING.iterator();
        while (it.hasNext()) {
            PendingShell shell = it.next();
            if (shell.spawnTick <= serverTick) {
                spawnShell(shell);
                it.remove();
            } else {
                break;
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        PENDING.clear();
        serverTick = 0L;
        StrikeRegistry.reset();
        StrikeTracker.clear();
        StrikeCooldownTracker.clear();
        ChargeTracker.clear();
        SbwTweaks.LOGGER.info("[SBW Tweaks] Server stopping — state cleared.");
    }

    private static void spawnShell(@Nonnull PendingShell p) {
        try {
            BlockPos checkPos = BlockPos.containing(p.x, p.y, p.z);
            if (!p.level.isLoaded(checkPos)) return;

            MortarShellEntity shell = new MortarShellEntity(
                    ModEntities.MORTAR_SHELL.get(), p.level);
            shell.setPos(p.x, p.y, p.z);
            shell.setDeltaMovement(p.vx, p.vy, p.vz);
            shell.setDamage(p.damage);
            shell.setExplosionDamage(p.expDmg);
            shell.setExplosionRadius(p.expRad);

            if (p.ownerUUID != null) {
                Entity owner = p.level.getPlayerByUUID(p.ownerUUID);
                if (owner != null) shell.setOwner(owner);
            }
            p.level.addFreshEntity(shell);
        } finally {
            StrikeTracker.onShellProcessed(p.strikeUUID);
            if (p.isLast) StrikeRegistry.release();
        }
    }

    private static float lerp(float min, float max, @Nonnull Random rng) {
        return min + rng.nextFloat() * (max - min);
    }
}