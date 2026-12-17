/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;

/**
 * Sanity checks on the CPU implementation of the tectonic generator. */
public class TectonicPortTest {

    @Test
    public void dirToMatFacesAndBounds() {
        final int F = 160;
        final int M = TectonicLayout.materialCells(F);
        // Axis directions land on the expected face: +X, -X, +Y, -Y, +Z, -Z.
        int[] expectedFace = {0, 1, 2, 3, 4, 5};
        double[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int k = 0; k < dirs.length; k++) {
            int m = TectonicLayout.dirToMat(F, dirs[k][0], dirs[k][1], dirs[k][2]);
            Assert.assertTrue(m >= 0 && m < M);
            Assert.assertEquals(expectedFace[k], m / (F * F));
        }
    }

    /**
     * The mapping runs off a table and then checks the cell index against the exact cell
     * edges. Check that this returns what the reference computes with {@code Math.atan}, on
     * random directions, on the face axes and on points sitting right on the cell edges.
     */
    @Test
    public void tableMappingMatchesTheReferenceAtan() {
        final int F = 160;
        final TectonicLayout.CubeMap cm = TectonicLayout.cubeMap(F);
        double worst = 0;
        long mismatches = 0, total = 0;

        java.util.Random rnd = new java.util.Random(7);
        for (int k = 0; k < 400_000; k++) {
            double x = rnd.nextGaussian(), y = rnd.nextGaussian(), z = rnd.nextGaussian();
            double l = Math.sqrt(x * x + y * y + z * z);
            x /= l;
            y /= l;
            z /= l;
            int a = referenceDirToMat(F, x, y, z);
            int b = cm.dirToMat(x, y, z);
            total++;
            if (a != b) mismatches++;
            worst = Math.max(worst, Math.abs(tableAtan(x) - Math.atan(x)));
        }
        Assert.assertEquals("table mapping must agree with Math.atan on random directions",
                0, mismatches);

        /* points on the cell edges: the atan table is what the guess is made from, so these
           are the only inputs where the guess can be off, and the correction has to fix it */
        double[] d = new double[3];
        mismatches = 0;
        total = 0;
        for (int m = 0; m < 6 * F * F; m += 37) {
            TectonicLayout.cellToDir(F, m, d);
            for (double push : new double[]{0, 1e-12, -1e-12, 1e-9, -1e-9}) {
                double x = d[0] * (1 + push), y = d[1] * (1 + push), z = d[2] * (1 + push);
                double l = Math.sqrt(x * x + y * y + z * z);
                x /= l;
                y /= l;
                z /= l;
                total++;
                if (referenceDirToMat(F, x, y, z) != cm.dirToMat(x, y, z)) mismatches++;
            }
        }
        Assert.assertEquals("table mapping must agree with Math.atan near the cell edges",
                0, mismatches);

        /* the cube map instance and the static entry point are the same mapping */
        for (int k = 0; k < 1000; k++) {
            double x = rnd.nextGaussian(), y = rnd.nextGaussian(), z = rnd.nextGaussian();
            Assert.assertEquals(TectonicLayout.dirToMat(F, x, y, z), cm.dirToMat(x, y, z));
        }
    }

    /** The reference's mapping, straight from the JavaScript, on {@code Math.atan}. */
    private static int referenceDirToMat(int F, double x, double y, double z) {
        double ax = Math.abs(x), ay = Math.abs(y), az = Math.abs(z);
        int face;
        double u, v, m;
        if (ax >= ay && ax >= az) {
            m = ax;
            if (x > 0) {
                face = 0;
                u = -z / m;
                v = y / m;
            } else {
                face = 1;
                u = z / m;
                v = y / m;
            }
        } else if (ay >= az) {
            m = ay;
            if (y > 0) {
                face = 2;
                u = x / m;
                v = -z / m;
            } else {
                face = 3;
                u = x / m;
                v = z / m;
            }
        } else {
            m = az;
            if (z > 0) {
                face = 4;
                u = x / m;
                v = y / m;
            } else {
                face = 5;
                u = -x / m;
                v = y / m;
            }
        }
        u = Math.atan(u) * 4 / Math.PI;
        v = Math.atan(v) * 4 / Math.PI;
        int iu = (int) ((u + 1) * 0.5 * F);
        if (iu < 0) iu = 0;
        else if (iu >= F) iu = F - 1;
        int iv = (int) ((v + 1) * 0.5 * F);
        if (iv < 0) iv = 0;
        else if (iv >= F) iv = F - 1;
        return (face * F + iv) * F + iu;
    }

    /** Interpolated atan from the table, for the accuracy check above. */
    private static double tableAtan(double t) {
        final int n = 4096;
        double[] lut = new double[n + 1];
        for (int k = 0; k <= n; k++) lut[k] = Math.atan((double) k / n);
        double a = Math.abs(t), s = a * n;
        int k = Math.min(n - 1, (int) s);
        double v = lut[k] + (lut[k + 1] - lut[k]) * (s - k);
        return t < 0 ? -v : v;
    }

