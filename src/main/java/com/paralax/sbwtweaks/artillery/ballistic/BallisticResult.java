package com.paralax.sbwtweaks.artillery.ballistic;

import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;

/**
 * Immutable result of a ballistic trajectory computation.
 *
 * <p>Contains the spawn position, initial velocity vector, and estimated
 * flight time for a mortar shell that should arrive at a target point
 * following a physically-correct parabolic arc under constant gravity.
 *
 * <h2>Coordinate system</h2>
 * <ul>
 *   <li>X = East (positive) / West (negative)</li>
 *   <li>Y = Up (positive) / Down (negative)</li>
 *   <li>Z = South (positive) / North (negative)</li>
 * </ul>
 *
 * <h2>Physics model</h2>
 * <p>Based on {@code FastThrowableProjectile} tick order:
 * <ol>
 *   <li>{@code pos += deltaMovement}</li>
 *   <li>{@code deltaMovement.y -= gravity} (gravity = 0.05)</li>
 * </ol>
 * <p>No aerodynamic drag in air (friction = 1.0).
 *
 * @param spawnPos    world position where the shell entity should be created
 * @param velocity    initial {@code deltaMovement} vector (blocks/tick)
 * @param flightTicks estimated number of ticks until impact
 * @param azimuthDeg  actual azimuth used for this shell (0°=North, 90°=East)
 *
 * @author paralax
 * @since 1.2.0
 * @see BallisticCalculator
 */
public record BallisticResult(
        @Nonnull Vec3 spawnPos,
        @Nonnull Vec3 velocity,
        int flightTicks,
        double azimuthDeg) {

    /**
     * Returns the horizontal distance from spawn to target (blocks).
     *
     * @return horizontal flight distance
     */
    public double horizontalDistance() {
        return Math.sqrt(
                velocity.x * velocity.x + velocity.z * velocity.z) * flightTicks;
    }

    /**
     * Returns the angle of descent at impact in degrees (0° = horizontal, 90° = vertical).
     *
     * <p>Computed from the terminal vertical velocity after {@code flightTicks}
     * of gravitational acceleration:
     * <pre>{@code vy_final = vy_initial - gravity * flightTicks}</pre>
     *
     * @return descent angle in degrees
     */
    public double descentAngleDeg() {
        double vyFinal = velocity.y - BallisticCalculator.MORTAR_GRAVITY * flightTicks;
        double vh = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
        return Math.toDegrees(Math.atan2(-vyFinal, vh));
    }
}
