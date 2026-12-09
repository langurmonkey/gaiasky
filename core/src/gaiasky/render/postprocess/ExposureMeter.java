/*
 * Copyright (c) 2023-2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.render.postprocess;

import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * Measures the luminance of a buffer and works out the exposure that maps the scene onto the key.
 * <p>
 * The measurement is the mean luminance and a high percentile of it. The percentile stands in for the
 * white point: a bare maximum is a single sample of a 200x200 grid, so a star or the solar disk moves
 * it from frame to frame, while a percentile of the same samples is stable as the camera moves.
 * <p>
 * The measurement is then adapted over time in log space, because exposure is a multiplicative gain
 * and the eye adapts multiplicatively. The adaptation is asymmetric: it follows a scene that gets
 * brighter quickly and one that gets darker slowly, which is what keeps a bright object entering the
 * frame from pumping the whole image down and back up. Each update is also limited to
 * {@link #MAX_STEP_STOPS} stops, so a single long frame (a pause, a stall, a loading screen) can move
 * the exposure but cannot make it ring.
 * <p>
 * The class only needs the numbers, not the graphics context, so it can be tested.
 */
public final class ExposureMeter {
    /** Most the adapted value may move in a single update, in stops. **/
    private static final float MAX_STEP_STOPS = 1.0f;
    /** Fraction of the samples below the white point. **/
    private static final float HIGHLIGHT_PERCENTILE = 0.99f;

    /** Range of the histogram, in stops, and its resolution. **/
    private static final float LOG_MIN = -18f;
    private static final float LOG_MAX = 8f;
    private static final int BINS_PER_STOP = 32;
    private static final int BINS = (int) ((LOG_MAX - LOG_MIN) * BINS_PER_STOP);
    /** Luminance below this is treated as this, to keep the logarithms finite. **/
    private static final float MIN_LUMA = 1e-9f;
    /** Bounds of the frame time, in seconds. **/
    private static final float MIN_DT = 1f / 240f;
    private static final float MAX_DT = 0.5f;

    private final float[] histogram = new float[BINS];

    /*
     * Tunables. They come from the settings and from nowhere else: this class holds no default of its
     * own, so there is only one place to change them and no value that can drift from the settings.
     * They are plain fields and not constants because a constant is inlined at its call sites, which
     * makes it impossible to change at runtime.
     */
    private float key;
    private float minExposure;
    private float maxExposure;
    private float tauUp;
    private float tauDown;

    // Measurement of the last buffer, raw.
    private float measuredAvg = 0f;
    private float measuredWhite = 0f;
    private boolean measured = false;

    // Adapted values, in stops.
    private float logAvg = 0f;
    private float logWhite = 0f;
    private boolean ready = false;

    /**
     * @param key     Luminance the mean of the scene is mapped to.
     * @param stops   Range of the exposure either way, in stops.
     * @param tauUp   Time constant of the adaptation to a brighter scene, in seconds.
     * @param tauDown Time constant of the adaptation to a darker scene, in seconds.
     */
    public ExposureMeter(float key,
                         float stops,
                         float tauUp,
                         float tauDown) {
        configure(key, stops, tauUp, tauDown);
    }

    /**
     * Sets the whole set of tunables at once. A key or a range change takes effect on the next frame;
     * the adapted values do not depend on them, so there is no transition to wait for.
     *
     * @param key       Luminance the mean of the scene is mapped to.
     * @param stops     Range of the exposure either way, in stops.
     * @param tauUp     Time constant of the adaptation to a brighter scene, in seconds.
     * @param tauDown   Time constant of the adaptation to a darker scene, in seconds.
     */
    public void configure(float key,
                          float stops,
                          float tauUp,
                          float tauDown) {
        setKey(key);
        setStops(stops);
        setTauUp(tauUp);
        setTauDown(tauDown);
    }

    /** Luminance the mean of the scene is mapped to. **/
    public void setKey(float key) {
        // Not a default: a floor, so that a zero never divides the luminance away.
        this.key = Math.max(1e-4f, key);
    }

    /** Range of the exposure either way, in stops. **/
    public void setStops(float stops) {
        float s = Math.max(0f, stops);
        this.minExposure = (float) Math.pow(2.0, -s);
        this.maxExposure = (float) Math.pow(2.0, s);
    }

    /** Time constant of the adaptation to a brighter scene, in seconds. **/
    public void setTauUp(float tauUp) {
        this.tauUp = Math.max(1e-3f, tauUp);
    }

    /** Time constant of the adaptation to a darker scene, in seconds. **/
    public void setTauDown(float tauDown) {
        this.tauDown = Math.max(1e-3f, tauDown);
    }

