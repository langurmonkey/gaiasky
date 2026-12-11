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
import gaiasky.util.Settings;
import gaiasky.util.math.MathUtilsDouble;

/**
 * Manages the dynamic resolution loop. When enabled, it adapts the back-buffer scale to the frame rate by
 * moving up and down the predefined levels in {@link Settings.GraphicsSettings#dynamicResolutionScale}.
 */
public class DynamicResolutionManager {

    /** Minimum time, in milliseconds, between two consecutive level changes. **/
    private static final long MIN_TIME_BETWEEN_CHANGES_MS = 1000L;
    /** Warm-up time, in milliseconds, after the scene starts before the loop kicks in. **/
    private static final long WARM_UP_MS = 10000L;
    /** Low-pass filter factor for the FPS. **/
    private static final float FPS_LOW_PASS = 10f;

    /** Current level, index in {@link Settings.GraphicsSettings#dynamicResolutionScale}. 0 is native. **/
    private int level = 0;
    /** Time of the last level change, in milliseconds. **/
    private long lastChangeMs = 0;
    /** Smoothed frame rate. **/
    private float fps = 0;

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
     * Runs the dynamic resolution loop for the current frame. Adjusts the back-buffer scale and rebuilds
     * the buffers if the frame rate requires moving one level up or down.
     *
     * @param startTimeScene The scene start time, in milliseconds.
     */
    public void update(long startTimeScene) {
        var settings = GaiaSky.settings();
        var g = settings.graphics;

        if (g.fpsLimit > 0.0
                || settings.program.isStereoOrCubemap()
                || !g.dynamicResolution
                || settings.runtime.openXr
                || TimeUtils.timeSinceMillis(startTimeScene) <= WARM_UP_MS
                || TimeUtils.millis() - lastChangeMs <= MIN_TIME_BETWEEN_CHANGES_MS) {
            return;
        }

        fps = MathUtilsDouble.lowPass(1f / Gdx.graphics.getDeltaTime(), fps, FPS_LOW_PASS);

        if (fps < g.dynamicResolutionFpsDown && level < g.dynamicResolutionScale.length - 1) {
            setLevel(level + 1);
        } else if (fps > g.dynamicResolutionFpsUp && level > 0) {
            setLevel(level - 1);
        }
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
    }
}
