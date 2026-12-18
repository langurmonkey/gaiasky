/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import net.jafama.FastMath;

import java.util.Arrays;

/**
 * CPU implementation of the climate simulation following the climate model.
 * <p>
 * Temperature from latitude and altitude, banded winds bent by a noise streamfunction (eddy
 * curls) and blocked by terrain, wind-driven ocean gyres from a Stommel streamfunction solved
 * by SOR, heat carried along the currents and the wind, and rainfall with orographic rain
 * shadow and a land evaporation feedback. RNG is not used at all in this model.
 * <p>
 * Every sweep runs in parallel, including the gyre solver, whose sweep is run red-black:
 * a cell of one color never reads another cell of the same color, so both halves are
 * embarrassingly parallel with a barrier between them. That is a different iteration from
 * the reference's in-place Gauss-Seidel, so the field lands a few percent away from where the
 * reference leaves it after the same number of sweeps; the aggregate climate is unaffected.
 */
public final class ClimateSim {

    private static final double LAPSE = TectonicParams.LAPSE;

    /** Annual-mean temperature by |latitude|, matched to Earth's observed profile. */
    private static final double[][] TEMP_PROFILE = {
            {0, 26.5}, {10, 26.5}, {20, 25.0}, {30, 21.0}, {40, 14.5},
            {50, 7.5}, {60, 0.0}, {70, -9.0}, {80, -19.0}, {90, -25.0},
    };

    /** Zonal wind: {|lat|, u, v}. Easterly trades, westerly mid-latitudes, polar easterlies. */
    private static final double[][] WIND_PROFILE = {
            {0, -2.0, 0.0},
            {12, -7.8, -2.8},
            {28, -1.0, 0.4},
            {45, 9.0, 2.2},
            {62, 4.5, 0.4},
            {78, -3.2, -1.1},
            {90, -1.2, 0.0},
    };

    private final PlanetState s;
    private final int W, H, N;
    private final double sea;

    /** Ocean mask, reused by the current solver. */
    private final byte[] ocean;

    public ClimateSim(PlanetState s) {
        this.s = s;
        this.W = s.W;
        this.H = s.H;
        this.N = s.N;
        this.sea = s.params.seaLevel;
        this.ocean = new byte[N];
    }

    /* =====================================================================
     *  Helpers
     * ===================================================================== */

    private int wrapX(int x) {
        int r = x % W;
        return r < 0 ? r + W : r;
    }

    /** True latitude nudged by the large-scale climate noise, so belts are not stripes. */
    double effectiveLatDeg(int i, int y) {
        return s.latRad[y] * 180.0 / FastMath.PI + 11.0 * s.climNoise[i];
    }

    static double tempForLatDeg(double latDeg) {
        double a = FastMath.abs(latDeg);
        if (a > 90) a = 90;
        for (int k = 0; k < TEMP_PROFILE.length - 1; k++) {
            if (a >= TEMP_PROFILE[k][0] && a <= TEMP_PROFILE[k + 1][0]) {
                double t = (a - TEMP_PROFILE[k][0]) / (TEMP_PROFILE[k + 1][0] - TEMP_PROFILE[k][0]);
                return Noise.lerp(TEMP_PROFILE[k][1], TEMP_PROFILE[k + 1][1], Noise.smoothstep(t));
            }
        }
        return TEMP_PROFILE[TEMP_PROFILE.length - 1][1];
    }

    /** Radiative equilibrium temperature a cell would have with no transport at all. */
    double radiativeTemp(int i, int y) {
        return tempForLatDeg(effectiveLatDeg(i, y)) + s.params.tempOffset + 1.7 * s.climNoise[i];
    }

