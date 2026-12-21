/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import net.jafama.FastMath;

/**
 * User-facing parameters of the tectonic planet generator.
 */
public final class TectonicParams {

    /** Delta time, in Myr per simulation step. */
    public static final double DT_MYR = 2.0;
    /** Celsius lost per km of altitude. */
    public static final double LAPSE = 5.5;
    public static final float MAX_ELEV = 9200f;
    public static final float MIN_ELEV = -11000f;
    /** A pair counts as one rigid body above this weld strength. */
    public static final double WELD_BOND = 0.34;
    /** Contact area (cells) before a collision starts to fuse. */
    public static final double WELD_MIN_CONTACT = 150.0;
    /** A typical plate speed, rad/Myr. */
    public static final double REF_RATE = 0.35 * FastMath.PI / 180.0;

    /** Seed string of the planet; every random draw derives from it. */
    public String seed = "terra-1";
    /** Explicit numeric seed; when set, it is used as-is instead of hashing {@link #seed}. */
    private long seedNum;
    private boolean seedNumSet;
    /** Width of the simulation grid in cells; the height is half of it. */
    public int resolution = 512;
    /** Sea level in metres, the height that separates ocean from land. */
    public float seaLevel = 0f;
    /** Amount of fractal detail, in percent. */
    public float detail = 55f;
    /** Number of tectonic plates. */
    public int plateCount = 11;
    /** Share of the surface that starts as continental crust, in percent. */
    public float continental = 32f;
    /** Global plate speed, in percent. */
    public float plateSpeed = 50f;
    /** Mantle drive on the plates (how much their Euler poles wander), in percent. */
    public float plateDrift = 45f;
    /** Suture weakening and plate break-up, in percent. */
    public float breakup = 50f;
    /** Mountain building (uplift) strength, in percent. */
    public float uplift = 50f;
    /** Volcanism: arcs, hotspot chains and their height, in percent. */
    public float volcanism = 50f;
    /** Number of mantle hotspots (fixed plumes the plates slide over). */
    public int hotspots = 4;
    /** Tectonic span in Myr, run before the climate phase starts. */
    public float tectonicSpan = 220f;
    /** Global temperature offset, in degrees Celsius. */
    public float tempOffset = 0f;
    /** Moisture, in percent. */
    public float moisture = 55f;
    /** Wind strength, in percent. */
    public float windStrength = 100f;
    /** Ocean current strength, in percent. */
    public float currentStrength = 100f;
    /** Erosion strength (hillslope, thermal and fluvial), in percent. */
    public float erosion = 50f;
    /** Sediment deposition, in percent. */
    public float deposition = 50f;
    /** River density: which drainage reaches are drawn as rivers, in percent. */
    public float riverDensity = 50f;
    /** Playback speed factor, for interactive stepping. */
    public float simSpeed = 8f;
    /** Scale factor applied to exported textures. */
    public float exportScale = 2f;
    /** Refinement factor of the output grid over the simulation grid; 1 disables refinement. */
    public float outputScale = 2f;
    /** Vertical exaggeration of the exported elevation, in percent. */
    public float heightScale = 55f;
    /** Run the climate phase (temperature, wind, precipitation, moisture). */
    public boolean enableClimate = true;
    /** Run the hydrology phase (drainage, lakes, rivers, discharge). */
    public boolean enableHydrology = true;
    /** Run erosion, both in the tectonic steps and in the fluvial passes. */
    public boolean enableErosion = true;

    /** Sets a textual seed; the numeric seed is its hash. */
    public void setSeed(String seed) {
        this.seed = seed;
        this.seedNumSet = false;
    }

    /** Sets a raw numeric seed, used as-is (no hashing); the string seed becomes its decimal form. */
    public void setSeed(long seed) {
        this.seed = Long.toString(seed);
        this.seedNum = seed;
        this.seedNumSet = true;
    }

    /** Numeric seed used by the simulation. */
    public int seedNum() {
        return seedNumSet ? (int) seedNum : TectonicRng.hashString(seed);
    }

    /** Number of tectonic steps the reference runs before switching to climate. */
    public int tectonicSteps() {
        return (int) FastMath.floor(tectonicSpan / DT_MYR);
    }

    /** Copy of these parameters with a different grid resolution, as the refinement pass needs. */
    public TectonicParams copyWithResolution(int newResolution) {
        TectonicParams p = new TectonicParams();
        p.seed = seed;
        p.seedNum = seedNum;
        p.seedNumSet = seedNumSet;
        p.resolution = newResolution;
        p.seaLevel = seaLevel;
        p.detail = detail;
        p.plateCount = plateCount;
        p.continental = continental;
        p.plateSpeed = plateSpeed;
        p.plateDrift = plateDrift;
        p.breakup = breakup;
        p.uplift = uplift;
        p.volcanism = volcanism;
        p.hotspots = hotspots;
        p.tectonicSpan = tectonicSpan;
        p.tempOffset = tempOffset;
        p.moisture = moisture;
        p.windStrength = windStrength;
        p.currentStrength = currentStrength;
        p.erosion = erosion;
        p.deposition = deposition;
        p.riverDensity = riverDensity;
        p.simSpeed = simSpeed;
        p.exportScale = exportScale;
        p.outputScale = outputScale;
        p.heightScale = heightScale;
        p.enableClimate = enableClimate;
        p.enableHydrology = enableHydrology;
        p.enableErosion = enableErosion;
        return p;
    }
}
