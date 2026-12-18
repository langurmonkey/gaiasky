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

    public String seed = "terra-1";
    public int resolution = 512;
    public float seaLevel = 0f;
    public float detail = 55f;
    public int plateCount = 11;
    public float continental = 32f;
    public float plateSpeed = 50f;
    public float plateDrift = 45f;
    public float breakup = 50f;
    public float uplift = 50f;
    public float volcanism = 50f;
    public int hotspots = 4;
    public float tectonicSpan = 220f;
    public float tempOffset = 0f;
    public float moisture = 55f;
    public float windStrength = 100f;
    public float currentStrength = 100f;
    public float erosion = 50f;
    public float deposition = 50f;
    public float riverDensity = 50f;
    public float simSpeed = 8f;
    public float exportScale = 2f;
    public float outputScale = 2f;
    public float heightScale = 55f;

    /** Number of tectonic steps the reference runs before switching to climate. */
    public int tectonicSteps() {
        return (int) FastMath.floor(tectonicSpan / DT_MYR);
    }

    /** Copy of these parameters with a different grid resolution, as the refinement pass needs. */
    public TectonicParams copyWithResolution(int newResolution) {
        TectonicParams p = new TectonicParams();
        p.seed = seed;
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
        return p;
    }
}
