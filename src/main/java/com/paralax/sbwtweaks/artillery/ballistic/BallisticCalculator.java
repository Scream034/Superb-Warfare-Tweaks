package com.paralax.sbwtweaks.artillery.ballistic;

import com.paralax.sbwtweaks.SbwTweaks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;
import java.util.Random;

/**
 * Computes spawn positions and velocity vectors for mortar shells
 * following a physically-correct parabolic trajectory.
 *
 * <h2>Physics model</h2>
 * <p>Based on {@code FastThrowableProjectile.projectileMove()}:
 * <pre>{@code
 * // Each server tick (in order):
 * pos += deltaMovement          // move first
 * deltaMovement.y -= 0.05       // then apply gravity
 * // No air drag (friction = 1.0 in air)
 * }</pre>
 *
 * <p>Discrete position after T ticks:
 * <pre>{@code
 * x(T) = x₀ + vx·T                     // linear (no drag)
 * y(T) = y₀ + vy₀·T − g·T·(T−1)/2      // quadratic
 * z(T) = z₀ + vz·T                     // linear (no drag)
 * }</pre>
 *
 * <p>Note: gravity is subtracted AFTER the position update, so the
 * first tick moves by the full initial velocity. The sum of gravity
 * offsets over T ticks is {@code g·(0 + 1 + 2 + ... + (T−1)) = g·T·(T−1)/2}.
 *
 * <h2>Velocity limits</h2>
 * <p>{@code FastThrowableProjectile} uses custom spawn data via
 * {@code writeSpawnData}/{@code readSpawnData} that writes motion as raw
 * floats, bypassing vanilla's 3.9 b/t velocity cap in
 * {@code ClientboundAddEntityPacket}. This allows high-speed projectiles
 * without packet truncation.
 *
 * <h2>Azimuth convention</h2>
 * <ul>
 *   <li>0° = shell arrives FROM the North (flies southward)</li>
 *   <li>90° = shell arrives FROM the East (flies westward)</li>
 *   <li>180° = shell arrives FROM the South (flies northward)</li>
 *   <li>270° = shell arrives FROM the West (flies eastward)</li>
 * </ul>
 *
 * @author paralax
 * @since 1.2.0
 */
public final class BallisticCalculator {

    private BallisticCalculator() {}

    /**
     * Gravity constant matching {@code FastThrowableProjectile.gravityValue}.
     * Units: blocks per tick² (applied once per tick after movement).
     */
    public static final double MORTAR_GRAVITY = 0.05;

    /**
     * Maximum allowed flight time in ticks. Beyond this the shell
     * would exceed {@code MortarShellEntity.lifeValue} (400) and
     * self-destruct mid-flight.
     */
    public static final int MAX_FLIGHT_TICKS = 380;

    /**
     * Maximum allowed horizontal flight speed in blocks per tick.
     *
     * <p>SBW's {@code FastThrowableProjectile} syncs motion as raw floats
     * via {@code IEntityAdditionalSpawnData}, bypassing vanilla's velocity
     * cap. However, extremely high speeds may cause visual artifacts or
     * skip chunk loading. 50 b/t ≈ 1000 m/s, sufficient for any mortar.
     */
    public static final double MAX_FLIGHT_SPEED = 50.0;

    /**
     * Safety limit for any single velocity component.
     *
     * <p>While SBW bypasses vanilla's packet cap, extremely high velocities
     * can cause physics issues (tunneling through terrain, skipping
     * collision detection). This limit is generous enough for realistic
     * mortar trajectories while preventing degenerate cases.
     */
    private static final double MAX_VELOCITY_COMPONENT = 100.0;

