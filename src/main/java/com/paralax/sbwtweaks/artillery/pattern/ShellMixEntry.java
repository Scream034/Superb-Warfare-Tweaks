package com.paralax.sbwtweaks.artillery.pattern;

import javax.annotation.Nonnull;

/**
 * Immutable configuration for a single shell type within a mixed barrage.
 *
 * <p>When a strike uses {@code shell_mix}, each entry defines a weighted
 * probability and independent damage/explosion parameters. The artillery
 * handler performs a weighted random selection per shell.
 *
 * @param type                the shell type to spawn
 * @param weight              relative weight for weighted random selection (1–1000)
 * @param damageMin           minimum direct-hit damage
 * @param damageMax           maximum direct-hit damage
 * @param explosionDamageMin  minimum explosion damage
 * @param explosionDamageMax  maximum explosion damage
 * @param explosionRadiusMin  minimum explosion radius
 * @param explosionRadiusMax  maximum explosion radius
 * @param smokeColor          packed RGB color for smoke (0xRRGGBB), or {@code -1} for default white
 *
 * @author paralax
 * @since 1.1.0
 */
public record ShellMixEntry(
        @Nonnull ShellType type,
        int weight,
        float damageMin,
        float damageMax,
        float explosionDamageMin,
        float explosionDamageMax,
        float explosionRadiusMin,
        float explosionRadiusMax,
        int smokeColor) {

    /** Default white smoke color (0xFFFFFF). */
    public static final int DEFAULT_SMOKE_COLOR = 0xFFFFFF;

    /**
     * Returns whether this entry has an explicit smoke color set.
     *
     * @return {@code true} if smoke color was specified in NBT
     */
    public boolean hasSmokeColor() {
        return smokeColor >= 0;
    }

    /**
     * Returns the effective smoke color, falling back to white if unset.
     *
     * @return packed RGB color (0xRRGGBB)
     */
    public int effectiveSmokeColor() {
        return smokeColor >= 0 ? smokeColor : DEFAULT_SMOKE_COLOR;
    }
}