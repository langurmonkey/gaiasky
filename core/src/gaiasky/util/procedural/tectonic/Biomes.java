/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

/**
 * Biome classification and the biome color schemes.
 * The index order is the reference's and must not be
 * changed: it is shared between the classifier and every palette.
 */
public final class Biomes {

    public static final int OCEAN = 0, ICE_SHEET = 1, TUNDRA = 2, BOREAL = 3, TEMPERATE_FOREST = 4,
            TEMPERATE_RAINFOREST = 5, GRASSLAND = 6, SAVANNA = 7, HOT_DESERT = 8, COLD_STEPPE = 9,
            TROPICAL_FOREST = 10, TROPICAL_RAINFOREST = 11, ALPINE_ROCK = 12, SNOW = 13, SALT_FLAT = 14,
            LAKE = 15, WETLAND = 16, SHRUBLAND = 17;

    public static final int COUNT = 18;

    /** Natural palette: the colours defined with the biome table in the reference. */
    static final int[] NATURAL = {
            rgb(0x123a63), rgb(0xeef2f5), rgb(0x96a086), rgb(0x3a5740), rgb(0x4c7a3e), rgb(0x2d6a3b),
            rgb(0xa5a862), rgb(0xb6a151), rgb(0xd6b779), rgb(0xaca583), rgb(0x3b7d35), rgb(0x1f6b2b),
            rgb(0x8a8378), rgb(0xf4f6f8), rgb(0xd9d4c2), rgb(0x2b6a9e), rgb(0x507a5b), rgb(0x8f9560),
    };

    /** Google Earth realism. */
    static final int[] EARTH = {
            rgb(0x0d2338), rgb(0xe9eef1), rgb(0x7d7a66), rgb(0x2e3a2b), rgb(0x4a5731), rgb(0x33482d),
            rgb(0x8f8a5e), rgb(0x9c8b52), rgb(0xcdaa74), rgb(0xa09873), rgb(0x41602a), rgb(0x2b4722),
            rgb(0x867c6d), rgb(0xf0f3f5), rgb(0xded9c8), rgb(0x24506f), rgb(0x4a5539), rgb(0x7c7a55),
    };

    /** Fantasy map. */
    static final int[] FANTASY = {
            rgb(0x14486a), rgb(0xcfe9f7), rgb(0xa2b2b6), rgb(0x1c5348), rgb(0x4aa347), rgb(0x12806a),
            rgb(0xa8cc55), rgb(0xd8a341), rgb(0xf0d489), rgb(0xb5b791), rgb(0x74c033), rgb(0x086c2c),
            rgb(0x7e7489), rgb(0xfdfeff), rgb(0xe9d8cf), rgb(0x35a3d2), rgb(0x6f9a7a), rgb(0x8f8a42),
    };

    private Biomes() {
    }

    static int rgb(int hex) {
        return ((hex >> 16) & 0xFF) << 16 | ((hex >> 8) & 0xFF) << 8 | (hex & 0xFF);
    }

    /** Classifies every cell of a planet that already has climate and hydrology. */
    public static void classifyBiomes(PlanetState s) {
        int N = s.N;
        double sea = s.params.seaLevel;
        Par.range(N, (i0, i1) -> {
        for (int i = i0; i < i1; i++) {
            if (s.elev[i] < sea) {
                s.biome[i] = OCEAN;
                continue;
            }
            if (s.lake[i] == 1) {
                s.biome[i] = s.temp[i] < -9 ? (byte) ICE_SHEET : (byte) LAKE;
                continue;
            }
            if (s.lake[i] == 2) {
                s.biome[i] = SALT_FLAT;
                continue;
            }

            /* jitter the thresholds so biome edges interlock instead of following contours */
            double n = s.detailFineM[s.src[i]];
            double T = s.temp[i] + 1.9 * n;
            double P = s.precip[i] * (1 + 0.20 * n);
            double h = s.elev[i] - sea;

            int b;
            if (T < -12) b = ICE_SHEET;
            else if (T < -5) b = TUNDRA;
            else if (T < 3.5) b = P < 200 ? COLD_STEPPE : BOREAL;
            else if (T < 19) {
                if (P < 240) b = T > 13 ? HOT_DESERT : COLD_STEPPE;
                else if (P < 480) b = SHRUBLAND;
                else if (P < 760) b = GRASSLAND;
                else if (P < 1500) b = TEMPERATE_FOREST;
                else b = TEMPERATE_RAINFOREST;
            } else {
                if (P < 300) b = HOT_DESERT;
                else if (P < 620) b = SHRUBLAND;
                else if (P < 950) b = SAVANNA;
                else if (P < 1750) b = TROPICAL_FOREST;
                else b = TROPICAL_RAINFOREST;
            }

            if (h > 2600 && (b == TUNDRA || b == COLD_STEPPE || b == SHRUBLAND)) b = ALPINE_ROCK;
            if (T < -9 && h > 2300) b = SNOW;
            if (b != HOT_DESERT && b != ICE_SHEET && h < 200 && P > 650 && s.discharge[i] > 2.5 && T > 2) b = WETLAND;

            s.biome[i] = (byte) b;
        }
        });
    }
}
