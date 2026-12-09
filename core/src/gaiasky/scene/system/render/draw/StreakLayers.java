/*
 * Copyright (c) 2023-2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.scene.system.render.draw;

/**
 * Scheduler of the independent fields, or layers, of the stateless particle streaks.
 * <p>
 * A layer is a set of particles wrapped in a cell of its own size. The cell size moves every particle
 * by an amount that depends on its own seed, so it can only change while the layer is not on screen.
 * Hence the layers: a layer is at full weight while its cell is inside a range around the one the
 * current speed asks for, fades out when it leaves that range, and is given a new cell only once it is
 * gone, and only while another layer covers the effect.
 * <p>
 * Two things matter, and both are the difference between a continuous effect and one that looks like
 * the camera accelerating and stopping over and over:
 * <ul>
 *     <li>The weight is a ramp in time, not a function of the ratio to the target. A layer that comes
 *     back takes its share of the effect over {@link #fadeTime} seconds instead of at once, so the
 *     swap between two layers is a dissolve rather than a new batch of particles appearing.</li>
 *     <li>The layers are kept on opposite sides of the target cell, at least {@link #stagger} apart.
 *     Two layers that end up on the same side, or at the same distance, leave their range in the same
 *     frame and leave nothing to cover the swap.</li>
 * </ul>
 * The class is independent of the graphics context and of the shaders, which is what makes it
 * testable.
 */
public final class StreakLayers {
    /** Ratio to the target cell at which a layer is at full weight. **/
    public static final double FULL_RATIO = 1.7;
    /** Ratio to the target cell at which a layer is out of range. **/
    public static final double ZERO_RATIO = 2.9;

    private final int count;
    private final double stagger;
    private final double fadeTime;
    private final double maxLogRate;
    private final double coverWeight;

    private final double[] size;
    private final float[] weight;
    private final boolean[] ready;
    /** Log of the smoothed target cell size, or NaN before the first update. **/
    private double targetLog = Double.NaN;
    /** Target cell size, smoothed in log space. **/
    private double cell;

    /**
     * @param count       Number of layers.
     * @param stagger     Ratio between the cells that consecutive layers are given.
     * @param fadeTime    Time a layer takes to go from weight 0 to 1 and back, in seconds.
     * @param maxLogRate  How fast the target cell is allowed to move, in logarithms per second. It has
     *                    to stay well under what the layers can follow, which is the logarithm of the
     *                    range of a layer over the fade time.
     * @param coverWeight Weight the covering layer needs before a spent layer is allowed a new cell.
     */
    public StreakLayers(int count, double stagger, double fadeTime, double maxLogRate, double coverWeight) {
        this.count = count;
        this.stagger = stagger;
        this.fadeTime = fadeTime;
        this.maxLogRate = maxLogRate;
        this.coverWeight = coverWeight;
        this.size = new double[count];
        this.weight = new float[count];
        this.ready = new boolean[count];
    }

    /**
     * Advances the layers one frame.
     *
     * @param target The cell the current speed asks for, in internal units.
     * @param dt     The frame time, in seconds.
     */
    public void update(double target,
                       double dt) {
        // The weight of a layer depends on its ratio to the target, so a jump in the target takes
        // every layer out of range at once, and the camera's speed scaling does jump: when the focus
        // changes, or when the camera is teleported. The cell follows the target at a rate the layers
        // can sustain, which is what turns any jump into something the layers can dissolve through.
        double logTarget = Math.log(target);
        if (Double.isNaN(targetLog)) {
            targetLog = logTarget;
        } else {
            double maxStep = maxLogRate * dt;
            targetLog += Math.max(-maxStep, Math.min(maxStep, logTarget - targetLog));
        }
        cell = Math.exp(targetLog);

        for (int k = 0; k < count; k++) {
            if (!ready[k]) {
                // Opposite sides of the target, so that they do not leave their range together.
                size[k] = cell * (k == 0 ? 1.0 / stagger : stagger);
                ready[k] = true;
            }
        }

        // Weight of each layer: up while its cell is in range, down while it is not, at a fixed rate.
        float step = (float) (dt / fadeTime);
        int inRange = 0;
        for (int k = 0; k < count; k++) {
            boolean in = range(size[k] / cell) > 0.0;
            if (in) {
                inRange++;
            }
            weight[k] = clamp(weight[k] + (in ? step : -step), 0f, 1f);
        }

        if (inRange == 0) {
            // The target moved further than the layers can cover. Give a new cell to the layer that
            // contributes the least, and keep its weight, so that the change of field is not also a
            // change of brightness. The other keeps its cell, so there is no frame without streaks.
            int least = 0;
            for (int k = 1; k < count; k++) {
                if (weight[k] < weight[least]) {
                    least = k;
                }
            }
            resize(least);
            return;
        }

        // One spent layer per frame, and only under the cover of another one: the re-size is invisible,
        // but the layer that takes over takes part of the alpha budget, and until it has faded in that
        // budget needs something to cover it.
        for (int k = 0; k < count; k++) {
            if (weight[k] > 0f || range(size[k] / cell) > 0.0) {
                continue;
            }
            for (int j = 0; j < count; j++) {
                if (j != k && weight[j] >= coverWeight && range(size[j] / cell) > 0.0) {
                    resize(k);
                    return;
                }
            }
        }
    }

    /**
     * Gives a layer a new cell, on the opposite side of the target from the other layers and at least
     * {@link #stagger} away from them.
     *
     * @param k The layer to re-size.
     */
    private void resize(int k) {
        boolean above = false;
        for (int j = 0; j < count; j++) {
            if (j != k && size[j] > cell) {
                above = true;
                break;
            }
        }
        size[k] = cell * (above ? 1.0 / stagger : stagger);
    }

    /**
     * Weight of a layer whose cell differs from the target by {@code ratio}, from 1 while the two are
     * within {@link #FULL_RATIO} to 0 at {@link #ZERO_RATIO} either way. It sets the range of a layer,
     * not its weight: the weight is a ramp in time.
     */
    public static double range(double ratio) {
        double t;
        if (ratio >= 1.0) {
            t = (ZERO_RATIO - ratio) / (ZERO_RATIO - FULL_RATIO);
        } else {
            t = (ratio - 1.0 / ZERO_RATIO) / (1.0 / FULL_RATIO - 1.0 / ZERO_RATIO);
        }
        t = clamp(t, 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    private static float clamp(float value,
                               float min,
                               float max) {
        return value < min ? min : (value > max ? max : value);
    }

    private static double clamp(double value,
                                double min,
                                double max) {
        return value < min ? min : (value > max ? max : value);
    }

    /** Number of layers. **/
    public int count() {
        return count;
    }

    /** Cell size of the given layer, in internal units. **/
    public double size(int k) {
        return size[k];
    }

    /** Weight of the given layer this frame, in [0,1]. **/
    public float weight(int k) {
        return weight[k];
    }

    /** The cell size the current speed asks for, smoothed, in internal units. **/
    public double cell() {
        return cell;
    }
}
