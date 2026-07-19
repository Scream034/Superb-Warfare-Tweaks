package com.paralax.sbwtweaks.artillery.pattern;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Defines various spatial patterns for distributing artillery shell impacts.
 */
public enum SpreadPattern {

    GAUSSIAN("Gaussian") {
        @Override
        public List<Vec3> generate(int count, double spread, Random rng) {
            List<Vec3> pts = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                double angle = rng.nextDouble() * TWO_PI;
                // Clamp to spread radius so shells never land outside the configured area
                double r = Math.min(Math.abs(rng.nextGaussian()) * spread * 0.4, spread);
                pts.add(new Vec3(Math.cos(angle) * r, 0, Math.sin(angle) * r));
            }
            return pts;
        }
    },

    RANDOM("Random") {
        @Override
        public List<Vec3> generate(int count, double spread, Random rng) {
            List<Vec3> pts = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                double angle = rng.nextDouble() * TWO_PI;
                double r = Math.sqrt(rng.nextDouble()) * spread;
                pts.add(new Vec3(Math.cos(angle) * r, 0, Math.sin(angle) * r));
            }
            return pts;
        }
    },

    CHESS("Chessboard") {
        @Override
        public List<Vec3> generate(int count, double spread, Random rng) {
            List<Vec3> pts = new ArrayList<>(count);
            int side = (int) Math.ceil(Math.sqrt(count));
            double step = spread * 2.0 / side;
            int idx = 0;
            for (int row = 0; row < side && idx < count; row++) {
                double offset = (row % 2 == 0) ? 0 : step * 0.5;
                for (int col = 0; col < side && idx < count; col++, idx++) {
                    double x = -spread + col * step + offset
                            + (rng.nextDouble() - 0.5) * step * 0.25;
                    double z = -spread + row * step
                            + (rng.nextDouble() - 0.5) * step * 0.25;
                    pts.add(new Vec3(x, 0, z));
                }
            }
            return pts;
        }
    },

    SECTOR("Sector") {
        @Override
        public List<Vec3> generate(int count, double spread, Random rng) {
            List<Vec3> pts = new ArrayList<>(count);
            double len = spread * 2.5;
            double wid = spread * 0.5;
            for (int i = 0; i < count; i++) {
                double x = (rng.nextDouble() * 2 - 1) * wid;
                double z = (rng.nextDouble() * 2 - 1) * len;
                pts.add(new Vec3(x, 0, z));
            }
            return pts;
        }
    },

    RING("Ring") {
        @Override
        public List<Vec3> generate(int count, double spread, Random rng) {
            List<Vec3> pts = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                double angle = (TWO_PI / count) * i + (rng.nextDouble() - 0.5) * 0.3;
                double r = spread * (0.85 + rng.nextDouble() * 0.3);
                pts.add(new Vec3(Math.cos(angle) * r, 0, Math.sin(angle) * r));
            }
            return pts;
        }
    };

    private static final double TWO_PI = 2.0 * Math.PI;

    public final String displayName;

    SpreadPattern(String displayName) {
        this.displayName = displayName;
    }

    public abstract List<Vec3> generate(int count, double spread, Random rng);
}