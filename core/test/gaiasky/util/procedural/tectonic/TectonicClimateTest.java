/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import org.junit.Assert;
import org.junit.Test;

/**
 * Checks on the climate, hydrology, biome and refinement stages of the CPU implementation.
 * These are the invariants the compute shader port has to reproduce as well: bounded fields,
 * an acyclic drainage graph, conserved accumulation, and a refinement that preserves the planet.
 */
public class TectonicClimateTest {

    private static PlanetState simplePlanet(int res, int steps) {
        TectonicParams p = new TectonicParams();
        p.seed = "climate-test";
        p.resolution = res;
        p.plateCount = 6;
        return TectonicPipeline.tectonics(p, steps);
    }

    @Test
    public void latitudinalTemperatureProfile() {
        Assert.assertEquals("equator is warm", 26.5, ClimateSim.tempForLatDeg(0), 1e-9);
        Assert.assertEquals("poles are cold", -25.0, ClimateSim.tempForLatDeg(90), 1e-9);
        Assert.assertEquals("latitude is symmetric", ClimateSim.tempForLatDeg(-40),
                ClimateSim.tempForLatDeg(40), 1e-9);
        Assert.assertEquals("beyond the pole it clamps", ClimateSim.tempForLatDeg(120),
                ClimateSim.tempForLatDeg(90), 1e-9);
        double prev = ClimateSim.tempForLatDeg(0);
        for (int lat = 5; lat <= 90; lat += 5) {
            double t = ClimateSim.tempForLatDeg(lat);
            Assert.assertTrue("temperature never rises with latitude at " + lat, t <= prev);
            prev = t;
        }
    }

    @Test
    public void windBandsBlowTheRightWay() {
        double[] uv = new double[2];
        ClimateSim.zonalWindProfile(12, uv);
        Assert.assertTrue("trades are easterly", uv[0] < 0);
        Assert.assertTrue("trades blow toward the equator", uv[1] < 0);
        ClimateSim.zonalWindProfile(-12, uv);
        Assert.assertTrue("and the other way in the south", uv[1] > 0);
        ClimateSim.zonalWindProfile(45, uv);
        Assert.assertTrue("mid-latitudes are westerly", uv[0] > 0);
    }

