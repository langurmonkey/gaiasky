/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import net.jafama.FastMath;

/**
 * Grid shapes, material atlas indexing, flag packing and RNG salts of the tectonic planet
 * generator.
 */
public final class TectonicLayout {

    /** Crust codes, as in the reference. */
    public static final int VOID = 0, OCEANIC = 1, CONTINENTAL = 2;
    public static final int NO_PLATE = 255;
    public static final int MAX_PLATES = 24;

    /**
     * Salts for the per-cell hash RNG. One per call site that the reference consumes from
     * its single mulberry32 stream, so a value depends only on (cell, step, salt) and not
     * on visit order. Keep these values identical on the GPU side.
     */
    public static final int SALT_JITTER = 0x1001;
    public static final int SALT_SUBDUCT = 0x2001;
    public static final int SALT_GAP = 0x3001;
    public static final int SALT_ARC = 0x4001;
    public static final int SALT_ACCRETE = 0x5001;
    public static final int SALT_HOTSPOT = 0x6001;
    public static final int SALT_VOLCANO = 0x7001;

    /**
     * Flags word of a world cell, for the packed state image the GPU port will use instead
     * of the reference's separate byte arrays.
     */
    public static final int F_CRUST_SHIFT = 0, F_CRUST_MASK = 0x3;
    public static final int F_OVERLAP = 1 << 2;
    public static final int F_FRESH = 1 << 3;
    public static final int F_BTYPE_SHIFT = 4, F_BTYPE_MASK = 0x3;
    public static final int F_BSUB = 1 << 6;
    public static final int F_LOSE_CONT = 1 << 7;
    public static final int F_RIVER = 1 << 8;
    public static final int F_LAKE = 1 << 9;

    private static final double FOUR_OVER_PI = 4.0 / FastMath.PI;
    private static final double PI_OVER_FOUR = FastMath.PI / 4.0;

    /** Samples of atan on [0, 1] for the table-driven warp of {@link CubeMap#dirToMat}. */
    private static final int ATAN_SAMPLES = 4096;
    private static final double[] ATAN_LUT = new double[ATAN_SAMPLES + 1];

    static {
        for (int k = 0; k <= ATAN_SAMPLES; k++) ATAN_LUT[k] = FastMath.atan((double) k / ATAN_SAMPLES);
    }

    private TectonicLayout() {
    }

    /**
     * The equi-angular cube mapping of one face size, with the tables it needs: the atan
     * samples and the exact cell edges. Instances are immutable and cached per face size, so
     * a hot loop fetches one and calls {@link #dirToMat} on it directly.
     */
    public static final class CubeMap {
        final int face;
        /** The F + 1 cell edges in face coordinates: tan of the cell boundaries. */
        private final double[] edge;

        CubeMap(int face) {
            this.face = face;
            this.edge = new double[face + 1];
            for (int j = 0; j <= face; j++) {
                edge[j] = FastMath.tan((((double) j / face) * 2 - 1) * PI_OVER_FOUR);
            }
        }

        /**
         * Index of the cell a face coordinate falls in, the same value the reference gets
         * from {@code (int) ((atan(t) * 4 / pi + 1) * 0.5 * F)} with clamping. The warp is
         * computed from the atan table (accurate to a few parts in 1e9) and then checked
         * against the exact edges, so the index matches the reference except for a coordinate
         * that lands within rounding distance of an edge.
         */
        int cell(double t) {
            double a = t < 0 ? -t : t;
            double s = a * ATAN_SAMPLES;
            int k = (int) s;
            if (k >= ATAN_SAMPLES) k = ATAN_SAMPLES - 1;
            double ang = ATAN_LUT[k] + (ATAN_LUT[k + 1] - ATAN_LUT[k]) * (s - k);
            if (t < 0) ang = -ang;
            int g = (int) ((ang * FOUR_OVER_PI + 1) * 0.5 * face);
            if (g < 0) g = 0;
            else if (g >= face) g = face - 1;
            while (g > 0 && t < edge[g]) g--;
            while (g < face - 1 && t >= edge[g + 1]) g++;
            return g;
        }

