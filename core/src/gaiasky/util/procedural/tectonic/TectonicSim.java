/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import gaiasky.util.math.QuaternionDouble;
import net.jafama.FastMath;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * CPU implementation of tectonic plate simulation: planet state, generation, and the tectonic
 * loop with its erosion passes.
 */
public final class TectonicSim {

    private static final int[] NB8X = {1, -1, 0, 0, 1, 1, -1, -1};
    private static final int[] NB8Y = {0, 0, 1, -1, 1, -1, 1, -1};

    private static final double INV_PI = 1.0 / FastMath.PI;
    private static final double INV_2PI = 1.0 / (2.0 * FastMath.PI);

    public final PlanetState s;

    private final IntList consumeList = new IntList(4096);
    private final int[] nbBuf = new int[12];
    private final double[] vA = new double[3];
    private final double[] vB = new double[3];
    private final double[] mnD = new double[3];
    private final double[] mnT1 = new double[3];
    private final double[] mnT2 = new double[3];

    public TectonicSim(TectonicParams params) {
        this.s = new PlanetState(params);
        buildGeometry(s);
    }

    public TectonicSim(TectonicParams params, int resolution) {
        params.resolution = resolution;
        this.s = new PlanetState(params);
        buildGeometry(s);
    }

    /* =====================================================================
     *  Geometry
     * ===================================================================== */

    /** Fills the static per-cell geometry of any planet state (coarse or refined). */
    static void buildGeometry(PlanetState s) {
        int W = s.W, H = s.H, M = s.M;
        double[] d = new double[3];
        if (!s.light) {
            for (int m = 0; m < M; m++) {
                TectonicLayout.cellToDir(s.F, m, d);
                s.matDir[3 * m] = (float) d[0];
                s.matDir[3 * m + 1] = (float) d[1];
                s.matDir[3 * m + 2] = (float) d[2];
            }
        }
        for (int y = 0; y < H; y++) {
            double lat = (0.5 - (y + 0.5) / H) * FastMath.PI;
            s.latRad[y] = (float) lat;
            s.cosLat[y] = (float) FastMath.cos(lat);
            double cl = FastMath.cos(lat), sl = FastMath.sin(lat);
            for (int x = 0; x < W; x++) {
                double lon = ((x + 0.5) / W) * 2 * FastMath.PI - FastMath.PI;
                int i = (y * W + x) * 3;
                s.dir[i] = (float) (cl * FastMath.cos(lon));
                s.dir[i + 1] = (float) (cl * FastMath.sin(lon));
                s.dir[i + 2] = (float) sl;
            }
        }
        // Rain belts used while the plates are still moving: fixed in world space,
        // so the continents drift through them.
        for (int y = 0; y < H; y++) {
            double a = FastMath.abs(s.latRad[y] * 180.0 / FastMath.PI);
            double belt;
            if (a < 12) belt = 1.65;
            else if (a < 32) belt = Noise.lerp(1.55, 0.42, Noise.smoothstep((a - 12) / 20));
            else if (a < 56) belt = Noise.lerp(0.42, 1.25, Noise.smoothstep((a - 32) / 24));
            else belt = Noise.lerp(1.25, 0.40, Noise.smoothstep((a - 56) / 34));
            s.rainBelt[y] = (float) belt;
        }
    }

    /** Direction of a cell of a plate's cubed-sphere material frame. */
    private void matToDir(int m, double[] out) {
        TectonicLayout.cellToDir(s.F, m, out);
    }

    /** Cube mapping tables of this planet, built on first use. */
    private TectonicLayout.CubeMap cube;

    private TectonicLayout.CubeMap cube() {
        TectonicLayout.CubeMap c = cube;
        if (c == null) cube = c = TectonicLayout.cubeMap(s.F);
        return c;
    }

    private int dirToMat(double x, double y, double z) {
        return cube().dirToMat(x, y, z);
    }

