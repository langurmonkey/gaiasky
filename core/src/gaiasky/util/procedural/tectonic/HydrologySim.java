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
 * CPU implementation of the hydrology simulation: depression filling, flow
 * directions, drainage accumulation, lakes, salt flats, the river mask and fluvial erosion.
 * <p>
 * This is the part of the simulation that is hardest to parallelize: the depression fill is a
 * single greedy flood and the accumulation walks a drainage DAG in fill order, so those two
 * stay sequential in every backend, which is why they live in their own class. What can be
 * split (flow directions, the masks, the lake and salt-flat passes) is. The flood runs on a
 * radix heap and seeds only the sea cells that touch land, and the drainage sort keeps only
 * the land cells and is a radix sort on the float bits instead of a comparison sort. The fill
 * field is uniquely determined by "pop the lowest fill", so all of that gives the same answer
 * as the reference, down to the bit.
 */
public final class HydrologySim {

    private static final int[] NB8X = {1, -1, 0, 0, 1, 1, -1, -1};
    private static final int[] NB8Y = {0, 0, 1, -1, 1, -1, 1, -1};

    private final PlanetState s;
    private final int W, H, N;
    private final double sea;

    /** Scratch of the drainage sort, reused across the passes of a run. */
    private int[] sortTmp;
    private final int[] radixCount = new int[1 << 16];
    /** Number of land cells in {@link PlanetState#order}: the only ones the sort keeps. */
    private int landCount;

    public HydrologySim(PlanetState s) {
        this.s = s;
        this.W = s.W;
        this.H = s.H;
        this.N = s.N;
        this.sea = s.params.seaLevel;
    }

    private int wrapX(int x) {
        int r = x % W;
        return r < 0 ? r + W : r;
    }

    /* =====================================================================
     *  Priority-flood, drainage, lakes
     * ===================================================================== */

