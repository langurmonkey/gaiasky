/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.procedural.tectonic;

import gaiasky.util.math.QuaternionDouble;

/**
 * One rigid plate: its Euler pole and spin rate ({@link #omega}), what the mantle
 * underneath is trying to do to it ({@link #drive}, {@link #baseRate}, {@link #restRate})
 * and the rotation accumulated so far ({@link #q}). Scalar state stays in doubles, as in
 * the reference; there are only a few dozen of them per step.
 */
public final class Plate {
    /** Angular velocity vector: direction is the Euler pole, length is the turn rate or speed. Encodes current plate motion. */
    public final double[] omega = new double[3];
    /** Euler pole the mantle wants, and the speed it wants. */
    public final double[] drive = new double[3];
    public double baseRate;
    public double restRate;
    /** Accumulated rotation of the plate's material frame. */
    public final QuaternionDouble q = new QuaternionDouble();
    public double lock = 1;
    /** Is this a continental plate? **/
    public boolean continental;
    /** Area of the plate. **/
    public double area;
    /** Seed direction on the sphere (center of the plate's Voronoi cell at t = 0). */
    public final double[] seed = new double[3];
    public final int id;

    public Plate(int id, double[] seed) {
        this.id = id;
        System.arraycopy(seed, 0, this.seed, 0, 3);
    }
}
