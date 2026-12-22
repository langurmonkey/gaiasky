/*
 * Copyright (c) 2023 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.render.process;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.MathUtils;
import gaiasky.GaiaSky;
import gaiasky.render.postprocess.effects.CubmeapProjectionEffect.CubemapProjection;
import gaiasky.util.Constants;
import gaiasky.util.Settings.ProgramSettings.ModeCubemapSettings;

/**
 * Computes the resolution of each cubemap side from the output resolution and the angular
 * sampling demand of the active projection, so the cubemap is not undersampled where the
 * projection stretches it. The demand is the number of cubemap pixels per radian that the
 * output needs at its most demanding point, assuming a cube face provides about
 * {@code 2S/π} pixels per radian.
 */
public final class CubemapResolution {

    /** Computed side resolutions are rounded up to a multiple of this. */
    private static final int STEP = 256;
    /** Side resolution used by the last rendered frame, or -1 if none yet. */
    private static volatile int effective = -1;
    /** Cached GL_MAX_TEXTURE_SIZE, or -1 if not read yet. */
    private static volatile int maxTextureSize = -1;

    private CubemapResolution() {
    }

    /**
     * Side resolution in use for the current output: the manual value, or the computed one.
     *
     * @param cm The cubemap settings.
     *
     * @return The side resolution in pixels.
     */
    public static int current(ModeCubemapSettings cm) {
        if (cm.resolutionMode == ModeCubemapSettings.ResolutionMode.MANUAL) {
            return cm.faceResolution;
        }
        int e = effective;
        if (e > 0) {
            return e;
        }
        return forCurrentWindow(cm, cm.faceResolutionQuality);
    }

    /**
     * Computed side resolution for the current window size and quality, used to preview the
     * automatic value before the renderer runs at that size.
     *
     * @param cm      The cubemap settings.
     * @param quality The quality factor.
     *
     * @return The side resolution in pixels.
     */
    public static int forCurrentWindow(ModeCubemapSettings cm, float quality) {
        int w = Gdx.graphics != null ? Gdx.graphics.getBackBufferWidth() : 0;
        int h = Gdx.graphics != null ? Gdx.graphics.getBackBufferHeight() : 0;
        int res = compute(cm.projection, cm.planetarium.aperture, w, h, quality);
        return res > 0 ? res : cm.faceResolution;
    }

    /**
     * Computes the side resolution for an output of size {@code rw x rh}.
     *
     * @param projection  The projection the cubemap is projected with.
     * @param apertureDeg The planetarium aperture in degrees (only used by the planetarium projections).
     * @param rw          The output width in pixels.
     * @param rh          The output height in pixels.
     * @param quality     Quality factor applied to the computed demand.
     *
     * @return The side resolution in pixels, or 0 if the inputs are not usable.
     */
    public static int compute(CubemapProjection projection, float apertureDeg, int rw, int rh, float quality) {
        if (projection == null || rw <= 0 || rh <= 0) {
            return 0;
        }
        float n = Math.min(rw, rh);
        float aperture = MathUtils.clamp(apertureDeg, Constants.MIN_PL_APERTURE, Constants.MAX_PL_APERTURE);
        float base = switch (projection) {
            // Domemaster: radial density of D/aperture px/rad, tangential demand peaks at the horizon.
            case AZIMUTHAL_EQUIDISTANT, SPHERICAL_MIRROR -> (float) (Math.PI * Math.PI * n
                    / (4.0 * Math.toRadians(aperture)));
            // 2π of longitude over the width, π of latitude over the height.
            case EQUIRECTANGULAR, CYLINDRICAL -> Math.max(rw / 4f, rh / 2f);
            // Same angles as equirectangular, squeezed into 0.9 of the image.
            case HAMMER -> Math.max(rw / 4f, rh / 2f) / 0.9f;
            // Hemispheres: demand peaks at the centre, where one pixel spans 1/R rad.
            case ORTHOGRAPHIC, ORTHOSPHERE_CROSSEYE -> (float) (Math.PI * Math.min(rw / 2f, rh) / 4.0);
            case ORTHOSPHERE -> (float) (Math.PI * n / 4.0);
        };
        int res = (int) Math.ceil(base * Math.max(0.1f, quality) / STEP) * STEP;
        int max = (int) Math.min(Constants.MAX_CUBEMAP_RES, getMaxTextureSize());
        return Math.max((int) Constants.MIN_CUBEMAP_RES, Math.min(res, max));
    }

    /**
     * Records the side resolution the renderer is using, so that the rest of the application
     * (star point sizing, GUI) can read the effective value.
     *
     * @param resolution The side resolution in pixels.
     */
    public static void setEffective(int resolution) {
        effective = resolution;
    }

    private static int getMaxTextureSize() {
        int max = maxTextureSize;
        if (max < 0) {
            // Read the value cached at startup: no GL calls from here, the settings window builds in
            // a context where the driver may not be current.
            int cached = GaiaSky.instance != null ? GaiaSky.instance.maxTextureSize : 0;
            max = cached > 0 ? cached : 16384;
            maxTextureSize = max;
        }
        return max;
    }
}