    @Test
    public void cellToDirRoundTripsThroughDirToMat() {
        final int F = 160;
        final int M = TectonicLayout.materialCells(F);
        double[] d = new double[3];
        int mismatches = 0;
        // Cell centres must map back to their own cell. The face edges are excluded
        // because a centre on the seam between two faces may land either side.
        for (int m = 0; m < M; m++) {
            int face = m / (F * F);
            int rem = m - face * F * F;
            int iv = rem / F, iu = rem - iv * F;
            if (iu == 0 || iu == F - 1 || iv == 0 || iv == F - 1) continue;
            TectonicLayout.cellToDir(F, m, d);
            if (TectonicLayout.dirToMat(F, d[0], d[1], d[2]) != m) mismatches++;
        }
        Assert.assertEquals("interior cell centres must round-trip", 0, mismatches);
    }

    @Test
    public void cellDirIsUnitLength() {
        final int F = 64;
        final int M = TectonicLayout.materialCells(F);
        double[] d = new double[3];
        for (int m = 0; m < M; m += 37) {
            TectonicLayout.cellToDir(F, m, d);
            double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
            Assert.assertEquals("cell direction must be a unit vector", 1.0, len, 1e-9);
        }
    }

    @Test
    public void hashRngIsUniformAndOrderIndependent() {
        final int N = 100_000;
        double sum = 0, sum2 = 0;
        for (int i = 0; i < N; i++) {
            float v = TectonicRng.cell(i, 3, TectonicLayout.SALT_SUBDUCT);
            Assert.assertTrue("out of [0,1): " + v, v >= 0f && v < 1f);
            sum += v;
            sum2 += v * v;
        }
        double mean = sum / N;
        double var = sum2 / N - mean * mean;
        Assert.assertEquals("hash RNG mean", 0.5, mean, 0.01);
        Assert.assertEquals("hash RNG variance", 1.0 / 12.0, var, 0.005);
        // Different salts at the same cell must decorrelate.
        Assert.assertNotEquals("salts must decorrelate",
                TectonicRng.cell(7, 3, TectonicLayout.SALT_ARC),
                TectonicRng.cell(7, 3, TectonicLayout.SALT_ACCRETE), 0.0);
        // Same inputs, same value.
        Assert.assertEquals("same inputs, same value",
                TectonicRng.cell(7, 3, TectonicLayout.SALT_ARC),
                TectonicRng.cell(7, 3, TectonicLayout.SALT_ARC), 0.0);
    }

    @Test
    public void oceanDepthDecreasesWithAge() {
        double prev = TectonicSim.oceanDepthForAge(0);
        for (int age = 10; age <= 200; age += 10) {
            double d = TectonicSim.oceanDepthForAge(age);
            Assert.assertTrue("ocean floor must sink with age, " + age + " Myr", d < prev);
            prev = d;
        }
    }

    @Test
    public void smallPlanetIsDeterministic() {
        TectonicParams p = new TectonicParams();
        p.seed = "unit-test";
        p.resolution = 128;

        float[] a = run(p, 6);
        float[] b = run(p, 6);
        Assert.assertArrayEquals("same seed, same elevation field", a, b, 0f);

        // A different seed has to produce a different planet.
        TectonicParams q = new TectonicParams();
        q.seed = "unit-test-2";
        q.resolution = 128;
        float[] c = run(q, 6);
        Assert.assertFalse("different seeds must differ", Arrays.equals(a, c));
    }

    @Test
    public void smallPlanetIsSane() {
        TectonicParams p = new TectonicParams();
        p.seed = "unit-test";
        p.resolution = 128;
        p.continental = 32f;
        TectonicSim sim = new TectonicSim(p);
        sim.generate();
        // Land fraction is quantile-exact at generation time.
        int land = 0;
        for (int i = 0; i < sim.s.N; i++) if (sim.s.elev[i] >= p.seaLevel) land++;
        double frac = land / (double) sim.s.N;
        Assert.assertEquals("initial land fraction follows the continental setting", 0.32, frac, 0.02);

        for (int i = 0; i < 6; i++) sim.step();
        for (int i = 0; i < sim.s.N; i++) {
            Assert.assertTrue("elevation within bounds: " + sim.s.elev[i],
                    sim.s.elev[i] >= TectonicParams.MIN_ELEV && sim.s.elev[i] <= TectonicParams.MAX_ELEV);
            Assert.assertTrue("owner is a real plate", sim.s.owner[i] >= 0 && sim.s.owner[i] < sim.s.plateCount);
            Assert.assertTrue("source material cell is in range", sim.s.src[i] >= 0 && sim.s.src[i] < sim.s.M);
        }
        boolean sawBoundary = false;
        for (int i = 0; i < sim.s.N; i++) if (sim.s.bType[i] != 0) sawBoundary = true;
        Assert.assertTrue("some cell should be labelled as a plate boundary", sawBoundary);
    }

    private static float[] run(TectonicParams p, int steps) {
        TectonicSim sim = new TectonicSim(p);
        sim.generate();
        for (int i = 0; i < steps; i++) sim.step();
        return sim.s.elev.clone();
    }
}
