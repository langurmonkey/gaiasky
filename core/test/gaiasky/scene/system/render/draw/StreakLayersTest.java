/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.scene.system.render.draw;

import org.junit.Assert;
import org.junit.Test;

/**
 * Tests the scheduler of the streak layers. The properties that keep the effect continuous are that a
 * layer only changes its cell while it is not on screen, that at most one layer changes it per frame,
 * that the share of the alpha budget of each layer never changes by a step, and that there is always
 * something to draw.
 */
public class StreakLayersTest {
    private static final int LAYERS = 2;
    private static final double STAGGER = 1.5;
    private static final double FADE_TIME = 0.08;
    private static final double MAX_LOG_RATE = 8.0;
    private static final double COVER_WEIGHT = 0.5;
    private static final double DT = 1.0 / 60.0;
    /**
     * Frame to frame change of a layer's share of the alpha budget. It is a step of the fade ramp,
     * divided by the sum of the weights when the ramp is shared with a layer that is also fading; a
     * swap that happened at once, which is what this guards against, would move it by 0.5 or more.
     */
    private static final double MAX_SHARE_STEP = 0.35;

    private interface Target {
        /** The cell the speed asks for at the given time, in internal units. **/
        double at(double t);
    }

    /**
     * Runs a profile of target cells through the scheduler and checks the invariants of every frame.
     *
     * @param label  Name of the scenario.
     * @param target The cell the speed asks for, as a function of time.
     * @param n      Factor by which the target is multiplied before it is given to the scheduler.
     * @param secs   Length of the scenario, in seconds.
     * @param strict Whether every cell change has to happen out of sight. It does not hold when the
     *               target moves further than the layers can cover between two frames, which is what
     *               the last resort of the scheduler is for.
     */
    private static void check(String label,
                              Target target,
                              double n,
                              double secs,
                              boolean strict) {
        StreakLayers layers = new StreakLayers(LAYERS, STAGGER, FADE_TIME, MAX_LOG_RATE, COVER_WEIGHT);
        int frames = (int) (secs / DT);

        double[] previousSize = new double[LAYERS];
        double[] previousShare = new double[LAYERS];
        boolean first = true;

        for (int f = 0; f < frames; f++) {
            layers.update(n * target.at(f * DT), DT);

            float weightSum = 0f;
            for (int k = 0; k < LAYERS; k++) {
                weightSum += layers.weight(k);
            }
            // Something to draw from the second frame on: the layers ramp in from nothing.
            if (f > 0) {
                Assert.assertTrue(label + ": nothing to draw on frame " + f, weightSum > 1e-4f);
            }

            int resized = 0;
            for (int k = 0; k < LAYERS; k++) {
                if (!first && layers.size(k) != previousSize[k]) {
                    resized++;
                    if (strict) {
                        // The whole point: a layer only changes its cell while it is out of sight.
                        Assert.assertEquals(label + ": layer " + k + " re-sized while visible, frame " + f,
                                            0.0, layers.weight(k), 0.0);
                    }
                }
                // The share of the budget is what the eye sees, and it only ever moves by the ramp.
                double share = weightSum > 0 ? layers.weight(k) / weightSum : 0.0;
                if (!first) {
                    Assert.assertTrue(label + ": layer " + k + " jumped from " + previousShare[k] + " to "
                                              + share + " of the budget on frame " + f,
                                      Math.abs(share - previousShare[k]) <= MAX_SHARE_STEP);
                }
                previousShare[k] = share;
                previousSize[k] = layers.size(k);
            }
            Assert.assertTrue(label + ": " + resized + " layers re-sized on frame " + f, resized <= 1);
            first = false;
        }
    }

    @Test
    public void acceleration() {
        // Six orders of magnitude over four seconds, like flying away from a planet.
        check("acceleration", t -> 1e3 * Math.pow(1e6, Math.min(t, 4.0) / 4.0), 2.0, 8.0, true);
    }

