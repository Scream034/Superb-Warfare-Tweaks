package com.paralax.sbwtweaks.artillery;

import com.paralax.sbwtweaks.SbwTweaks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks player charge state during hold-to-fire interactions.
 *
 * <p>Stores the player's initial position AND look direction at the
 * moment they began charging. Used by {@link StrikeDesignatorItem}
 * to detect movement and camera rotation during the charge phase.
 *
 * <h2>Look direction tracking</h2>
 * <p>If the designator's {@code allow_look} is {@code false},
 * rotating the camera beyond a threshold cancels the charge.
 * This forces the player to hold steady on the target while
 * the laser beam is active.
 *
 * @author paralax
 * @since 1.0.0
 */
public final class ChargeTracker {

    private ChargeTracker() {}

    private static final Map<UUID, ChargeState> STATES = new ConcurrentHashMap<>();

    /**
     * Begins tracking a player's charge state.
     *
     * @param playerUUID the player's UUID
     * @param position   the player's position at charge start
     * @param yRot       the player's yaw rotation at charge start (degrees)
     * @param xRot       the player's pitch rotation at charge start (degrees)
     */
    public static void start(@Nonnull UUID playerUUID,
                             @Nonnull Vec3 position,
                             float yRot, float xRot) {
        STATES.put(playerUUID, new ChargeState(position, yRot, xRot));
    }

    /**
     * Begins tracking with position only (legacy compatibility).
     *
     * @param playerUUID the player's UUID
     * @param position   the player's position at charge start
     */
    public static void start(@Nonnull UUID playerUUID, @Nonnull Vec3 position) {
        start(playerUUID, position, 0f, 0f);
    }

    /**
     * Returns the current charge state for a player.
     *
     * @param playerUUID the player's UUID
     * @return charge state, or {@code null} if not charging
     */
    @Nullable
    public static ChargeState getState(@Nonnull UUID playerUUID) {
        return STATES.get(playerUUID);
    }

    /**
     * Removes a player's charge state (charge cancelled or completed).
     *
     * @param playerUUID the player's UUID
     */
    public static void cancel(@Nonnull UUID playerUUID) {
        STATES.remove(playerUUID);
    }

    /**
     * Clears all tracked states (server shutdown).
     */
    public static void clear() {
        int c = STATES.size();
        STATES.clear();
        if (c > 0) {
            SbwTweaks.LOGGER.debug("[SBW Tweaks] ChargeTracker cleared ({} entries).", c);
        }
    }

    /**
     * Checks whether the player has rotated their camera beyond
     * the given angular threshold since charging began.
     *
     * <p>Handles yaw angle wrapping correctly (e.g. 359° → 1° = 2° delta).
     *
     * @param state        the charge state recorded at start
     * @param currentYRot  current yaw rotation (degrees)
     * @param currentXRot  current pitch rotation (degrees)
     * @param thresholdDeg maximum allowed rotation in degrees
     * @return {@code true} if rotation exceeds the threshold
     */
    public static boolean hasLookChanged(@Nonnull ChargeState state,
                                         float currentYRot, float currentXRot,
                                         float thresholdDeg) {
        float deltaYaw = angleDelta(state.startYRot, currentYRot);
        float deltaPitch = Math.abs(currentXRot - state.startXRot);
        return deltaYaw > thresholdDeg || deltaPitch > thresholdDeg;
    }

    /**
     * Computes the shortest angular distance between two yaw values,
     * correctly handling the 360° wrap-around.
     *
     * @param a first angle in degrees
     * @param b second angle in degrees
     * @return shortest angular distance (0–180°)
     */
    private static float angleDelta(float a, float b) {
        float diff = Math.abs(a - b) % 360f;
        return diff > 180f ? 360f - diff : diff;
    }

    /**
     * Immutable snapshot of a player's state at charge start.
     *
     * @param startPos  position when charge began
     * @param startYRot yaw rotation when charge began (degrees)
     * @param startXRot pitch rotation when charge began (degrees)
     */
    public record ChargeState(
            @Nonnull Vec3 startPos,
            float startYRot,
            float startXRot) {}
}
