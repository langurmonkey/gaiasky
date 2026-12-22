/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import net.jafama.FastMath;

/**
 * Paints the finished planet into equirectangular color buffers. Layers: the satellite view,
 * the hypsometric elevation view, local relief, the
 * heightmap, the tectonic plates, crust age, temperature, precipitation, wind, ocean currents
 * and hydrology.
 */
public final class TectonicRender {

    /** Layers of the 2D map, in the reference's order. */
    public enum Layer {
        satellite, diffuse, water, elevation, relief, heightmap, plates, age,
        temperature, precipitation, wind, currents, hydrology
    }

    public static final Palette NATURAL = new Palette(
            Biomes.NATURAL,
            new double[][]{{0.00, 13, 30, 56}, {0.55, 15, 34, 63}, {0.80, 18, 42, 74},
                    {0.92, 26, 60, 96}, {0.975, 44, 92, 128}, {1.00, 84, 138, 168}},
            0xe2e9ef, 0x928a80, 0.38, 0x3068b0, 0x2c6cac, 0xd6d0bc);

    public static final Palette EARTH = new Palette(
            Biomes.EARTH,
            new double[][]{{0.00, 8, 22, 42}, {0.55, 10, 27, 50}, {0.80, 14, 36, 62},
                    {0.92, 22, 54, 86}, {0.975, 40, 84, 116}, {1.00, 72, 124, 152}},
            0xdfe7ec, 0x7f7669, 0.45, 0x2c5f8c, 0x24506f, 0xded9c8);

    public static final Palette FANTASY = new Palette(
            Biomes.FANTASY,
            new double[][]{{0.00, 12, 42, 68}, {0.55, 16, 54, 84}, {0.80, 22, 74, 108},
                    {0.92, 36, 108, 146}, {0.975, 66, 156, 182}, {1.00, 110, 200, 208}},
            0xcfe9f7, 0x7e7489, 0.20, 0x35a3d2, 0x35a3d2, 0xe9d8cf);

    private static final double[][] RAMP_OCEAN = {
            {0.00, 11, 25, 48}, {0.32, 16, 40, 72}, {0.58, 22, 54, 92},
            {0.80, 30, 70, 110}, {0.91, 42, 88, 128}, {0.97, 62, 112, 148}, {1.00, 92, 143, 172},
    };

    private static final double[][] RAMP_LAND_HYPSO = {
            {0.00, 66, 112, 74}, {0.12, 104, 144, 80}, {0.26, 150, 160, 92},
            {0.42, 176, 156, 100}, {0.58, 160, 128, 88}, {0.74, 140, 114, 100},
            {0.88, 178, 172, 170}, {1.00, 248, 248, 250},
    };

    private static final double[][] RAMP_TEMP = {
            {0.00, 60, 48, 140}, {0.22, 74, 122, 196}, {0.42, 118, 190, 190},
            {0.56, 226, 224, 148}, {0.74, 232, 146, 72}, {1.00, 168, 38, 38},
    };

    private static final double[][] RAMP_PRECIP = {
            {0.00, 208, 178, 120}, {0.22, 196, 198, 132}, {0.48, 118, 180, 140},
            {0.74, 56, 138, 162}, {1.00, 22, 74, 156},
    };

    private static final double[][] RAMP_AGE = {
            {0.00, 226, 66, 40}, {0.22, 226, 148, 58}, {0.50, 186, 176, 112},
            {0.75, 118, 140, 156}, {1.00, 74, 92, 128},
    };

    private static final double[][] RAMP_SPEED = {
            {0.00, 24, 34, 62}, {0.45, 62, 122, 166}, {1.00, 242, 242, 206},
    };

    private static final double[][] RAMP_DISCH = {
            {0.00, 32, 34, 38}, {0.35, 54, 84, 132}, {1.00, 124, 202, 255},
    };

    /** 24 distinct plate colours, indexed by plate id. */
    private static final int[] PLATE_COLORS = {
            0xc1584f, 0x4f79c1, 0x57a86a, 0xc1a04f, 0x8f5ec1, 0x4fb0b8,
            0xc15792, 0x84b04f, 0x5b68c1, 0xc17a4f, 0x4f95c1, 0xa9bb52,
            0xc14f68, 0x4fb85e, 0x8358c1, 0xbdb84f, 0x5057c1, 0x68c155,
            0xc1547f, 0x57bda0, 0xa04fc1, 0xc1834f, 0x4fa8bd, 0x96bd58,
    };

