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
 * The planet state holds the current state of a planet.
 * <p>
 *     A planet is a grid fo W*H, where H = W/2. Each cell is mapped to a cube-sphere side.
 *     All cell properties are stored in flat arrays (size N, or 3*N for 3-vectors).
 * </p>
 * <p>
 *     Material frames are the rock store. Each plate owns a full map of the sphere stored as a
 *     cube of 6 faces of F*F cells. A plate is M = 6 * F * F.
 * </p>
 **/
public final class PlanetState {
    public final TectonicParams params;
    /** Regular grid width and height, for the world grid. **/
    public final int W, H;
    /** Number of cells in the world grid, W*H. **/
    public final int N;
    /** Side of one face of the cubed-sphere material frames. */
    public final int F;
    /** Number of cells per plate material frame (6 * F * F). */
    public final int M;
    public final int plateCount;

    public int stepCount;
    public String stage = "empty";
    public TectonicRng.StreamJava rng;
    public int seedNum;

    // Geometry (static)
    // -----------------
    /** Unit vector per cell, 3 * N. */
    public final float[] dir;
    /** cos(lat) per row. */
    public final float[] cosLat;
    /** latitude (rad) per row. */
    public final float[] latRad;

    /*
    * Material Frames
    * ---------------
    * The crustAll, elevAll, and ageAll arrays below pack all plates back to back in flat arrays.
    * Each is M, so the resulting is plateCount * M.
    */
    /** Crust type: VOID / OCEANIC / CONTINENTAL **/
    public final int[] crustAll;
    /** Elevation in meters. **/
    public final float[] elevAll;
    /** Myr since the rock formed. **/
    public final int[] ageAll;
    /** Unit direction of each material cell, 3*M. **/
    public final float[] matDir;
    public final float[] detailFineM;
    public final float[] detailRidgeM;

    /** List of tectonic plates. **/
    public final List<Plate> plates = new ArrayList<>();
    public final List<int[]> riftLog = new ArrayList<>();
    public int hotspotCount;
    /** Fixed unit vector in the mantle, in world frame. **/
    public final double[] hotspotDir;
    /** Strength for each hotspot, models plume size and material flux. **/
    public final double[] hotspotStrength;

    // Plate-level interaction
    // -----------------------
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

    // World view (current time)
    // -------------------------
    /** The plate that currently covers the cell. This stores the plate number in [0, plateCount), or -1 if no plate is there. **/
    public final int[] plate;
    /** The cell underneath. Stores the cell index inside the owner plate's own cube, in [0, M). **/
    public final int[] src;
    /** Elevation at each world cell. **/
    public final float[] elev;
    /** Crust type at each world cell. **/
    public final int[] crust;
    /** Age in Myr at each world cell. **/
    public final float[] age;
    public final int[] overlap;
    public final int[] freshCrust;
    public final int[] losePlate;
    public final float[] loseElev;
    public final int[] loseCont;

    // Boundaries, rebuilt every step
    // ------------------------------
    /** Boundary type: 0 none, 1 divergent, 2 convergent, 3 transform. **/
    public final int[] bType;
    public final int[] bDist;
    public final float[] bRate;
    public final int[] bSub;

    /** Syn-tectonic rain proxy, flat rain belts that the continents drift through. */
    public final float[] rainBelt;

    /** Warps the climate belts off straight lines. */
    public final float[] climNoise;

    // Climate
    // -------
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

    // Hydrology
    // ---------
    public final float[] fill;
    public final float[] discharge;
    public final byte[] lake;           // 0 none, 1 lake, 2 salt flat
    public final byte[] river;
    public final float[] sediment;
    public final byte[] biome;

    /** True for a refined planet: no material frames, the world grid is the rock store. */
    public final boolean light;

    // Scratch (temporary buffers)
    // ---------------------------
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

        int matCells = light ? 0 : plateCount * M;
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

        plate = new int[N];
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
