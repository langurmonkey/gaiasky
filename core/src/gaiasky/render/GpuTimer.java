/*
 * Copyright (c) 2023 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import org.lwjgl.opengl.ARBTimerQuery;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

/**
 * Measures the GPU frame time using {@code GL_TIME_ELAPSED} timer queries (ARB_timer_query, core in GL 3.3).
 * <p>
 * Unlike the frame delta time, a timer query only measures the time the GPU spends running the commands
 * submitted between {@link #begin()} and {@link #end()}, so waits for the vertical sync or CPU-side work
 * do not hide headroom. The result is only read back on a later frame and only if it is already available,
 * so this never stalls the pipeline.
 */
public class GpuTimer {

    /** Number of query objects. More than one keeps a query in flight if a result lags behind. **/
    private static final int QUERY_COUNT = 3;
    /** Samples outside this range, in milliseconds, are considered garbage and discarded. **/
    private static final double MIN_SAMPLE_MS = 0.01, MAX_SAMPLE_MS = 10_000;

    private int[] queries;
    private int next = 0;
    private int pending = -1;
    private boolean active = false;
    private boolean initialized = false;
    private boolean supported = false;
    /** Whether the timer query API comes from GL 3.3 core or from the ARB_timer_query extension. **/
    private boolean coreTimerQuery = false;
    /** Last valid GPU frame time, in milliseconds, or -1 if there is none yet. **/
    private double frameTimeMs = -1;

    /**
     * Returns whether timer queries are usable on this platform.
     *
     * @return True if the GPU frame time can be measured.
     */
    public boolean isSupported() {
        return init();
    }

    /**
     * Returns the last measured GPU frame time.
     *
     * @return The frame time in milliseconds, or -1 if no valid sample is available yet.
     */
    public double getFrameTimeMs() {
        return frameTimeMs;
    }

    /** Clears the last sample. **/
    public void reset() {
        frameTimeMs = -1;
    }

    /** Starts a new timer query for the current frame. **/
    public void begin() {
        if (!init() || active) {
            return;
        }
        // Reclaim the in-flight query only if the GPU is already done with it, otherwise skip this frame.
        if (pending >= 0) {
            if (GL15.glGetQueryObjectui(queries[pending], GL15.GL_QUERY_RESULT_AVAILABLE) == 0) {
                return;
            }
            long nanos = coreTimerQuery
                    ? GL33.glGetQueryObjectui64(queries[pending], GL15.GL_QUERY_RESULT)
                    : ARBTimerQuery.glGetQueryObjectui64(queries[pending], GL15.GL_QUERY_RESULT);
            double ms = nanos / 1.0e6;
            if (ms >= MIN_SAMPLE_MS && ms <= MAX_SAMPLE_MS) {
                frameTimeMs = ms;
            }
            pending = -1;
        }

        GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, queries[next]);
        pending = next;
        next = (next + 1) % QUERY_COUNT;
        active = true;
    }

    /** Ends the timer query started by {@link #begin()}. **/
    public void end() {
        if (!active) {
            return;
        }
        GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
        active = false;
    }

    private boolean init() {
        if (initialized) {
            return supported;
        }
        initialized = true;

        var glVersion = Gdx.graphics != null ? Gdx.graphics.getGLVersion() : null;
        if (glVersion == null) {
            return false;
        }
        coreTimerQuery = glVersion.isVersionEqualToOrHigher(3, 3);
        supported = coreTimerQuery || hasTimerQueryExtension();
        if (!supported) {
            return false;
        }

        queries = new int[QUERY_COUNT];
        for (int i = 0; i < QUERY_COUNT; i++) {
            queries[i] = GL15.glGenQueries();
        }
        return true;
    }

    /** ARB_timer_query may be exposed on GL 3.0-3.2 hardware, where TIME_ELAPSED is not core. **/
    private static boolean hasTimerQueryExtension() {
        if (Gdx.graphics.isGL30Available()) {
            int n = GL30.glGetInteger(GL30.GL_NUM_EXTENSIONS);
            for (int i = 0; i < n; i++) {
                if ("GL_ARB_timer_query".equals(GL30.glGetStringi(GL30.GL_EXTENSIONS, i))) {
                    return true;
                }
            }
            return false;
        }
        var extensions = Gdx.gl.glGetString(GL20.GL_EXTENSIONS);
        return extensions != null && extensions.contains("GL_ARB_timer_query");
    }
}
