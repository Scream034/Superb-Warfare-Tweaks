package com.paralax.sbwtweaks.core;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.Random;

public final class LightPositionRegistry {

    // Жёсткий лимит активных источников света
    private static final int MAX_ACTIVE_LIGHTS = 1024;

    // Long2LongOpenHashMap: O(1) put/get/remove
    private static final Long2LongMap SPARKS = new Long2LongOpenHashMap(256);

    // LongOpenHashSet вместо LongArrayList: O(1) contains/add/remove
    private static final LongOpenHashSet ACTIVE = new LongOpenHashSet(256);

    // Временный буфер для истекших — переиспользуем, не аллоцируем каждый тик
    private static final LongArrayList EXPIRED_BUF = new LongArrayList(64);

    private static long currentTick = 0L;
    private static final Random RANDOM = new Random();

    static {
        SPARKS.defaultReturnValue(0L);
    }

    private LightPositionRegistry() {}

    // =============================================
    //  Добавить/обновить источник света
    // =============================================
    public static void putSpark(long packedPos, int maxLevel, int minLevel, int ttlTicks) {
        if (maxLevel <= 0 || ttlTicks <= 0) return;

        // Лимит: не добавляем новые если набрали 1024
        if (!ACTIVE.contains(packedPos) && ACTIVE.size() >= MAX_ACTIVE_LIGHTS) return;

        maxLevel = Math.min(maxLevel, 15);
        minLevel = Math.max(1, Math.min(minLevel, maxLevel));

        long expiry = currentTick + ttlTicks;

        // Упакованный формат: [maxLevel:8][minLevel:8][startTick:16][expiry:16] = 48 бит
        long val = ((long) maxLevel    << 48)
                 | ((long) minLevel    << 32)
                 | ((currentTick & 0xFFFFL) << 16)
                 | (expiry       & 0xFFFFL);

        SPARKS.put(packedPos, val);
        ACTIVE.add(packedPos); // O(1)
    }

    // =============================================
    //  Уровень света для LightEngineMixin
    // =============================================
    public static int getLevel(long packedPos) {
        long val = SPARKS.get(packedPos); // O(1)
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

        // Квадратичное затухание: яркий старт → плавное угасание
        double progress = (double) elapsed / totalDuration;
        double decay    = 1.0 - progress * progress;
        int baseLevel   = minLevel + (int) Math.round((maxLevel - minLevel) * decay);

        // Мерцание ±1
        int flicker = RANDOM.nextInt(3) - 1;
        return Math.max(1, Math.min(15, baseLevel + flicker));
    }

    // =============================================
    //  Итератор активных позиций (для ClientTickHandler)
    // =============================================
    public static LongIterator activeIterator() {
        return ACTIVE.iterator();
    }

    public static boolean isEmpty() {
        return ACTIVE.isEmpty();
    }

    // =============================================
    //  Тик: инкремент + очистка истёкших
    // =============================================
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
            SPARKS.remove(key);  // O(1)
            ACTIVE.remove(key);  // O(1)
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