    /**
     * Banded zonal circulation. Beyond 90 degrees of warped latitude no band is defined and
     * the reference returns zero; that is reproduced here on purpose.
     */
    static void zonalWindProfile(double latDeg, double[] out) {
        double a = FastMath.abs(latDeg);
        double u = 0, v = 0;
        for (int k = 0; k < WIND_PROFILE.length - 1; k++) {
            if (a >= WIND_PROFILE[k][0] && a <= WIND_PROFILE[k + 1][0]) {
                double t = Noise.smoothstep((a - WIND_PROFILE[k][0]) / (WIND_PROFILE[k + 1][0] - WIND_PROFILE[k][0]));
                u = Noise.lerp(WIND_PROFILE[k][1], WIND_PROFILE[k + 1][1], t);
                v = Noise.lerp(WIND_PROFILE[k][2], WIND_PROFILE[k + 1][2], t);
                break;
            }
        }
        if (latDeg < 0) v = -v;
        out[0] = u;
        out[1] = v;
    }

    /** Bilinear sample with wrapping in longitude and clamping in latitude. */
    double sampleBilinear(float[] arr, double fx, double fy) {
        if (fy < 0) fy = 0;
        else if (fy > H - 1.001) fy = H - 1.001;
        int x0 = (int) FastMath.floor(fx), y0 = (int) FastMath.floor(fy);
        double tx = fx - x0, ty = fy - y0;
        int x0w = wrapX(x0), x1w = wrapX(x0 + 1);
        int y1 = FastMath.min(H - 1, y0 + 1);
        double a = arr[y0 * W + x0w], b = arr[y0 * W + x1w];
        double c = arr[y1 * W + x0w], d = arr[y1 * W + x1w];
        return Noise.lerp(Noise.lerp(a, b, tx), Noise.lerp(c, d, tx), ty);
    }

