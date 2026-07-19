package com.paralax.sbwtweaks.artillery;

import com.paralax.sbwtweaks.SbwTweaks;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Global registry that tracks the number of currently active artillery barrages.
 *
 * <p>This class acts as a concurrency-safe counter. Every time a strike is
 * scheduled, {@link #tryAcquire} must be called to verify the server-side
 * gamerule limit has not been reached. When all shells of a strike have been
 * spawned, {@link #release} must be called to free the slot.
 *
 * <p>Thread safety: {@link AtomicInteger} is used so that the counter remains
 * consistent even if the server processes multiple requests in the same tick.
 */
public final class StrikeRegistry {

    private StrikeRegistry() {}

    /** Number of barrages currently being processed (shells still pending). */
    private static final AtomicInteger ACTIVE_COUNT = new AtomicInteger(0);

    /**
     * Attempts to reserve a slot for a new artillery barrage.
     *
     * <p>A slot is denied when:
     * <ul>
     *   <li>The gamerule {@code sbwMaxConcurrentStrikes} is set to {@code 0}.</li>
     *   <li>The current active count equals or exceeds the gamerule limit.</li>
     * </ul>
     *
     * @param server the active server, used to read the gamerule
     * @param initiator optional display name of the triggering player or source, for logging
     * @return {@code true} if the slot was successfully reserved, {@code false} if denied
     */
    public static boolean tryAcquire(@Nonnull MinecraftServer server, @Nullable String initiator) {
        int limit = SbwGameRules.getLimit(server);

        if (limit <= 0) {
            SbwTweaks.LOGGER.info(
                    "[SBW Tweaks] Strike denied for '{}': sbwMaxConcurrentStrikes is 0 (strikes disabled).",
                    initiator != null ? initiator : "unknown");
            return false;
        }

        // Atomically increment only if still under the limit
        int current;
        do {
            current = ACTIVE_COUNT.get();
            if (current >= limit) {
                SbwTweaks.LOGGER.info(
                        "[SBW Tweaks] Strike denied for '{}': limit reached ({}/{}).",
                        initiator != null ? initiator : "unknown", current, limit);
                return false;
            }
        } while (!ACTIVE_COUNT.compareAndSet(current, current + 1));

        SbwTweaks.LOGGER.info(
                "[SBW Tweaks] Strike acquired for '{}'. Active: {}/{}.",
                initiator != null ? initiator : "unknown", current + 1, limit);
        return true;
    }

    /**
     * Releases a previously acquired strike slot.
     * Should be called exactly once per {@link #tryAcquire} that returned {@code true}.
     */
    public static void release() {
        int remaining = ACTIVE_COUNT.decrementAndGet();
        if (remaining < 0) {
            // Should never happen, but guard against logic bugs
            ACTIVE_COUNT.set(0);
            SbwTweaks.LOGGER.warn("[SBW Tweaks] StrikeRegistry.release() called more times than acquire(). Reset to 0.");
        } else {
            SbwTweaks.LOGGER.debug("[SBW Tweaks] Strike slot released. Active: {}.", remaining);
        }
    }

    /**
     * Returns the current number of active barrages.
     */
    public static int getActive() {
        return ACTIVE_COUNT.get();
    }

    /**
     * Hard reset for use on server stop or datapack reload.
     * Clears the counter unconditionally.
     */
    public static void reset() {
        int prev = ACTIVE_COUNT.getAndSet(0);
        if (prev != 0) {
            SbwTweaks.LOGGER.info("[SBW Tweaks] StrikeRegistry reset. Was: {}.", prev);
        }
    }
}