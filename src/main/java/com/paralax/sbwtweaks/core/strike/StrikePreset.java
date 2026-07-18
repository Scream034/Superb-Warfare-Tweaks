package com.paralax.sbwtweaks.core.strike;

/**
 * Hardcoded default strike presets representing various tactical configurations.
 */
public enum StrikePreset {

    // Precise: small amount of shells, high damage, narrow spread
    PRECISE(
            "☞ Precise",
            new StrikeConfig(
                    6, // shell count
                    60, // duration (3 seconds)
                    5.0, // spread
                    SpreadPattern.GAUSSIAN,
                    2, 3, // waves min/max
                    60, 85, // spawn height min/max
                    80f, 120f, // damage
                    100f, 140f, // explosion damage
                    6.0f, 7.0f // explosion radius
            )),

    // Rapid: high shell count, high fire rate, moderate spread
    RAPID(
            "⚡ Rapid",
            new StrikeConfig(
                    24,
                    80, // 4 seconds
                    10.0,
                    SpreadPattern.GAUSSIAN,
                    4, 6,
                    50, 70,
                    50f, 70f,
                    70f, 90f,
                    5.0f, 6.0f
            )),

    // Sector: covers a linear corridor along the shooter's view direction
    SECTOR_BARRAGE(
            "⟺ Sector",
            new StrikeConfig(
                    18,
                    120, // 6 seconds
                    20.0,
                    SpreadPattern.SECTOR,
                    3, 5,
                    55, 80,
                    60f, 80f,
                    80f, 110f,
                    6.0f, 8.0f)),

    // Ring Barrage: spawns a ring of fire around the target to block paths
    RING_BARRAGE(
            "◎ Ring Barrage",
            new StrikeConfig(
                    16,
                    100,
                    16.0,
                    SpreadPattern.RING,
                    2, 3,
                    60, 80,
                    55f, 75f,
                    75f, 100f,
                    6.0f, 7.5f)),

    // Carpet: systematic area coverage using a grid-like chessboard pattern
    CARPET(
            "▦ Carpet",
            new StrikeConfig(
                    30,
                    200, // 10 seconds
                    18.0,
                    SpreadPattern.CHESS,
                    5, 7,
                    65, 90,
                    55f, 70f,
                    80f, 100f,
                    5.5f, 7.0f)),

    // Chaos: highly unpredictable, completely randomized strike pattern
    CHAOS(
            "✦ Chaos",
            new StrikeConfig(
                    20,
                    150,
                    22.0,
                    SpreadPattern.RANDOM,
                    1, 8,
                    40, 100,
                    40f, 100f,
                    60f, 120f,
                    4.0f, 9.0f));

    public final String displayName;
    public final StrikeConfig config;

    StrikePreset(String displayName, StrikeConfig config) {
        this.displayName = displayName;
        this.config = config;
    }

    public StrikePreset next() {
        StrikePreset[] vals = values();
        return vals[(this.ordinal() + 1) % vals.length];
    }

    public StrikePreset prev() {
        StrikePreset[] vals = values();
        return vals[(this.ordinal() - 1 + vals.length) % vals.length];
    }
}