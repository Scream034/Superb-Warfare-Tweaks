package com.paralax.sbwtweaks.artillery;

import com.paralax.sbwtweaks.SbwTweaks;

import javax.annotation.Nonnull;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks per-item artillery strike cooldowns keyed by strike device UUID.
 *
 * <p>This system is intentionally independent from vanilla
 * {@link net.minecraft.world.item.ItemCooldowns}. Vanilla cooldowns are keyed
 * only by {@code Item}, which is unsuitable for configurable strike devices
 * where each individual stack must have its own cooldown.
 *
 * <p>Cooldown ownership is attached to the item itself via the persistent
 * {@code SbwStrikeUUID} NBT field. As a consequence, if the item is transferred
 * to another player while on cooldown, the cooldown state follows the item.
 *
 * <h2>Lifecycle</h2>
 * <ul>
 *   <li>{@link #setCooldown(UUID, long, int)} starts or refreshes cooldown.</li>
 *   <li>{@link #isOnCooldown(UUID, long)} checks whether cooldown is still active.</li>
 *   <li>{@link #getRemainingTicks(UUID, long)} and
 *       {@link #getRemainingSeconds(UUID, long)} expose UI-friendly status.</li>
 *   <li>Expired entries are lazily removed on access.</li>
 * </ul>
 */
public final class StrikeCooldownTracker {

    private StrikeCooldownTracker() {
    }

    /**
     * Per-item cooldown end tick keyed by strike UUID.
     */
    private static final Map<UUID, Long> COOLDOWNS = new ConcurrentHashMap<>();

    /**
     * Starts or refreshes cooldown for the specified strike device.
     *
     * <p>If {@code durationTicks <= 0}, any existing cooldown is removed.
     *
     * @param strikeUUID   persistent UUID of the strike item
     * @param currentTick  current global strike tick
     * @param durationTicks cooldown duration in ticks
     */
    public static void setCooldown(@Nonnull UUID strikeUUID, long currentTick, int durationTicks) {
        if (durationTicks <= 0) {
            COOLDOWNS.remove(strikeUUID);
            return;
        }

        long endTick = currentTick + durationTicks;
        COOLDOWNS.put(strikeUUID, endTick);

        SbwTweaks.LOGGER.info(
                "[SBW Tweaks] Cooldown set: strikeUUID={} duration={}t endTick={}",
                strikeUUID, durationTicks, endTick);
    }

    /**
     * Returns whether the specified strike device is still on cooldown.
     *
     * <p>Expired cooldowns are removed automatically.
     *
     * @param strikeUUID  persistent UUID of the strike item
     * @param currentTick current global strike tick
     * @return {@code true} if active, {@code false} otherwise
     */
    public static boolean isOnCooldown(@Nonnull UUID strikeUUID, long currentTick) {
        Long endTick = COOLDOWNS.get(strikeUUID);
        if (endTick == null) {
            return false;
        }

        if (endTick <= currentTick) {
            COOLDOWNS.remove(strikeUUID, endTick);
            return false;
        }

        return true;
    }

    /**
     * Returns remaining cooldown in ticks.
     *
     * <p>If cooldown is absent or already expired, returns {@code 0}.
     *
     * @param strikeUUID  persistent UUID of the strike item
     * @param currentTick current global strike tick
     * @return remaining ticks, never negative
     */
    public static long getRemainingTicks(@Nonnull UUID strikeUUID, long currentTick) {
        Long endTick = COOLDOWNS.get(strikeUUID);
        if (endTick == null) {
            return 0L;
        }

        long remaining = endTick - currentTick;
        if (remaining <= 0L) {
            COOLDOWNS.remove(strikeUUID, endTick);
            return 0L;
        }

        return remaining;
    }

    /**
     * Returns remaining cooldown in rounded-up seconds for user-facing messages.
     *
     * @param strikeUUID  persistent UUID of the strike item
     * @param currentTick current global strike tick
     * @return remaining seconds, never negative
     */
    public static int getRemainingSeconds(@Nonnull UUID strikeUUID, long currentTick) {
        long ticks = getRemainingTicks(strikeUUID, currentTick);
        if (ticks <= 0L) {
            return 0;
        }

        return (int) ((ticks + 19L) / 20L);
    }

    /**
     * Clears all cooldown state.
     */
    public static void clear() {
        int count = COOLDOWNS.size();
        COOLDOWNS.clear();

        if (count > 0) {
            SbwTweaks.LOGGER.info("[SBW Tweaks] StrikeCooldownTracker cleared ({} entries).", count);
        }
    }
}