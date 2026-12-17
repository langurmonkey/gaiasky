/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import java.util.ArrayList;
import java.util.List;

/**
 * The planet state holds all buffers of a planet and some other parameters. */
public final class PlanetState {
    public final TectonicParams params;
    public final int W, H, N;
    /** Side of one face of the cubed-sphere material frames. */
    public final int F;
    /** Cells per plate material frame (6 * F * F). */
    public final int M;
    public final int plateCount;

    public int stepCount;
    public String stage = "empty";
    public TectonicRng.Stream rng;
    public int seedNum;

    /* geometry (static) */
    /** Unit vector per cell, 3 * N. */
    public final float[] dir;
    /** cos(lat) per row. */
    public final float[] cosLat;
    /** latitude (rad) per row. */
    public final float[] latRad;

    /* per-plate material frames: the authoritative rock store, [plate * M + cell] */
    public final int[] crustAll;       // VOID / OCEANIC / CONTINENTAL
    public final float[] elevAll;
    public final int[] ageAll;         // Myr since the rock formed
    public final float[] matDir;       // unit direction of each material cell, 3 * M
    public final float[] detailFineM;
    public final float[] detailRidgeM;

    public final List<Plate> plates = new ArrayList<>();
    public final List<int[]> riftLog = new ArrayList<>();
    public int hotspotCount;
    public final double[] hotspotDir;       // unit direction, 3 per hotspot
    public final double[] hotspotStrength;

    /* plate-level interaction */
    public final float[] collide;           // MAX_PLATES
    public final float[] collidePair;       // MAX_PLATES^2
    public final float[] weld;
    public final float[] weldTough;
    public final float[] sutureStress;
    public final float[] weldCool;
    public final float[] pairConverge;
    public final int[] assembly;            // union-find root per plate
    public final float[] plateArea;
    public final float[] plateCont;
    public final float[] plateCentroid;     // 3 * MAX_PLATES

    /** Breaks grid-aligned drainage. */
    public final float[] jitter;

    /* world space (current time) */
    public final int[] owner;
    public final int[] src;
    public final float[] elev;
    public final int[] crust;
    public final float[] age;
    public final int[] overlap;
    public final int[] freshCrust;
    public final int[] losePlate;
    public final float[] loseElev;
    public final int[] loseCont;

    /* boundary bands, rebuilt every step */
    public final int[] bType;               // 0 none, 1 divergent, 2 convergent, 3 transform
    public final int[] bDist;
    public final float[] bRate;
    public final int[] bSub;

    /** Syn-tectonic rain proxy, flat rain belts that the continents drift through. */
    public final float[] rainBelt;

    /** Warps the climate belts off straight lines. */
    public final float[] climNoise;

    /* climate */
    public final float[] temp;
    public final float[] sst;
    public final float[] windU;
    public final float[] windV;
    /** Ocean streamfunction. */
    public final float[] psi;
    public final float[] curU;
    public final float[] curV;
    public final float[] precip;
    /** Speed the ocean-current layer normalizes against. */
    public double curRef = 0.34;

    /* hydrology */
    public final float[] fill;
    public final float[] discharge;
    public final byte[] lake;           // 0 none, 1 lake, 2 salt flat
    public final byte[] river;
    public final float[] sediment;
    public final byte[] biome;

    /** True for a refined planet: no material frames, the world grid is the rock store. */
    public final boolean light;

    /* scratch */
    public final float[] tmpA;
    public final float[] tmpB;
    public final float[] tmpC;
    public final int[] order;
    public final int[] flowTo;

    public PlanetState(TectonicParams params) {
        this(params, false);
    }

    private PlanetState(TectonicParams params, boolean light) {
        this.params = params;
        this.light = light;
        this.W = TectonicLayout.width(params.resolution);
        this.H = TectonicLayout.height(params.resolution);
        this.N = W * H;
        this.plateCount = (int) Noise.clamp(params.plateCount, 3, TectonicLayout.MAX_PLATES);
        this.F = light ? 0 : TectonicLayout.materialFace(W);
        this.M = light ? N : TectonicLayout.materialCells(F);

        final int max = TectonicLayout.MAX_PLATES;
        final int max2 = max * max;

        dir = new float[3 * N];
        cosLat = new float[H];
        latRad = new float[H];

        final int matCells = light ? 0 : plateCount * M;
        crustAll = new int[matCells];
        elevAll = new float[matCells];
        ageAll = new int[matCells];
        matDir = new float[light ? 0 : 3 * M];
        detailFineM = new float[M];
        detailRidgeM = new float[M];

        hotspotDir = new double[3 * 12];
        hotspotStrength = new double[12];

        collide = new float[max];
        collidePair = new float[max2];
        weld = new float[max2];
        weldTough = new float[max2];
        sutureStress = new float[max2];
        weldCool = new float[max2];
        pairConverge = new float[max2];
        assembly = new int[max];
        plateArea = new float[max];
        plateCont = new float[max];
        plateCentroid = new float[3 * max];

        jitter = new float[N];

        owner = new int[N];
        src = new int[N];
        elev = new float[N];
        crust = new int[N];
        age = new float[N];
        overlap = new int[N];
        freshCrust = new int[N];
        losePlate = new int[N];
        loseElev = new float[N];
        loseCont = new int[N];

        bType = new int[N];
        bDist = new int[N];
        bRate = new float[N];
        bSub = new int[N];

        rainBelt = new float[H];

        climNoise = new float[N];

        temp = new float[N];
        sst = new float[N];
        windU = new float[N];
        windV = new float[N];
        psi = new float[N];
        curU = new float[N];
        curV = new float[N];
        precip = new float[N];

        fill = new float[N];
        discharge = new float[N];
        lake = new byte[N];
        river = new byte[N];
        sediment = new float[N];
        biome = new byte[N];

        tmpA = new float[N];
        tmpB = new float[N];
        tmpC = new float[N];
        order = new int[N];
        flowTo = new int[N];
    }

    /** Creates the fine-resolution planet produced by the refinement pass. */
    static PlanetState light(TectonicParams params) {
        return new PlanetState(params, true);
    }
}
