package com.paralax.sbwtweaks.artillery.pattern;

import javax.annotation.Nonnull;
import java.util.List;

/**
 * Immutable configuration record describing all parameters of an artillery barrage,
 * including ballistic trajectory settings.
 *
 * <h2>Ballistic parameters</h2>
 * <p>The azimuth defines the compass direction FROM which shells arrive.
 * Combined with flight distance and spawn height, this fully determines
 * the parabolic arc each shell follows.
 *
 * <h2>Shell-type parameters</h2>
 * <p>Shell-specific damage parameters are stored per-type in {@link #shellTypes()}.
 * For single-type barrages, the list contains exactly one entry with weight 1.
 * For mixed barrages, entries are selected via weighted random during scheduling.
 *
 * @param shellCount      total number of shells in the barrage
 * @param durationTicks   estimated total duration in ticks (burst-aware)
 * @param spread          maximum horizontal spread radius in blocks
 * @param pattern         spatial distribution pattern
 * @param wavesMin        minimum number of waves (reserved for future use)
 * @param wavesMax        maximum number of waves (reserved for future use)
 * @param spawnHeightMin  minimum spawn height above target (controls arc steepness)
 * @param spawnHeightMax  maximum spawn height above target (controls arc steepness)
 * @param burstSize       number of shells spawned per wave
 * @param burstJitterMin  minimum random delay (ticks) added within a burst
 * @param burstJitterMax  maximum random delay (ticks) added within a burst
 * @param shellTypes      weighted list of shell type configurations
 * @param azimuthMin      minimum azimuth in degrees (0°=North, 90°=East), FROM which shells arrive
 * @param azimuthMax      maximum azimuth in degrees; supports wrap-around (e.g. 350→10)
 * @param flightDistMin   minimum horizontal flight distance in blocks (spawn to target)
 * @param flightDistMax   maximum horizontal flight distance in blocks
 * @param flightSpeed     horizontal speed in blocks/tick (1.0–8.0)
 *
 * @author paralax
 * @since 1.0.0
 */
public record StrikeConfig(
        int shellCount,
        int durationTicks,
        double spread,
        @Nonnull SpreadPattern pattern,
        int wavesMin,
        int wavesMax,
        double spawnHeightMin,
        double spawnHeightMax,
        int burstSize,
        int burstJitterMin,
        int burstJitterMax,
        @Nonnull List<ShellMixEntry> shellTypes,
        double azimuthMin,
        double azimuthMax,
        double flightDistMin,
        double flightDistMax,
        double flightSpeed) {

    /**
     * Returns {@code true} if this barrage uses more than one shell type.
     *
     * @return whether the barrage is a mixed-type barrage
     */
    public boolean isMixed() {
        return shellTypes.size() > 1;
    }

    /**
     * Returns the first (or only) shell type entry.
     * Useful for single-type barrages and display purposes.
     *
     * @return the primary shell type configuration
     */
    @Nonnull
    public ShellMixEntry primaryShellType() {
        return shellTypes.get(0);
    }

    /**
     * Returns the total weight across all shell type entries.
     *
     * @return sum of all weights
     */
    public int totalWeight() {
        int sum = 0;
        for (ShellMixEntry e : shellTypes) {
            sum += e.weight();
        }
        return sum;
    }

    /**
     * Returns {@code true} if the azimuth range covers the full 360°.
     *
     * @return whether shells can arrive from any direction
     */
    public boolean isFullCircle() {
        double range = (azimuthMax >= azimuthMin)
                ? (azimuthMax - azimuthMin)
                : (360.0 - azimuthMin + azimuthMax);
        return range >= 359.0;
    }

    /**
     * Returns a human-readable azimuth string for display.
     *
     * @return formatted azimuth range, e.g. "180°–220°" or "ALL"
     */
    @Nonnull
    public String azimuthDisplay() {
        if (isFullCircle()) return "ALL";
        return (int) azimuthMin + "°–" + (int) azimuthMax + "°";
    }

    /**
     * Returns a human-readable flight distance string for display.
     *
     * @return formatted distance range, e.g. "200–500b"
     */
    @Nonnull
    public String flightDistDisplay() {
        if ((int) flightDistMin == (int) flightDistMax) {
            return (int) flightDistMin + "b";
        }
        return (int) flightDistMin + "–" + (int) flightDistMax + "b";
    }
}
