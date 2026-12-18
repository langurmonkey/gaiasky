/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import net.jafama.FastMath;

/**
 * CPU implementation of the refinement pass that
 * takes the finished coarse planet to the output resolution, gives it the fractal detail the
 * tectonic grid could not hold, and hands it to the erosion pass.
 */
public final class TectonicRefine {

    private final int SW, SH;

    private TectonicRefine(PlanetState src) {
        this.SW = src.W;
        this.SH = src.H;
    }

    /** Bilinear sample of a field of the source planet, wrapping in longitude. */
    private double sampleBilinear(float[] arr, double fx, double fy) {
        if (fy < 0) fy = 0;
        else if (fy > SH - 1.001) fy = SH - 1.001;
        int x0 = (int) FastMath.floor(fx), y0 = (int) FastMath.floor(fy);
        double tx = fx - x0, ty = fy - y0;
        int x0w = wrapX(x0), x1w = wrapX(x0 + 1);
        int y1 = FastMath.min(SH - 1, y0 + 1);
        double a = arr[y0 * SW + x0w], b = arr[y0 * SW + x1w];
        double c = arr[y1 * SW + x0w], d = arr[y1 * SW + x1w];
        return Noise.lerp(Noise.lerp(a, b, tx), Noise.lerp(c, d, tx), ty);
    }

    private int wrapX(int x) {
        int r = x % SW;
        return r < 0 ? r + SW : r;
    }

