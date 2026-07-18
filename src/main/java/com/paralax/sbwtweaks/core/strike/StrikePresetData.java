package com.paralax.sbwtweaks.core.strike;

import com.google.gson.JsonObject;
import com.paralax.sbwtweaks.SbwTweaks;

/**
 * Data container representing an artillery strike preset loaded from JSON or
 * defaults.
 */
public final class StrikePresetData {

    public final String id;
    public final String displayName;
    public final int shellCount;
    public final int durationTicks;
    public final double spread;
    public final String pattern;
    public final int wavesMin;
    public final int wavesMax;
    public final double spawnHeightMin;
    public final double spawnHeightMax;
    public final float damageMin;
    public final float damageMax;
    public final float explosionDamageMin;
    public final float explosionDamageMax;
    public final float explosionRadiusMin;
    public final float explosionRadiusMax;
    public final boolean hidden;

    private StrikePresetData(
            String id, String displayName,
            int shellCount, int durationTicks, double spread, String pattern,
            int wavesMin, int wavesMax,
            double spawnHeightMin, double spawnHeightMax,
            float damageMin, float damageMax,
            float explosionDamageMin, float explosionDamageMax,
            float explosionRadiusMin, float explosionRadiusMax,
            boolean hidden) {
        this.id = id;
        this.displayName = displayName;
        this.shellCount = shellCount;
        this.durationTicks = durationTicks;
        this.spread = spread;
        this.pattern = pattern;
        this.wavesMin = wavesMin;
        this.wavesMax = wavesMax;
        this.spawnHeightMin = spawnHeightMin;
        this.spawnHeightMax = spawnHeightMax;
        this.damageMin = damageMin;
        this.damageMax = damageMax;
        this.explosionDamageMin = explosionDamageMin;
        this.explosionDamageMax = explosionDamageMax;
        this.explosionRadiusMin = explosionRadiusMin;
        this.explosionRadiusMax = explosionRadiusMax;
        this.hidden = hidden;
    }

    /**
     * Parses a JSON object into a StrikePresetData instance, applying default
     * values where needed.
     */
    public static StrikePresetData fromJson(String id, JsonObject json) {
        String displayName = capitalize(id);
        int shellCount = 12;
        int durationTicks = 80;
        double spread = 10.0;
        String pattern = "GAUSSIAN";
        int wavesMin = 2;
        int wavesMax = 4;
        double spawnHeightMin = 55.0;
        double spawnHeightMax = 75.0;
        float damageMin = 60f;
        float damageMax = 80f;
        float explosionDamageMin = 80f;
        float explosionDamageMax = 100f;
        float explosionRadiusMin = 5.0f;
        float explosionRadiusMax = 7.0f;
        boolean hidden = false;

        if (json.has("display_name"))
            displayName = json.get("display_name").getAsString();
        if (json.has("shell_count"))
            shellCount = json.get("shell_count").getAsInt();
        if (json.has("duration_ticks"))
            durationTicks = json.get("duration_ticks").getAsInt();
        if (json.has("spread"))
            spread = json.get("spread").getAsDouble();
        if (json.has("pattern"))
            pattern = json.get("pattern").getAsString().toUpperCase();
        if (json.has("waves_min"))
            wavesMin = json.get("waves_min").getAsInt();
        if (json.has("waves_max"))
            wavesMax = json.get("waves_max").getAsInt();
        if (json.has("spawn_height_min"))
            spawnHeightMin = json.get("spawn_height_min").getAsDouble();
        if (json.has("spawn_height_max"))
            spawnHeightMax = json.get("spawn_height_max").getAsDouble();
        if (json.has("damage_min"))
            damageMin = json.get("damage_min").getAsFloat();
        if (json.has("damage_max"))
            damageMax = json.get("damage_max").getAsFloat();
        if (json.has("explosion_damage_min"))
            explosionDamageMin = json.get("explosion_damage_min").getAsFloat();
        if (json.has("explosion_damage_max"))
            explosionDamageMax = json.get("explosion_damage_max").getAsFloat();
        if (json.has("explosion_radius_min"))
            explosionRadiusMin = json.get("explosion_radius_min").getAsFloat();
        if (json.has("explosion_radius_max"))
            explosionRadiusMax = json.get("explosion_radius_max").getAsFloat();
        if (json.has("hidden"))
            hidden = json.get("hidden").getAsBoolean();

        return new StrikePresetData(
                id, displayName, shellCount, durationTicks, spread, pattern,
                wavesMin, wavesMax, spawnHeightMin, spawnHeightMax,
                damageMin, damageMax, explosionDamageMin, explosionDamageMax,
                explosionRadiusMin, explosionRadiusMax, hidden);
    }

    public StrikeConfig toConfig() {
        SpreadPattern pat;
        try {
            pat = SpreadPattern.valueOf(pattern);
        } catch (IllegalArgumentException e) {
            SbwTweaks.LOGGER.warn("[SBW Tweaks] Unknown pattern '{}' in preset '{}', defaulting to GAUSSIAN",
                    pattern, id);
            pat = SpreadPattern.GAUSSIAN;
        }
        return new StrikeConfig(
                shellCount, durationTicks, spread, pat,
                wavesMin, wavesMax, spawnHeightMin, spawnHeightMax,
                damageMin, damageMax, explosionDamageMin, explosionDamageMax,
                explosionRadiusMin, explosionRadiusMax);
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty())
            return s;
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }
}