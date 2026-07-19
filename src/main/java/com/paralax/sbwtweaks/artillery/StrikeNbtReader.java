package com.paralax.sbwtweaks.artillery;

import com.paralax.sbwtweaks.SbwTweaks;
import com.paralax.sbwtweaks.artillery.pattern.SpreadPattern;
import com.paralax.sbwtweaks.artillery.pattern.StrikeConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.UUID;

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
 *     damage_min:           55.0f,
 *     damage_max:           75.0f,
 *     explosion_damage_min: 80.0f,
 *     explosion_damage_max: 100.0f,
 *     radius_min:           6.0f,
 *     radius_max:           7.0f
 *   }
 * }
 * }</pre>
 *
 * <h2>Usage tracking fields</h2>
 * <dl>
 *   <dt>{@code max_uses}</dt>
 *   <dd>Maximum number of strikes this item can fire. 0 = unlimited. Default: 0.</dd>
 *   <dt>{@code uses_left}</dt>
 *   <dd>Remaining strikes. Auto-initialized to {@code max_uses} on first read
 *       if absent. Decremented by {@link #consumeUse(ItemStack)}.</dd>
 * </dl>
 */
public final class StrikeNbtReader {

    /** Root-level UUID tag for per-item identity. */
    public static final String KEY_UUID = "SbwStrikeUUID";

    /** Root-level compound containing all strike configuration. */
    public static final String KEY_ROOT = "SbwStrike";

    // --- Config keys ---
    private static final String KEY_SHELLS            = "shells";
    private static final String KEY_SPREAD            = "spread";
    private static final String KEY_INTERVAL          = "interval";
    private static final String KEY_COOLDOWN          = "cooldown";
    private static final String KEY_LOCK_MODE         = "lock_mode";
    private static final String KEY_CHARGE_TICKS      = "charge_ticks";
    private static final String KEY_CANCEL_TICKS      = "cancel_ticks";
    private static final String KEY_CANCEL_AFTER_PCT  = "cancel_after_percent";
    private static final String KEY_ALLOW_MOVEMENT    = "allow_movement";
    private static final String KEY_MAX_USES          = "max_uses";
    private static final String KEY_USES_LEFT         = "uses_left";
    private static final String KEY_PATTERN           = "pattern";
    private static final String KEY_SPAWN_HEIGHT_MIN  = "spawn_height_min";
    private static final String KEY_SPAWN_HEIGHT_MAX  = "spawn_height_max";
    private static final String KEY_DAMAGE_MIN        = "damage_min";
    private static final String KEY_DAMAGE_MAX        = "damage_max";
    private static final String KEY_EXPLOSION_DMG_MIN = "explosion_damage_min";
    private static final String KEY_EXPLOSION_DMG_MAX = "explosion_damage_max";
    private static final String KEY_RADIUS_MIN        = "radius_min";
    private static final String KEY_RADIUS_MAX        = "radius_max";

    // --- Defaults ---
    private static final int     DEF_SHELLS      = 12;
    private static final double  DEF_SPREAD      = 20.0;
    private static final int     DEF_INTERVAL    = 40;
    private static final int     DEF_COOLDOWN    = 2400;
    private static final String  DEF_LOCK_MODE   = "BARRAGE";
    private static final int     DEF_CHARGE      = 120;
    private static final int     DEF_CANCEL      = 60;
    private static final int     DEF_CANCEL_PCT  = 0;
    private static final boolean DEF_MOVE        = false;
    private static final int     DEF_MAX_USES    = 0;
    private static final String  DEF_PATTERN     = "GAUSSIAN";
    private static final double  DEF_H_MIN       = 55.0;
    private static final double  DEF_H_MAX       = 80.0;
    private static final float   DEF_D_MIN       = 60f;
    private static final float   DEF_D_MAX       = 80f;
    private static final float   DEF_E_MIN       = 80f;
    private static final float   DEF_E_MAX       = 100f;
    private static final float   DEF_R_MIN       = 5.5f;
    private static final float   DEF_R_MAX       = 7.0f;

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
         */
        public static LockMode parse(@Nullable String s) {
            if (s == null || s.isEmpty()) return BARRAGE;
            try { return valueOf(s.toUpperCase()); }
            catch (IllegalArgumentException e) {
                SbwTweaks.LOGGER.warn("[SBW Tweaks] Unknown lock_mode '{}', defaulting to BARRAGE.", s);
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
        return tag != null && tag.contains(KEY_ROOT, 10);
    }

    /**
     * Reads and validates all strike parameters from the item's NBT.
     *
     * <p>If {@code uses_left} is absent and {@code max_uses > 0}, initializes
     * {@code uses_left} to {@code max_uses} and writes it back to the item.
     *
     * @param stack the item to read from
     * @return parsed configuration, or {@code null} if invalid
     */
    @Nullable
    public static ParsedStrike read(@Nonnull ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null) return null;
        if (!root.contains(KEY_ROOT, 10)) return null;

        UUID strikeUUID = getUUID(root);
        if (strikeUUID == null) return null;

        CompoundTag t = root.getCompound(KEY_ROOT);

        int    shells    = clamp(getI(t, KEY_SHELLS, DEF_SHELLS), 1, 200);
        double spread    = clampD(getD(t, KEY_SPREAD, DEF_SPREAD), 0.5, 200);
        int    interval  = clamp(getI(t, KEY_INTERVAL, DEF_INTERVAL), 1, 1200);
        int    cooldown  = clamp(getI(t, KEY_COOLDOWN, DEF_COOLDOWN), 0, 72000);
        int    charge    = clamp(getI(t, KEY_CHARGE_TICKS, DEF_CHARGE), 0, 600);
        int    cancel    = clamp(getI(t, KEY_CANCEL_TICKS, DEF_CANCEL), 0, 600);
        int    cancelPct = clamp(getI(t, KEY_CANCEL_AFTER_PCT, DEF_CANCEL_PCT), 0, 100);
        boolean move     = t.contains(KEY_ALLOW_MOVEMENT) ? t.getInt(KEY_ALLOW_MOVEMENT) != 0 : DEF_MOVE;
        int    maxUses   = clamp(getI(t, KEY_MAX_USES, DEF_MAX_USES), 0, 9999);

        // Auto-initialize uses_left if max_uses is set but uses_left is absent
        int usesLeft;
        if (maxUses > 0 && !t.contains(KEY_USES_LEFT)) {
            usesLeft = maxUses;
            t.putInt(KEY_USES_LEFT, usesLeft);
        } else {
            usesLeft = clamp(getI(t, KEY_USES_LEFT, maxUses), 0, 9999);
        }

        LockMode lock = LockMode.parse(t.contains(KEY_LOCK_MODE) ? t.getString(KEY_LOCK_MODE) : DEF_LOCK_MODE);
        SpreadPattern pat = parsePat(t.contains(KEY_PATTERN) ? t.getString(KEY_PATTERN).toUpperCase() : DEF_PATTERN);

        double hMin = getD(t, KEY_SPAWN_HEIGHT_MIN, DEF_H_MIN);
        double hMax = getD(t, KEY_SPAWN_HEIGHT_MAX, DEF_H_MAX);
        float  dMin = getF(t, KEY_DAMAGE_MIN, DEF_D_MIN);
        float  dMax = getF(t, KEY_DAMAGE_MAX, DEF_D_MAX);
        float  eMin = getF(t, KEY_EXPLOSION_DMG_MIN, DEF_E_MIN);
        float  eMax = getF(t, KEY_EXPLOSION_DMG_MAX, DEF_E_MAX);
        float  rMin = getF(t, KEY_RADIUS_MIN, DEF_R_MIN);
        float  rMax = getF(t, KEY_RADIUS_MAX, DEF_R_MAX);

        if (hMin > hMax) hMin = hMax;
        if (dMin > dMax) dMin = dMax;
        if (eMin > eMax) eMin = eMax;
        if (rMin > rMax) rMin = rMax;

        StrikeConfig cfg = new StrikeConfig(shells, (shells - 1) * interval, spread, pat,
                1, 1, hMin, hMax, dMin, dMax, eMin, eMax, rMin, rMax);

        return new ParsedStrike(strikeUUID, cfg, interval, cooldown, lock,
                charge, cancel, cancelPct, move, maxUses, usesLeft);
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
        if (!root.contains(KEY_ROOT, 10)) return -1;

        CompoundTag t = root.getCompound(KEY_ROOT);
        int maxUses = getI(t, KEY_MAX_USES, 0);
        if (maxUses <= 0) return -1; // unlimited

        int current = getI(t, KEY_USES_LEFT, maxUses);
        int updated = Math.max(0, current - 1);
        t.putInt(KEY_USES_LEFT, updated);

        SbwTweaks.LOGGER.debug("[SBW Tweaks] Use consumed: {} -> {} (max={})", current, updated, maxUses);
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
        if (!root.contains(KEY_ROOT, 10)) return -1;

        CompoundTag t = root.getCompound(KEY_ROOT);
        int maxUses = getI(t, KEY_MAX_USES, 0);
        if (maxUses <= 0) return -1; // unlimited

        int current = getI(t, KEY_USES_LEFT, 0);
        int updated = Math.min(maxUses, current + amount);
        t.putInt(KEY_USES_LEFT, updated);

        SbwTweaks.LOGGER.info("[SBW Tweaks] Uses reloaded: {} -> {} (max={})", current, updated, maxUses);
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
        return root.contains(KEY_UUID, 11) ? root.getUUID(KEY_UUID) : null;
    }

    private static SpreadPattern parsePat(@Nonnull String n) {
        try { return SpreadPattern.valueOf(n); }
        catch (IllegalArgumentException e) { return SpreadPattern.GAUSSIAN; }
    }

    private static int    clamp(int v, int min, int max)            { return Math.max(min, Math.min(max, v)); }
    private static double clampD(double v, double min, double max)  { return Math.max(min, Math.min(max, v)); }
    private static int    getI(CompoundTag t, String k, int d)      { return t.contains(k) ? t.getInt(k) : d; }
    private static double getD(CompoundTag t, String k, double d)   { return t.contains(k) ? t.getDouble(k) : d; }
    private static float  getF(CompoundTag t, String k, float d)    { return t.contains(k) ? t.getFloat(k) : d; }

    /**
     * Immutable container for parsed strike configuration.
     *
     * @param strikeUUID        persistent item UUID
     * @param config            shell/spread/damage configuration
     * @param interval          ticks between shells
     * @param cooldown          ticks of cooldown after barrage
     * @param lockMode          when to block re-activation
     * @param chargeTicks       ticks to hold RMB before firing
     * @param cancelTicks       ticks to hold RMB to cancel active barrage
     * @param cancelAfterPercent minimum barrage progress (%) before cancel allowed
     * @param allowMovement     whether player may move during charge
     * @param maxUses           maximum number of uses (0 = unlimited)
     * @param usesLeft          remaining uses
     */
    public record ParsedStrike(
            @Nonnull UUID strikeUUID,
            @Nonnull StrikeConfig config,
            int interval, int cooldown,
            @Nonnull LockMode lockMode,
            int chargeTicks, int cancelTicks,
            int cancelAfterPercent,
            boolean allowMovement,
            int maxUses, int usesLeft) {

        /**
         * Returns {@code true} if the item has limited uses and none remain.
         */
        public boolean isExhausted() {
            return maxUses > 0 && usesLeft <= 0;
        }
    }
}