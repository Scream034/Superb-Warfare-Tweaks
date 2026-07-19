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
 */
public final class StrikeTracker {

    private StrikeTracker() {
    }

    private static final Map<UUID, ActiveBarrage> ACTIVE = new ConcurrentHashMap<>();

    public static void register(@Nonnull UUID strikeUUID, @Nullable UUID ownerUUID,
                                int totalShells, int intervalTicks, long startTick) {
        long endTick = startTick + (long) Math.max(0, totalShells - 1) * intervalTicks;
        ACTIVE.put(strikeUUID, new ActiveBarrage(ownerUUID, totalShells, endTick));
        SbwTweaks.LOGGER.info("[SBW Tweaks] Barrage registered: strike={} shells={}", strikeUUID, totalShells);
    }

    public static void onShellProcessed(@Nonnull UUID strikeUUID) {
        ActiveBarrage b = ACTIVE.get(strikeUUID);
        if (b == null) return;
        if (b.processed.incrementAndGet() >= b.totalShells) {
            ACTIVE.remove(strikeUUID);
            SbwTweaks.LOGGER.info("[SBW Tweaks] Barrage completed: strike={}", strikeUUID);
        }
    }

    public static boolean isActive(@Nonnull UUID strikeUUID) {
        return ACTIVE.containsKey(strikeUUID);
    }

    @Nonnull
    public static Optional<BarrageStatus> getStatus(@Nonnull UUID strikeUUID, long currentTick) {
        ActiveBarrage b = ACTIVE.get(strikeUUID);
        if (b == null) return Optional.empty();
        int done = b.processed.get();
        int remaining = Math.max(0, b.totalShells - done);
        int secLeft = (int) (Math.max(0L, b.expectedEndTick - currentTick) / 20L);
        return Optional.of(new BarrageStatus(b.ownerUUID, b.totalShells, done, remaining, secLeft));
    }

    public static void clearByUUID(@Nonnull UUID strikeUUID) {
        ActiveBarrage removed = ACTIVE.remove(strikeUUID);
        if (removed != null) {
            SbwTweaks.LOGGER.info("[SBW Tweaks] Barrage force-cleared: strike={}", strikeUUID);
        }
    }

    public static void clear() {
        int c = ACTIVE.size();
        ACTIVE.clear();
        if (c > 0) SbwTweaks.LOGGER.info("[SBW Tweaks] StrikeTracker cleared ({}).", c);
    }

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

    public record BarrageStatus(
            @Nullable UUID ownerUUID, int totalShells, int shellsProcessed,
            int shellsRemaining, int estimatedSecondsRemaining) {
    }
}