    /**
     * Computes the spawn position and initial velocity for a mortar shell
     * that should impact at the given target position.
     *
     * <p>The shell spawns at a horizontal distance {@code flightDist} from
     * the target, along the azimuth direction, at a height {@code spawnHeight}
     * above the target. Its velocity is computed so that the discrete physics
     * simulation will bring it to the target after T ticks.
     *
     * @param target      the intended impact position (world coordinates)
     * @param azimuthDeg  direction FROM which the shell arrives (degrees, 0°=North)
     * @param flightDist  horizontal distance from spawn to target (blocks, ≥10)
     * @param spawnHeight height above target at spawn point (blocks, ≥5)
     * @param flightSpeed horizontal speed component (blocks/tick, 1.0–50.0)
     * @return computed ballistic parameters, or a fallback vertical drop if invalid
     */
    @Nonnull
    public static BallisticResult compute(
            @Nonnull Vec3 target,
            double azimuthDeg,
            double flightDist,
            double spawnHeight,
            double flightSpeed) {

        // --- Validate and clamp inputs ---
        flightDist  = Math.max(10.0, flightDist);
        spawnHeight = Math.max(5.0, spawnHeight);
        flightSpeed = clamp(flightSpeed, 1.0, MAX_FLIGHT_SPEED);

        // --- Compute flight time ---
        int flightTicks = (int) Math.round(flightDist / flightSpeed);
        if (flightTicks < 2) flightTicks = 2;

        if (flightTicks > MAX_FLIGHT_TICKS) {
            SbwTweaks.LOGGER.warn(
                    "[SBW Ballistic] Flight time {}t exceeds max {}t "
                    + "(dist={}, speed={}). Clamping.",
                    flightTicks, MAX_FLIGHT_TICKS, flightDist, flightSpeed);
            flightTicks = MAX_FLIGHT_TICKS;
            // Recalculate effective speed to match clamped time
            flightSpeed = flightDist / flightTicks;
        }

        // --- Spawn position ---
        double azRad = Math.toRadians(azimuthDeg);
        double sinAz = Math.sin(azRad);
        double cosAz = Math.cos(azRad);

        // Shell arrives FROM azimuth, so spawn is offset in the azimuth direction
        double spawnX = target.x + sinAz * flightDist;
        double spawnZ = target.z - cosAz * flightDist;
        double spawnY = target.y + spawnHeight;

        // --- Velocity vector ---
        // Horizontal: constant velocity toward target
        double vx = -sinAz * flightSpeed;
        double vz =  cosAz * flightSpeed;

        // Vertical: solve y(T) = targetY for vy₀
        // y(T) = spawnY + vy₀·T − g·T·(T−1)/2 = targetY
        // vy₀ = (targetY − spawnY + g·T·(T−1)/2) / T
        double gravitySum = MORTAR_GRAVITY * flightTicks * (flightTicks - 1) / 2.0;
        double vy = (target.y - spawnY + gravitySum) / flightTicks;

        // --- Validate velocity ---
        if (Math.abs(vx) > MAX_VELOCITY_COMPONENT
                || Math.abs(vy) > MAX_VELOCITY_COMPONENT
                || Math.abs(vz) > MAX_VELOCITY_COMPONENT) {
            SbwTweaks.LOGGER.warn(
                    "[SBW Ballistic] Velocity exceeds safety limit: ({},{},{}). "
                    + "dist={}, height={}, speed={}, T={}. Falling back to vertical drop.",
                    String.format("%.2f", vx),
                    String.format("%.2f", vy),
                    String.format("%.2f", vz),
                    String.format("%.0f", flightDist),
                    String.format("%.0f", spawnHeight),
                    String.format("%.1f", flightSpeed),
                    flightTicks);
            return verticalFallback(target, spawnHeight, azimuthDeg);
        }

        return new BallisticResult(
                new Vec3(spawnX, spawnY, spawnZ),
                new Vec3(vx, vy, vz),
                flightTicks,
                azimuthDeg);
    }

    /**
     * Generates a random azimuth within a [min, max] range that correctly
     * wraps around 360°.
     *
     * <p>Examples:
     * <ul>
     *   <li>{@code (350, 10)} → 20° arc through North: 350–360–0–10</li>
     *   <li>{@code (90, 180)} → 90° arc from East to South</li>
     *   <li>{@code (0, 360)} → full circle (all directions)</li>
     * </ul>
     *
     * @param min minimum azimuth in degrees
     * @param max maximum azimuth in degrees
     * @param rng random number generator
     * @return random azimuth in [0, 360)
     */
    public static double randomAzimuth(double min, double max, @Nonnull Random rng) {
        min = normalizeDeg(min);
        max = normalizeDeg(max);

        double range;
        if (max >= min) {
            range = max - min;
        } else {
            // Wraps through 360: e.g. min=350, max=10 → range=20
            range = 360.0 - min + max;
        }

        // Full circle or near-full circle
        if (range < 0.01 || range >= 359.99) {
            return rng.nextDouble() * 360.0;
        }

        double result = min + rng.nextDouble() * range;
        return normalizeDeg(result);
    }

    /**
     * Creates a fallback result that drops the shell vertically,
     * used when ballistic parameters would produce invalid velocities.
     *
     * @param target      impact position
     * @param height      spawn height above target
     * @param azimuthDeg  nominal azimuth for logging/display
     * @return vertical drop ballistic result
     */
    @Nonnull
    static BallisticResult verticalFallback(
            @Nonnull Vec3 target, double height, double azimuthDeg) {
        return new BallisticResult(
                new Vec3(target.x, target.y + height, target.z),
                new Vec3(0.0, -1.0, 0.0),
                (int) (height / 1.0),
                azimuthDeg);
    }

    /**
     * Normalizes an angle to the [0, 360) range.
     *
     * @param deg angle in degrees
     * @return normalized angle
     */
    static double normalizeDeg(double deg) {
        deg = deg % 360.0;
        if (deg < 0) deg += 360.0;
        return deg;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