    private TectonicRender() {
    }

    /** One complete colour scheme: one colour per biome plus the non-biome surfaces. */
    public static final class Palette {
        final int[] biome = new int[Biomes.COUNT];
        final double[][] ocean;
        final int[] seaIce, rock, river, lake, salt;
        final double rockMix;

        Palette(int[] biomes, double[][] ocean, int seaIce, int rock, double rockMix,
                int river, int lake, int salt) {
            System.arraycopy(biomes, 0, biome, 0, Biomes.COUNT);
            this.ocean = ocean;
            this.seaIce = rgb(seaIce);
            this.rock = rgb(rock);
            this.rockMix = rockMix;
            this.river = rgb(river);
            this.lake = rgb(lake);
            this.salt = rgb(salt);
        }

        static int[] rgb(int hex) {
            return new int[]{(hex >> 16) & 0xFF, (hex >> 8) & 0xFF, hex & 0xFF};
        }
    }

    /* =====================================================================
     *  Relief shading, ramps and the wide blur
     * ===================================================================== */

    /** Hillshade from the elevation gradient, light from the north-west. */
    static double shadeAt(PlanetState pl, int x, int y, double vScale) {
        int W = pl.W, H = pl.H;
        double gridK = W / 512.0;
        double e = pl.elev[y * W + (x + 1 < W ? x + 1 : 0)];
        double w = pl.elev[y * W + (x > 0 ? x - 1 : W - 1)];
        double so = pl.elev[(y + 1 < H ? y + 1 : H - 1) * W + x];
        double no = pl.elev[(y > 0 ? y - 1 : 0) * W + x];
        double gx = (e - w) * vScale, gy = (so - no) * vScale;
        double shade = 1 + (-gx - gy) * 0.00052 * gridK;
        return shade < 0.66 ? 0.66 : (shade > 1.36 ? 1.36 : shade);
    }

    private static void rampColor(double[][] stops, double t, double[] out) {
        t = Noise.clamp(t, 0, 1);
        for (int k = 0; k < stops.length - 1; k++) {
            if (t <= stops[k + 1][0]) {
                double[] a = stops[k], b = stops[k + 1];
                double u = (t - a[0]) / FastMath.max(1e-9, b[0] - a[0]);
                out[0] = a[1] + (b[1] - a[1]) * u;
                out[1] = a[2] + (b[2] - a[2]) * u;
                out[2] = a[3] + (b[3] - a[3]) * u;
                return;
            }
        }
        double[] l = stops[stops.length - 1];
        out[0] = l[1];
        out[1] = l[2];
        out[2] = l[3];
    }

    /** Wide separable box blur, wrapping in longitude and clamping in latitude. */
    static void blurWide(PlanetState pl, float[] src, float[] dst, int radius) {
        int W = pl.W, H = pl.H;
        float[] tmp = new float[W * H];
        double inv = 1.0 / (2 * radius + 1);
        for (int y = 0; y < H; y++) {
            int row = y * W;
            double sum = 0;
            for (int k = -radius; k <= radius; k++) sum += src[row + wrapX(k, W)];
            for (int x = 0; x < W; x++) {
                tmp[row + x] = (float) (sum * inv);
                sum -= src[row + wrapX(x - radius, W)];
                sum += src[row + wrapX(x + radius + 1, W)];
            }
        }
        for (int x = 0; x < W; x++) {
            double sum = 0;
            for (int k = -radius; k <= radius; k++) sum += tmp[clampY(k, H) * W + x];
            for (int y = 0; y < H; y++) {
                dst[y * W + x] = (float) (sum * inv);
                sum -= tmp[clampY(y - radius, H) * W + x];
                sum += tmp[clampY(y + radius + 1, H) * W + x];
            }
        }
    }

    private static int clampY(int y, int H) {
        return y < 0 ? 0 : (y >= H ? H - 1 : y);
    }

