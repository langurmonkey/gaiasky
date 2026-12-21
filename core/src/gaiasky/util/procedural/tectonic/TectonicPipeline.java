/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

/**
 * Wires the four simulation stages together in the order the reference runs them: tectonics on
 * the coarse grid, the climate pipeline, the refinement pass to the output grid, and the
 * final rain, erosion and biome passes. Mirrors {@code runClimate} of the web version.
 */
public final class TectonicPipeline {

    private TectonicPipeline() {
    }

    /** Creates the planet and runs the tectonic span. */
    public static PlanetState tectonics(TectonicParams p, int steps) {
        TectonicSim sim = new TectonicSim(p);
        sim.generate();
        int n = steps < 0 ? p.tectonicSteps() : steps;
        for (int i = 0; i < n; i++) sim.step();
        sim.s.stage = "climate";
        return sim.s;
    }

    /** The climate pipeline on the coarse planet, as {@code CLIMATE_STAGES}. */
    public static void climate(PlanetState pl) {
        TectonicParams p = pl.params;
        ClimateSim c = null;
        if (p.enableClimate) {
            c = new ClimateSim(pl);
            c.runAll();
        }
        if (p.enableHydrology) {
            HydrologySim h = new HydrologySim(pl);
            h.computeHydrology(p.enableErosion);
            h.computeHydrology(p.enableErosion);
            if (c != null) c.computeMoisture(30);
            h.computeHydrology(false);
        }
        Biomes.classifyBiomes(pl);
    }

    /**
     * Refines the finished coarse planet onto {@code scale} times its resolution and runs the
     * rain and erosion passes that carve the new detail. Returns the coarse planet unchanged
     * when {@code scale <= 1}.
     */
    public static PlanetState refine(PlanetState pl, int scale) {
        if (scale <= 1) {
            pl.stage = "complete";
            return pl;
        }
        PlanetState hi = TectonicRefine.refinePlanet(pl, pl.W * scale);
        TectonicParams p = pl.params;
        ClimateSim c = null;
        if (p.enableClimate) {
            hi.stage = "climate";
            c = new ClimateSim(hi);
            c.computeMoisture(34);
        }
        if (p.enableHydrology) {
            HydrologySim h = new HydrologySim(hi);
            for (int k = 0; k < 8; k++) h.computeHydrology(p.enableErosion);
            if (c != null) c.computeMoisture(22);
            h.computeHydrology(p.enableErosion);
        }
        Biomes.classifyBiomes(hi);
        hi.stage = "complete";
        return hi;
    }

    /** Full run: tectonics, climate, and (if {@code outputScale > 1}) refinement. */
    public static PlanetState run(TectonicParams p, int steps, int outputScale) {
        PlanetState pl = tectonics(p, steps);
        climate(pl);
        return refine(pl, outputScale);
    }
}
