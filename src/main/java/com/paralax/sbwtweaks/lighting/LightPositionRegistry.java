package com.paralax.sbwtweaks.lighting;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.Random;

/**
 * High-performance registry storing active dynamic light positions.
 * Utilizes primitive fastutil collections to bypass boxing overhead.
 */
@SuppressWarnings("null")
public final class LightPositionRegistry {

    // Hard limit for active light sources to prevent engine overload
    private static final int MAX_ACTIVE_LIGHTS = 1024;

    // Map storing packed coordinate to packed light parameters
    private static final Long2LongMap SPARKS = new Long2LongOpenHashMap(256);

    // Set of active light coordinate hashes for O(1) validation
    private static final LongOpenHashSet ACTIVE = new LongOpenHashSet(256);

    // Reusable buffer to avoid per-tick allocations during cleanup
    private static final LongArrayList EXPIRED_BUF = new LongArrayList(64);

    private static long currentTick = 0L;
    private static final Random RANDOM = new Random();

    static {
        SPARKS.defaultReturnValue(0L);
    }

    private LightPositionRegistry() {}

    /**
     * Adds or updates a dynamic light source at the specified packed block coordinate.
     */
    public static void putSpark(long packedPos, int maxLevel, int minLevel, int ttlTicks) {
        if (maxLevel <= 0 || ttlTicks <= 0) return;

        // Prevent adding new sources if the safety limit is exceeded
        if (!ACTIVE.contains(packedPos) && ACTIVE.size() >= MAX_ACTIVE_LIGHTS) return;

        maxLevel = Math.min(maxLevel, 15);
        minLevel = Math.max(1, Math.min(minLevel, maxLevel));

        long expiry = currentTick + ttlTicks;

        // Packed format: [maxLevel:8][minLevel:8][startTick:16][expiry:16] = 48 bits
        long val = ((long) maxLevel    << 48)
                 | ((long) minLevel    << 32)
                 | ((currentTick & 0xFFFFL) << 16)
                 | (expiry       & 0xFFFFL);

        SPARKS.put(packedPos, val);
        ACTIVE.add(packedPos);
    }

    /**
     * Retrieves the current light level for the specified packed position.
     * Calculated using quadratic decay from start to expiry.
     */
    public static int getLevel(long packedPos) {
        long val = SPARKS.get(packedPos);
        if (val == 0L) return -1;

        int maxLevel  = (int) (val >>> 48);
        int minLevel  = (int) ((val >>> 32) & 0xFFL);
        long startLow = (val >>> 16) & 0xFFFFL;
        long expiryLow = val & 0xFFFFL;
        long currentLow = currentTick & 0xFFFFL;

        long totalDuration = (expiryLow - startLow) & 0xFFFFL;
        long elapsed       = (currentLow - startLow) & 0xFFFFL;

        if (elapsed > totalDuration) return -1;
        if (totalDuration == 0)      return maxLevel;

        // Quadratic decay curve: bright initial flash with a smooth fade-out
        double progress = (double) elapsed / totalDuration;
        double decay    = 1.0 - progress * progress;
        int baseLevel   = minLevel + (int) Math.round((maxLevel - minLevel) * decay);

        // Subtle flicker variance
        int flicker = RANDOM.nextInt(3) - 1;
        return Math.max(1, Math.min(15, baseLevel + flicker));
    }

    /**
     * Returns an iterator over all active light coordinates.
     */
    public static LongIterator activeIterator() {
        return ACTIVE.iterator();
    }

    public static boolean isEmpty() {
        return ACTIVE.isEmpty();
    }

    /**
     * Increments the internal tick counter and cleans up expired light sources.
     */
    public static void tick() {
        currentTick++;
        if (SPARKS.isEmpty()) return;

        EXPIRED_BUF.clear();
        long currentLow = currentTick & 0xFFFFL;

        for (Long2LongMap.Entry e : SPARKS.long2LongEntrySet()) {
            long val = e.getLongValue();
            long startLow      = (val >>> 16) & 0xFFFFL;
            long expiryLow     = val & 0xFFFFL;
            long totalDuration = (expiryLow - startLow) & 0xFFFFL;
            long elapsed       = (currentLow - startLow) & 0xFFFFL;
            if (elapsed > totalDuration) {
                EXPIRED_BUF.add(e.getLongKey());
            }
        }

        for (int i = 0; i < EXPIRED_BUF.size(); i++) {
            long key = EXPIRED_BUF.getLong(i);
            SPARKS.remove(key);
            ACTIVE.remove(key);
        }
        EXPIRED_BUF.clear();
    }

    public static void clear() {
        SPARKS.clear();
        ACTIVE.clear();
        EXPIRED_BUF.clear();
        currentTick = 0L;
    }
}