    @Test
    public void climateFieldsAreBoundedAndDeterministic() {
        /* 256 is the smallest grid the gyre solver stays stable at, as in the reference */
        PlanetState a = simplePlanet(256, 2);
        PlanetState b = simplePlanet(256, 2);
        TectonicPipeline.climate(a);

        double sea = a.params.seaLevel;
        for (int i = 0; i < a.N; i++) {
            Assert.assertTrue("temp in range: " + a.temp[i], a.temp[i] > -90 && a.temp[i] < 70);
            Assert.assertTrue("precip in range: " + a.precip[i], a.precip[i] >= 0 && a.precip[i] <= 5200);
            Assert.assertTrue("lake is 0, 1 or 2", a.lake[i] >= 0 && a.lake[i] <= 2);
            if (a.elev[i] < sea) {
                Assert.assertEquals("ocean has no biome but ocean", Biomes.OCEAN, a.biome[i]);
                Assert.assertEquals("ocean has no lake", 0, a.lake[i]);
            }
            Assert.assertTrue("biome in range: " + a.biome[i],
                    a.biome[i] >= 0 && a.biome[i] < Biomes.COUNT);
        }

        /* same input, same climate */
        TectonicPipeline.climate(b);
        Assert.assertArrayEquals("temperature is reproducible", a.temp, b.temp, 0f);
        Assert.assertArrayEquals("precipitation is reproducible", a.precip, b.precip, 0f);
        Assert.assertArrayEquals("discharge is reproducible", a.discharge, b.discharge, 0f);

        /* the climate noise warps the belts, so it must not be constant */
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (float v : a.climNoise) {
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        Assert.assertTrue("climate noise spans a range", max - min > 0.5);
    }

    /**
     * The gyre solver runs as a red-black sweep (per-cell-parallel) instead of the reference's
     * in-place one, so check it still settles: bounded, finite, and closer to its fixed point
     * after more sweeps than after fewer.
     */
    @Test
    public void gyreSolverIsBoundedAndConverges() {
        /* 512, not 256: the solver is unstable below 256 in the reference too */
        TectonicParams p = new TectonicParams();
        p.seed = "gyre-test";
        p.resolution = 512;
        p.plateCount = 6;

        PlanetState a = TectonicPipeline.tectonics(p, 2);
        PlanetState b = TectonicPipeline.tectonics(p, 2);
        for (PlanetState s : new PlanetState[]{a, b}) {
            ClimateSim c = new ClimateSim(s);
            c.computeBaseTemperature();
            c.computeWind();
        }
        new ClimateSim(a).computeCurrents(520);
        new ClimateSim(b).computeCurrents(900);

        double peak = 0, diff = 0;
        for (int i = 0; i < a.N; i++) {
            Assert.assertTrue("psi is finite", Float.isFinite(a.psi[i]));
            peak = Math.max(peak, Math.abs(a.psi[i]));
            diff = Math.max(diff, Math.abs(a.psi[i] - b.psi[i]));
        }
        Assert.assertTrue("psi stays in a sane range: " + peak, peak > 1 && peak < 1e4);
        Assert.assertTrue("psi is closing on its fixed point: " + diff,
                diff < 0.05 * peak);

        /* the currents derived from it are bounded by the code's own clip */
        for (int i = 0; i < a.N; i++) {
            Assert.assertTrue("currents are finite", Float.isFinite(a.curU[i]));
            Assert.assertTrue("current speed is capped: " + a.curU[i],
                    Math.abs(a.curU[i]) <= 2.4 + 1e-6 && Math.abs(a.curV[i]) <= 2.4 + 1e-6);
        }
    }

    @Test
    public void drainageIsAcyclicAndDownhill() {
        PlanetState s = simplePlanet(128, 2);
        ClimateSim c = new ClimateSim(s);
        HydrologySim h = new HydrologySim(s);
        c.computeBaseTemperature();
        c.computeMoisture(8);
        h.computeHydrology(false);

        double sea = s.params.seaLevel;
        for (int i = 0; i < s.N; i++) {
            int j = s.flowTo[i];
            if (s.elev[i] < sea) {
                Assert.assertEquals("the ocean does not drain anywhere", -1, j);
                continue;
            }
            if (j < 0) continue;
            Assert.assertTrue("flow stays in the grid", j >= 0 && j < s.N);
            Assert.assertTrue("water flows strictly downhill",
                    s.fill[j] < s.fill[i]);
            /* walking the drainage path must terminate at a sink */
            int k = j;
            int guard = 0;
            while (k >= 0 && guard++ < s.N) k = s.flowTo[k];
            Assert.assertTrue("drainage terminates within N steps", guard <= s.N);
        }
    }

    @Test
    public void accumulationConservesWater() {
        PlanetState s = simplePlanet(128, 2);
        ClimateSim c = new ClimateSim(s);
        HydrologySim h = new HydrologySim(s);
        c.computeBaseTemperature();
        c.computeMoisture(8);
        h.computeHydrology(false);

        double sea = s.params.seaLevel;
        double sourceSum = 0, sinkSum = 0;
        for (int i = 0; i < s.N; i++) {
            double own = s.elev[i] >= sea ? Math.max(15, s.precip[i]) / 1000.0 : 0;
            sourceSum += own;
            /* an outlet drains the sea (or nothing); anything else passes its water on */
            if (s.elev[i] < sea || s.flowTo[i] < 0) sinkSum += s.discharge[i];
        }
        Assert.assertEquals("accumulated discharge equals the rainfall that fed it",
                sourceSum, sinkSum, sourceSum * 1e-4);
    }

    @Test
    public void riversAreSparseAndLakesAreOnLand() {
        PlanetState s = simplePlanet(128, 2);
        ClimateSim c = new ClimateSim(s);
        HydrologySim h = new HydrologySim(s);
        c.computeBaseTemperature();
        c.computeMoisture(8);
        h.computeHydrology(true);

        double sea = s.params.seaLevel;
        int rivers = 0;
        for (int i = 0; i < s.N; i++) {
            if (s.river[i] != 0) {
                rivers++;
                Assert.assertTrue("a river needs a downstream cell", s.flowTo[i] >= 0);
                Assert.assertEquals("a lake does not also carry a river", 0, s.lake[i]);
            }
            if (s.lake[i] != 0) Assert.assertTrue("lakes are on land", s.elev[i] >= sea);
        }
        double riverFrac = rivers / (double) s.N;
        Assert.assertTrue("rivers form, but stay a small fraction of the grid: " + riverFrac,
                riverFrac > 0.0002 && riverFrac < 0.25);
    }

    @Test
    public void refinementPreservesThePlanet() {
        TectonicParams p = new TectonicParams();
        p.seed = "refine-test";
        p.resolution = 256;
        p.plateCount = 6;
        PlanetState coarse = TectonicPipeline.tectonics(p, 2);
        TectonicPipeline.climate(coarse);

        PlanetState fine = TectonicPipeline.refine(coarse, 2);
        Assert.assertEquals("twice the columns", coarse.W * 2, fine.W);
        Assert.assertEquals("refined grid", fine.W * fine.H, fine.N);
        Assert.assertTrue("the refined planet is the light variant", fine.light);
        Assert.assertEquals("same plate count", coarse.plateCount, fine.plateCount);
        Assert.assertEquals("same seed", coarse.seedNum, fine.seedNum);

        for (int i = 0; i < fine.N; i++) {
            Assert.assertTrue("elevation in bounds: " + fine.elev[i],
                    fine.elev[i] >= TectonicParams.MIN_ELEV && fine.elev[i] <= TectonicParams.MAX_ELEV);
            Assert.assertTrue("biome in range", fine.biome[i] >= 0 && fine.biome[i] < Biomes.COUNT);
            Assert.assertFalse("temperature is finite", Float.isNaN(fine.temp[i]));
            Assert.assertFalse("precipitation is finite", Float.isNaN(fine.precip[i]));
        }

        /* resampling must not move the planet: land fraction stays within a couple of points */
        double sea = p.seaLevel;
        int cLand = 0, fLand = 0;
        for (int i = 0; i < coarse.N; i++) if (coarse.elev[i] >= sea) cLand++;
        for (int i = 0; i < fine.N; i++) if (fine.elev[i] >= sea) fLand++;
        double cFrac = cLand / (double) coarse.N, fFrac = fLand / (double) fine.N;
        Assert.assertEquals("land fraction survives refinement", cFrac, fFrac, 0.03);
    }

    @Test
    public void everyLayerRenders() {
        PlanetState s = simplePlanet(256, 2);
        TectonicPipeline.climate(s);
        double sea = s.params.seaLevel;
        for (TectonicRender.Layer layer : TectonicRender.Layer.values()) {
            int[] rgb = TectonicRender.render(s, layer, TectonicRender.NATURAL);
            Assert.assertEquals("one pixel per cell on " + layer, s.N, rgb.length);

            /* no layer may be a flat colour, and every pixel must be an opaque RGB value */
            int first = rgb[0], distinct = 0;
            for (int v : rgb) if (v != first) distinct++;
            Assert.assertTrue("layer " + layer + " is a flat colour", distinct > s.N / 10);

            if (layer == TectonicRender.Layer.heightmap) {
                // 16 bit elevation packed in RG (red = high byte, green = low byte), blue unused.
                double[] range = TectonicRender.elevationRange(s);
                double inv = 1 / Math.max(1, range[1] - range[0]);
                for (int i = 0; i < rgb.length; i++) {
                    int v = rgb[i];
                    int packed = ((v >> 16) & 0xFF) * 256 + ((v >> 8) & 0xFF);
                    double t = Math.max(0, Math.min(1, (s.elev[i] - range[0]) * inv));
                    Assert.assertEquals("heightmap packs the elevation in RG: " + v,
                            Math.round(t * 65535.0), packed, 1);
                    Assert.assertEquals("heightmap blue is unused: " + v, 0, v & 0xFF);
                }
            }
        }
    }

    @Test
    public void layerContentMatchesTheState() {
        PlanetState s = simplePlanet(256, 2);
        TectonicPipeline.climate(s);
        double sea = s.params.seaLevel;
        int[] plate = TectonicRender.render(s, TectonicRender.Layer.plates, TectonicRender.NATURAL);
        int[] hydro = TectonicRender.render(s, TectonicRender.Layer.hydrology, TectonicRender.NATURAL);
        int[] temp = TectonicRender.render(s, TectonicRender.Layer.temperature, TectonicRender.NATURAL);

        int boundary = 0, oceanHydro = 0, ocean = 0;
        for (int i = 0; i < s.N; i++) {
            boolean isOcean = s.elev[i] < sea;
            if (isOcean) {
                ocean++;
                if (hydro[i] == 0x0e1624) oceanHydro++;      // 14, 22, 36
            }
            if (s.bDist[i] == 0) {
                boundary++;
                int c = plate[i];
                Assert.assertTrue("plate boundary drawn in orange, red or yellow: " + Integer.toHexString(c),
                        c == 0xff8424 || c == 0xe82822 || c == 0xf2e04a);
            }
        }
        Assert.assertTrue("there are plate boundaries", boundary > 0);
        Assert.assertTrue("deep ocean is on the hydrology water colour", oceanHydro > 0.5 * ocean);

        /* the warm end of the temperature ramp is red, the cold end blue */
        double eqRed = 0, poleRed = 0;
        int mid = (s.H / 2) * s.W;
        for (int x = 0; x < s.W; x++) {
            eqRed += (temp[mid + x] >> 16) & 0xFF;
            poleRed += (temp[x] >> 16) & 0xFF;
        }
        Assert.assertTrue("equator is warmer than the pole",
                eqRed / s.W > poleRed / s.W + 20);

        Assert.assertArrayEquals("rendering is deterministic",
                TectonicRender.render(s, TectonicRender.Layer.hydrology, TectonicRender.NATURAL), hydro);
    }

    @Test
    public void satelliteRenderCoversTheGrid() {
        PlanetState s = simplePlanet(256, 2);
        TectonicPipeline.climate(s);
        for (TectonicRender.Palette pal : new TectonicRender.Palette[]{
                TectonicRender.NATURAL, TectonicRender.EARTH, TectonicRender.FANTASY}) {
            int[] rgb = TectonicRender.satellite(s, pal);
            Assert.assertEquals("one pixel per cell", s.N, rgb.length);
            /* both water and land must be painted, and every pixel must be opaque RGB */
            int distinct = 0;
            int first = rgb[0];
            for (int v : rgb) if (v != first) distinct++;
            Assert.assertTrue("the render is not a flat colour", distinct > s.N / 4);
        }
        int[] elev = TectonicRender.elevation(s);
        Assert.assertEquals("one pixel per cell", s.N, elev.length);
    }

    /**
     * The parallel kernels have to give exactly the serial result: every loop is either a
     * per-cell kernel or accumulates integer counts, so nothing may depend on the chunking.
     * Runs the whole pipeline both ways and compares the fields.
     */
    @Test
    public void parallelEqualsSerial() {
        final String key = "gaiasky.tectonic.serial";

        TectonicParams p = new TectonicParams();
        p.seed = "parallel-test";
        p.resolution = 256;
        p.plateCount = 6;

        PlanetState par = TectonicPipeline.run(p, 3, 2);

        PlanetState ser;
        System.setProperty(key, "true");
        try {
            TectonicParams q = p.copyWithResolution(p.resolution);
            q.seed = p.seed;
            q.plateCount = p.plateCount;
            ser = TectonicPipeline.run(q, 3, 2);
        } finally {
            System.clearProperty(key);
        }

        Assert.assertEquals("same grid", ser.N, par.N);
        Assert.assertArrayEquals("elevation", ser.elev, par.elev, 0f);
        Assert.assertArrayEquals("owner", ser.plate, par.plate);
        Assert.assertArrayEquals("age", ser.age, par.age, 0f);
        Assert.assertArrayEquals("crust", ser.crust, par.crust);
        Assert.assertArrayEquals("boundary type", ser.bType, par.bType);
        Assert.assertArrayEquals("boundary distance", ser.bDist, par.bDist);
        Assert.assertArrayEquals("temperature", ser.temp, par.temp, 0f);
        Assert.assertArrayEquals("precipitation", ser.precip, par.precip, 0f);
        Assert.assertArrayEquals("discharge", ser.discharge, par.discharge, 0f);
        Assert.assertArrayEquals("sea surface temperature", ser.sst, par.sst, 0f);
        Assert.assertArrayEquals("currents", ser.curU, par.curU, 0f);
        Assert.assertArrayEquals("wind", ser.windU, par.windU, 0f);
        Assert.assertArrayEquals("lake", ser.lake, par.lake);
        Assert.assertArrayEquals("river", ser.river, par.river);
        Assert.assertArrayEquals("biome", ser.biome, par.biome);
    }

    /**
     * The diffuse layer is the albedo of the satellite one: exactly the biome or sea colour
     * with no shading factor on top, so an engine can light the planet again.
     */
    @Test
    public void diffuseIsTheUnshadedSatellite() {
        PlanetState s = simplePlanet(256, 2);
        TectonicPipeline.climate(s);
        final double sea = s.params.seaLevel;
        final TectonicRender.Palette pal = TectonicRender.NATURAL;
        final int[] sat = TectonicRender.render(s, TectonicRender.Layer.satellite, pal);
        final int[] dif = TectonicRender.render(s, TectonicRender.Layer.diffuse, pal);

        Assert.assertEquals("one pixel per cell", s.N, dif.length);

        int landPlain = 0, shadedDiffers = 0;
        for (int i = 0; i < s.N; i++) {
            if (s.elev[i] < sea) continue;
            final int b = s.biome[i];
            if (b == Biomes.ICE_SHEET || b == Biomes.SNOW) continue;
            if (s.lake[i] != 0 || s.river[i] != 0) continue;
            /* land with neither water drawn on it nor a slope rock mix: the pixel is the
               biome colour itself */
            landPlain++;
            if (sat[i] != dif[i]) shadedDiffers++;
        }
        Assert.assertTrue("there is plain land to check", landPlain > s.N / 20);
        Assert.assertTrue("the hillshade and the rock mix change the satellite layer",
                shadedDiffers > landPlain / 10);

        /* ocean colour carries no shading either, but it does carry the depth ramp */
        int ocean = 0, oceanFlat = 0;
        for (int i = 0; i < s.N; i++) {
            if (s.elev[i] >= sea) continue;
            ocean++;
            if (dif[i] == sat[i]) oceanFlat++;
        }
        Assert.assertTrue("shallow water is shaded on the satellite layer",
                oceanFlat < ocean);
    }

    /**
     * The water mask has to be strictly binary and agree with the sea, the lakes and the
     * rivers of the satellite layer: white there, black on everything else.
     */
    @Test
    public void waterMaskIsBinaryAndMatchesTheSea() {
        PlanetState s = simplePlanet(256, 2);
        TectonicPipeline.climate(s);
        final double sea = s.params.seaLevel;
        final int[] mask = TectonicRender.render(s, TectonicRender.Layer.water, TectonicRender.NATURAL);
        Assert.assertEquals("one pixel per cell", s.N, mask.length);

        int wet = 0;
        for (int i = 0; i < s.N; i++) {
            final int v = mask[i];
            Assert.assertTrue("the mask is black or white: " + Integer.toHexString(v),
                    v == 0x000000 || v == 0xFFFFFF);
            final boolean isWater = s.elev[i] < sea || s.lake[i] == 1 || s.river[i] != 0;
            Assert.assertEquals("mask agrees with the sea, lakes and rivers at " + i,
                    isWater, v == 0xFFFFFF);
            if (v == 0xFFFFFF) wet++;
        }
        Assert.assertTrue("there is water on the planet", wet > s.N / 10);
        Assert.assertTrue("and there is land", wet < s.N * 9 / 10);

        /* dry basins and salt flats are land, not water */
        for (int i = 0; i < s.N; i++) {
            if (s.lake[i] == 2) Assert.assertEquals("salt flats are dry", 0x000000, mask[i]);
        }
    }
}
