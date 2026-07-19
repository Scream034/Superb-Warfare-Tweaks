package com.paralax.sbwtweaks.artillery.pattern;

public record StrikeConfig(
                int shellCount,
                int durationTicks,
                double spread,
                SpreadPattern pattern,
                int wavesMin,
                int wavesMax,
                double spawnHeightMin,
                double spawnHeightMax,
                float damageMin,
                float damageMax,
                float explosionDamageMin,
                float explosionDamageMax,
                float explosionRadiusMin,
                float explosionRadiusMax) {
}