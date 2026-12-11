/*
 * Copyright (c) 2023 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.TimeUtils;
import gaiasky.GaiaSky;
import gaiasky.util.Logger;
import gaiasky.util.Logger.Log;
import gaiasky.util.Settings;
import gaiasky.util.math.MathUtilsDouble;

/**
 * Manages the dynamic resolution loop. When enabled, it adapts the back-buffer scale to the frame time by
 * moving up and down the predefined levels in {@link Settings.GraphicsSettings#dynamicResolutionScale}.
 * <p>
 * The frame time is measured every frame and low-pass filtered, so the decision is taken on a smoothed
 * signal. The decisions themselves are throttled, and the frames right after a buffer rebuild are
 * ignored, since the reallocation is always slow and would otherwise cascade into another level change.
 */
public class DynamicResolutionManager {

    private static final Log logger = Logger.getLogger(DynamicResolutionManager.class);

    /** Minimum time, in milliseconds, between two consecutive level changes. **/
    private static final long MIN_TIME_BETWEEN_CHANGES_MS = 1000L;
    /** Warm-up time, in milliseconds, after the scene starts before the loop kicks in. **/
    private static final long WARM_UP_MS = 10000L;
    /** Smoothing factor for the low-pass filter of the frame time, in frames. **/
    private static final float FRAME_TIME_LOW_PASS = 20f;
    /** Number of frames to discard after a level change, to skip the buffer rebuild spike. **/
    private static final int SETTLE_FRAMES = 5;

    /** Current level, index in {@link Settings.GraphicsSettings#dynamicResolutionScale}. 0 is native. **/
    private int level = 0;
    /** Time of the last level change, in milliseconds. **/
    private long lastChangeMs = 0;
    /** Low-pass filtered frame time, in milliseconds. **/
    private double smoothedFrameTimeMs = 0;
    /** Frames left to discard after a level change. **/
    private int settleFrames = 0;
    /** Measures the GPU frame time with timer queries. **/
    private final GpuTimer gpuTimer = new GpuTimer();
    /** Whether the timing source has already been logged. **/
    private boolean timingLogged = false;

    /**
     * Returns the current dynamic resolution level, index into
     * {@link Settings.GraphicsSettings#dynamicResolutionScale}.
     *
     * @return The current level. 0 is the native resolution.
     */
    public int getLevel() {
        return level;
    }

    /**
     * Returns whether the dynamic resolution is currently driving the back-buffer scale, that is,
     * whether it is enabled and at a level other than the native one.
     *
     * @return True if the dynamic resolution is active.
     */
    public boolean isActive() {
        return GaiaSky.settings().graphics.dynamicResolution || level > 0;
    }

    /**
     * Returns whether the dynamic resolution loop can run with the current settings.
     *
     * @return True if the loop is enabled.
     */
    private boolean isEnabled() {
        var settings = GaiaSky.settings();
        return settings.graphics.dynamicResolution
                && settings.graphics.fpsLimit <= 0.0
                && !settings.program.isStereoOrCubemap()
                && !settings.runtime.openXr;
    }

    /**
     * Starts measuring the GPU frame time. Call before issuing the frame's render commands.
     */
    public void beginFrame() {
        if (isEnabled()) {
            if (!timingLogged) {
                timingLogged = true;
                logger.debug("Dynamic resolution: measuring the frame time "
                                     + (gpuTimer.isSupported() ? "on the GPU with timer queries." : "on the CPU (timer queries not available)."));
            }
            gpuTimer.begin();
        }
    }

    /**
     * Stops measuring the GPU frame time. Call after issuing the frame's render commands.
     */
    public void endFrame() {
        gpuTimer.end();
    }

    /**
     * Returns whether the frame time is being measured on the GPU with timer queries.
     *
     * @return True if the GPU timer is in use, false if the CPU frame time is used instead.
     */
    public boolean isGpuTiming() {
        return gpuTimer.isSupported();
    }