    /**
     * Measures the luminance of the given buffer.
     *
     * @param luma     The luma buffer, read back from the luma pass.
     * @param channels Number of channels per sample in the buffer. Only the first is read.
     *
     * @return True if at least one sample was usable.
     */
    public boolean measure(FloatBuffer luma,
                           int channels) {
        measured = false;
        if (luma == null) {
            return false;
        }
        Arrays.fill(histogram, 0f);
        luma.rewind();

        int count = 0;
        while (luma.hasRemaining()) {
            float v = luma.get();
            for (int c = 1; c < channels && luma.hasRemaining(); c++) {
                luma.get();
            }
            // A negative or non-finite sample is not a luminance: one bad pixel must not take the
            // whole frame with it.
            if (!Float.isFinite(v) || v < 0f) {
                continue;
            }
            count++;
            histogram[bin(v)]++;
        }
        luma.clear();
        if (count == 0) {
            return false;
        }

        measuredAvg = logAverage(count);
        measuredWhite = Math.max(percentile(count), measuredAvg);
        measured = true;
        return true;
    }

    /**
     * Adapts the measurement towards the values of the last buffer.
     *
     * @param dt The time elapsed since the previous update, in seconds.
     *
     * @return True if there are values to use, either from this update or a previous one.
     */
    public boolean update(float dt) {
        if (!measured) {
            return ready;
        }
        float targetAvg = log2(Math.max(measuredAvg, MIN_LUMA));
        float targetWhite = log2(Math.max(measuredWhite, MIN_LUMA));

        if (!ready) {
            // First measurement: take it as is. Ramping up from a guess would make the exposure sweep
            // through the whole range every time the effect is enabled.
            logAvg = targetAvg;
            logWhite = targetWhite;
            ready = true;
            return true;
        }

        float step = Math.clamp(dt, MIN_DT, MAX_DT);
        float factor = 1f - (float) Math.exp(-step / (targetAvg > logAvg ? tauUp : tauDown));
        logAvg = advance(targetAvg, factor);
        logWhite = advance(targetWhite, factor);
        return true;
    }

    /** Moves the adapted value towards the target, by at most {@link #MAX_STEP_STOPS} stops. **/
    private float advance(float target,
                          float factor) {
        float delta = (target - logAvg) * factor;
        delta = Math.clamp(delta, -MAX_STEP_STOPS, MAX_STEP_STOPS);
        return clamp(logAvg + delta);
    }

    /**
     * Gain that maps the mean of the scene onto the key. This is the value the shader multiplies the
     * color by before the roll-off, so the mean of the result is the key, up to the limits.
     **/
    public float exposure() {
        float avg = Math.max(avgLuma(), MIN_LUMA);
        return Math.clamp(key / avg, minExposure, maxExposure);
    }

    /** Adapted mean luminance of the scene, in scene units. **/
    public float avgLuma() {
        return (float) Math.pow(2.0, clamp(logAvg));
    }

    /**
     * Adapted luminance of the whitest part of the scene, in scene units, never below the mean: it is
     * the point that the roll-off maps to white.
     **/
    public float whiteLuma() {
        return Math.max((float) Math.pow(2.0, clamp(logWhite)), avgLuma());
    }

    /** Whether there is a measurement to work with. **/
    public boolean isReady() {
        return ready;
    }

    private float clamp(float logStops) {
        return Math.clamp(logStops, -30f, 30f);
    }

    /** Index of the histogram bin of the given luminance. **/
    private int bin(float value) {
        if (value <= 0f) {
            return 0;
        }
        int index = (int) ((log2(value) - LOG_MIN) * BINS_PER_STOP);
        return Math.clamp(index, 0, BINS - 1);
    }

    /**
     * Geometric mean of the samples, taken from the histogram. The mean of the logarithms is what the
     * exposure needs: a mean of the values themselves is dragged by the brightest part of the scene, so
     * a single star, or a planet lit by the Sun, would set the exposure of the whole frame.
     **/
    private float logAverage(int count) {
        double sum = 0.0;
        for (int i = 0; i < BINS; i++) {
            if (histogram[i] > 0f) {
                sum += histogram[i] * (LOG_MIN + (i + 0.5f) / BINS_PER_STOP);
            }
        }
        return (float) Math.pow(2.0, sum / count);
    }

    /**
     * The luminance below which the given fraction of the samples fall, taken as the upper edge of the
     * bin it lands in: the resolution of the histogram is a thirty-second of a stop.
     **/
    private float percentile(int count) {
        float target = count * HIGHLIGHT_PERCENTILE;
        float accumulated = 0f;
        for (int i = 0; i < BINS; i++) {
            accumulated += histogram[i];
            if (accumulated >= target) {
                return (float) Math.pow(2.0, LOG_MIN + (i + 1f) / BINS_PER_STOP);
            }
        }
        return (float) Math.pow(2.0, LOG_MAX);
    }

    private static float log2(float value) {
        return (float) (Math.log(value) / Math.log(2.0));
    }
}
