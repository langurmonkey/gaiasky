/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import net.jafama.FastMath;

/**
 * 3D value noise, fbm and ridged noise. Sampling on the sphere makes the result
 * seamless in longitude and free of pole seams.
 */
public final class Noise {

    private Noise() {
    }

    public static double clamp(double v, double a, double b) {
        return v < a ? a : (v > b ? b : v);
    }

    public static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    public static double smoothstep(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double noiseHash3(int ix, int iy, int iz, int seed) {
        int h = ix * 374761393 + iy * 668265263 + iz * 2147483647 + seed * 144665;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFFFFL) / 4294967296.0;
    }

    public static double valueNoise3(double x, double y, double z, int seed) {
        int ix = (int) FastMath.floor(x), iy = (int) FastMath.floor(y), iz = (int) FastMath.floor(z);
        double fx = smoothstep(x - ix), fy = smoothstep(y - iy), fz = smoothstep(z - iz);
        double c000 = noiseHash3(ix, iy, iz, seed), c100 = noiseHash3(ix + 1, iy, iz, seed);
        double c010 = noiseHash3(ix, iy + 1, iz, seed), c110 = noiseHash3(ix + 1, iy + 1, iz, seed);
        double c001 = noiseHash3(ix, iy, iz + 1, seed), c101 = noiseHash3(ix + 1, iy, iz + 1, seed);
        double c011 = noiseHash3(ix, iy + 1, iz + 1, seed), c111 = noiseHash3(ix + 1, iy + 1, iz + 1, seed);
        double x00 = lerp(c000, c100, fx), x10 = lerp(c010, c110, fx);
        double x01 = lerp(c001, c101, fx), x11 = lerp(c011, c111, fx);
        return lerp(lerp(x00, x10, fy), lerp(x01, x11, fy), fz) * 2 - 1;
    }

    public static double fbm3(double x, double y, double z, int seed, int octaves,
                              double lacunarity, double gain) {
        double amp = 1, freq = 1, sum = 0, norm = 0;
        for (int o = 0; o < octaves; o++) {
            sum += amp * valueNoise3(x * freq, y * freq, z * freq, seed + o * 1013);
            norm += amp;
            amp *= gain;
            freq *= lacunarity;
        }
        return sum / norm;
    }

    /** Ridged noise: sharp creases instead of smooth blobs, 0..1. */
    public static double ridged3(double x, double y, double z, int seed, int octaves,
                                 double lacunarity, double gain) {
        double amp = 1, freq = 1, sum = 0, norm = 0;
        for (int o = 0; o < octaves; o++) {
            double n = 1 - FastMath.abs(valueNoise3(x * freq, y * freq, z * freq, seed + o * 733));
            sum += amp * n * n;
            norm += amp;
            amp *= gain;
            freq *= lacunarity;
        }
        return sum / norm;
    }
}