    private void resampleFloat(float[] srcArr, int W, int H, float[] dstArr, boolean nearest) {
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                double fy = (y + 0.5) * SH / H - 0.5;
                for (int x = 0; x < W; x++) {
                    double fx = (x + 0.5) * SW / W - 0.5;
                    if (nearest) {
                        int yy = (int) Noise.clamp(Math.round(fy), 0, SH - 1);
                        int xx = (int) FastMath.round(fx) % SW;
                        if (xx < 0) xx += SW;
                        dstArr[y * W + x] = srcArr[yy * SW + xx];
                    } else {
                        dstArr[y * W + x] = (float) sampleBilinear(srcArr, fx, fy);
                    }
                }
            }
        });
    }

    private void resampleInt(int[] srcArr, int W, int H, int[] dstArr) {
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                double fy = (y + 0.5) * SH / H - 0.5;
                int yy = (int) Noise.clamp(Math.round(fy), 0, SH - 1);
                for (int x = 0; x < W; x++) {
                    double fx = (x + 0.5) * SW / W - 0.5;
                    int xx = (int) FastMath.round(fx) % SW;
                    if (xx < 0) xx += SW;
                    dstArr[y * W + x] = srcArr[yy * SW + xx];
                }
            }
        });
    }

    /** Adds the scales the tectonic grid was too coarse to represent. */
    private static void addFractalDetail(PlanetState pl, int coarseW) {
        int W = pl.W, H = pl.H, N = pl.N;
        double sea = pl.params.seaLevel;
        int seed = pl.seedNum + 8100;
        double detK = 0.35 + pl.params.detail / 100.0;
        double base = coarseW * 0.45;

        float[] relief = pl.tmpA;
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    double e = pl.elev[y * W + (x + 1 < W ? x + 1 : 0)];
                    double w = pl.elev[y * W + (x > 0 ? x - 1 : W - 1)];
                    double so = pl.elev[(y + 1 < H ? y + 1 : H - 1) * W + x];
                    double no = pl.elev[(y > 0 ? y - 1 : 0) * W + x];
                    relief[i] = (float) FastMath.hypot(e - w, so - no);
                }
            }
        });

        Par.range(H, (y0, y1) -> {
        for (int y = y0; y < y1; y++) {
        for (int x = 0; x < W; x++) {
            int i = y * W + x;
            double vx = pl.dir[3 * i], vy = pl.dir[3 * i + 1], vz = pl.dir[3 * i + 2];
            double h = pl.elev[i];
            boolean land = h >= sea;
            double r = relief[i];
            double rough = land ? r / (r + 380) : 0;

            double grainAmp = land
                    ? (46 + FastMath.min(240, r * 0.16)) * detK * (1 - 0.55 * rough)
                    : (12 + FastMath.min(110, r * 0.10)) * detK;

            double d = Noise.fbm3(vx * base, vy * base, vz * base, seed, 4, 2.13, 0.52) * grainAmp;

            if (land && rough > 0.02) {
                double rg1 = Noise.ridged3(vx * base * 0.22, vy * base * 0.22, vz * base * 0.22,
                        seed + 31, 5, 2.07, 0.55);
                double rg2 = Noise.ridged3(vx * base * 0.62, vy * base * 0.62, vz * base * 0.62,
                        seed + 53, 3, 2.20, 0.50);
                double crest = FastMath.pow(Math.max(0, rg1), 2.1) * 0.72
                        + FastMath.pow(Math.max(0, rg2), 2.4) * 0.28;
                d += (crest - 0.26) * (260 + FastMath.min(1400, r)) * detK * rough;
            }

            /* blocky staircase shores, turned into bays, headlands and islets */
            double dz = (h - sea) / 240.0;
            double coast = FastMath.exp(-dz * dz);
            if (coast > 0.01) {
                d += Noise.fbm3(vx * base * 1.8, vy * base * 1.8, vz * base * 1.8, seed + 77, 4, 2.2, 0.5)
                        * 135 * coast * detK;
            }
            pl.elev[i] = (float) Noise.clamp(h + d, TectonicParams.MIN_ELEV, TectonicParams.MAX_ELEV);
        }
        }
        });
    }

    /** Builds a fine-grained planet from a finished coarse one. */
    public static PlanetState refinePlanet(PlanetState src, int newW) {
        TectonicParams params = src.params.copyWithResolution(newW);
        PlanetState out = PlanetState.light(params);
        TectonicSim.buildGeometry(out);

        out.seedNum = src.seedNum;
        out.rng = new TectonicRng.StreamJava(src.seedNum ^ 0x9e3779b9);
        out.stepCount = src.stepCount;
        out.plates.addAll(src.plates);
        out.hotspotCount = src.hotspotCount;
        System.arraycopy(src.hotspotDir, 0, out.hotspotDir, 0, FastMath.min(src.hotspotDir.length, out.hotspotDir.length));
        System.arraycopy(src.hotspotStrength, 0, out.hotspotStrength, 0,
                         FastMath.min(src.hotspotStrength.length, out.hotspotStrength.length));
        out.stage = "complete";
        out.curRef = src.curRef;
        out.riftLog.addAll(src.riftLog);

        int W = out.W, H = out.H, N = out.N;
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                double vx = out.dir[3 * i], vy = out.dir[3 * i + 1], vz = out.dir[3 * i + 2];
                out.detailFineM[i] = (float) Noise.fbm3(vx * 26, vy * 26, vz * 26, out.seedNum + 4001, 3, 2.2, 0.5);
                out.climNoise[i] = (float) Noise.fbm3(vx * 2.1, vy * 2.1, vz * 2.1, out.seedNum + 5001, 4, 2.1, 0.55);
                out.src[i] = i;
                out.jitter[i] = TectonicRng.cell(i, 0, TectonicLayout.SALT_JITTER);
            }
        });

        TectonicRefine r = new TectonicRefine(src);
        r.resampleFloat(src.elev, W, H, out.elev, false);
        r.resampleFloat(src.age, W, H, out.age, false);
        r.resampleFloat(src.temp, W, H, out.temp, false);
        r.resampleFloat(src.sst, W, H, out.sst, false);
        r.resampleFloat(src.windU, W, H, out.windU, false);
        r.resampleFloat(src.windV, W, H, out.windV, false);
        r.resampleFloat(src.curU, W, H, out.curU, false);
        r.resampleFloat(src.curV, W, H, out.curV, false);
        r.resampleFloat(src.precip, W, H, out.precip, false);
        r.resampleFloat(src.bRate, W, H, out.bRate, false);
        r.resampleInt(src.crust, W, H, out.crust);
        r.resampleInt(src.plate, W, H, out.plate);
        r.resampleInt(src.bType, W, H, out.bType);
        r.resampleInt(src.bDist, W, H, out.bDist);

        /* keep the smooth surface so temperature can be corrected for the added detail */
        float[] smooth = out.elev.clone();
        addFractalDetail(out, src.W);
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                out.temp[i] = (float) (out.temp[i] - TectonicParams.LAPSE * (out.elev[i] - smooth[i]) / 1000.0);
            }
        });
        return out;
    }
}