    /** 3x3 box blur with wrapping in longitude. */
    void boxBlurWrap(float[] src, float[] dst, double strength) {
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    double sum = 0;
                    int cnt = 0;
                    for (int dy = -1; dy <= 1; dy++) {
                        int yy = y + dy;
                        if (yy < 0 || yy >= H) continue;
                        for (int dx = -1; dx <= 1; dx++) {
                            sum += src[yy * W + wrapX(x + dx)];
                            cnt++;
                        }
                    }
                    dst[i] = (float) Noise.lerp(src[i], sum / cnt, strength);
                }
            }
        });
    }

    /* =====================================================================
     *  5.1 baseline temperature
     * ===================================================================== */

    public void computeBaseTemperature() {
        final double off = s.params.tempOffset;
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    double base = tempForLatDeg(effectiveLatDeg(i, y)) + off + 1.7 * s.climNoise[i];
                    s.sst[i] = (float) base;
                    double t = base;
                    if (s.elev[i] >= sea) t -= LAPSE * (s.elev[i] - sea) / 1000.0;
                    s.temp[i] = (float) t;
                }
            }
        });
    }

    /* =====================================================================
     *  5.2 wind
     * ===================================================================== */

    public void computeWind() {
        final double k = s.params.windStrength / 100.0;

        /* base bands, evaluated at the warped latitude so the jets meander */
        Par.range(H, (y0, y1) -> {
            final double[] uv = new double[2];
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    zonalWindProfile(effectiveLatDeg(i, y), uv);
                    s.windU[i] = (float) (uv[0] * k);
                    s.windV[i] = (float) (uv[1] * k);
                }
            }
        });

        /* eddies from the curl of a noise streamfunction: circulates with no sources */
        final float[] psiN = s.tmpC;
        final int eseed = s.seedNum + 9100;
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                double vx = s.dir[3 * i], vy = s.dir[3 * i + 1], vz = s.dir[3 * i + 2];
                psiN[i] = (float) (Noise.fbm3(vx * 3.4, vy * 3.4, vz * 3.4, eseed, 4, 2.1, 0.55)
                        + 0.55 * Noise.fbm3(vx * 8.5, vy * 8.5, vz * 8.5, eseed + 77, 3, 2.1, 0.5));
            }
        });
        final float[] eU = s.tmpA, eV = s.tmpB;
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                double cl = FastMath.max(0.2, s.cosLat[y]);
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    int iE = y * W + wrapX(x + 1), iW = y * W + wrapX(x - 1);
                    int iN = FastMath.max(0, y - 1) * W + x, iS = FastMath.min(H - 1, y + 1) * W + x;
                    eU[i] = (float) (-(psiN[iN] - psiN[iS]) * 0.5);
                    eV[i] = (float) ((psiN[iE] - psiN[iW]) / (2 * cl));
                }
            }
        });
        /* The eddy amplitude is the RMS of the field, summed in row order on this thread so
           the result does not depend on the chunking. */
        double rms = 0;
        for (int y = 0; y < H; y++) {
            double cl = FastMath.max(0.2, s.cosLat[y]);
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                int iE = y * W + wrapX(x + 1), iW = y * W + wrapX(x - 1);
                int iN = FastMath.max(0, y - 1) * W + x, iS = FastMath.min(H - 1, y + 1) * W + x;
                double u = -(psiN[iN] - psiN[iS]) * 0.5;
                double v = (psiN[iE] - psiN[iW]) / (2 * cl);
                rms += u * u + v * v;
            }
        }
        rms = FastMath.sqrt(rms / N);
        if (rms == 0) rms = 1;
        final double eddyStrength = 4.6 * k / rms;
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                int row = y * W;
                for (int x = 0; x < W; x++) {
                    int i = row + x;
                    s.windU[i] = (float) (s.windU[i] + eU[i] * eddyStrength);
                    s.windV[i] = (float) (s.windV[i] + eV[i] * eddyStrength);
                }
            }
        });

        /* terrain interaction: air cannot climb a wall, it runs along the range */
        final float[] HU = s.tmpA, HV = s.tmpB;
        for (int pass = 0; pass < 10; pass++) {
            Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    double h = FastMath.max(0, s.elev[i] - sea);
                    double u = s.windU[i], v = s.windV[i];
                    if (h > 250) {
                        double e = FastMath.max(0, s.elev[y * W + wrapX(x + 1)] - sea);
                        double w = FastMath.max(0, s.elev[y * W + wrapX(x - 1)] - sea);
                        double so = FastMath.max(0, s.elev[Math.min(H - 1, y + 1) * W + x] - sea);
                        double no = FastMath.max(0, s.elev[Math.max(0, y - 1) * W + x] - sea);
                        double gx = (e - w) * 0.5, gy = (no - so) * 0.5;
                        double gm = FastMath.hypot(gx, gy);
                        if (gm > 1) {
                            gx /= gm;
                            gy /= gm;
                            double up = u * gx + v * gy;
                            if (up > 0) {
                                double block = FastMath.min(1, (h - 250) / 1700.0) * FastMath.min(1, gm / 130.0);
                                double tx = -gy, ty = gx;
                                if (u * tx + v * ty < 0) {
                                    tx = -tx;
                                    ty = -ty;
                                }
                                double mag = FastMath.hypot(u, v);
                                u = Noise.lerp(u, tx * mag, 0.6 * block) - gx * up * 0.45 * block;
                                v = Noise.lerp(v, ty * mag, 0.6 * block) - gy * up * 0.45 * block;
                            }
                        }
                        double slow = 1 - 0.42 * FastMath.min(1, (h - 250) / 2500.0);
                        u *= slow;
                        v *= slow;
                    }
                    HU[i] = (float) u;
                    HV[i] = (float) v;
                }
            }
            });
            boxBlurWrap(HU, s.windU, 1);
            boxBlurWrap(HV, s.windV, 1);
        }
    }

    /* =====================================================================
     *  5.3 ocean currents (Stommel streamfunction, SOR)
     * ===================================================================== */

    public void computeCurrents(int iterations) {
        final float[] curl = s.tmpC;
        final float[] psi = s.psi;
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) ocean[i] = (byte) (s.elev[i] < sea ? 1 : 0);
        });

        /* wind stress ~ |U| * U */
        final float[] tauX = s.tmpA, tauY = s.tmpB;
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                double sp = FastMath.hypot(s.windU[i], s.windV[i]);
                tauX[i] = (float) (s.windU[i] * sp);
                tauY[i] = (float) (s.windV[i] * sp);
            }
        });

        /* curl of the stress: what spins the gyres up */
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                double cl = FastMath.max(0.15, s.cosLat[y]);
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    int iE = y * W + wrapX(x + 1), iW = y * W + wrapX(x - 1);
                    int iN = FastMath.max(0, y - 1) * W + x, iS = FastMath.min(H - 1, y + 1) * W + x;
                    curl[i] = (float) ((tauY[iE] - tauY[iW]) / (2 * cl) - (tauX[iN] - tauX[iS]) / 2);
                }
            }
        });

        final double R = 3.0 * (W / 512.0);
        final double BETA0 = 1.0;
        final double omega = 1.72;
        Arrays.fill(psi, 0f);

        /* Row constants, hoisted out of the innermost loop. */
        final double[] clRow = new double[H];
        final double[] aRow = new double[H];
        final double[] betaRow = new double[H];
        final double[] denomRow = new double[H];
        for (int y = 1; y < H - 1; y++) {
            final double cl = FastMath.max(0.15, s.cosLat[y]);
            clRow[y] = cl;
            aRow[y] = 1 / (cl * cl);
            betaRow[y] = BETA0 * cl;
            denomRow[y] = R * (2 * aRow[y] + 2);
        }

        /* Red-black sweep: the cells of one colour only read the other colour, so each half
           runs in parallel with a barrier between the halves. This is a different iteration
           from the reference's in-place Gauss-Seidel (it is a Jacobi-like ordering, though
           relaxation makes it converge about as fast), so the field settles to the same
           place but the transients differ slightly: taking 520 + 380 sweeps of the reference
           leaves psi a few tenths of a percent away from its fixed point, and this leaves it
           a different few tenths away. Nothing downstream reads psi directly; it only feeds
           the current velocities, which are normalised by their 90th percentile. */
        Par.redBlack(W, H, iterations, (x, y, i, colour) -> {
            if (ocean[i] == 0) {
                psi[i] = 0;
                return;
            }
            /* The neighbour index without the modulo, and the ocean mask is not consulted
               for the neighbours: land and the pole rows keep psi at 0, so the masked value
               is psi itself. */
            final int rowW = i - x;
            final int last = rowW + W - 1;
            final int iW = (x > 0) ? i - 1 : last;
            final int iE = (x < W - 1) ? i + 1 : rowW;
            final double pE = psi[iE], pW = psi[iW];
            final double pN = psi[i - W], pS = psi[i + W];
            final double gs = (R * (aRow[y] * (pE + pW) + (pN + pS))
                    + betaRow[y] * (pE - pW) / (2 * clRow[y]) - curl[i]) / denomRow[y];
            psi[i] = (float) (psi[i] + omega * (gs - psi[i]));
        });

        /* velocities from the streamfunction: u = -dpsi/dy, v = dpsi/dx */
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                double cl = FastMath.max(0.15, s.cosLat[y]);
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    if (ocean[i] == 0) {
                        s.curU[i] = 0;
                        s.curV[i] = 0;
                        continue;
                    }
                    int iE = y * W + wrapX(x + 1), iW = y * W + wrapX(x - 1);
                    int iN = FastMath.max(0, y - 1) * W + x, iS = FastMath.min(H - 1, y + 1) * W + x;
                    double pE = ocean[iE] != 0 ? psi[iE] : 0, pW = ocean[iW] != 0 ? psi[iW] : 0;
                    double pN = ocean[iN] != 0 ? psi[iN] : 0, pS = ocean[iS] != 0 ? psi[iS] : 0;
                    double u = (pS - pN) * 0.5;
                    double v = (pE - pW) / (2 * cl);
                    s.curU[i] = (float) u;
                    s.curV[i] = (float) v;
                }
            }
        });

        /* normalise on the 90th percentile so one narrow jet cannot squash the rest */
        double[] speeds = new double[N / 7 + 2];
        int ns = 0;
        for (int i = 0; i < N; i += 7) {
            if (ocean[i] == 0) continue;
            speeds[ns++] = FastMath.hypot(s.curU[i], s.curV[i]);
        }
        speeds = Arrays.copyOf(speeds, ns);
        Arrays.sort(speeds);
        double p90 = ns > 0 ? speeds[(int) FastMath.floor(ns * 0.90)] : 1;
        final double scale = (0.34 * (s.params.currentStrength / 100.0)) / FastMath.max(1e-9, p90);
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                double u = s.curU[i] * scale, v = s.curV[i] * scale;
                double sp = FastMath.hypot(u, v);
                if (sp > 2.4) {
                    u *= 2.4 / sp;
                    v *= 2.4 / sp;
                }
                s.curU[i] = (float) u;
                s.curV[i] = (float) v;
            }
        });
        s.curRef = 0.34 * (s.params.currentStrength / 100.0);
    }

    /* =====================================================================
     *  5.4 heat transport
     * ===================================================================== */

    public void advectSST(int iters) {
        final float[] S = s.tmpA;
        final double ADV = 7.5;
        for (int it = 0; it < iters; it++) {
            Par.range(H, (y0, y1) -> {
                for (int y = y0; y < y1; y++) {
                    double cl = FastMath.max(0.15, s.cosLat[y]);
                    for (int x = 0; x < W; x++) {
                        int i = y * W + x;
                        if (s.elev[i] >= sea) {
                            S[i] = s.sst[i];
                            continue;
                        }
                        double sx = x - s.curU[i] * ADV / cl;
                        double sy = y + s.curV[i] * ADV;
                        double up = sampleBilinear(s.sst, sx, sy);
                        S[i] = (float) Noise.lerp(up, radiativeTemp(i, y), 0.055);
                    }
                }
            });
            System.arraycopy(S, 0, s.sst, 0, N);
        }
    }

    public void advectAir(int iters) {
        final float[] A = s.tmpA;
        final double ADV = 0.45;
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    s.temp[i] = (float) (s.elev[i] < sea ? s.sst[i] : radiativeTemp(i, y));
                }
            }
        });
        for (int it = 0; it < iters; it++) {
            Par.range(H, (y0, y1) -> {
                for (int y = y0; y < y1; y++) {
                    double cl = FastMath.max(0.15, s.cosLat[y]);
                    for (int x = 0; x < W; x++) {
                        int i = y * W + x;
                        double sx = x - s.windU[i] * ADV / cl;
                        double sy = y + s.windV[i] * ADV;
                        double up = sampleBilinear(s.temp, sx, sy);
                        if (s.elev[i] < sea) {
                            A[i] = (float) Noise.lerp(up, s.sst[i], 0.55);
                        } else {
                            A[i] = (float) Noise.lerp(up, radiativeTemp(i, y), 0.16);
                        }
                    }
                }
            });
            System.arraycopy(A, 0, s.temp, 0, N);
        }
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    if (s.elev[i] >= sea) s.temp[i] = (float) (s.temp[i] - LAPSE * (s.elev[i] - sea) / 1000.0);
                }
            }
        });
    }

    /** Runs the ocean and the atmosphere back and forth until they agree. */
    public void coupleTemperature(int rounds) {
        for (int r = 0; r < rounds; r++) {
            advectSST(12);
            advectAir(14);
        }
    }

    /* =====================================================================
     *  5.5 rainfall
     * ===================================================================== */

    public void computeMoisture(int iters) {
        final double moistK = s.params.moisture / 50.0;
        final double advScale = 2.5;
        final float[] q = s.tmpA, qNew = s.tmpB, accum = s.tmpC;
        Arrays.fill(q, 0f);
        Arrays.fill(accum, 0f);

        for (int it = 0; it < iters; it++) {
            final int itNow = it;
            Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                double cl = FastMath.max(0.15, s.cosLat[y]);
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;

                    /* rain-belt strength at the warped latitude */
                    double aLat = FastMath.abs(effectiveLatDeg(i, y));
                    double belt;
                    if (aLat < 9) belt = 1.85;
                    else if (aLat < 31) belt = Noise.lerp(1.7, 0.34, Noise.smoothstep((aLat - 9) / 22));
                    else if (aLat < 57) belt = Noise.lerp(0.34, 1.3, Noise.smoothstep((aLat - 31) / 26));
                    else belt = Noise.lerp(1.3, 0.5, Noise.smoothstep((aLat - 57) / 33));

                    double sx = x - s.windU[i] * advScale / cl;
                    double sy = y + s.windV[i] * advScale;
                    double qi = sampleBilinear(q, sx, sy);
                    double T = s.temp[i];

                    if (s.elev[i] < sea) {
                        double warm = Noise.clamp((s.sst[i] + 4) / 30.0, 0.05, 1.15);
                        qi += (2.6 * warm * moistK) * (1 - qi / (15 * moistK + 0.01));
                        qi -= qi * 0.05 * belt;
                    } else {
                        double e = FastMath.max(0, s.elev[y * W + wrapX(x + 1)] - sea);
                        double w = FastMath.max(0, s.elev[y * W + wrapX(x - 1)] - sea);
                        double so = FastMath.max(0, s.elev[Math.min(H - 1, y + 1) * W + x] - sea);
                        double no = FastMath.max(0, s.elev[Math.max(0, y - 1) * W + x] - sea);
                        double gx = (e - w) * 0.5, gy = (no - so) * 0.5;
                        double upSlope = FastMath.max(0, (s.windU[i] * gx + s.windV[i] * gy) / 300.0);
                        double oro = FastMath.min(0.40, upSlope * 0.040);
                        double cap = (15 * moistK + 0.01) * Noise.clamp((T + 24) / 46.0, 0.03, 1);
                        /* rain rises sub-linearly with what the air carries, so nothing runs away */
                        double rain = FastMath.pow(qi, 0.58) * (0.055 * belt + oro);
                        if (qi > cap) rain += (qi - cap) * 0.10;
                        rain = FastMath.min(rain, qi);
                        qi -= rain;
                        accum[i] += (float) rain;

                        /* land makes its own weather: soil and vegetation give water back */
                        double warmth = Noise.clamp((T + 8) / 32.0, 0, 1);
                        double soil = accum[i] / (itNow + 1);
                        double wet = soil / (soil + 0.45);
                        qi += rain * 0.42
                                + 1.10 * moistK * wet * warmth
                                + 0.55 * moistK * warmth;
                    }
                    qNew[i] = (float) Noise.clamp(qi, 0, 45);
                }
            }
            });
            boxBlurWrap(qNew, q, 0.55);
        }

        final double scale = 3400.0 / iters;
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                s.precip[i] = (float) (s.elev[i] < sea ? 700 * moistK : FastMath.min(5000, accum[i] * scale));
            }
        });
        boxBlurWrap(s.precip, s.tmpB, 0.65);
        System.arraycopy(s.tmpB, 0, s.precip, 0, N);
    }

    /** Runs the climate pipeline in the same order as {@code CLIMATE_STAGES} of the reference. */
    public void runAll() {
        computeBaseTemperature();
        computeWind();
        computeCurrents(520);
        coupleTemperature(3);
        computeWind();
        computeCurrents(380);
        coupleTemperature(2);
        computeMoisture(46);
        s.stage = "climate";
    }
}
