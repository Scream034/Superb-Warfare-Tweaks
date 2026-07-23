package com.paralax.sbwtweaks.artillery;

import com.paralax.sbwtweaks.SbwTweaks;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tracks active barrages keyed by strike device UUID.
 *
 * @author paralax
 * @since 1.0.0
 */
public final class StrikeTracker {

    private StrikeTracker() {
    }

    private static final Map<UUID, ActiveBarrage> ACTIVE = new ConcurrentHashMap<>();

    /**
     * Registers a new active barrage.
     *
     * @param strikeUUID      unique barrage identifier
     * @param ownerUUID       owner player UUID, or {@code null}
     * @param totalShells     total number of shells in the barrage
     * @param expectedEndTick pre-computed tick when the last shell is expected to spawn
     * @param startTick       tick when the barrage was scheduled
     */
    public static void register(@Nonnull UUID strikeUUID, @Nullable UUID ownerUUID,
                                int totalShells, long expectedEndTick, long startTick) {
        ACTIVE.put(strikeUUID, new ActiveBarrage(ownerUUID, totalShells, expectedEndTick));
        SbwTweaks.LOGGER.info("[SBW Tweaks] Barrage registered: strike={} shells={}", strikeUUID, totalShells);
    }

    /**
     * Increments the processed shell count and auto-removes completed barrages.
     *
     * @param strikeUUID the barrage identifier
     */
    public static void onShellProcessed(@Nonnull UUID strikeUUID) {
        ActiveBarrage b = ACTIVE.get(strikeUUID);
        if (b == null) return;
        if (b.processed.incrementAndGet() >= b.totalShells) {
            ACTIVE.remove(strikeUUID);
            SbwTweaks.LOGGER.info("[SBW Tweaks] Barrage completed: strike={}", strikeUUID);
        }
    }

    /**
     * Returns whether a barrage is currently active.
     *
     * @param strikeUUID the barrage identifier
     * @return {@code true} if active
     */
    public static boolean isActive(@Nonnull UUID strikeUUID) {
        return ACTIVE.containsKey(strikeUUID);
    }

    /**
     * Returns the current status of an active barrage.
     *
     * @param strikeUUID  the barrage identifier
     * @param currentTick current server tick
     * @return status wrapped in Optional, empty if not active
     */
    @Nonnull
    public static Optional<BarrageStatus> getStatus(@Nonnull UUID strikeUUID, long currentTick) {
        ActiveBarrage b = ACTIVE.get(strikeUUID);
        if (b == null) return Optional.empty();
        int done = b.processed.get();
        int remaining = Math.max(0, b.totalShells - done);
        int secLeft = (int) (Math.max(0L, b.expectedEndTick - currentTick) / 20L);
        return Optional.of(new BarrageStatus(b.ownerUUID, b.totalShells, done, remaining, secLeft));
    }

    /**
     * Force-removes a barrage by UUID.
     *
     * @param strikeUUID the barrage to remove
     */
    public static void clearByUUID(@Nonnull UUID strikeUUID) {
        ActiveBarrage removed = ACTIVE.remove(strikeUUID);
        if (removed != null) {
            SbwTweaks.LOGGER.info("[SBW Tweaks] Barrage force-cleared: strike={}", strikeUUID);
        }
    }

    /**
     * Clears all tracked barrages.
     */
    public static void clear() {
        int c = ACTIVE.size();
        ACTIVE.clear();
        if (c > 0) SbwTweaks.LOGGER.info("[SBW Tweaks] StrikeTracker cleared ({}).", c);
    }

    /**
     * Internal mutable state for a single active barrage.
     */
    private static final class ActiveBarrage {
        @Nullable final UUID ownerUUID;
        final int totalShells;
        final long expectedEndTick;
        final AtomicInteger processed = new AtomicInteger(0);

        ActiveBarrage(@Nullable UUID ownerUUID, int totalShells, long expectedEndTick) {
            this.ownerUUID = ownerUUID;
            this.totalShells = totalShells;
            this.expectedEndTick = expectedEndTick;
        }
    }

    /**
     * Immutable snapshot of barrage status for display purposes.
     *
     * @param ownerUUID                  owner player UUID
     * @param totalShells                total shells in barrage
     * @param shellsProcessed            shells already spawned
     * @param shellsRemaining            shells still pending
     * @param estimatedSecondsRemaining  estimated time left in seconds
     */
    public record BarrageStatus(
            @Nullable UUID ownerUUID, int totalShells, int shellsProcessed,
            int shellsRemaining, int estimatedSecondsRemaining) {
    }
}