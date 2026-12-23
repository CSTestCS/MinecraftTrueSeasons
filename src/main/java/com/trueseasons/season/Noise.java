package com.trueseasons.season;

import net.minecraft.core.BlockPos;

/** Small, allocation-free position hashes shared by everything that needs stable natural variation. */
public final class Noise {
    private Noise() {
    }

    public static int hash(int x, int y, int z, int salt) {
        int h = x * 0x1F1F1F1F ^ y * 0x5F356495 ^ z * 0x2C1B3C6D ^ salt * 0x297A2D39;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        h *= 0xC2B2AE35;
        return h ^ h >>> 16;
    }

    public static int hash(BlockPos pos, int salt) {
        return hash(pos.getX(), pos.getY(), pos.getZ(), salt);
    }

    /** Uniform in [0, 1). */
    public static float unit(BlockPos pos, int salt) {
        return (hash(pos, salt) >>> 8) / (float) (1 << 24);
    }

    /** Smooth 2D value noise in [0, 1] with features about {@code scale} blocks across, spread close to uniform. */
    public static float smooth(int x, int z, float scale, int salt) {
        float fx = x / scale;
        float fz = z / scale;
        int ix = (int) Math.floor(fx);
        int iz = (int) Math.floor(fz);
        float tx = fade(fx - ix);
        float tz = fade(fz - iz);
        float a = lerp(tx, corner(ix, iz, salt), corner(ix + 1, iz, salt));
        float b = lerp(tx, corner(ix, iz + 1, salt), corner(ix + 1, iz + 1, salt));
        return Math.clamp((lerp(tz, a, b) - 0.5F) * 1.35F + 0.5F, 0F, 1F);
    }

    private static float corner(int x, int z, int salt) {
        return (hash(x, 0, z, salt) >>> 8) / (float) (1 << 24);
    }

    private static float fade(float t) {
        return t * t * (3 - 2 * t);
    }

    public static float lerp(float t, float a, float b) {
        return a + (b - a) * t;
    }
}