    /**
     * Runs the dynamic resolution loop for the current frame. Measures the frame time and, if the
     * throttling allows it, moves the back-buffer scale one level up or down.
     *
     * @param startTimeScene The scene start time, in milliseconds.
     */
    public void update(long startTimeScene) {
        if (!isEnabled()) {
            return;
        }

        // Measure every frame, so the filter runs at the frame rate and not at the decision rate.
        if (settleFrames > 0) {
            // Discard the frames right after a rebuild, they are always slow.
            settleFrames--;
            return;
        }

        // Prefer the GPU frame time, which ignores vsync waits and CPU time. Fall back to the CPU delta
        // time until the first timer query is available.
        double frameTimeMs = gpuTimer.getFrameTimeMs();
        if (frameTimeMs < 0) {
            frameTimeMs = Gdx.graphics.getDeltaTime() * 1000.0;
        }
        smoothedFrameTimeMs = MathUtilsDouble.lowPass(frameTimeMs, smoothedFrameTimeMs, FRAME_TIME_LOW_PASS);

        var g = GaiaSky.settings().graphics;

        if (TimeUtils.timeSinceMillis(startTimeScene) <= WARM_UP_MS
                || TimeUtils.millis() - lastChangeMs <= MIN_TIME_BETWEEN_CHANGES_MS) {
            return;
        }

        int maxLevel = maxLevel(g);

        // Drop the level if the minimum screen percentage went up and the current level is below it.
        if (level > maxLevel) {
            setLevel(maxLevel);
        } else if (smoothedFrameTimeMs > g.dynamicResolutionFrameTimeDownMs && level < maxLevel) {
            setLevel(level + 1);
        } else if (smoothedFrameTimeMs < g.dynamicResolutionFrameTimeUpMs && level > 0) {
            setLevel(level - 1);
        }
    }

    /**
     * Returns the deepest level allowed by the minimum screen percentage, that is, the last level of the
     * ladder that is still at or above it.
     *
     * @param g The graphics settings.
     *
     * @return The deepest usable level. Always at least 0.
     */
    private int maxLevel(Settings.GraphicsSettings g) {
        double minScale = g.dynamicResolutionMinScreenPercentage / 100.0;
        int max = 0;
        for (int i = 1; i < g.dynamicResolutionScale.length; i++) {
            if (g.dynamicResolutionScale[i] < minScale) {
                break;
            }
            max = i;
        }
        return max;
    }

    /**
     * Applies the given level, updating the back-buffer scale and rebuilding the buffers.
     *
     * @param newLevel The new level, index into {@link Settings.GraphicsSettings#dynamicResolutionScale}.
     */
    private void setLevel(int newLevel) {
        level = newLevel;
        GaiaSky.settings().graphics.backBufferScale = GaiaSky.settings().graphics.dynamicResolutionScale[level];
        rebuildBuffers();
        lastChangeMs = TimeUtils.millis();
        settleFrames = SETTLE_FRAMES;
    }

    /**
     * Disables the dynamic resolution, restoring the native back-buffer scale if it was driving it,
     * and resets the level.
     */
    public void disable() {
        var wasActive = isActive();
        GaiaSky.settings().graphics.dynamicResolution = false;
        if (wasActive) {
            GaiaSky.settings().graphics.backBufferScale = 1f;
        }
        resetLevel();
    }

    /**
     * Resets the level to the initial one, keeping the dynamic resolution enabled, and rebuilds the buffers.
     * If the dynamic resolution is on, the back-buffer scale is also set to the native level, so the loop
     * does not start from a manually set scale.
     */
    public void resetLevel() {
        level = 0;
        lastChangeMs = 0;
        smoothedFrameTimeMs = 0;
        settleFrames = 0;
        if (GaiaSky.settings().graphics.dynamicResolution) {
            GaiaSky.settings().graphics.backBufferScale = GaiaSky.settings().graphics.dynamicResolutionScale[0];
        }
        rebuildBuffers();
    }

    /** Rebuilds the main post-processing buffers so the new scale takes effect. **/
    private void rebuildBuffers() {
        GaiaSky.postRunnable(() -> GaiaSky.instance.resizeImmediate(Gdx.graphics.getWidth(), Gdx.graphics.getHeight(), true, true, false, false));
    }

    /**
     * Resets the level without touching the back-buffer scale or rebuilding the buffers. For shutdown paths.
     */
    public void resetLevelQuiet() {
        level = 0;
        lastChangeMs = 0;
        smoothedFrameTimeMs = 0;
        settleFrames = 0;
        gpuTimer.reset();
    }
}