    /** Neighbors of a material cell, found geometrically so face edges are crossed. */
    private int matNeighbors(int m, int[] outArr) {
        double[] d = mnD, t1 = mnT1, t2 = mnT2;
        matToDir(m, d);
        double ax = 0, ay = 0, az = 0;
        double adx = FastMath.abs(d[0]), ady = FastMath.abs(d[1]), adz = FastMath.abs(d[2]);
        if (adx <= ady && adx <= adz) ax = 1;
        else if (ady <= adz) ay = 1;
        else az = 1;
        t1[0] = ay * d[2] - az * d[1];
        t1[1] = az * d[0] - ax * d[2];
        t1[2] = ax * d[1] - ay * d[0];
        double l = FastMath.sqrt(t1[0] * t1[0] + t1[1] * t1[1] + t1[2] * t1[2]);
        if (l == 0) l = 1;
        t1[0] /= l;
        t1[1] /= l;
        t1[2] /= l;
        t2[0] = d[1] * t1[2] - d[2] * t1[1];
        t2[1] = d[2] * t1[0] - d[0] * t1[2];
        t2[2] = d[0] * t1[1] - d[1] * t1[0];
        double step = (Math.PI / 2) / s.F;
        int n = 0;
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                if (a == 0 && b == 0) continue;
                double px = d[0] + step * (a * t1[0] + b * t2[0]);
                double py = d[1] + step * (a * t1[1] + b * t2[1]);
                double pz = d[2] + step * (a * t1[2] + b * t2[2]);
                int m2 = dirToMat(px, py, pz);
                if (m2 == m) continue;
                boolean dup = false;
                for (int k = 0; k < n; k++) if (outArr[k] == m2) {
                    dup = true;
                    break;
                }
                if (!dup) outArr[n++] = m2;
            }
        }
        return n;
    }

    private int dirToIndex(double x, double y, double z) {
        int W = s.W, H = s.H;
        double lat = FastMath.asin(z < -1 ? -1 : (z > 1 ? 1 : z));
        double lon = FastMath.atan2(y, x);
        int gx = (int) ((lon + FastMath.PI) * INV_2PI * W);
        if (gx < 0) gx = 0;
        else if (gx >= W) gx = W - 1;
        int gy = (int) ((0.5 - lat * INV_PI) * H);
        if (gy < 0) gy = 0;
        else if (gy >= H) gy = H - 1;
        return gy * W + gx;
    }

    private int wrapX(int x) {
        int W = s.W;
        int r = x % W;
        return r < 0 ? r + W : r;
    }

    /* =====================================================================
     *  Quaternions and plate kinematics
     * ===================================================================== */

    /** Velocity of a plate at a given cell, rad/Myr (tangent vector). */
    private void plateVelocity(Plate P, int cell, double[] out) {
        double wx = P.omega[0], wy = P.omega[1], wz = P.omega[2];
        double vx = s.dir[3 * cell], vy = s.dir[3 * cell + 1], vz = s.dir[3 * cell + 2];
        out[0] = wy * vz - wz * vy;
        out[1] = wz * vx - wx * vz;
        out[2] = wx * vy - wy * vx;
    }

    /** Depth of ocean floor as a function of crustal age (half-space cooling). */
    public static double oceanDepthForAge(double ageMyr) {
        double a = FastMath.max(0, ageMyr);
        return a < 80
                ? -2600 - 345 * FastMath.sqrt(a)
                : -5685 - 700 * (1 - FastMath.exp(-(a - 80) / 90));
    }

    /* =====================================================================
     *  Generation
     * ===================================================================== */

    public void generate() {
        TectonicParams p = s.params;
        int W = s.W, H = s.H, N = s.N;
        int seedNum = p.seedNum();
        s.seedNum = seedNum;
        TectonicRng.StreamJava rng = new TectonicRng.StreamJava(seedNum);
        s.rng = rng;
        s.stepCount = 0;
        s.stage = "tectonic";
        int PC = s.plateCount;

        Arrays.fill(s.weld, 0f);
        Arrays.fill(s.weldTough, 1f);
        Arrays.fill(s.sutureStress, 0f);
        Arrays.fill(s.weldCool, 0f);
        s.riftLog.clear();

        /* ---- 3.1 plates: a random Euler pole and spin rate each ---- */
        s.plates.clear();
        double[][] seeds = new double[PC][];
        for (int i = 0; i < PC; i++) {
            double z = rng.next() * 2 - 1;
            double th = rng.next() * 2 * FastMath.PI;
            double r = FastMath.sqrt(1 - z * z);
            // Unit vector direction, seed point position.
            double[] sd = {r * FastMath.cos(th), r * FastMath.sin(th), z};
            seeds[i] = sd;
            double pz = rng.next() * 2 - 1, pth = rng.next() * 2 * FastMath.PI;
            double pr = FastMath.sqrt(1 - pz * pz);
            double sgn = rng.next() < 0.5 ? -1 : 1;
            double rate = (0.12 + rng.next() * 0.55) * FastMath.PI / 180;
            double dx = pr * FastMath.cos(pth) * sgn;
            double dy = pr * FastMath.sin(pth) * sgn;
            double dz = pz * sgn;
            Plate P = new Plate(i, sd);
            P.omega[0] = dx * rate;
            P.omega[1] = dy * rate;
            P.omega[2] = dz * rate;
            P.drive[0] = dx;
            P.drive[1] = dy;
            P.drive[2] = dz;
            P.baseRate = rate;
            P.restRate = rate;
            s.plates.add(P);
        }

        /* ---- 3.2 plate map at t=0: domain-warped Voronoi ---- */
        int[] plate0 = new int[N];
        List<int[]> areaParts = Collections.synchronizedList(new ArrayList<>());
        Par.range(N, (i0, i1) -> {
            int[] lArea = new int[PC];
            for (int i = i0; i < i1; i++) {
            double vx = s.dir[3 * i], vy = s.dir[3 * i + 1], vz = s.dir[3 * i + 2];
            double w1 = 0.26, w2 = 0.10, w3 = 0.035;
            double wx = vx
                    + w1 * Noise.fbm3(vx * 1.7, vy * 1.7, vz * 1.7, seedNum + 11, 2, 2, 0.5)
                    + w2 * Noise.fbm3(vx * 5.1, vy * 5.1, vz * 5.1, seedNum + 12, 2, 2, 0.5)
                    + w3 * Noise.fbm3(vx * 15.0, vy * 15.0, vz * 15.0, seedNum + 13, 2, 2, 0.5);
            double wy = vy
                    + w1 * Noise.fbm3(vx * 1.7, vy * 1.7, vz * 1.7, seedNum + 21, 2, 2, 0.5)
                    + w2 * Noise.fbm3(vx * 5.1, vy * 5.1, vz * 5.1, seedNum + 22, 2, 2, 0.5)
                    + w3 * Noise.fbm3(vx * 15.0, vy * 15.0, vz * 15.0, seedNum + 23, 2, 2, 0.5);
            double wz = vz
                    + w1 * Noise.fbm3(vx * 1.7, vy * 1.7, vz * 1.7, seedNum + 31, 2, 2, 0.5)
                    + w2 * Noise.fbm3(vx * 5.1, vy * 5.1, vz * 5.1, seedNum + 32, 2, 2, 0.5)
                    + w3 * Noise.fbm3(vx * 15.0, vy * 15.0, vz * 15.0, seedNum + 33, 2, 2, 0.5);
            int best = 0;
            double bestDot = -2;
            for (int k = 0; k < PC; k++) {
                double[] sd = seeds[k];
                double dot = wx * sd[0] + wy * sd[1] + wz * sd[2];
                if (dot > bestDot) {
                    bestDot = dot;
                    best = k;
                }
            }
            plate0[i] = best;
            lArea[best]++;
            }
            areaParts.add(lArea);
        });
        for (int[] part : areaParts) {
            for (int k = 0; k < PC; k++) s.plates.get(k).area += part[k];
        }

        /* ---- 3.3 noise fields ---- */
        Par.range(s.M, (m0, m1) -> {
            for (int m = m0; m < m1; m++) {
                double vx = s.matDir[3 * m], vy = s.matDir[3 * m + 1], vz = s.matDir[3 * m + 2];
                s.detailFineM[m] = (float) Noise.fbm3(vx * 6.5, vy * 6.5, vz * 6.5, seedNum + 4001, 6, 2.15, 0.56);
                s.detailRidgeM[m] = (float) Noise.ridged3(vx * 11, vy * 11, vz * 11, seedNum + 4501, 4, 2.15, 0.5);
            }
        });
        // Per-cell jitter: hashed instead of streamed, so it survives parallelisation.
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) s.jitter[i] = TectonicRng.cell(i, 0, TectonicLayout.SALT_JITTER);
        });
        // Large-scale noise that later warps the climate belts off straight lines.
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                double vx = s.dir[3 * i], vy = s.dir[3 * i + 1], vz = s.dir[3 * i + 2];
                s.climNoise[i] = (float) Noise.fbm3(vx * 2.1, vy * 2.1, vz * 2.1, seedNum + 5001, 4, 2.1, 0.55);
            }
        });

        /* ---- 3.4 which plates carry continents ---- */
        int[] orderIdx = new int[PC];
        for (int i = 0; i < PC; i++) orderIdx[i] = i;
        for (int i = PC - 1; i > 0; i--) {
            int j = (int) (rng.next() * (i + 1));
            int t = orderIdx[i];
            orderIdx[i] = orderIdx[j];
            orderIdx[j] = t;
        }
        double covered = 0;
        double targetCells = N * Noise.clamp(p.continental, 5, 80) / 100.0;
        for (int k = 0; k < PC; k++) {
            int idx = orderIdx[k];
            if (covered >= targetCells * 1.25) break;
            s.plates.get(idx).continental = true;
            covered += s.plates.get(idx).area * 0.7;
        }

        /* ---- 3.5 continental score -> exact land quantile ---- */
        float[] score = s.tmpA;
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                double vx = s.dir[3 * i], vy = s.dir[3 * i + 1], vz = s.dir[3 * i + 2];
                Plate plate = s.plates.get(plate0[i]);
                double macro = Noise.fbm3(vx * 1.5, vy * 1.5, vz * 1.5, seedNum + 500, 4, 2.1, 0.55);
                double meso = Noise.fbm3(vx * 4.2, vy * 4.2, vz * 4.2, seedNum + 700, 4, 2.2, 0.5);
                double fine = Noise.fbm3(vx * 12.0, vy * 12.0, vz * 12.0, seedNum + 900, 3, 2.2, 0.5);
                score[i] = (float) ((plate.continental ? 0.42 : -0.46)
                        + macro * 0.85 + meso * 0.32 + fine * 0.13);
            }
        });
        float[] sorted = score.clone();
        Arrays.sort(sorted);
        int thrIdx = (int) FastMath.floor(N * (1 - Noise.clamp(p.continental, 5, 80) / 100.0));
        if (thrIdx < 0) thrIdx = 0;
        else if (thrIdx > N - 1) thrIdx = N - 1;
        float thr = sorted[thrIdx];

        /* ---- 3.6 initial seafloor age from distance to spreading ridges ---- */
        int[] isLand = new int[N];
        for (int i = 0; i < N; i++) isLand[i] = score[i] > thr ? 1 : 0;

        int[] ageDist = new int[N];
        Arrays.fill(ageDist, -1);
        int[] queue = new int[N];
        int qn = 0;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                if (isLand[i] != 0) continue;
                int myP = plate0[i];
                boolean divergent = false;
                for (int d = 0; d < 4 && !divergent; d++) {
                    int nx2 = d == 0 ? wrapX(x + 1) : d == 1 ? wrapX(x - 1) : x;
                    int ny2 = d == 2 ? y + 1 : d == 3 ? y - 1 : y;
                    if (ny2 < 0 || ny2 >= H) continue;
                    int j = ny2 * W + nx2;
                    if (plate0[j] == myP) continue;
                    Plate A = s.plates.get(myP), B = s.plates.get(plate0[j]);
                    plateVelocity(A, i, vA);
                    plateVelocity(B, j, vB);
                    double sx = s.dir[3 * j] - s.dir[3 * i];
                    double sy = s.dir[3 * j + 1] - s.dir[3 * i + 1];
                    double sz = s.dir[3 * j + 2] - s.dir[3 * i + 2];
                    double sl = FastMath.hypot(sx, sy, sz);
                    if (sl == 0) sl = 1;
                    double closing = ((vB[0] - vA[0]) * sx + (vB[1] - vA[1]) * sy
                            + (vB[2] - vA[2]) * sz) / sl;
                    if (closing > 0) divergent = true;
                }
                if (divergent) {
                    ageDist[i] = 0;
                    queue[qn++] = i;
                }
            }
        }
        if (qn == 0) {
            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    if (isLand[i] != 0) continue;
                    if (plate0[i] != plate0[y * W + wrapX(x + 1)]) {
                        ageDist[i] = 0;
                        queue[qn++] = i;
                    }
                }
            }
        }
        int head = 0;
        while (head < qn) {
            int i = queue[head++];
            int x = i % W, y = i / W;
            for (int d = 0; d < 4; d++) {
                int nx2 = d == 0 ? wrapX(x + 1) : d == 1 ? wrapX(x - 1) : x;
                int ny2 = d == 2 ? y + 1 : d == 3 ? y - 1 : y;
                if (ny2 < 0 || ny2 >= H) continue;
                int j = ny2 * W + nx2;
                if (ageDist[j] != -1 || isLand[j] != 0) continue;
                ageDist[j] = ageDist[i] + 1;
                queue[qn++] = j;
            }
        }

        /* ---- 3.7 write the initial rock into each plate's material frame ---- */
        Arrays.fill(s.crustAll, TectonicLayout.VOID);
        Arrays.fill(s.elevAll, 0f);
        Arrays.fill(s.ageAll, 0);
        double detK = 0.35 + p.detail / 100.0;
        int M = s.M;
        Par.range(M, (m0, m1) -> {
        for (int m = m0; m < m1; m++) {
            int i = dirToIndex(s.matDir[3 * m], s.matDir[3 * m + 1], s.matDir[3 * m + 2]);
            int pid = plate0[i];
            int base = pid * M + m;
            if (isLand[i] != 0) {
                double sc = score[i] - thr;
                s.crustAll[base] = TectonicLayout.CONTINENTAL;
                s.ageAll[base] = 800;
                double vx = s.matDir[3 * m], vy = s.matDir[3 * m + 1], vz = s.matDir[3 * m + 2];

                double swell = 210 + 480 * FastMath.min(1, sc * 2.4);
                double craton = Noise.fbm3(vx * 1.15, vy * 1.15, vz * 1.15, seedNum + 6100, 3, 2.05, 0.55);
                double cratonic = craton * 900;
                double pnoise = Noise.fbm3(vx * 2.5, vy * 2.5, vz * 2.5, seedNum + 6200, 3, 2.1, 0.5);
                double plateau = pnoise > 0.10
                        ? Noise.smoothstep(FastMath.min(1, (pnoise - 0.10) / 0.22)) * 850 : 0;
                double hills = Noise.fbm3(vx * 6.5, vy * 6.5, vz * 6.5, seedNum + 6300, 4, 2.15, 0.5) * 330 * detK;
                double worn = 520 * FastMath.pow(FastMath.max(0, s.detailRidgeM[m] - 0.45), 1.5) * detK;
                s.elevAll[base] = (float) FastMath.max(60,
                        swell + cratonic + plateau + hills + worn + 170 * s.detailFineM[m] * detK);
            } else {
                double sc = score[i] - thr;
                double prox = Noise.clamp((sc + 0.30) / 0.30, 0, 1);
                int dist = ageDist[i] < 0 ? 40 : ageDist[i];
                double ageMyr = FastMath.min(240, dist * 3.4 + 4);
                double detail = 200 * s.detailFineM[m] * detK * (0.55 + 0.45 * FastMath.exp(-ageMyr / 60));
                if (prox > 0.55) {
                    s.crustAll[base] = TectonicLayout.CONTINENTAL;
                    s.ageAll[base] = 800;
                    s.elevAll[base] = (float) (Noise.lerp(-1750, -120, Noise.smoothstep((prox - 0.55) / 0.45))
                            + 70 * s.detailFineM[m] * detK);
                } else {
                    s.crustAll[base] = TectonicLayout.OCEANIC;
                    s.ageAll[base] = (int) ageMyr;
                    double abyss = oceanDepthForAge(ageMyr) + detail;
                    s.elevAll[base] = (float) Noise.lerp(abyss, -1750, Noise.smoothstep(prox / 0.55) * 0.9);
                }
            }
        }
        });

        /* ---- 3.8 hotspots (mantle plumes): fixed in the mantle, plates slide over them ---- */
        s.hotspotCount = (int) Noise.clamp(p.hotspots, 0, 12);
        for (int k = 0; k < s.hotspotCount; k++) {
            double z = rng.next() * 2 - 1, th = rng.next() * 2 * FastMath.PI, r = FastMath.sqrt(1 - z * z);
            s.hotspotDir[3 * k] = r * FastMath.cos(th);
            s.hotspotDir[3 * k + 1] = r * FastMath.sin(th);
            s.hotspotDir[3 * k + 2] = z;
            s.hotspotStrength[k] = 0.55 + rng.next() * 0.85;
        }

        resolveOwnership();
        buildWorldFields();
        classifyBoundaries();
    }

    /* =====================================================================
     *  Tectonic step
     * ===================================================================== */

    public void step() {
        TectonicParams p = s.params;
        int W = s.W, H = s.H, N = s.N;
        double spd = p.plateSpeed / 50.0;
        double upliftK = p.uplift / 50.0;
        double volcK = p.volcanism / 50.0;
        double detK = 0.35 + p.detail / 100.0;
        double eroK = p.enableErosion ? p.erosion / 50.0 : 0;
        int step = s.stepCount;

        // Evolve plate motion.
        evolvePlateMotion();

        // Advance rotation of each plate by modifying its quaternion.
        QuaternionDouble dq = new QuaternionDouble();
        for (int k = 0; k < s.plates.size(); k++) {
            Plate P = s.plates.get(k);
            P.lock = 1;
            double w0 = P.omega[0], w1 = P.omega[1], w2 = P.omega[2];
            double mag = FastMath.hypot(w0, w1, w2);
            if (mag > 1e-12) {
                double ang = mag * TectonicParams.DT_MYR * spd;
                // P.q = dq * P.q, then renormalize
                dq.setFromAxisRad(w0 / mag, w1 / mag, w2 / mag, ang);
                P.q.mulLeft(dq).nor();
            }
        }

        resolveOwnership();
        buildWorldFields();
        classifyBoundaries();

        /* ---- 4.2 age the rock, in the material frames ---- */
        int total = s.crustAll.length;
        final int dAge = (int) TectonicParams.DT_MYR;
        Par.range(total, (b0, b1) -> {
            for (int b = b0; b < b1; b++) {
                if (s.crustAll[b] == TectonicLayout.VOID) continue;
                int a = s.ageAll[b] + dAge;
                s.ageAll[b] = FastMath.min(a, 65000);
            }
        });
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                s.age[i] = s.ageAll[s.plate[i] * s.M + s.src[i]];
            }
        });

        /* ---- 4.3 mountain building, trenches, arcs, rifts ---- */
        /* Left serial: the volcanoes a cell can raise write to their neighbors. */
        for (int i = 0; i < N; i++) {
            int bt = s.bType[i], bd = s.bDist[i];

            if (s.overlap[i] != 0 && s.loseCont[i] != 0 && s.crust[i] == TectonicLayout.CONTINENTAL) {
                double conv = s.pairConverge[s.plate[i] * TectonicLayout.MAX_PLATES + s.losePlate[i]];
                double active = conv > 0.55 ? 1 : conv / 0.55;
                if (active > 0.02) {
                    double room = FastMath.max(0, 1 - s.elev[i] / 7200.0);
                    s.elev[i] = (float) (s.elev[i]
                            + FastMath.min(900, FastMath.max(0, s.loseElev[i]) * 0.55) * room * upliftK * active);
                }
            }

            if (bt == 0 || bd > 8) continue;
            double rate = FastMath.min(3, s.bRate[i]);

            if (bt == 2) {
                if (s.bSub[i] == 1) {
                    if (bd <= 1 && s.crust[i] == TectonicLayout.OCEANIC) {
                        double trench = -7600 - 1500 * FastMath.min(1, rate);
                        s.elev[i] = (float) (s.elev[i]
                                + (trench - s.elev[i]) * 0.10 * FastMath.min(1.5, rate + 0.3));
                    }
                } else {
                    if (s.crust[i] == TectonicLayout.CONTINENTAL) {
                        double taper = 1 - bd / 9.0;
                        double room = FastMath.max(0, 1 - s.elev[i] / 7200.0);
                        s.elev[i] = (float) (s.elev[i]
                                + 44 * rate * upliftK * TectonicParams.DT_MYR * taper * taper * room);
                    }
                    if (bd >= 2 && bd <= 6 && volcK > 0) {
                        double arcPeak = 1 - FastMath.abs(bd - 3.6) / 3.2;
                        if (TectonicRng.cell(i, step, TectonicLayout.SALT_ARC) < 0.0022 * rate * volcK * arcPeak) {
                            addVolcano(i, s.crust[i] == TectonicLayout.OCEANIC ? 2700 : 1700, step);
                        }
                    }
                    if (bd <= 2 && s.crust[i] == TectonicLayout.OCEANIC
                            && TectonicRng.cell(i, step, TectonicLayout.SALT_ACCRETE) < 0.013 * rate) {
                        int b = s.plate[i] * s.M + s.src[i];
                        s.crustAll[b] = TectonicLayout.CONTINENTAL;
                        s.crust[i] = TectonicLayout.CONTINENTAL;
                        s.elev[i] = FastMath.max(s.elev[i], -420);
                    }
                }
            } else if (bt == 1) {
                if (s.crust[i] == TectonicLayout.CONTINENTAL && bd <= 2) {
                    s.elev[i] = (float) (s.elev[i] - 26 * rate * upliftK * TectonicParams.DT_MYR * (1 - bd / 3.0));
                }
            } else if (bt == 3 && bd <= 1) {
                s.elev[i] = (float) (s.elev[i] + (s.detailFineM[s.src[i]] * 26 - 6) * spd);
            }
        }

        /* ---- 4.4 hotspot chains ---- */
        for (int k = 0; k < s.hotspotCount; k++) {
            int i = dirToIndex(s.hotspotDir[3 * k], s.hotspotDir[3 * k + 1], s.hotspotDir[3 * k + 2]);
            if (TectonicRng.cell(k, step, TectonicLayout.SALT_HOTSPOT) < 0.30 * volcK * s.hotspotStrength[k]) {
                addVolcano(i, s.crust[i] == TectonicLayout.OCEANIC ? 3100 : 1700, step);
            }
        }

        /* ---- 4.5 isostasy ---- */
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                if (s.crust[i] == TectonicLayout.OCEANIC) {
                    double target = oceanDepthForAge(s.age[i])
                            + 200 * s.detailFineM[s.src[i]] * detK
                            * (0.55 + 0.45 * FastMath.exp(-s.age[i] / 60));
                    double above = s.elev[i] - target;
                    s.elev[i] = (float) (s.elev[i] + (target - s.elev[i]) * (above > 900 ? 0.006 : 0.055));
                } else {
                    if (s.elev[i] < -1900) s.elev[i] = (float) (s.elev[i] + (-1500 - s.elev[i]) * 0.030);
                    else if (s.elev[i] > -90 && s.elev[i] < 220)
                        s.elev[i] = (float) (s.elev[i] + (220 - s.elev[i]) * 0.011);
                    if (s.elev[i] > 7600) s.elev[i] = (float) (s.elev[i] + (7600 - s.elev[i]) * 0.06);
                }
                s.elev[i] = (float) Noise.clamp(s.elev[i], TectonicParams.MIN_ELEV, TectonicParams.MAX_ELEV);
            }
        });

        /* ---- 4.6 erosion, running the whole time the plates move ---- */
        hillslopeDiffusion(0.018 * eroK * Noise.clamp((W / 512.0) * (W / 512.0), 0.45, 3));
        thermalErosion(0.16 * eroK);
        tectonicErosion(1.20 * eroK);

        writeBackElevation(s);
        s.stepCount++;
    }

    /**
     * Plate motion: mantle drive, sutures, welding, break-up.
     */
    private void evolvePlateMotion() {
        int PC = s.plateCount;
        TectonicRng.StreamJava rng = s.rng;
        TectonicParams p = s.params;
        double drift = p.plateDrift / 100.0;
        double breakup = (p.breakup == 0 ? 50 : p.breakup) / 100.0;
        double areaScale = 131072.0 / s.N;
        final double maxRate = 0.95 * FastMath.PI / 180;
        final double minRate = 0.10 * FastMath.PI / 180;

        /* ---- 1. the mantle underneath ---- */
        for (int i = 0; i < PC; i++) {
            Plate P = s.plates.get(i);
            double[] d = P.drive;
            double j = 0.055 * drift;
            d[0] += (rng.next() * 2 - 1) * j;
            d[1] += (rng.next() * 2 - 1) * j;
            d[2] += (rng.next() * 2 - 1) * j;
            if (rng.next() < 0.007 * drift) {
                double z = rng.next() * 2 - 1, th = rng.next() * 2 * FastMath.PI, r = FastMath.sqrt(1 - z * z);
                double mix = 0.45 + 0.5 * rng.next();
                d[0] = Noise.lerp(d[0], r * FastMath.cos(th), mix);
                d[1] = Noise.lerp(d[1], r * FastMath.sin(th), mix);
                d[2] = Noise.lerp(d[2], z, mix);
                P.restRate = (0.12 + rng.next() * 0.55) * FastMath.PI / 180;
                P.baseRate = Noise.lerp(P.baseRate, P.restRate, mix);
            }
            double dl = FastMath.hypot(d[0], d[1], d[2]);
            if (dl == 0) dl = 1;
            d[0] /= dl;
            d[1] /= dl;
            d[2] /= dl;
            P.baseRate = Noise.clamp(
                    Noise.lerp(P.baseRate, P.restRate, 0.03) * (1 + (rng.next() * 2 - 1) * 0.05 * drift),
                    minRate, 0.80 * FastMath.PI / 180);
        }

        /* ---- 2. sutures: contact welds them, time weakens them ---- */
        double weldDecay = 0.0030 + 0.006 * breakup;
        for (int a = 0; a < PC; a++) {
            for (int b = a + 1; b < PC; b++) {
                int k1 = TectonicLayout.pairSlot(a, b), k2 = TectonicLayout.pairSlot(b, a);
                if (s.weldCool[k1] > 0) {
                    s.weldCool[k1] -= 1;
                    s.weldCool[k2] = s.weldCool[k1];
                }
                double contact = s.collidePair[k1] * areaScale;
                double w = s.weld[k1];
                boolean wasBonded = w >= TectonicParams.WELD_BOND;
                if (contact > TectonicParams.WELD_MIN_CONTACT && s.weldCool[k1] <= 0) {
                    w += FastMath.min(0.035, (contact - TectonicParams.WELD_MIN_CONTACT) / 13000);
                }
                w -= weldDecay;
                w = w < 0 ? 0 : (w > 1 ? 1 : w);
                if (!wasBonded && w >= TectonicParams.WELD_BOND) {
                    float tough = (float) (0.45 + rng.next() * 0.70);
                    s.weldTough[k1] = tough;
                    s.weldTough[k2] = tough;
                    s.sutureStress[k1] = 0f;
                    s.sutureStress[k2] = 0f;
                }
                s.weld[k1] = (float) w;
                s.weld[k2] = (float) w;
                if (w < TectonicParams.WELD_BOND) {
                    s.sutureStress[k1] = 0f;
                    s.sutureStress[k2] = 0f;
                }
            }
        }

        /* ---- 3. who is rigidly attached to whom ---- */
        int[] root = buildAssemblies(TectonicParams.WELD_BOND);

        /* ---- 4. break-up ---- */
        if (breakup > 0) {
            double totalCont = 0;
            double[] asmCont = new double[PC];
            for (int i = 0; i < PC; i++) {
                asmCont[root[i]] += s.plateCont[i];
                totalCont += s.plateCont[i];
            }
            DoubleList over = new DoubleList(PC * PC);
            for (int a = 0; a < PC; a++) {
                for (int b = a + 1; b < PC; b++) {
                    int k = TectonicLayout.pairSlot(a, b);
                    if (s.weld[k] < TectonicParams.WELD_BOND) continue;
                    double[] da = s.plates.get(a).drive, db = s.plates.get(b).drive;
                    double ra = s.plates.get(a).baseRate, rb = s.plates.get(b).baseRate;
                    double mism = FastMath.hypot(da[0] * ra - db[0] * rb,
                            da[1] * ra - db[1] * rb,
                            da[2] * ra - db[2] * rb) / TectonicParams.REF_RATE;
                    double frac = totalCont > 0 ? asmCont[root[a]] / totalCont : 0;
                    s.sutureStress[k] += (float) (breakup * (0.010 + 0.055 * mism) * (0.35 + 0.65 * frac));
                    s.sutureStress[TectonicLayout.pairSlot(b, a)] = s.sutureStress[k];
                    double excess = s.sutureStress[k] - s.weld[k] * s.weldTough[k];
                    if (excess > 0) over.add(excess, a, b);
                }
            }
            if (over.n > 0) {
                over.sortDescending();
                for (int k = 0; k < over.n && k < 3; k++) {
                    int a = over.getA(k), b = over.getB(k);
                    if (s.weld[TectonicLayout.pairSlot(a, b)] < TectonicParams.WELD_BOND) continue;
                    riftSuture(a, b);
                }
                root = buildAssemblies(TectonicParams.WELD_BOND);
            }
        }

        /* ---- 5. move the plates' angular velocities ---- */
        double[][] w = new double[PC][3];
        double[][] out = new double[PC][3];
        for (int k = 0; k < PC; k++) {
            System.arraycopy(s.plates.get(k).omega, 0, w[k], 0, 3);
            System.arraycopy(s.plates.get(k).omega, 0, out[k], 0, 3);
        }
        for (int a = 0; a < PC; a++) {
            for (int b = 0; b < PC; b++) {
                if (a == b) continue;
                int k = TectonicLayout.pairSlot(a, b);
                if (s.weld[k] >= TectonicParams.WELD_BOND) continue;
                double c = s.collidePair[k] * areaScale;
                if (c <= 0) continue;
                double kk = FastMath.min(0.14, c / 1400);
                out[a][0] += (w[b][0] - w[a][0]) * kk;
                out[a][1] += (w[b][1] - w[a][1]) * kk;
                out[a][2] += (w[b][2] - w[a][2]) * kk;
            }
        }

        /* ---- 6. welded plates adopt one shared angular velocity ---- */
        double[] asmMass = new double[PC];
        double[] asmW = new double[3 * PC];
        double totalArea = 0;
        for (int i = 0; i < PC; i++) {
            int r = root[i];
            double m = FastMath.max(1, s.plateArea[i]);
            totalArea += m;
            asmMass[r] += m;
            asmW[3 * r] += out[i][0] * m;
            asmW[3 * r + 1] += out[i][1] * m;
            asmW[3 * r + 2] += out[i][2] * m;
        }
        for (int r = 0; r < PC; r++) {
            if (asmMass[r] <= 0) continue;
            asmW[3 * r] /= asmMass[r];
            asmW[3 * r + 1] /= asmMass[r];
            asmW[3 * r + 2] /= asmMass[r];
        }
        for (int i = 0; i < PC; i++) {
            int r = root[i];
            double bind = 0;
            for (int j = 0; j < PC; j++) {
                if (j == i || root[j] != r) continue;
                double v = s.weld[TectonicLayout.pairSlot(i, j)];
                if (v > bind) bind = v;
            }
            if (bind <= 0) continue;
            double t = FastMath.min(0.80, 0.80 * bind);
            out[i][0] = Noise.lerp(out[i][0], asmW[3 * r], t);
            out[i][1] = Noise.lerp(out[i][1], asmW[3 * r + 1], t);
            out[i][2] = Noise.lerp(out[i][2], asmW[3 * r + 2], t);
        }

        /* ---- 7. the mantle pulls every plate back toward its drive ---- */
        for (int i = 0; i < PC; i++) {
            Plate P = s.plates.get(i);
            int r = root[i];
            double areaFrac = totalArea > 0 ? asmMass[r] / totalArea : 0;
            double want = P.baseRate / (1 + 1.3 * areaFrac);
            double pull = 0.20 / (1 + 1.6 * areaFrac);
            double[] v = out[i];
            v[0] = Noise.lerp(v[0], P.drive[0] * want, pull);
            v[1] = Noise.lerp(v[1], P.drive[1] * want, pull);
            v[2] = Noise.lerp(v[2], P.drive[2] * want, pull);
            double mag = FastMath.hypot(v[0], v[1], v[2]);
            if (mag < 1e-12) {
                v[0] = P.drive[0] * want;
                v[1] = P.drive[1] * want;
                v[2] = P.drive[2] * want;
            } else {
                double sc = Noise.lerp(mag, want, 0.40) / mag;
                v[0] *= sc;
                v[1] *= sc;
                v[2] *= sc;
                mag = FastMath.hypot(v[0], v[1], v[2]);
                if (mag > maxRate) {
                    double s2 = maxRate / mag;
                    v[0] *= s2;
                    v[1] *= s2;
                    v[2] *= s2;
                }
            }
            System.arraycopy(v, 0, P.omega, 0, 3);
        }
    }

    /** Union-find over the weld matrix; returns the shared {@link PlanetState#assembly}. */
    private int[] buildAssemblies(double threshold) {
        int PC = s.plateCount;
        int[] parent = s.assembly;
        for (int i = 0; i < PC; i++) parent[i] = i;
        for (int a = 0; a < PC; a++) {
            for (int b = a + 1; b < PC; b++) {
                if (s.weld[TectonicLayout.pairSlot(a, b)] >= threshold) {
                    int ra = find(parent, a), rb = find(parent, b);
                    if (ra != rb) parent[ra] = rb;
                }
            }
        }
        for (int i = 0; i < PC; i++) parent[i] = find(parent, i);
        return parent;
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    /** Tear one suture open and shove the two halves apart. */
    private void riftSuture(int a, int b) {
        int PC = s.plateCount;
        TectonicRng.StreamJava rng = s.rng;

        cutSuture(a, b);
        int[] root = buildAssemblies(TectonicParams.WELD_BOND);
        for (int tries = 0; tries < 6 && root[a] == root[b]; tries++) {
            int wi = -1, wj = -1;
            double worst = Double.POSITIVE_INFINITY;
            for (int i = 0; i < PC; i++) {
                if (root[i] != root[a]) continue;
                for (int j = i + 1; j < PC; j++) {
                    if (root[j] != root[a]) continue;
                    int k = TectonicLayout.pairSlot(i, j);
                    double w = s.weld[k];
                    if (w < TectonicParams.WELD_BOND) continue;
                    double sc = w * s.weldTough[k];
                    if (sc < worst) {
                        worst = sc;
                        wi = i;
                        wj = j;
                    }
                }
            }
            if (wi < 0) break;
            cutSuture(wi, wj);
            root = buildAssemblies(TectonicParams.WELD_BOND);
        }

        double[] ca = new double[3], cb = new double[3];
        double ma = 0, mb = 0;
        for (int i = 0; i < PC; i++) {
            double m = FastMath.max(1, s.plateArea[i]);
            double[] tgt = root[i] == root[a] ? ca : (root[i] == root[b] ? cb : null);
            if (tgt == null) continue;
            tgt[0] += s.plateCentroid[3 * i] * m;
            tgt[1] += s.plateCentroid[3 * i + 1] * m;
            tgt[2] += s.plateCentroid[3 * i + 2] * m;
            if (tgt == ca) ma += m;
            else mb += m;
        }
        if (ma <= 0 || mb <= 0) return;

        double nx = ca[1] * cb[2] - ca[2] * cb[1];
        double ny = ca[2] * cb[0] - ca[0] * cb[2];
        double nz = ca[0] * cb[1] - ca[1] * cb[0];
        double nl = FastMath.hypot(nx, ny, nz);
        if (nl < 1e-7) {
            double z = rng.next() * 2 - 1, th = rng.next() * 2 * FastMath.PI, r = FastMath.sqrt(1 - z * z);
            nx = r * FastMath.cos(th);
            ny = r * FastMath.sin(th);
            nz = z;
            nl = 1;
        }
        nx /= nl;
        ny /= nl;
        nz /= nl;

        final double mixDrive = 0.80, mixNow = 0.70;
        for (int i = 0; i < PC; i++) {
            double sgn = root[i] == root[a] ? -1 : (root[i] == root[b] ? 1 : 0);
            if (sgn == 0) continue;
            Plate P = s.plates.get(i);
            double[] d = P.drive;
            double jx = (rng.next() * 2 - 1) * 0.25, jy = (rng.next() * 2 - 1) * 0.25,
                    jz = (rng.next() * 2 - 1) * 0.25;
            d[0] = Noise.lerp(d[0], sgn * nx + jx, mixDrive);
            d[1] = Noise.lerp(d[1], sgn * ny + jy, mixDrive);
            d[2] = Noise.lerp(d[2], sgn * nz + jz, mixDrive);
            double dl = FastMath.hypot(d[0], d[1], d[2]);
            if (dl == 0) dl = 1;
            d[0] /= dl;
            d[1] /= dl;
            d[2] /= dl;
            P.restRate = P.baseRate = (0.22 + 0.34 * rng.next()) * FastMath.PI / 180;
            double[] w = P.omega;
            w[0] = Noise.lerp(w[0], d[0] * P.baseRate, mixNow);
            w[1] = Noise.lerp(w[1], d[1] * P.baseRate, mixNow);
            w[2] = Noise.lerp(w[2], d[2] * P.baseRate, mixNow);
        }

        s.riftLog.add(new int[]{(int) (s.stepCount * TectonicParams.DT_MYR), a, b});
        if (s.riftLog.size() > 64) s.riftLog.removeFirst();
    }

    private void cutSuture(int i, int j) {
        int k1 = TectonicLayout.pairSlot(i, j), k2 = TectonicLayout.pairSlot(j, i);
        s.weld[k1] = 0;
        s.weld[k2] = 0;
        s.sutureStress[k1] = 0;
        s.sutureStress[k2] = 0;
        s.weldCool[k1] = 70;
        s.weldCool[k2] = 70;
    }

    /* =====================================================================
     *  Ownership, gaps, world fields, boundaries
     * ===================================================================== */

    /**
     * Ownership resolver. For each world cell, visit all plates in order, rotate the cell direction
     * by the inverse rotation and look the material cell up. If two plates reach the same cell, the
     * winner is decided by the following rules (in order of importance):
     * <ol>
     *     <li>Continental beats oceanic.</li>
     *     <li>Older oceanic beats younger oceanic.</li>
     *     <li>Higher elevation.</li>
     * </ol>
     * The loser is recorded (<code>loseP</code>) and the collision counted in <code>lCollide</code>.
     * Oceanic losers are consumed (material -> void), continental losers may be subducted with a
     * probability per cell.
     */
    private void resolveOwnership() {
        int W = s.W, H = s.H, N = s.N, M = s.M;
        int[] owner = s.plate, src = s.src;
        float[] dir = s.dir;
        int[] crustAll = s.crustAll;
        float[] elevAll = s.elevAll;
        int[] ageAll = s.ageAll;
        int step = s.stepCount;
        int PC = s.plateCount;
        final int MP = TectonicLayout.MAX_PLATES;
        /* Tables of the cube mapping, fetched once: this is the innermost loop. */
        TectonicLayout.CubeMap cube = cube();
        Arrays.fill(s.overlap, 0);
        Arrays.fill(s.freshCrust, 0);
        Arrays.fill(s.collide, 0f);
        Arrays.fill(s.collidePair, 0f);
        consumeList.clear();

        /* Inverse rotation of every plate, hoisted out of the per-cell loop. */
        double[] invQ = new double[4 * PC];
        for (int pid = 0; pid < PC; pid++) {
            Plate P = s.plates.get(pid);
            invQ[4 * pid] = P.q.w;
            invQ[4 * pid + 1] = -P.q.x;
            invQ[4 * pid + 2] = -P.q.y;
            invQ[4 * pid + 3] = -P.q.z;
        }

        /* Cells are independent, so the sweep runs in parallel over rows. Each cell still
           visits the plates in id order, exactly like the plate-major loop it replaces, so
           the conflicts resolve the same way. The only shared state is the collision count,
           which is integer-valued and therefore exact whatever the split. */
        List<float[]> collideParts = Collections.synchronizedList(new ArrayList<>());
        List<float[]> pairParts = Collections.synchronizedList(new ArrayList<>());
        List<IntList> consumeParts = Collections.synchronizedList(new ArrayList<>());

        Par.range(H, (y0, y1) -> {
            float[] lCollide = new float[MP];
            float[] lPair = new float[MP * MP];
            IntList lConsume = new IntList(64);

            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    int i3 = 3 * i;
                    double vx = dir[i3], vy = dir[i3 + 1], vz = dir[i3 + 2];
                    int curP = TectonicLayout.NO_PLATE, curJ = 0;
                    boolean overlap = false;
                    int loseP = 0, loseJ = 0, loseCont = 0;
                    float loseElev = 0f;

                    for (int pid = 0; pid < PC; pid++) {
                        double qw = invQ[4 * pid], qx = invQ[4 * pid + 1],
                                qy = invQ[4 * pid + 2], qz = invQ[4 * pid + 3];
                        double tx = 2 * (qy * vz - qz * vy);
                        double ty = 2 * (qz * vx - qx * vz);
                        double tz = 2 * (qx * vy - qy * vx);
                        double rx = vx + qw * tx + (qy * tz - qz * ty);
                        double ry = vy + qw * ty + (qz * tx - qx * tz);
                        double rz = vz + qw * tz + (qx * ty - qy * tx);
                        int j = cube.dirToMat(rx, ry, rz);
                        int base = pid * M;
                        int cr = crustAll[base + j];
                        if (cr == TectonicLayout.VOID) continue;

                        if (curP == TectonicLayout.NO_PLATE) {
                            curP = pid;
                            curJ = j;
                            continue;
                        }

                        int curBase = curP * M + curJ;
                        int crCur = crustAll[curBase];
                        int winP, winJ;
                        if (crCur == TectonicLayout.CONTINENTAL && cr == TectonicLayout.OCEANIC) {
                            winP = curP; winJ = curJ; loseP = pid; loseJ = j;
                        } else if (crCur == TectonicLayout.OCEANIC && cr == TectonicLayout.CONTINENTAL) {
                            winP = pid; winJ = j; loseP = curP; loseJ = curJ;
                        } else if (crCur == TectonicLayout.OCEANIC && cr == TectonicLayout.OCEANIC) {
                            if (ageAll[curBase] >= ageAll[base + j]) {
                                winP = pid; winJ = j; loseP = curP; loseJ = curJ;
                            } else {
                                winP = curP; winJ = curJ; loseP = pid; loseJ = j;
                            }
                        } else {
                            if (elevAll[base + j] > elevAll[curBase]) {
                                winP = pid; winJ = j; loseP = curP; loseJ = curJ;
                            } else {
                                winP = curP; winJ = curJ; loseP = pid; loseJ = j;
                            }
                        }
                        curP = winP;
                        curJ = winJ;
                        overlap = true;
                        loseElev = elevAll[loseP * M + loseJ];
                        boolean loserIsCont = crustAll[loseP * M + loseJ] == TectonicLayout.CONTINENTAL;
                        loseCont = loserIsCont ? 1 : 0;

                        if (loserIsCont) {
                            int k = winP * MP + loseP;
                            lCollide[loseP] += 1;
                            lCollide[winP] += 1;
                            lPair[k] += 1;
                            lPair[loseP * MP + winP] += 1;
                            double conv = s.pairConverge[k];
                            if (s.weldCool[k] <= 0
                                    && TectonicRng.cell(i, step, TectonicLayout.SALT_SUBDUCT, winP) < 0.034 * conv) {
                                lConsume.add(loseP * M + loseJ);
                            }
                        } else {
                            lConsume.add(loseP * M + loseJ);
                        }
                    }

                    owner[i] = curP;
                    src[i] = curJ;
                    if (overlap) {
                        s.overlap[i] = 1;
                        s.losePlate[i] = loseP;
                        s.loseElev[i] = loseElev;
                        s.loseCont[i] = loseCont;
                    }
                }
            }

            collideParts.add(lCollide);
            pairParts.add(lPair);
            consumeParts.add(lConsume);
        });

        for (float[] part : collideParts) {
            for (int k = 0; k < MP; k++) s.collide[k] += part[k];
        }
        for (float[] part : pairParts) {
            for (int k = 0; k < MP * MP; k++) s.collidePair[k] += part[k];
        }
        for (IntList part : consumeParts) {
            for (int k = 0; k < part.n; k++) consumeList.add(part.data[k]);
        }

        for (int k = 0; k < consumeList.n; k++) {
            crustAll[consumeList.data[k]] = TectonicLayout.VOID;
        }

        fillGaps();
    }

    /**
     * Wherever no plate reaches. Freshly spreading ridges, the mantle fills the gap with brand-new ocean floor of age 0.
     * If the rock around is old, the crust is repaired from neighbors. Either way, the cell joins a neighboring plate.
     **/
    private void fillGaps() {
        int W = s.W, H = s.H, N = s.N, M = s.M;
        int[] nbBuf = this.nbBuf;
        int[] owner = s.plate, src = s.src;
        float[] dir = s.dir;
        double detK = 0.35 + s.params.detail / 100.0;
        int[] tally = new int[s.plateCount];
        int[] snapshot = new int[N];
        int step = s.stepCount;

        /* Only the cells no plate reaches need looking at, and the set shrinks fast: keeping
           it as a frontier turns six full-grid scans into one, plus a handful of cells. The
           frontier is in ascending cell order, so the pass sees the same cells in the same
           order as the original full-grid scan. */
        int[] frontier = new int[N];
        int nf = 0;
        for (int i = 0; i < N; i++) {
            if (owner[i] == TectonicLayout.NO_PLATE) frontier[nf++] = i;
        }

        for (int pass = 0; pass < 6 && nf > 0; pass++) {
            System.arraycopy(owner, 0, snapshot, 0, N);
            int next = 0;
            for (int f = 0; f < nf; f++) {
                int i = frontier[f];
                int x = i % W, y = i / W;
                Arrays.fill(tally, 0);
                int best = -1, bestN = 0;
                for (int d = 0; d < 8; d++) {
                    int yy = y + NB8Y[d];
                    if (yy < 0 || yy >= H) continue;
                    int o = snapshot[yy * W + wrapX(x + NB8X[d])];
                    if (o == TectonicLayout.NO_PLATE) continue;
                    int t = ++tally[o];
                    if (t > bestN) {
                        bestN = t;
                        best = o;
                    }
                }
                if (best < 0) {
                    frontier[next++] = i;
                    continue;
                }

                Plate P = s.plates.get(best);
                double qw = P.q.w, qx = -P.q.x, qy = -P.q.y, qz = -P.q.z;
                int i3 = 3 * i;
                double vx = dir[i3], vy = dir[i3 + 1], vz = dir[i3 + 2];
                double tx = 2 * (qy * vz - qz * vy);
                double ty = 2 * (qz * vx - qx * vz);
                double tz = 2 * (qx * vy - qy * vx);
                double rx = vx + qw * tx + (qy * tz - qz * ty);
                double ry = vy + qw * ty + (qz * tx - qx * tz);
                double rz = vz + qw * tz + (qx * ty - qy * tx);
                int j = dirToMat(rx, ry, rz);
                int base = best * M + j;

                int nn = matNeighbors(j, nbBuf);
                int nb = 0, contN = 0;
                double sumE = 0, sumA = 0, minA = 1e9;
                for (int k = 0; k < nn; k++) {
                    int j2 = best * M + nbBuf[k];
                    int c2 = s.crustAll[j2];
                    if (c2 == TectonicLayout.VOID) continue;
                    nb++;
                    sumE += s.elevAll[j2];
                    sumA += s.ageAll[j2];
                    if (s.ageAll[j2] < minA) minA = s.ageAll[j2];
                    if (c2 == TectonicLayout.CONTINENTAL) contN++;
                }

                if (nb >= 4 && (sumA / nb) > 25) {
                    // interior projection hole: repair from the surrounding rock
                    s.crustAll[base] = contN * 2 >= nb ? TectonicLayout.CONTINENTAL : TectonicLayout.OCEANIC;
                    s.ageAll[base] = (int) (sumA / nb);
                    s.elevAll[base] = (float) (sumE / nb);
                } else {
                    // real spreading ridge: mint new ocean floor
                    s.crustAll[base] = TectonicLayout.OCEANIC;
                    s.ageAll[base] = 0;
                    s.elevAll[base] = (float) (-2600 + 190 * s.detailFineM[j] * detK
                            + (TectonicRng.cell(i, step, TectonicLayout.SALT_GAP, pass) - 0.5) * 70);
                    s.freshCrust[i] = 1;
                }
                owner[i] = best;
                src[i] = j;
            }
            nf = next;
        }

        // anything still orphaned (rare, tiny) joins plate 0
        for (int f = 0; f < nf; f++) {
            int i = frontier[f];
            int j = dirToMat(s.dir[3 * i], s.dir[3 * i + 1], s.dir[3 * i + 2]);
            owner[i] = 0;
            src[i] = j;
            if (s.crustAll[j] == TectonicLayout.VOID) {
                s.crustAll[j] = TectonicLayout.OCEANIC;
                s.ageAll[j] = 0;
                s.elevAll[j] = -2600;
                s.freshCrust[i] = 1;
            }
        }
    }

    /**
     * Copies material into the world arrays and measures each plate's area and centroid.
     **/
    private void buildWorldFields() {
        int W = s.W, H = s.H, N = s.N, M = s.M;
        for (int i = 0; i < N; i++) {
            int b = s.plate[i] * M + s.src[i];
            s.elev[i] = s.elevAll[b];
            s.crust[i] = s.crustAll[b];
            s.age[i] = s.ageAll[b];
        }

        Arrays.fill(s.plateArea, 0f);
        Arrays.fill(s.plateCont, 0f);
        Arrays.fill(s.plateCentroid, 0f);
        for (int y = 0; y < H; y++) {
            double cw = s.cosLat[y];
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                int o = s.plate[i];
                if (o >= TectonicLayout.MAX_PLATES) continue;
                s.plateArea[o] += (float) cw;
                if (s.crust[i] == TectonicLayout.CONTINENTAL) s.plateCont[o] += (float) cw;
                s.plateCentroid[3 * o] += (float) (s.dir[3 * i] * cw);
                s.plateCentroid[3 * o + 1] += (float) (s.dir[3 * i + 1] * cw);
                s.plateCentroid[3 * o + 2] += (float) (s.dir[3 * i + 2] * cw);
            }
        }
        for (int k = 0; k < TectonicLayout.MAX_PLATES; k++) {
            double l = FastMath.hypot(s.plateCentroid[3 * k], s.plateCentroid[3 * k + 1], s.plateCentroid[3 * k + 2]);
            if (l > 1e-9) {
                s.plateCentroid[3 * k] = (float) (s.plateCentroid[3 * k] / l);
                s.plateCentroid[3 * k + 1] = (float) (s.plateCentroid[3 * k + 1] / l);
                s.plateCentroid[3 * k + 2] = (float) (s.plateCentroid[3 * k + 2] / l);
            } else if (k < s.plates.size()) {
                double[] sd = s.plates.get(k).seed;
                s.plateCentroid[3 * k] = (float) sd[0];
                s.plateCentroid[3 * k + 1] = (float) sd[1];
                s.plateCentroid[3 * k + 2] = (float) sd[2];
            }
        }

        computeConvergence();
    }

    /** How fast each pair of plates is closing on each other right now. */
    private void computeConvergence() {
        int PC = s.plateCount;
        Arrays.fill(s.pairConverge, 0f);
        for (int a = 0; a < PC; a++) {
            int ca = 3 * a;
            for (int b = a + 1; b < PC; b++) {
                int cb = 3 * b;
                double mx = s.plateCentroid[ca] + s.plateCentroid[cb];
                double my = s.plateCentroid[ca + 1] + s.plateCentroid[cb + 1];
                double mz = s.plateCentroid[ca + 2] + s.plateCentroid[cb + 2];
                double ml = FastMath.hypot(mx, my, mz);
                if (ml < 1e-6) continue;
                mx /= ml;
                my /= ml;
                mz /= ml;

                double sx = s.plateCentroid[cb] - s.plateCentroid[ca];
                double sy = s.plateCentroid[cb + 1] - s.plateCentroid[ca + 1];
                double sz = s.plateCentroid[cb + 2] - s.plateCentroid[ca + 2];
                double dot = sx * mx + sy * my + sz * mz;
                sx -= dot * mx;
                sy -= dot * my;
                sz -= dot * mz;
                double sl = FastMath.hypot(sx, sy, sz);
                if (sl < 1e-6) continue;
                sx /= sl;
                sy /= sl;
                sz /= sl;

                double[] A = s.plates.get(a).omega, B = s.plates.get(b).omega;
                double rx = A[0] - B[0], ry = A[1] - B[1], rz = A[2] - B[2];
                double vx = ry * mz - rz * my;
                double vy = rz * mx - rx * mz;
                double vz = rx * my - ry * mx;

                double closing = (vx * sx + vy * sy + vz * sz) / TectonicParams.REF_RATE;
                double c = closing > 0 ? FastMath.min(1, closing) : 0;
                s.pairConverge[TectonicLayout.pairSlot(a, b)] = (float) c;
                s.pairConverge[TectonicLayout.pairSlot(b, a)] = (float) c;
            }
        }
    }

    /** Push world-space elevation changes back into the moving plates. */
    static void writeBackElevation(PlanetState s) {
        if (s.light) return;    // refined planet: the world grid is the only store
        int N = s.N, M = s.M;
        for (int i = 0; i < N; i++) {
            s.elevAll[s.plate[i] * M + s.src[i]] = (float) Noise.clamp(
                    s.elev[i], TectonicParams.MIN_ELEV, TectonicParams.MAX_ELEV);
        }
    }

    /**
     * Label plate boundaries and how far each cell is from one. For each boundary cell,
     * compare adjacent plate velocities to classify it as divergent (separating), convergent
     * (colliding), or transform. Record which side subducts  in <code>bSub</code> and
     * how fast in <code>bRate</code>.
     **/
    private void classifyBoundaries() {
        int W = s.W, H = s.H, N = s.N;
        Arrays.fill(s.bType, 0);
        Arrays.fill(s.bDist, 255);
        Arrays.fill(s.bRate, 0f);
        Arrays.fill(s.bSub, 0);
        double cellsPerRad = s.W / (2 * FastMath.PI);
        double rateK = TectonicParams.DT_MYR * cellsPerRad * (s.params.plateSpeed / 50.0);

        /* Which band a cell belongs to depends only on the cell and its four neighbours, so
           the labelling is a plain per-cell kernel. The flood measuring the distance to the
           boundary comes after, on this thread. */
        Par.range(H, (y0, y1) -> {
            double[] v0 = new double[3], v1 = new double[3];
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    int me = s.plate[i];
                    int type = 0, sub = 0;
                    double rate = 0, bestClose = 0;
                    boolean found = false;
                    for (int d = 0; d < 4; d++) {
                        int nx2 = d == 0 ? wrapX(x + 1) : d == 1 ? wrapX(x - 1) : x;
                        int ny2 = d == 2 ? y + 1 : d == 3 ? y - 1 : y;
                        if (ny2 < 0 || ny2 >= H) continue;
                        int j = ny2 * W + nx2;
                        int other = s.plate[j];
                        if (other == me) continue;
                        found = true;

                        plateVelocity(s.plates.get(me), i, v0);
                        plateVelocity(s.plates.get(other), j, v1);
                        double rvx = v1[0] - v0[0], rvy = v1[1] - v0[1], rvz = v1[2] - v0[2];
                        double relMag = FastMath.hypot(rvx, rvy, rvz);
                        double sx = s.dir[3 * j] - s.dir[3 * i];
                        double sy = s.dir[3 * j + 1] - s.dir[3 * i + 1];
                        double sz = s.dir[3 * j + 2] - s.dir[3 * i + 2];
                        double sl = FastMath.hypot(sx, sy, sz);
                        if (sl == 0) sl = 1;
                        double closing = (rvx * sx + rvy * sy + rvz * sz) / sl;

                        double r = relMag * rateK;
                        if (Math.abs(closing) > FastMath.abs(bestClose) || type == 0) {
                            bestClose = closing;
                            if (relMag < 1e-9) type = 3;
                            else if (closing > 0.42 * relMag) type = 1;
                            else if (closing < -0.42 * relMag) {
                                type = 2;
                                int ci = s.crust[i], cj = s.crust[j];
                                if (ci == TectonicLayout.OCEANIC && cj == TectonicLayout.CONTINENTAL) sub = 1;
                                else if (ci == TectonicLayout.CONTINENTAL && cj == TectonicLayout.OCEANIC) sub = 0;
                                else if (ci == TectonicLayout.OCEANIC && cj == TectonicLayout.OCEANIC)
                                    sub = s.age[i] >= s.age[j] ? 1 : 0;
                                else sub = 0;
                            } else type = 3;
                        }
                        if (r > rate) rate = r;
                    }
                    if (found) {
                        s.bType[i] = type;
                        s.bDist[i] = 0;
                        s.bRate[i] = (float) rate;
                        s.bSub[i] = sub;
                    }
                }
            }
        });

        /* The flood starts from every labelled cell, in ascending index order as before. */
        int[] queue = new int[N];
        int qn = 0;
        for (int i = 0; i < N; i++) {
            if (s.bDist[i] == 0) queue[qn++] = i;
        }

        int head = 0;
        while (head < qn) {
            int i = queue[head++];
            int d = s.bDist[i];
            if (d >= 9) continue;
            int x = i % W, y = i / W;
            for (int k = 0; k < 4; k++) {
                int nx2 = k == 0 ? wrapX(x + 1) : k == 1 ? wrapX(x - 1) : x;
                int ny2 = k == 2 ? y + 1 : k == 3 ? y - 1 : y;
                if (ny2 < 0 || ny2 >= H) continue;
                int j = ny2 * W + nx2;
                if (s.bDist[j] != 255) continue;
                if (s.plate[j] != s.plate[i]) continue;
                s.bDist[j] = d + 1;
                s.bType[j] = s.bType[i];
                s.bRate[j] = s.bRate[i];
                s.bSub[j] = s.bSub[i];
                queue[qn++] = j;
            }
        }
    }

    /* =====================================================================
     *  Erosion
     * ===================================================================== */

    /** Build a volcanic cone. */
    private void addVolcano(int i, double height, int step) {
        int W = s.W, H = s.H;
        int x = i % W, y = i / W;
        int r = 2 + (int) (TectonicRng.cell(i, step, TectonicLayout.SALT_VOLCANO) * 2.2);
        double amp = height * (0.6 + TectonicRng.cell(i, step, TectonicLayout.SALT_VOLCANO, 1) * 0.6);
        double inv = 1.0 / (r * 0.62);
        for (int dy = -r; dy <= r; dy++) {
            int yy = y + dy;
            if (yy < 0 || yy >= H) continue;
            for (int dx = -r; dx <= r; dx++) {
                double dist = FastMath.sqrt(dx * dx + dy * dy);
                if (dist > r + 0.2) continue;
                int j = yy * W + wrapX(x + dx);
                double t = dist * inv;
                double h = amp * FastMath.exp(-t * t);
                s.elev[j] = (float) Noise.clamp(s.elev[j] + h * 0.5,
                        TectonicParams.MIN_ELEV, TectonicParams.MAX_ELEV);
                int b = s.plate[j] * s.M + s.src[j];
                if (s.crustAll[b] == TectonicLayout.OCEANIC && s.elev[j] > 400) {
                    s.crustAll[b] = TectonicLayout.CONTINENTAL;
                    s.crust[j] = TectonicLayout.CONTINENTAL;
                }
            }
        }
    }

    /** Talus: shears off anything steeper than rock allows. */
    private void thermalErosion(double k) {
        if (k <= 0) return;
        int W = s.W, H = s.H;
        float sea = s.params.seaLevel;
        final float talus = 750;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                float e = s.elev[i];
                if (e < sea) continue;
                int bestJ = -1;
                double bestDrop = talus;
                for (int d = 0; d < 4; d++) {
                    int nx2 = d == 0 ? wrapX(x + 1) : d == 1 ? wrapX(x - 1) : x;
                    int ny2 = d == 2 ? y + 1 : d == 3 ? y - 1 : y;
                    if (ny2 < 0 || ny2 >= H) continue;
                    int j = ny2 * W + nx2;
                    if (e >= sea && s.elev[j] < sea - 400) continue;
                    double drop = e - s.elev[j];
                    if (drop > bestDrop) {
                        bestDrop = drop;
                        bestJ = j;
                    }
                }
                if (bestJ >= 0) {
                    double move = (bestDrop - talus) * 0.5 * k;
                    s.elev[i] = (float) (s.elev[i] - move);
                    s.elev[bestJ] = (float) (s.elev[bestJ] + move);
                }
            }
        }
    }

    /** Hillslope creep: diffusion of the land surface. */
    private void hillslopeDiffusion(double D) {
        if (D <= 0) return;
        int W = s.W, H = s.H, N = s.N;
        float sea = s.params.seaLevel;
        float[] elev = s.elev;
        float[] out = s.tmpC;
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    double e = elev[i];
                    if (e < sea) {
                        out[i] = elev[i];
                        continue;
                    }
                    double sum = 0;
                    for (int d = 0; d < 4; d++) {
                        int nx2 = d == 0 ? wrapX(x + 1) : d == 1 ? wrapX(x - 1) : x;
                        int ny2 = d == 2 ? (y + 1 < H ? y + 1 : y) : d == 3 ? (y > 0 ? y - 1 : y) : y;
                        double v = elev[ny2 * W + nx2];
                        sum += v < sea ? sea - 40 : v;
                    }
                    double alt = 1 - 0.45 * FastMath.min(1, FastMath.max(0, (e - sea - 1200) / 2600));
                    out[i] = (float) (e + (sum * 0.25 - e) * FastMath.min(0.85, D * alt));
                }
            }
        });
        System.arraycopy(out, 0, elev, 0, N);
    }

    /** Counting sort of the cells by descending elevation, O(N). */
    private void sortCellsByElevDesc() {
        int N = s.N;
        int[] order = s.order;
        float[] elev = s.elev;
        final double lo = TectonicParams.MIN_ELEV;
        final double inv = 2047.0 / (TectonicParams.MAX_ELEV - TectonicParams.MIN_ELEV);
        int[] bins = new int[2049];
        for (int i = 0; i < N; i++) {
            int b = (int) ((elev[i] - lo) * inv);
            if (b < 0) b = 0;
            else if (b > 2047) b = 2047;
            bins[2047 - b]++;
        }
        int sum = 0;
        for (int b = 0; b < 2048; b++) {
            int c = bins[b];
            bins[b] = sum;
            sum += c;
        }
        for (int i = 0; i < N; i++) {
            int b = (int) ((elev[i] - lo) * inv);
            if (b < 0) b = 0;
            else if (b > 2047) b = 2047;
            order[bins[2047 - b]++] = i;
        }
    }

    /** Stream power, run every tectonic step with the latitude rain belts. */
    private void tectonicErosion(double k) {
        if (k <= 0) return;
        int W = s.W, H = s.H, N = s.N;
        float sea = s.params.seaLevel;
        float[] elev = s.elev;
        float[] q = s.tmpA;
        float[] sed = s.tmpB;
        int[] flowTo = s.flowTo;

        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                double belt = s.rainBelt[y];
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    q[i] = (float) (elev[i] >= sea ? belt * (0.75 + 0.5 * s.jitter[i]) : 0);
                    sed[i] = 0;
                }
            }
        });

        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    if (elev[i] < sea) {
                        flowTo[i] = -1;
                        continue;
                    }
                    int best = -1;
                    double bestDrop = 0;
                    for (int d = 0; d < 8; d++) {
                        int yy = y + NB8Y[d];
                        if (yy < 0 || yy >= H) continue;
                        int j = yy * W + wrapX(x + NB8X[d]);
                        double drop = (elev[i] - elev[j]) / (NB8X[d] != 0 && NB8Y[d] != 0 ? 1.41 : 1);
                        if (drop > bestDrop) {
                            bestDrop = drop;
                            best = j;
                        }
                    }
                    flowTo[i] = best;
                }
            }
        });

        sortCellsByElevDesc();
        int[] order = s.order;
        for (int n = 0; n < N; n++) {
            int i = order[n];
            int j = flowTo[i];
            if (j >= 0) q[j] += q[i];
        }

        double depK = 0.30 * (s.params.deposition / 50.0);
        for (int n = 0; n < N; n++) {
            int i = order[n];
            if (elev[i] < sea) {
                sed[i] = 0;
                continue;
            }
            int j = flowTo[i];
            if (j < 0) {
                sed[i] = 0;
                continue;
            }
            double drop = elev[i] - elev[j];
            if (drop <= 0) continue;
            double e = k * FastMath.sqrt(q[i]) * (drop / 900.0) * TectonicParams.DT_MYR;
            double room = FastMath.max(0, elev[i] - FastMath.max(sea - 60, elev[j])) * 0.5;
            if (e > room) e = room;
            elev[i] = (float) (elev[i] - e);
            double load = sed[i] + e;
            double settle = load * depK;
            if (elev[j] >= sea) elev[j] = (float) (elev[j] + settle);
            sed[j] = (float) (load - settle);
            sed[i] = 0;
        }
    }

    /* =====================================================================
     *  Small growable lists
     * ===================================================================== */

    private static final class IntList {
        int[] data;
        int n;

        IntList(int capacity) {
            data = new int[capacity];
        }

        void add(int v) {
            if (n == data.length) data = Arrays.copyOf(data, n * 2);
            data[n++] = v;
        }

        void clear() {
            n = 0;
        }
    }

    /** Triples (excess, a, b), sorted by descending excess. */
    private static final class DoubleList {
        double[] ex;
        int[] a, b;
        int n;

        DoubleList(int capacity) {
            ex = new double[capacity];
            a = new int[capacity];
            b = new int[capacity];
        }

        void add(double e, int ia, int ib) {
            if (n == ex.length) {
                ex = Arrays.copyOf(ex, n * 2);
                a = Arrays.copyOf(a, n * 2);
                b = Arrays.copyOf(b, n * 2);
            }
            ex[n] = e;
            a[n] = ia;
            b[n] = ib;
            n++;
        }

        void sortDescending() {
            // Insertion sort: n is at most a few dozen pairs.
            for (int i = 1; i < n; i++) {
                double ev = ex[i];
                int av = a[i], bv = b[i];
                int j = i - 1;
                while (j >= 0 && ex[j] < ev) {
                    ex[j + 1] = ex[j];
                    a[j + 1] = a[j];
                    b[j + 1] = b[j];
                    j--;
                }
                ex[j + 1] = ev;
                a[j + 1] = av;
                b[j + 1] = bv;
            }
        }

        int getA(int i) {
            return a[i];
        }

        int getB(int i) {
            return b[i];
        }
    }
}