    public void computeHydrology(boolean applyErosion) {
        float[] fill = s.fill;
        byte[] visited = new byte[N];
        PitQueue heap = new PitQueue(N + 8, fill);

        boolean anyOcean = false;
        for (int i = 0; i < N; i++) {
            fill[i] = s.elev[i];
            if (s.elev[i] < sea) {
                visited[i] = 1;
                anyOcean = true;
            }
        }
        if (!anyOcean) {
            int mi = 0;
            for (int i = 1; i < N; i++) if (s.elev[i] < s.elev[mi]) mi = i;
            visited[mi] = 1;
            heap.push(mi, fill[mi]);
        }
        /* Only the sea cells that touch land can discover anything: a sea cell surrounded by
           sea has all eight neighbours visited already, so popping it does nothing. Skipping
           those leaves the flood, and its result, identical. */
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int i = y * W + x;
                if (visited[i] == 0) continue;
                boolean coast = false;
                for (int d = 0; d < 8 && !coast; d++) {
                    int yy = y + NB8Y[d];
                    if (yy < 0 || yy >= H) continue;
                    if (visited[yy * W + wrapX(x + NB8X[d])] == 0) {
                        coast = true;
                        break;
                    }
                }
                if (coast) heap.push(i, fill[i]);
            }
        }

        /* Filled flats drain along a faint irregular grain instead of dead straight. */
        final double EPS = 0.008;
        while (heap.size > 0) {
            int i = heap.pop();
            int x = i % W, y = i / W;
            for (int d = 0; d < 8; d++) {
                int yy = y + NB8Y[d];
                if (yy < 0 || yy >= H) continue;
                int j = yy * W + wrapX(x + NB8X[d]);
                if (visited[j] != 0) continue;
                visited[j] = 1;
                fill[j] = (float) FastMath.max(s.elev[j], fill[i] + EPS * (0.25 + 1.5 * s.jitter[j]));
                heap.push(j, fill[j]);
            }
        }

        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                if (s.elev[i] < sea) {
                    s.lake[i] = 0;
                    continue;
                }
                double depth = fill[i] - s.elev[i];
                if (depth > 28) {
                    s.lake[i] = 1;
                } else {
                    if (depth > 0.001) s.elev[i] = fill[i];
                    s.lake[i] = 0;
                }
            }
        });

        /* flow directions on the filled surface, strictly downhill so no loops are possible */
        Par.range(H, (y0, y1) -> {
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < W; x++) {
                    int i = y * W + x;
                    if (s.elev[i] < sea) {
                        s.flowTo[i] = -1;
                        continue;
                    }
                    int best = -1;
                    double bestScore = Double.NEGATIVE_INFINITY;
                    for (int d = 0; d < 8; d++) {
                        int yy = y + NB8Y[d];
                        if (yy < 0 || yy >= H) continue;
                        int j = yy * W + wrapX(x + NB8X[d]);
                        if (fill[j] >= fill[i]) continue;
                        double drop = (fill[i] - fill[j]) / ((NB8X[d] != 0 && NB8Y[d] != 0) ? 1.41 : 1);
                        double score = drop + 0.02 * s.jitter[j];
                        if (score > bestScore) {
                            bestScore = score;
                            best = j;
                        }
                    }
                    s.flowTo[i] = best;
                }
            }
        });

        /* accumulation walks the DAG in descending fill order */
        sortByFillDesc();

        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                s.discharge[i] = (float) (s.elev[i] >= sea ? FastMath.max(15, s.precip[i]) / 1000.0 : 0);
            }
        });
        for (int k = 0; k < landCount; k++) {
            int i = s.order[k], j = s.flowTo[i];
            if (j >= 0) s.discharge[j] += s.discharge[i];
        }

        removeLakeSpeckle();
        markDryBasins();
        updateRiverMask();
        if (applyErosion) fluvialErosion();
    }

    /**
     * Stable sort of the cell indices by descending {@code fill}, as the reference's
     * {@code Array.sort} does. Ties cannot exchange water (flow is strictly downhill in
     * fill), so any stable order reproduces the reference exactly.
     * <p>
     * Radix sort on the float bits, two 16-bit digits: linear, where the merge sort it
     * replaces was N log N with an array copy per level. Sorting the bit patterns of the
     * floats is exact, unlike bucketing the values.
     */
    private void sortByFillDesc() {
        int[] order = s.order;
        float[] fill = s.fill;
        if (sortTmp == null || sortTmp.length < N) sortTmp = new int[N];
        int[] tmp = sortTmp;
        int[] count = radixCount;

        /* Only the land drains: water leaves the grid at the coast and never picks up
           discharge again, so the sea cells carry nothing and their place in the order is
           irrelevant. Sorting the third of the grid that is land is enough. */
        int n = 0;
        for (int i = 0; i < N; i++) {
            if (s.elev[i] >= sea) order[n++] = i;
        }
        landCount = n;

        for (int shift = 0; shift < 32; shift += 16) {
            Arrays.fill(count, 0);
            for (int i = 0; i < n; i++) count[key(fill[order[i]], shift)]++;
            int sum = 0;
            for (int b = 0; b < count.length; b++) {
                int c = count[b];
                count[b] = sum;
                sum += c;
            }
            for (int i = 0; i < n; i++) {
                int v = order[i];
                tmp[count[key(fill[v], shift)]++] = v;
            }
            System.arraycopy(tmp, 0, order, 0, n);
        }
    }

    /** One 16-bit digit of the descending-order key of a float. */
    private static int key(float f, int shift) {
        int bits = Float.floatToIntBits(f);
        int asc = bits < 0 ? ~bits : bits ^ 0x80000000;
        return (~asc >>> shift) & 0xFFFF;
    }

    /* =====================================================================
     *  Lakes, salt flats, rivers
     * ===================================================================== */

    /** A finer grid turns every one-cell dip into a lake; keep only real bodies. */
    private void removeLakeSpeckle() {
        final int MIN_CELLS = 5;
        byte[] seen = new byte[N];
        int[] stack = new int[4096];
        int[] member = new int[8];
        int memberN = 0;
        for (int i0 = 0; i0 < N; i0++) {
            if (seen[i0] != 0 || s.lake[i0] != 1) continue;
            int sp = 0, count = 0;
            boolean overflow = false;
            memberN = 0;
            stack[sp++] = i0;
            seen[i0] = 1;
            while (sp > 0) {
                int i = stack[--sp];
                if (memberN == member.length) member = Arrays.copyOf(member, memberN * 2);
                member[memberN++] = i;
                count++;
                if (count >= MIN_CELLS) {
                    overflow = true;
                    break;
                }
                int x = i % W, y = i / W;
                for (int d = 0; d < 4; d++) {
                    int nx = d == 0 ? wrapX(x + 1) : d == 1 ? wrapX(x - 1) : x;
                    int ny = d == 2 ? y + 1 : d == 3 ? y - 1 : y;
                    if (ny < 0 || ny >= H) continue;
                    int j = ny * W + nx;
                    if (seen[j] != 0 || s.lake[j] != 1) continue;
                    if (sp >= stack.length) continue;
                    seen[j] = 1;
                    stack[sp++] = j;
                }
            }
            if (!overflow && count < MIN_CELLS) {
                for (int k = 0; k < memberN; k++) s.lake[member[k]] = 0;
            }
        }
    }

    /** In ice-free arid zones, evaporation outpaces the water input: lake becomes salt flat. */
    private void markDryBasins() {
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                if (s.lake[i] != 1) continue;
                if (s.precip[i] >= 250) continue;
                if (s.temp[i] < -2.0) continue;
                double climateThreshold = FastMath.max(0, (s.temp[i] + 10) * 10);
                double totalWaterInput = s.precip[i] + (s.discharge[i] * 2.2);
                if (totalWaterInput < climateThreshold) s.lake[i] = 2;
            }
        });
        for (int pass = 0; pass < 2; pass++) {
            byte[] copy = s.lake.clone();
            Par.range(H, (y0, y1) -> {
                for (int y = y0; y < y1; y++) {
                    for (int x = 0; x < W; x++) {
                        int i = y * W + x;
                        if (copy[i] == 0) continue;
                        int wet = 0, dry = 0;
                        for (int dy = -1; dy <= 1; dy++) {
                            for (int dx = -1; dx <= 1; dx++) {
                                if (dx == 0 && dy == 0) continue;
                                int nx = wrapX(x + dx);
                                int ny = FastMath.max(0, FastMath.min(H - 1, y + dy));
                                byte t = copy[ny * W + nx];
                                if (t == 1) wet++;
                                else if (t == 2) dry++;
                            }
                        }
                        if (wet + dry == 0) continue;
                        if (copy[i] == 2 && wet >= 3) s.lake[i] = 1;
                        else if (copy[i] == 1 && dry >= 7) s.lake[i] = 2;
                    }
                }
            });
        }
    }

    /** Which streams are big enough to draw; thresholds scale with grid size. */
    public void updateRiverMask() {
        double t = s.params.riverDensity / 100.0;
        double resScale = (W / 512.0) * (W / 512.0);
        double threshold = Noise.lerp(26, 2.2, t * t) * resScale;
        Par.range(N, (i0, i1) -> {
            for (int i = i0; i < i1; i++) {
                s.river[i] = (byte) ((s.flowTo[i] >= 0 && s.discharge[i] > threshold && s.lake[i] == 0) ? 1 : 0);
            }
        });
    }

    /* =====================================================================
     *  Fluvial erosion
     * ===================================================================== */

    /** Stream power with sediment transport, floodplains and deltas. */
    public void fluvialErosion() {
        double K = 3.2 * (s.params.erosion / 50.0);
        double depK = s.params.deposition / 50.0;
        if (K <= 0) return;
        float[] sed = s.sediment;
        Arrays.fill(sed, 0f);

        for (int k = 0; k < landCount; k++) {
            int i = s.order[k];
            int j = s.flowTo[i];
            if (j < 0) continue;

            double slope = FastMath.max(0, s.elev[i] - s.elev[j]) / 900.0;
            double q = s.discharge[i];
            double eroded = K * q * slope;
            eroded = FastMath.min(eroded, FastMath.max(0, s.elev[i] - FastMath.max(sea - 40, s.elev[j])) * 0.62);
            s.elev[i] = (float) (s.elev[i] - eroded);
            sed[i] = (float) (sed[i] + eroded);

            double cap = 30 * q * (slope + 0.02) * depK;
            if (sed[i] > cap) {
                double drop = (sed[i] - cap) * 0.5;
                s.elev[i] = (float) (s.elev[i] + drop * 0.8);
                sed[i] = (float) (sed[i] - drop);
            }

            if (s.elev[j] < sea) {
                /* the river reaches the sea and drops its load: a delta */
                double dump = sed[i] * depK;
                if (dump > 0) {
                    double room = sea + 4 - s.elev[j];
                    double used = FastMath.min(dump * 0.7, FastMath.max(0, room));
                    s.elev[j] = (float) (s.elev[j] + used);
                    int x = j % W, y = j / W;
                    double rest = (dump - used) * 0.4;
                    for (int d = 0; d < 4 && rest > 0.01; d++) {
                        int nx2 = d == 0 ? wrapX(x + 1) : d == 1 ? wrapX(x - 1) : x;
                        int ny2 = d == 2 ? FastMath.min(H - 1, y + 1) : d == 3 ? FastMath.max(0, y - 1) : y;
                        int jj = ny2 * W + nx2;
                        if (s.elev[jj] < sea) {
                            s.elev[jj] = (float) (s.elev[jj] + rest * 0.5);
                            rest *= 0.5;
                        }
                    }
                }
                sed[i] = 0;
            } else {
                sed[j] += sed[i];
                sed[i] = 0;
            }
        }
        TectonicSim.writeBackElevation(s);
    }

    /* =====================================================================
     *  Priority queue of the depression filler
     * ===================================================================== */

    /**
     * Monotone priority queue for the depression filler: a radix heap over the float fill
     * values. Popping always returns the lowest fill, and fills only ever grow, so the
     * extracted keys are non-decreasing and the bucket index (the bit length of the xor
     * with the last key extracted) never needs a search: each item is moved a bounded
     * number of times, which makes the whole flood close to linear.
     * <p>
     * Any queue that pops the true minimum gives the same fill field (a cell's label is
     * max(elev, parent + eps) and equal parents give equal labels), so this can replace the
     * binary heap the reference uses without changing a number.
     */
    static final class PitQueue {
        /** Buckets indexed by the bit length of (key ^ last), 0..32. */
        private static final int BUCKETS = 33;
        private final int[] next;
        private final int[] head = new int[BUCKETS];
        private final float[] key;
        /** Transformed key of the most recently extracted cell. */
        private long last = 0L;
        int size;

        PitQueue(int capacity, float[] key) {
            this.next = new int[capacity];
            this.key = key;
            Arrays.fill(head, -1);
        }

        /** Monotone map from float to a 32-bit unsigned key. */
        private static long keyOf(float f) {
            int bits = Float.floatToIntBits(f);
            return (bits < 0 ? ~bits : bits ^ 0x80000000) & 0xFFFFFFFFL;
        }

        private int bucket(long k) {
            long d = k ^ last;
            return d == 0L ? 0 : 64 - Long.numberOfLeadingZeros(d);
        }

        void push(int cell, float k) {
            int b = bucket(keyOf(k));
            next[cell] = head[b];
            head[b] = cell;
            size++;
        }

        int pop() {
            if (head[0] == -1) {
                int b = 1;
                while (head[b] == -1) b++;
                long min = Long.MAX_VALUE;
                for (int i = head[b]; i != -1; i = next[i]) {
                    long k = keyOf(key[i]);
                    if (k < min) min = k;
                }
                last = min;
                int i = head[b];
                head[b] = -1;
                while (i != -1) {
                    int nx = next[i];
                    int nb = bucket(keyOf(key[i]));
                    next[i] = head[nb];
                    head[nb] = i;
                    i = nx;
                }
            }
            int top = head[0];
            head[0] = next[top];
            size--;
            return top;
        }
    }
}