    private static int wrapX(int x, int W) {
        int r = x % W;
        return r < 0 ? r + W : r;
    }

    /** The elevation range actually present on the planet: {min, max} in metres. */
    public static double[] elevationRange(PlanetState pl) {
        double mn = Double.MAX_VALUE, mx = -Double.MAX_VALUE;
        for (int i = 0; i < pl.N; i++) {
            double v = pl.elev[i];
            if (v < mn) mn = v;
            if (v > mx) mx = v;
        }
        return new double[]{mn, mx};
    }

    /* =====================================================================
     *  Dispatch
     * ===================================================================== */

    public static int[] render(PlanetState pl, Layer layer, Palette pal) {
        return switch (layer) {
            case satellite -> satellite(pl, pal);
            case diffuse -> diffuse(pl, pal);
            case water -> water(pl);
            case elevation -> elevation(pl);
            case relief -> relief(pl);
            case heightmap -> heightmap(pl);
            case plates -> plates(pl);
            case age -> age(pl);
            case temperature -> temperature(pl);
            case precipitation -> precipitation(pl);
            case wind -> wind(pl);
            case currents -> currents(pl);
            case hydrology -> hydrology(pl);
        };
    }

    /* =====================================================================
     *  Layers
     * ===================================================================== */

    /** The satellite view, as an RGB buffer of W * H pixels (0xRRGGBB). */
    public static int[] satellite(PlanetState pl, Palette pal) {
        int W = pl.W, H = pl.H, N = pl.N;
        double sea = pl.params.seaLevel;
        int[] out = new int[N];

        Par.range(H, (y0, y1) -> {
            double[] c = new double[3];
            for (int y = y0; y < y1; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                double elev = pl.elev[i];
                int rgb;
                if (elev < sea) {
                    /* nearly the whole range is spent on the top 1400 m of water */
                    double depth = sea - elev;
                    double t = 1 - FastMath.min(1, FastMath.pow(depth / 1400.0, 0.85));
                    rampColor(pal.ocean, t, c);
                    double sh = 0.94 + 0.06 * shadeAt(pl, x, y, 0.5);
                    rgb = pack(c[0] * sh, c[1] * sh, c[2] * sh);
                    if (pl.temp[i] < -10 + 4.5 * pl.climNoise[i]) {
                        rgb = pack(pal.seaIce[0], pal.seaIce[1], pal.seaIce[2]);
                    }
                } else {
                    int bc = pal.biome[pl.biome[i]];
                    int br = (bc >> 16) & 0xFF, bg = (bc >> 8) & 0xFF, bb = bc & 0xFF;
                    double sh = shadeAt(pl, x, y, 1.0);
                    /* steep ground shows bare rock through the vegetation */
                    double steep = FastMath.min(1, FastMath.max(0, (Math.abs(sh - 1) - 0.12) * 2.8));
                    double m = steep * pal.rockMix;
                    rgb = pack(
                            Noise.lerp(br, pal.rock[0], m) * sh,
                            Noise.lerp(bg, pal.rock[1], m) * sh,
                            Noise.lerp(bb, pal.rock[2], m) * sh);
                }
                out[i] = rgb;
            }
                    }
        });
        drawWater(pl, out, pal);
        return out;
    }

    /**
     * Plain albedo of the satellite view: the biome and sea-ramp colours with the relief
     * shading, the slope rock mix and the sea-ice term of {@link #satellite} left out, so the
     * texture can be lit again in the engine. Lakes, salt flats and rivers are still painted,
     * since they are colour rather than lighting.
     */
    public static int[] diffuse(PlanetState pl, Palette pal) {
        int W = pl.W, H = pl.H, N = pl.N;
        double sea = pl.params.seaLevel;
        int[] out = new int[N];

        Par.range(H, (y0, y1) -> {
            double[] c = new double[3];
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    int rgb;
                    if (pl.elev[i] < sea) {
                        double depth = sea - pl.elev[i];
                        double t = 1 - FastMath.min(1, FastMath.pow(depth / 1400.0, 0.85));
                        rampColor(pal.ocean, t, c);
                        rgb = pack(c[0], c[1], c[2]);
                    } else {
                        int bc = pal.biome[pl.biome[i]];
                        rgb = pack((bc >> 16) & 0xFF, (bc >> 8) & 0xFF, bc & 0xFF);
                    }
                    out[i] = rgb;
                }
            }
        });
        drawWater(pl, out, pal);
        return out;
    }

    /**
     * Specular mask: white wherever the surface is water, black everywhere else, so it can be
     * wired straight to the specular power of a planet material. Water is what the satellite
     * layer paints as water: the sea (elevation below sea level), lakes, and the river mask.
     * Dry basins, salt flats and ice sheets stay black.
     * <p>
     * The mask is binary on purpose: any grey in it would show up as water of varying shininess.
     */
    public static int[] water(PlanetState pl) {
        double sea = pl.params.seaLevel;
        int[] out = new int[pl.N];
        Par.range(pl.N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                boolean wet = pl.elev[i] < sea || pl.lake[i] == 1 || pl.river[i] != 0;
                out[i] = wet ? 0xFFFFFF : 0x000000;
            }
        });
        return out;
    }

    /** Hypsometric elevation view: bathymetry ramp at sea, tinted land ramp above. */
    public static int[] elevation(PlanetState pl) {
        int W = pl.W, H = pl.H, N = pl.N;
        double sea = pl.params.seaLevel;
        int[] out = new int[N];
        Par.range(H, (y0, y1) -> {
            double[] c = new double[3];
            for (int y = y0; y < y1; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                double elev = pl.elev[i];
                double sh;
                if (elev < sea) {
                    double depth = sea - elev;
                    rampColor(RAMP_OCEAN, 1 - FastMath.min(1, FastMath.pow(depth / 6200.0, 0.72)), c);
                    sh = shadeAt(pl, x, y, 1.1);
                } else {
                    rampColor(RAMP_LAND_HYPSO, FastMath.pow(Math.min(1, (elev - sea) / 5200.0), 0.62), c);
                    sh = shadeAt(pl, x, y, 1.0);
                }
                out[i] = pack(c[0] * sh, c[1] * sh, c[2] * sh);
            }
                    }
        });
        drawWater(pl, out, null);
        return out;
    }

    /**
     * Local relief: the ground minus a broadly smoothed copy of itself. Drops the continental
     * swell and keeps what erosion cut, so valleys read dark and ridges bright.
     */
    public static int[] relief(PlanetState pl) {
        int W = pl.W, H = pl.H, N = pl.N;
        double sea = pl.params.seaLevel;
        float[] flat = new float[N];
        for (int i = 0; i < N; i++) flat[i] = (float) (pl.elev[i] < sea ? sea : pl.elev[i]);
        float[] blur = new float[N];
        blurWide(pl, flat, blur, FastMath.max(3, FastMath.round(W / 110f)));

        int[] out = new int[N];
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                double elev = pl.elev[i];
                if (elev < sea) {
                    out[i] = pack(18, 22, 28);
                    continue;
                }
                double hp = elev - blur[i];
                double t = Noise.clamp(0.5 + hp / 340.0, 0, 1);
                double sh = shadeAt(pl, x, y, 1.35);
                double v = (40 + 200 * t) * sh;
                out[i] = pack(v > 255 ? 255 : v, v > 255 ? 255 : v, v > 255 ? 255 : v);
            }
                    }
        });
        drawWater(pl, out, null);
        return out;
    }

    /**
     * Heightmap: elevation normalised to the range present on this planet and packed as 16 bit
     * in the red (high byte) and green (low byte) channels, matching the in-engine heightmap
     * encoding. Blue is unused. The range is what the packed values map back to.
     */
    public static int[] heightmap(PlanetState pl) {
        double[] range = elevationRange(pl);
        double inv = 1 / FastMath.max(1, range[1] - range[0]);
        int[] out = new int[pl.N];
        Par.range(pl.N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                double t = (pl.elev[i] - range[0]) * inv;
                t = t < 0 ? 0 : t > 1 ? 1 : t;
                int v = (int) FastMath.round(t * 65535.0);
                out[i] = pack(v >> 8, v & 0xFF, 0);
            }
        });
        return out;
    }

    /** Water level of this planet in the normalised [0,1] range of {@link #heightmap}. */
    public static double waterLine(PlanetState pl) {
        double[] range = elevationRange(pl);
        double t = (pl.params.seaLevel - range[0]) / FastMath.max(1, range[1] - range[0]);
        return t < 0 ? 0 : t > 1 ? 1 : t;
    }

    /** Plate map: one colour per plate, boundaries in bright orange, red and yellow. */
    public static int[] plates(PlanetState pl) {
        int W = pl.W, H = pl.H, N = pl.N;
        double sea = pl.params.seaLevel;
        int[] out = new int[N];
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                boolean ocean = pl.elev[i] < sea;
                int pc = PLATE_COLORS[pl.plate[i] % PLATE_COLORS.length];
                double dim = ocean ? 0.62 : 1.0;
                double sh = 0.82 + 0.18 * shadeAt(pl, x, y, 1.2);
                double k = dim * sh;
                double r = ((pc >> 16) & 0xFF) * k, g = ((pc >> 8) & 0xFF) * k, b = (pc & 0xFF) * k;
                if (pl.bDist[i] == 0) {
                    if (pl.bType[i] == 1) {
                        r = 255; g = 132; b = 36;
                    } else if (pl.bType[i] == 2) {
                        r = 232; g = 40; b = 34;
                    } else {
                        r = 242; g = 224; b = 74;
                    }
                }
                out[i] = pack(r, g, b);
            }
                    }
        });
        return out;
    }

    /** Crust age: continental crust in neutral brown, ocean floor on a 0..200 Myr ramp. */
    public static int[] age(PlanetState pl) {
        int W = pl.W, H = pl.H, N = pl.N;
        int[] out = new int[N];
        Par.range(H, (y0, y1) -> {
            double[] c = new double[3];
            for (int y = y0; y < y1; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                double r, g, b;
                if (pl.crust[i] == TectonicLayout.CONTINENTAL) {
                    r = 118; g = 104; b = 92;
                } else {
                    rampColor(RAMP_AGE, FastMath.min(1, pl.age[i] / 200.0), c);
                    r = c[0]; g = c[1]; b = c[2];
                }
                double sh = 0.85 + 0.15 * shadeAt(pl, x, y, 1.6);
                out[i] = pack(r * sh, g * sh, b * sh);
            }
                    }
        });
        return out;
    }

    public static int[] temperature(PlanetState pl) {
        int W = pl.W, H = pl.H, N = pl.N;
        double sea = pl.params.seaLevel;
        int[] out = new int[N];
        Par.range(H, (y0, y1) -> {
            double[] c = new double[3];
            for (int y = y0; y < y1; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                rampColor(RAMP_TEMP, (pl.temp[i] + 28) / 58.0, c);
                double sh = pl.elev[i] < sea ? 1.0 : 0.9 + 0.1 * shadeAt(pl, x, y, 0.8);
                out[i] = pack(c[0] * sh, c[1] * sh, c[2] * sh);
            }
                    }
        });
        return out;
    }

    public static int[] precipitation(PlanetState pl) {
        int W = pl.W, H = pl.H, N = pl.N;
        double sea = pl.params.seaLevel;
        int[] out = new int[N];
        Par.range(H, (y0, y1) -> {
            double[] c = new double[3];
            for (int y = y0; y < y1; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                if (pl.elev[i] < sea) {
                    out[i] = pack(26, 34, 52);
                    continue;
                }
                rampColor(RAMP_PRECIP, FastMath.min(1, pl.precip[i] / 2600.0), c);
                double sh = 0.9 + 0.1 * shadeAt(pl, x, y, 0.8);
                out[i] = pack(c[0] * sh, c[1] * sh, c[2] * sh);
            }
                    }
        });
        return out;
    }

    public static int[] wind(PlanetState pl) {
        int W = pl.W, H = pl.H, N = pl.N;
        double sea = pl.params.seaLevel;
        int[] out = new int[N];
        Par.range(H, (y0, y1) -> {
            double[] c = new double[3];
            for (int y = y0; y < y1; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                double sp = FastMath.hypot(pl.windU[i], pl.windV[i]);
                rampColor(RAMP_SPEED, FastMath.min(1, sp / 11.0), c);
                double r = c[0], g = c[1], b = c[2];
                if (pl.elev[i] >= sea) {
                    double sh = shadeAt(pl, x, y, 1.0);
                    r = r * 0.55 + 70 * sh;
                    g = g * 0.55 + 62 * sh;
                    b = b * 0.55 + 52 * sh;
                }
                out[i] = pack(r, g, b);
            }
                    }
        });
        return out;
    }

    /** Surface temperature tinted brighter where the current is fast. */
    public static int[] currents(PlanetState pl) {
        int W = pl.W, H = pl.H, N = pl.N;
        double sea = pl.params.seaLevel;
        int[] out = new int[N];
        Par.range(H, (y0, y1) -> {
            double[] c = new double[3];
            for (int y = y0; y < y1; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                if (pl.elev[i] >= sea) {
                    out[i] = pack(48, 45, 42);
                    continue;
                }
                rampColor(RAMP_TEMP, (pl.sst[i] + 28) / 58.0, c);
                double ref = pl.curRef != 0 ? pl.curRef : 0.34;
                double sp = FastMath.min(1, FastMath.sqrt(Math.hypot(pl.curU[i], pl.curV[i]) / (ref * 2)));
                double k = 0.42 + 0.85 * sp;
                out[i] = pack(Math.min(255, c[0] * k), FastMath.min(255, c[1] * k), FastMath.min(255, c[2] * k));
            }
                    }
        });
        return out;
    }

    /** Drainage: discharge on a log ramp, with lakes in blue and dry basins in sand. */
    public static int[] hydrology(PlanetState pl) {
        int W = pl.W, H = pl.H, N = pl.N;
        double sea = pl.params.seaLevel;
        int[] out = new int[N];
        Par.range(H, (y0, y1) -> {
            double[] c = new double[3];
            for (int y = y0; y < y1; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                if (pl.elev[i] < sea) {
                    out[i] = pack(14, 22, 36);
                    continue;
                }
                rampColor(RAMP_DISCH, FastMath.log10(1 + pl.discharge[i]) / 2.9, c);
                double r = c[0], g = c[1], b = c[2];
                if (pl.lake[i] == 1) {
                    r = 58; g = 138; b = 218;
                } else if (pl.lake[i] == 2) {
                    r = 212; g = 206; b = 186;
                }
                out[i] = pack(r, g, b);
            }
                    }
        });
        return out;
    }

    /**
     * Lakes, salt flats and hairlines for the rivers, on the satellite, elevation and relief
     * layers. A null palette keeps the elevation and relief water colours fixed, so those
     * maps stay readable whatever satellite scheme is selected.
     */
    static void drawWater(PlanetState pl, int[] buf, Palette pal) {
        int N = pl.N;
        int[] lakeC = pal != null ? pal.lake : new int[]{44, 108, 172};
        int[] saltC = pal != null ? pal.salt : new int[]{214, 208, 188};
        int[] riverC = pal != null ? pal.river : new int[]{48, 104, 176};
        for (int i = 0; i < N; i++) {
            int bi = pl.biome[i];
            if (bi == Biomes.ICE_SHEET || bi == Biomes.SNOW) continue;    // no open water on ice
            int rgb = buf[i];
            if (pl.lake[i] == 1) {
                rgb = pack(lakeC[0], lakeC[1], lakeC[2]);
            } else if (pl.lake[i] == 2) {
                rgb = pack(saltC[0], saltC[1], saltC[2]);
            } else if (pl.river[i] != 0) {
                double s = FastMath.min(1, FastMath.log10(1 + pl.discharge[i]) / 3.0);
                double a = 0.35 + 0.5 * s;
                rgb = pack(
                        Noise.lerp((rgb >> 16) & 0xFF, riverC[0], a),
                        Noise.lerp((rgb >> 8) & 0xFF, riverC[1], a),
                        Noise.lerp(rgb & 0xFF, riverC[2], a));
            }
            buf[i] = rgb;
        }
    }

    private static int pack(double r, double g, double b) {
        return (channel(r) << 16) | (channel(g) << 8) | channel(b);
    }

    private static int channel(double v) {
        int i = (int) FastMath.round(v);
        return i < 0 ? 0 : (FastMath.min(i, 255));
    }
}
