package com.paralax.sbwtweaks.artillery;

import com.paralax.sbwtweaks.SbwTweaks;
import com.paralax.sbwtweaks.artillery.pattern.ShellMixEntry;
import com.paralax.sbwtweaks.artillery.pattern.ShellType;
import com.paralax.sbwtweaks.artillery.pattern.SpreadPattern;
import com.paralax.sbwtweaks.artillery.pattern.StrikeConfig;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * Reads, validates and manages artillery strike configuration stored in item NBT.
 *
 * <h2>NBT structure</h2>
 * <pre>{@code
 * {
 *   SbwStrikeUUID: [I; ...],
 *   SbwStrike: {
 *     shells:               60,
 *     spread:               100.0d,
 *     interval:             80,
 *     cooldown:             0,
 *     lock_mode:            "BARRAGE",
 *     charge_ticks:         120,
 *     cancel_ticks:         60,
 *     cancel_after_percent: 10,
 *     allow_movement:       0,
 *     max_uses:             3,
 *     uses_left:            3,
 *     pattern:              "GAUSSIAN",
 *     spawn_height_min:     60.0d,
 *     spawn_height_max:     85.0d,
 *
 *     // --- Ballistic trajectory ---
 *     azimuth_min:          180.0d,
 *     azimuth_max:          220.0d,
 *     flight_dist_min:      200.0d,
 *     flight_dist_max:      500.0d,
 *     flight_speed:         3.0d,
 *
 *     // --- Burst (optional, defaults to 1/0/0) ---
 *     burst_size:           3,
 *     burst_jitter_min:     0,
 *     burst_jitter_max:     2,
 *
 *     // --- Single shell type (default "HE") ---
 *     shell_type:           "HE",
 *     smoke_color:          0xE6E6E6,
 *     damage_min:           55.0f,
 *     damage_max:           75.0f,
 *     explosion_damage_min: 80.0f,
 *     explosion_damage_max: 100.0f,
 *     radius_min:           6.0f,
 *     radius_max:           7.0f,
 *
 *     // --- Mixed barrage (overrides shell_type + damage fields) ---
 *     shell_mix: [
 *       {
 *         type: "HE", weight: 70,
 *         damage_min: 55.0f, damage_max: 75.0f,
 *         explosion_damage_min: 80.0f, explosion_damage_max: 100.0f,
 *         radius_min: 5.5f, radius_max: 7.0f
 *       },
 *       {
 *         type: "SMOKE", weight: 30,
 *         damage_min: 0.0f, damage_max: 2.0f,
 *         explosion_damage_min: 0.0f, explosion_damage_max: 0.0f,
 *         radius_min: 5.5f, radius_max: 7.0f,
 *         smoke_color: 15132390
 *       }
 *     ]
 *   }
 * }
 * }</pre>
 *
 * <h2>Ballistic trajectory fields</h2>
 * <dl>
 *   <dt>{@code azimuth_min} / {@code azimuth_max}</dt>
 *   <dd>Compass direction FROM which shells arrive (0°=North, 90°=East).
 *       Supports wrap-around: min=350, max=10 → 20° arc through North.
 *       Default: 0/360 (shells from all directions).</dd>
 *   <dt>{@code flight_dist_min} / {@code flight_dist_max}</dt>
 *   <dd>Horizontal distance from spawn point to target in blocks.
 *       Default: 200/500.</dd>
 *   <dt>{@code flight_speed}</dt>
 *   <dd>Horizontal speed in blocks per tick. Default: 3.0.
 *       Higher values = flatter trajectory, lower = steeper arc.</dd>
 * </dl>
 *
 * <h2>Usage tracking fields</h2>
 * <dl>
 *   <dt>{@code max_uses}</dt>
 *   <dd>Maximum number of strikes this item can fire. 0 = unlimited. Default: 0.</dd>
 *   <dt>{@code uses_left}</dt>
 *   <dd>Remaining strikes. Auto-initialized to {@code max_uses} on first read
 *       if absent. Decremented by {@link #consumeUse(ItemStack)}.</dd>
 * </dl>
 *
 * @author paralax
 * @since 1.0.0
 */
public final class StrikeNbtReader {

    /** Root-level UUID tag for per-item identity. */
    public static final String KEY_UUID = "SbwStrikeUUID";

    /** Root-level compound containing all strike configuration. */
    public static final String KEY_ROOT = "SbwStrike";

    /** Maximum allowed spread radius in blocks. */
    public static final double MAX_SPREAD = 1000.0;

    /** Maximum allowed burst size per wave. */
    public static final int MAX_BURST_SIZE = 50;

    /** Maximum allowed flight distance in blocks. */
    public static final double MAX_FLIGHT_DIST = 2000.0;

    // --- Config keys ---
    private static final String KEY_SHELLS = "shells";
    private static final String KEY_SPREAD = "spread";
    private static final String KEY_INTERVAL = "interval";
    private static final String KEY_COOLDOWN = "cooldown";
    private static final String KEY_LOCK_MODE = "lock_mode";
    private static final String KEY_CHARGE_TICKS = "charge_ticks";
    private static final String KEY_CANCEL_TICKS = "cancel_ticks";
    private static final String KEY_CANCEL_AFTER_PCT = "cancel_after_percent";
    private static final String KEY_ALLOW_MOVEMENT = "allow_movement";
    private static final String KEY_MAX_USES = "max_uses";
    private static final String KEY_USES_LEFT = "uses_left";
    private static final String KEY_PATTERN = "pattern";
    private static final String KEY_SPAWN_HEIGHT_MIN = "spawn_height_min";
    private static final String KEY_SPAWN_HEIGHT_MAX = "spawn_height_max";
    private static final String KEY_DAMAGE_MIN = "damage_min";
    private static final String KEY_DAMAGE_MAX = "damage_max";
    private static final String KEY_EXPLOSION_DMG_MIN = "explosion_damage_min";
    private static final String KEY_EXPLOSION_DMG_MAX = "explosion_damage_max";
    private static final String KEY_RADIUS_MIN = "radius_min";
    private static final String KEY_RADIUS_MAX = "radius_max";
    private static final String KEY_BURST_SIZE = "burst_size";
    private static final String KEY_BURST_JITTER_MIN = "burst_jitter_min";
    private static final String KEY_BURST_JITTER_MAX = "burst_jitter_max";
    private static final String KEY_SHELL_TYPE = "shell_type";
    private static final String KEY_SHELL_MIX = "shell_mix";
    private static final String KEY_SMOKE_COLOR = "smoke_color";
    private static final String KEY_MIX_TYPE = "type";
    private static final String KEY_MIX_WEIGHT = "weight";
    private static final String KEY_ALLOW_LOOK = "allow_look";

    // --- Ballistic keys ---
    private static final String KEY_AZIMUTH_MIN = "azimuth_min";
    private static final String KEY_AZIMUTH_MAX = "azimuth_max";
    private static final String KEY_FLIGHT_DIST_MIN = "flight_dist_min";
    private static final String KEY_FLIGHT_DIST_MAX = "flight_dist_max";
    private static final String KEY_FLIGHT_SPEED = "flight_speed";

    // --- Defaults ---
    private static final int DEF_SHELLS = 12;
    private static final double DEF_SPREAD = 20.0;
    private static final int DEF_INTERVAL = 40;
    private static final int DEF_COOLDOWN = 2400;
    private static final String DEF_LOCK_MODE = "BARRAGE";
    private static final int DEF_CHARGE = 120;
    private static final int DEF_CANCEL = 60;
    private static final int DEF_CANCEL_PCT = 0;
    private static final boolean DEF_MOVE = false;
    private static final int DEF_MAX_USES = 0;
    private static final String DEF_PATTERN = "GAUSSIAN";
    private static final double DEF_H_MIN = 60.0;
    private static final double DEF_H_MAX = 85.0;
    private static final float DEF_D_MIN = 60f;
    private static final float DEF_D_MAX = 80f;
    private static final float DEF_E_MIN = 80f;
    private static final float DEF_E_MAX = 100f;
    private static final float DEF_R_MIN = 5.5f;
    private static final float DEF_R_MAX = 7.0f;
    private static final int DEF_BURST = 1;
    private static final int DEF_JITTER_MIN = 0;
    private static final int DEF_JITTER_MAX = 0;
    private static final boolean DEF_LOOK = false;

    // --- Ballistic defaults ---
    private static final double DEF_AZIMUTH_MIN = 0.0;
    private static final double DEF_AZIMUTH_MAX = 360.0;
    private static final double DEF_FLIGHT_D_MIN = 200.0;
    private static final double DEF_FLIGHT_D_MAX = 500.0;
    private static final double DEF_FLIGHT_SPEED = 3.0;

    private StrikeNbtReader() {}

    /**
     * Lock mode determining when the item blocks re-activation.
     */
    public enum LockMode {
        /** Block only while barrage is active. */
        BARRAGE,
        /** Block only during cooldown. */
        COOLDOWN,
        /** Block while either barrage or cooldown is active. */
        BOTH;

        /**
         * Parses a string into a LockMode, defaulting to BARRAGE on failure.
         *
         * @param s the string to parse
         * @return parsed lock mode
         */
        public static LockMode parse(@Nullable String s) {
            if (s == null || s.isEmpty()) return BARRAGE;
            try {
                return valueOf(s.toUpperCase());
            } catch (IllegalArgumentException e) {
                SbwTweaks.LOGGER.warn(
                    "[SBW Tweaks] Unknown lock_mode '{}', defaulting to BARRAGE.",
                    s
                );
                return BARRAGE;
            }
        }
    }

    /**
     * Returns {@code true} if the item contains a valid {@code SbwStrike} compound.
     *
     * @param stack the item to inspect
     * @return whether this item is a configured strike device
     */
    public static boolean isStrikeDevice(@Nonnull ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(KEY_ROOT, Tag.TAG_COMPOUND);
    }

    /**
     * Reads and validates all strike parameters from the item's NBT,
     * including ballistic trajectory configuration.
     *
     * <p>If {@code uses_left} is absent and {@code max_uses > 0}, initializes
     * {@code uses_left} to {@code max_uses} and writes it back to the item.
     *
     * <p>Shell types are resolved in priority order:
     * <ol>
     *   <li>{@code shell_mix} list — mixed barrage with weighted random</li>
     *   <li>{@code shell_type} string — single type with root damage fields</li>
     *   <li>Default — {@link ShellType#HE} with root damage fields</li>
     * </ol>
     *
     * <p>Ballistic fields default to full-circle azimuth (0–360°),
     * 200–500 block flight distance, and 3.0 b/t speed if absent.
     *
     * @param stack the item to read from
     * @return parsed configuration, or {@code null} if invalid
     */
    @Nullable
    public static ParsedStrike read(@Nonnull ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null) return null;
        if (!root.contains(KEY_ROOT, Tag.TAG_COMPOUND)) return null;

        UUID strikeUUID = getUUID(root);
        if (strikeUUID == null) return null;

        CompoundTag t = root.getCompound(KEY_ROOT);

        // --- Core parameters ---
        int shells = clamp(getI(t, KEY_SHELLS, DEF_SHELLS), 1, 1000);
        double spread = clampD(
            getD(t, KEY_SPREAD, DEF_SPREAD),
            0.5,
            MAX_SPREAD
        );
        int interval = clamp(getI(t, KEY_INTERVAL, DEF_INTERVAL), 1, 1200);
        int cooldown = clamp(getI(t, KEY_COOLDOWN, DEF_COOLDOWN), 0, 72000);
        int charge = clamp(getI(t, KEY_CHARGE_TICKS, DEF_CHARGE), 0, 600);
        int cancel = clamp(getI(t, KEY_CANCEL_TICKS, DEF_CANCEL), 0, 600);
        int cancelPct = clamp(
            getI(t, KEY_CANCEL_AFTER_PCT, DEF_CANCEL_PCT),
            0,
            100
        );
        boolean move = t.contains(KEY_ALLOW_MOVEMENT)
            ? t.getInt(KEY_ALLOW_MOVEMENT) != 0
            : DEF_MOVE;
        boolean look = t.contains(KEY_ALLOW_LOOK)
            ? t.getInt(KEY_ALLOW_LOOK) != 0
            : DEF_LOOK;
        int maxUses = clamp(getI(t, KEY_MAX_USES, DEF_MAX_USES), 0, 9999);

        // --- Uses auto-initialization ---
        int usesLeft;
        if (maxUses > 0 && !t.contains(KEY_USES_LEFT)) {
            usesLeft = maxUses;
            t.putInt(KEY_USES_LEFT, usesLeft);
        } else {
            usesLeft = clamp(getI(t, KEY_USES_LEFT, maxUses), 0, 9999);
        }

        LockMode lock = LockMode.parse(
            t.contains(KEY_LOCK_MODE)
                ? t.getString(KEY_LOCK_MODE)
                : DEF_LOCK_MODE
        );
        SpreadPattern pat = parsePat(
            t.contains(KEY_PATTERN)
                ? t.getString(KEY_PATTERN).toUpperCase()
                : DEF_PATTERN
        );

        double hMin = getD(t, KEY_SPAWN_HEIGHT_MIN, DEF_H_MIN);
        double hMax = getD(t, KEY_SPAWN_HEIGHT_MAX, DEF_H_MAX);
        if (hMin > hMax) hMin = hMax;

        // --- Burst parameters ---
        int burstSize = clamp(
            getI(t, KEY_BURST_SIZE, DEF_BURST),
            1,
            MAX_BURST_SIZE
        );
        int burstJitterMin = clamp(
            getI(t, KEY_BURST_JITTER_MIN, DEF_JITTER_MIN),
            0,
            40
        );
        int burstJitterMax = clamp(
            getI(t, KEY_BURST_JITTER_MAX, DEF_JITTER_MAX),
            0,
            40
        );
        if (burstJitterMin > burstJitterMax) {
            int tmp = burstJitterMin;
            burstJitterMin = burstJitterMax;
            burstJitterMax = tmp;
        }

        // --- Ballistic parameters ---
        double azimuthMin = getD(t, KEY_AZIMUTH_MIN, DEF_AZIMUTH_MIN);
        double azimuthMax = getD(t, KEY_AZIMUTH_MAX, DEF_AZIMUTH_MAX);
        double flightDMin = clampD(
            getD(t, KEY_FLIGHT_DIST_MIN, DEF_FLIGHT_D_MIN),
            10.0,
            MAX_FLIGHT_DIST
        );
        double flightDMax = clampD(
            getD(t, KEY_FLIGHT_DIST_MAX, DEF_FLIGHT_D_MAX),
            10.0,
            MAX_FLIGHT_DIST
        );
        double flightSpeed = clampD(
            getD(t, KEY_FLIGHT_SPEED, DEF_FLIGHT_SPEED),
            1.0,
            50.0
        );
        if (flightDMin > flightDMax) flightDMin = flightDMax;

        // --- Shell types ---
        List<ShellMixEntry> shellTypes = parseShellTypes(t);

        // --- Compute burst-aware duration ---
        int totalWaves = (shells + burstSize - 1) / burstSize;
        int durationTicks = Math.max(0, totalWaves - 1) * interval;

        StrikeConfig cfg = new StrikeConfig(
            shells,
            durationTicks,
            spread,
            pat,
            1,
            1,
            hMin,
            hMax,
            burstSize,
            burstJitterMin,
            burstJitterMax,
            shellTypes,
            azimuthMin,
            azimuthMax,
            flightDMin,
            flightDMax,
            flightSpeed
        );

        return new ParsedStrike(
            strikeUUID,
            cfg,
            interval,
            cooldown,
            lock,
            charge,
            cancel,
            cancelPct,
            move,
            look,
            maxUses,
            usesLeft
        );
    }

    /**
     * Parses shell type configuration from the SbwStrike compound.
     *
     * <p>Priority: {@code shell_mix} list → {@code shell_type} string → default HE.
     *
     * @param t the SbwStrike compound tag
     * @return immutable list of shell mix entries (always at least one element)
     */
    @Nonnull
    private static List<ShellMixEntry> parseShellTypes(@Nonnull CompoundTag t) {
        // --- Priority 1: shell_mix list ---
        if (t.contains(KEY_SHELL_MIX, Tag.TAG_LIST)) {
            ListTag list = t.getList(KEY_SHELL_MIX, Tag.TAG_COMPOUND);
            if (!list.isEmpty()) {
                List<ShellMixEntry> entries = new ArrayList<>(list.size());
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag entry = list.getCompound(i);
                    ShellMixEntry parsed = parseSingleMixEntry(entry);
                    entries.add(parsed);
                }
                if (!entries.isEmpty()) {
                    return Collections.unmodifiableList(entries);
                }
            }
        }

        // --- Priority 2: shell_type string + root damage fields ---
        ShellType singleType = ShellType.parse(
            t.contains(KEY_SHELL_TYPE) ? t.getString(KEY_SHELL_TYPE) : "HE"
        );
        int smokeColor = getI(t, KEY_SMOKE_COLOR, -1);

        float dMin = getF(t, KEY_DAMAGE_MIN, DEF_D_MIN);
        float dMax = getF(t, KEY_DAMAGE_MAX, DEF_D_MAX);
        float eMin = getF(t, KEY_EXPLOSION_DMG_MIN, DEF_E_MIN);
        float eMax = getF(t, KEY_EXPLOSION_DMG_MAX, DEF_E_MAX);
        float rMin = getF(t, KEY_RADIUS_MIN, DEF_R_MIN);
        float rMax = getF(t, KEY_RADIUS_MAX, DEF_R_MAX);

        if (dMin > dMax) dMin = dMax;
        if (eMin > eMax) eMin = eMax;
        if (rMin > rMax) rMin = rMax;

        return List.of(
            new ShellMixEntry(
                singleType,
                1,
                dMin,
                dMax,
                eMin,
                eMax,
                rMin,
                rMax,
                smokeColor
            )
        );
    }

    /**
     * Parses a single entry from the {@code shell_mix} list.
     *
     * @param entry the compound tag for one shell type entry
     * @return parsed shell mix entry with validated values
     */
    @Nonnull
    private static ShellMixEntry parseSingleMixEntry(
        @Nonnull CompoundTag entry
    ) {
        ShellType type = ShellType.parse(
            entry.contains(KEY_MIX_TYPE) ? entry.getString(KEY_MIX_TYPE) : "HE"
        );
        int weight = clamp(getI(entry, KEY_MIX_WEIGHT, 1), 1, 1000);
        float dMin = getF(entry, KEY_DAMAGE_MIN, DEF_D_MIN);
        float dMax = getF(entry, KEY_DAMAGE_MAX, DEF_D_MAX);
        float eMin = getF(entry, KEY_EXPLOSION_DMG_MIN, DEF_E_MIN);
        float eMax = getF(entry, KEY_EXPLOSION_DMG_MAX, DEF_E_MAX);
        float rMin = getF(entry, KEY_RADIUS_MIN, DEF_R_MIN);
        float rMax = getF(entry, KEY_RADIUS_MAX, DEF_R_MAX);
        int smokeColor = getI(entry, KEY_SMOKE_COLOR, -1);

        if (dMin > dMax) dMin = dMax;
        if (eMin > eMax) eMin = eMax;
        if (rMin > rMax) rMin = rMax;

        return new ShellMixEntry(
            type,
            weight,
            dMin,
            dMax,
            eMin,
            eMax,
            rMin,
            rMax,
            smokeColor
        );
    }

    /**
     * Decrements {@code uses_left} by 1 in the item's NBT.
     * Does nothing if {@code max_uses == 0} (unlimited).
     *
     * @param stack the item to modify
     * @return remaining uses after consumption, or -1 if unlimited
     */
    public static int consumeUse(@Nonnull ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null) return -1;
        if (!root.contains(KEY_ROOT, Tag.TAG_COMPOUND)) return -1;

        CompoundTag t = root.getCompound(KEY_ROOT);
        int maxUses = getI(t, KEY_MAX_USES, 0);
        if (maxUses <= 0) return -1;

        int current = getI(t, KEY_USES_LEFT, maxUses);
        int updated = Math.max(0, current - 1);
        t.putInt(KEY_USES_LEFT, updated);

        SbwTweaks.LOGGER.debug(
            "[SBW Tweaks] Use consumed: {} -> {} (max={})",
            current,
            updated,
            maxUses
        );
        return updated;
    }

    /**
     * Adds uses to the item, capped at {@code max_uses}.
     *
     * @param stack  the item to modify
     * @param amount number of uses to add
     * @return new {@code uses_left} value, or -1 if unlimited or invalid
     */
    public static int addUses(@Nonnull ItemStack stack, int amount) {
        CompoundTag root = stack.getTag();
        if (root == null) return -1;
        if (!root.contains(KEY_ROOT, Tag.TAG_COMPOUND)) return -1;

        CompoundTag t = root.getCompound(KEY_ROOT);
        int maxUses = getI(t, KEY_MAX_USES, 0);
        if (maxUses <= 0) return -1;

        int current = getI(t, KEY_USES_LEFT, 0);
        int updated = Math.min(maxUses, current + amount);
        t.putInt(KEY_USES_LEFT, updated);

        SbwTweaks.LOGGER.info(
            "[SBW Tweaks] Uses reloaded: {} -> {} (max={})",
            current,
            updated,
            maxUses
        );
        return updated;
    }

    /**
     * Returns the short form of the strike UUID for display purposes.
     *
     * @param uuid the full UUID
     * @return first 8 characters of the UUID string
     */
    @Nonnull
    public static String shortUUID(@Nonnull UUID uuid) {
        return uuid.toString().substring(0, 8);
    }

    // ---- Internal helpers ----

    @Nullable
    private static UUID getUUID(@Nonnull CompoundTag root) {
        return root.contains(KEY_UUID, Tag.TAG_INT_ARRAY)
            ? root.getUUID(KEY_UUID)
            : null;
    }

    private static SpreadPattern parsePat(@Nonnull String n) {
        try {
            return SpreadPattern.valueOf(n);
        } catch (IllegalArgumentException e) {
            return SpreadPattern.GAUSSIAN;
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static double clampD(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private static int getI(CompoundTag t, String k, int d) {
        return t.contains(k) ? t.getInt(k) : d;
    }

    private static double getD(CompoundTag t, String k, double d) {
        return t.contains(k) ? t.getDouble(k) : d;
    }

    private static float getF(CompoundTag t, String k, float d) {
        return t.contains(k) ? t.getFloat(k) : d;
    }

    /**
     * Immutable container for parsed strike configuration.
     *
     * @param strikeUUID         persistent item UUID
     * @param config             shell/spread/burst/damage/ballistic configuration
     * @param interval           ticks between waves
     * @param cooldown           ticks of cooldown after barrage
     * @param lockMode           when to block re-activation
     * @param chargeTicks        ticks to hold RMB before firing
     * @param cancelTicks        ticks to hold RMB to cancel active barrage
     * @param cancelAfterPercent minimum barrage progress (%) before cancel allowed
     * @param allowMovement      whether player may move during charge
     * @param maxUses            maximum number of uses (0 = unlimited)
     * @param usesLeft           remaining uses
     */
    public record ParsedStrike(
        @Nonnull UUID strikeUUID,
        @Nonnull StrikeConfig config,
        int interval,
        int cooldown,
        @Nonnull LockMode lockMode,
        int chargeTicks,
        int cancelTicks,
        int cancelAfterPercent,
        boolean allowMovement,
        boolean allowLook,
        int maxUses,
        int usesLeft
    ) {
        /**
         * Returns {@code true} if the item has limited uses and none remain.
         *
         * @return whether the item is exhausted
         */
        public boolean isExhausted() {
            return maxUses > 0 && usesLeft <= 0;
        }
    }
}