        /** Maps a unit direction to a material cell, as {@link #dirToMat(int, double, double, double)}. */
        public int dirToMat(double x, double y, double z) {
            double ax = FastMath.abs(x), ay = FastMath.abs(y), az = FastMath.abs(z);
            int f;
            double u, v, m;
            if (ax >= ay && ax >= az) {
                m = ax;
                if (x > 0) {
                    f = 0;
                    u = -z / m;
                    v = y / m;
                } else {
                    f = 1;
                    u = z / m;
                    v = y / m;
                }
            } else if (ay >= az) {
                m = ay;
                if (y > 0) {
                    f = 2;
                    u = x / m;
                    v = -z / m;
                } else {
                    f = 3;
                    u = x / m;
                    v = z / m;
                }
            } else {
                m = az;
                if (z > 0) {
                    f = 4;
                    u = x / m;
                    v = y / m;
                } else {
                    f = 5;
                    u = -x / m;
                    v = y / m;
                }
            }
            return (f * face + cell(v)) * face + cell(u);
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<Integer, CubeMap> CUBE_MAPS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** The cube mapping of a face size, built once and shared. */
    public static CubeMap cubeMap(int materialFace) {
        CubeMap cm = CUBE_MAPS.get(materialFace);
        return cm != null ? cm : CUBE_MAPS.computeIfAbsent(materialFace, CubeMap::new);
    }

    public static int width(int resolution) {
        return resolution;
    }

    public static int height(int resolution) {
        return resolution >> 1;
    }

    /** Side of one face of a plate's cubed-sphere material frame. */
    public static int materialFace(int resolution) {
        return FastMath.max(16, FastMath.round(resolution / 3.2f));
    }

    /** Cells in one cubed-sphere material frame (six faces). */
    public static int materialCells(int face) {
        return 6 * face * face;
    }

    /** Index of a directed pair in a flat MAX_PLATES x MAX_PLATES matrix. */
    public static int pairSlot(int a, int b) {
        return a * MAX_PLATES + b;
    }

    /** Index of a material cell in the flat per-plate array. */
    public static int materialIndex(int plate, int materialCell, int materialCells) {
        return plate * materialCells + materialCell;
    }

    /** Layer of a plate's face in the 2D array atlas: layer = plate * 6 + face. */
    public static int atlasLayer(int plate, int face) {
        return plate * 6 + face;
    }

    /**
     * Maps a unit direction to a cell of a plate's cubed-sphere material frame.
     * Faces: 0:+X 1:-X 2:+Y 3:-Y 4:+Z 5:-Z, equi-angular warp on the face coordinates.
     * <p>
     * Convenience for callers outside a hot loop: it looks the tables up every call, so
     * loops should hold on to a {@link CubeMap} instead.
     */
    public static int dirToMat(int materialFace, double x, double y, double z) {
        return cubeMap(materialFace).dirToMat(x, y, z);
    }

    /**
     * Direction of a cell of a plate's cubed-sphere material frame, the exact inverse of
     * {@link #dirToMat(int, double, double, double)} at cell centres.
     */
    public static void cellToDir(int materialFace, int m, double[] out) {
        int FF = materialFace * materialFace;
        int face = m / FF;
        int rem = m - face * FF;
        int iv = rem / materialFace, iu = rem - iv * materialFace;
        double u = FastMath.tan((((iu + 0.5) / materialFace) * 2 - 1) * PI_OVER_FOUR);
        double v = FastMath.tan((((iv + 0.5) / materialFace) * 2 - 1) * PI_OVER_FOUR);
        double x, y, z;
        switch (face) {
            case 0 -> { x = 1; y = v; z = -u; }
            case 1 -> { x = -1; y = v; z = u; }
            case 2 -> { x = u; y = 1; z = -v; }
            case 3 -> { x = u; y = -1; z = v; }
            case 4 -> { x = u; y = v; z = 1; }
            default -> { x = -u; y = v; z = -1; }
        }
        double len = FastMath.sqrt(x * x + y * y + z * z);
        out[0] = x / len;
        out[1] = y / len;
        out[2] = z / len;
    }

    /** Packs the per-cell state flags of the layout plan into one word. */
    public static int flags(int crust, boolean overlap, boolean fresh, int boundaryType,
                            boolean boundarySubducts, boolean loseContinental,
                            boolean river, boolean lake) {
        int f = (crust & F_CRUST_MASK) << F_CRUST_SHIFT;
        if (overlap) f |= F_OVERLAP;
        if (fresh) f |= F_FRESH;
        f |= (boundaryType & F_BTYPE_MASK) << F_BTYPE_SHIFT;
        if (boundarySubducts) f |= F_BSUB;
        if (loseContinental) f |= F_LOSE_CONT;
        if (river) f |= F_RIVER;
        if (lake) f |= F_LAKE;
        return f;
    }
}
