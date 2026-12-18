/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import java.util.Random;

/**
 * RNG of the tectonic generator.
 **/
public final class TectonicRng {

    private TectonicRng() {
    }

    /** FNV-1a over UTF-16 code units, as {@code hashString} in the reference. */
    public static int hashString(String s) {
        int h = 0x811C9DC5;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 16777619;
        }
        return h;
    }

    private static int mix(int h) {
        h = (h ^ (h >>> 16)) * 0x7feb352d;
        h = (h ^ (h >>> 15)) * 0x846ca68b;
        return h ^ (h >>> 16);
    }

    /** Uniform float in [0, 1) for a cell, step and call-site salt. */
    public static float cell(int cell, int step, int salt) {
        int h = cell * 0x9E3779B9 + step * 0x85EBCA6B + salt * 0xC2B2AE35;
        return (mix(h) >>> 8) * (1.0f / 16777216.0f);
    }

    /** As {@link #cell(int, int, int)}, with a fourth selector (pass, plate or draw index). */
    public static float cell(int cell, int step, int salt, int extra) {
        int h = cell * 0x9E3779B9 + step * 0x85EBCA6B + salt * 0xC2B2AE35 + extra * 0x27D4EB2F;
        return (mix(h) >>> 8) * (1.0f / 16777216.0f);
    }

    /** Exact port of mulberry32, used for the plate-level sequential draws. */
    public static final class Stream {
        private int a;

        public Stream(int seed) {
            this.a = seed;
        }

        public double next() {
            a += 0x6D2B79F5;
            int t = (a ^ (a >>> 15)) * (a | 1);
            t = (t + (t ^ (t >>> 7)) * (61 | t)) ^ t;
            return ((t ^ (t >>> 14)) & 0xFFFFFFFFL) / 4294967296.0;
        }
    }

    /** Stream implementation using {@link Random}. */
    public static final class StreamJava {
        private final Random rnd;

        public StreamJava(int seed) {
            rnd = new Random(seed);
        }

        public double next() {
            return rnd.nextDouble();
        }
    }
}
