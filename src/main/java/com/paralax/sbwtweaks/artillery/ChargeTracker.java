package com.paralax.sbwtweaks.artillery;

import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks per-player charge start positions for movement validation
 * during hold-to-activate.
 *
 * <p>The actual tick counting is handled by vanilla's
 * {@code getUseDuration() - remainingTicks} in the item class.
 * This tracker only stores the start position for movement checks.
 */
public final class ChargeTracker {

    private ChargeTracker() {
    }

    private static final Map<UUID, ChargeState> STATES = new ConcurrentHashMap<>();

    /**
     * Records the player's starting position when they begin holding.
     */
    public static void start(@Nonnull UUID playerUUID, @Nonnull Vec3 position) {
        STATES.put(playerUUID, new ChargeState(position));
    }

    /**
     * Returns the current charge state for the player.
     */
    @Nullable
    public static ChargeState getState(@Nonnull UUID playerUUID) {
        return STATES.get(playerUUID);
    }

    /**
     * Removes the charge state for the player.
     */
    public static void cancel(@Nonnull UUID playerUUID) {
        STATES.remove(playerUUID);
    }

    /**
     * Clears all states.
     */
    public static void clear() {
        STATES.clear();
    }

    /**
     * Holds the start position for movement validation.
     */
    public record ChargeState(@Nonnull Vec3 startPos) {
    }
}