    @Test
    public void deceleration() {
        check("deceleration", t -> t < 2.0 ? 1e9 : 1e9 * Math.pow(1e-6, Math.min(t - 2.0, 4.0) / 4.0), 2.0, 9.0, true);
    }

    @Test
    public void steadySpeed() {
        check("steady", t -> 1e7, 2.0, 4.0, true);
    }

    @Test
    public void oscillation() {
        // Repeated acceleration and braking, which is what warms the layers up and swaps them back.
        check("oscillation", t -> 1e6 * (1.0 + 0.9 * Math.sin(t * 6.0)), 2.0, 8.0, true);
    }

    @Test
    public void speedScalingSteps() {
        // The cell the speed asks for is a fixed number of the speed scaling of the camera, which steps
        // when the focus or the camera mode changes.
        check("steps", t -> {
            double v = 1e6;
            if (t >= 1.0) {
                v *= 20.0;
            }
            if (t >= 2.0) {
                v *= 3.0;
            }
            if (t >= 3.0) {
                v *= 0.05;
            }
            return v;
        }, 2.0, 6.0, true);
    }

    @Test
    public void extremeAcceleration() {
        // Twelve orders of magnitude in one second: the cell has to lag behind, and the layers dissolve
        // through the change at the rate they can sustain.
        check("extreme", t -> 1e3 * Math.pow(1e12, Math.min(t, 1.0) / 1.0), 2.0, 6.0, true);
    }

    @Test
    public void teleport() {
        // A jump to another object: the camera moves across the scene in one frame and the cell the
        // speed asks for jumps by ten orders of magnitude, then falls back.
        check("teleport", t -> t < 1.0 ? 1e3 : (t < 1.05 ? 1e13 : 1e3), 2.0, 6.0, true);
    }

    @Test
    public void layersStayApart() {
        StreakLayers layers = new StreakLayers(LAYERS, STAGGER, FADE_TIME, MAX_LOG_RATE, COVER_WEIGHT);
        for (int f = 0; f < 600; f++) {
            layers.update(2.0 * 1e5 * Math.pow(1e6, f * DT / 10.0), DT);
            // Two layers at the same distance from the target would leave their range together.
            Assert.assertTrue("layers collapsed on frame " + f,
                              Math.abs(layers.size(0) - layers.size(1)) > 1e-3 * layers.size(0));
        }
    }

    @Test
    public void rangeIsFullInTheMiddleAndZeroAtTheEdges() {
        Assert.assertEquals(1.0, StreakLayers.range(1.0), 1e-9);
        Assert.assertEquals(1.0, StreakLayers.range(StreakLayers.FULL_RATIO), 1e-9);
        Assert.assertEquals(1.0, StreakLayers.range(1.0 / StreakLayers.FULL_RATIO), 1e-9);
        Assert.assertEquals(0.0, StreakLayers.range(StreakLayers.ZERO_RATIO), 0.0);
        Assert.assertEquals(0.0, StreakLayers.range(1.0 / StreakLayers.ZERO_RATIO), 0.0);
        Assert.assertEquals(0.0, StreakLayers.range(10.0), 0.0);
        Assert.assertEquals(0.0, StreakLayers.range(0.01), 0.0);
    }

    @Test
    public void firstFrameIsInRange() {
        StreakLayers layers = new StreakLayers(LAYERS, STAGGER, FADE_TIME, MAX_LOG_RATE, COVER_WEIGHT);
        layers.update(100.0, DT);
        Assert.assertEquals(100.0, layers.cell(), 1e-6);
        // The two layers start on opposite sides of the cell.
        Assert.assertEquals(100.0 / STAGGER, layers.size(0), 1e-6);
        Assert.assertEquals(100.0 * STAGGER, layers.size(1), 1e-6);
        Assert.assertTrue(layers.weight(0) > 0f);
        Assert.assertTrue(layers.weight(1) > 0f);
    }
}
