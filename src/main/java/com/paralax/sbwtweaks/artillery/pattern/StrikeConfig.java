package com.paralax.sbwtweaks.artillery.pattern;

import javax.annotation.Nonnull;
import java.util.List;

/**
 * Immutable configuration record describing all parameters of an artillery barrage.
 *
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
 * @param spawnHeightMin  minimum spawn height above target
 * @param spawnHeightMax  maximum spawn height above target
 * @param burstSize       number of shells spawned per wave
 * @param burstJitterMin  minimum random delay (ticks) added within a burst
 * @param burstJitterMax  maximum random delay (ticks) added within a burst
 * @param shellTypes      weighted list of shell type configurations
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
        @Nonnull List<ShellMixEntry> shellTypes) {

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
}