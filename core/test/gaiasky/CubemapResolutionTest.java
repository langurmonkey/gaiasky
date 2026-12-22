/*
 * Copyright (c) 2023-2025 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky;

import gaiasky.render.postprocess.effects.CubmeapProjectionEffect.CubemapProjection;
import gaiasky.render.process.CubemapResolution;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Tests the automatic cubemap side resolution: per-projection demand, quality factor, rounding to
 * multiples of 256, and the clamps.
 */
public class CubemapResolutionTest {

    private static final CubemapProjection AZIMUTHAL = CubemapProjection.AZIMUTHAL_EQUIDISTANT;

    @Test
    public void testPlanetariumMatchesNoteTable() {
        // 180° domemaster: pi * N / 4, rounded up to the next multiple of 256.
        assertEquals(3328, CubemapResolution.compute(AZIMUTHAL, 180f, 4096, 4096, 1f));
        assertEquals(1792, CubemapResolution.compute(AZIMUTHAL, 180f, 2048, 2048, 1f));
        assertEquals(1024, CubemapResolution.compute(AZIMUTHAL, 180f, 1024, 1024, 1f));
    }

    @Test
    public void testSphericalMirrorMatchesPlanetarium() {
        for (int s : new int[]{1024, 2048, 4096}) {
            assertEquals(CubemapResolution.compute(AZIMUTHAL, 180f, s, s, 1f),
                         CubemapResolution.compute(CubemapProjection.SPHERICAL_MIRROR, 180f, s, s, 1f));
        }
    }

    @Test
    public void testApertureScalesDemand() {
        // Half the aperture concentrates the same circle into twice the angular range.
        int full = CubemapResolution.compute(AZIMUTHAL, 180f, 4096, 4096, 1f);
        int half = CubemapResolution.compute(AZIMUTHAL, 90f, 4096, 4096, 1f);
        assertEquals(2 * full, half);
        // A wider aperture needs less.
        assertEquals(6656, half);
    }

    @Test
    public void testNonSquareOutputUsesShortestSide() {
        // The dome diameter is the smallest output dimension, so the demand is the same.
        assertEquals(CubemapResolution.compute(AZIMUTHAL, 180f, 2160, 2160, 1f),
                     CubemapResolution.compute(AZIMUTHAL, 180f, 3840, 2160, 1f));
    }

    @Test
    public void testQualityScalesResult() {
        assertEquals(1280, CubemapResolution.compute(CubemapProjection.EQUIRECTANGULAR, 180f, 3840, 2160, 1f));
        assertEquals(1536, CubemapResolution.compute(CubemapProjection.EQUIRECTANGULAR, 180f, 3840, 2160, 1.25f));
        assertEquals(768, CubemapResolution.compute(CubemapProjection.EQUIRECTANGULAR, 180f, 3840, 2160, 0.7f));
    }

    @Test
    public void testPanoramaProjections() {
        // Equirectangular: 2pi over the width, pi over the height -> max(W/4, H/2).
        assertEquals(1280, CubemapResolution.compute(CubemapProjection.EQUIRECTANGULAR, 180f, 3840, 2160, 1f));
        assertEquals(1280, CubemapResolution.compute(CubemapProjection.CYLINDRICAL, 180f, 3840, 2160, 1f));
        // Hammer squeezes the same angular range into 0.9 of the image.
        assertEquals(1280, CubemapResolution.compute(CubemapProjection.HAMMER, 180f, 3840, 2160, 1f));
        assertEquals(1280, CubemapResolution.compute(CubemapProjection.EQUIRECTANGULAR, 180f, 5120, 2560, 1f));
        assertEquals(1536, CubemapResolution.compute(CubemapProjection.HAMMER, 180f, 5120, 2560, 1f));
    }

    @Test
    public void testOrthosphereProjections() {
        // Never smaller than the equivalent equirectangular demand.
        int equirect = CubemapResolution.compute(CubemapProjection.EQUIRECTANGULAR, 180f, 3840, 2160, 1f);
        int ortho = CubemapResolution.compute(CubemapProjection.ORTHOGRAPHIC, 180f, 3840, 2160, 1f);
        int orthosphere = CubemapResolution.compute(CubemapProjection.ORTHOSPHERE, 180f, 3840, 2160, 1f);
        assertEquals(1536, ortho);
        assertEquals(1792, orthosphere);
        assertEquals(ortho, CubemapResolution.compute(CubemapProjection.ORTHOSPHERE_CROSSEYE, 180f, 3840, 2160, 1f));
        assertTrue(ortho >= equirect && orthosphere >= equirect);
    }

    @Test
    public void testClamps() {
        // Tiny outputs clamp to the minimum, huge ones to the maximum.
        assertEquals(400, CubemapResolution.compute(AZIMUTHAL, 180f, 100, 100, 1f));
        assertEquals(15000, CubemapResolution.compute(AZIMUTHAL, 180f, 16384, 16384, 1.25f));
        // Tiny quality is floored so the result stays usable.
        assertEquals(512, CubemapResolution.compute(AZIMUTHAL, 180f, 4096, 4096, 0f));
    }

    @Test
    public void testDegenerateInputs() {
        assertEquals(0, CubemapResolution.compute(null, 180f, 1920, 1080, 1f));
        assertEquals(0, CubemapResolution.compute(AZIMUTHAL, 180f, 0, 1080, 1f));
        assertEquals(0, CubemapResolution.compute(AZIMUTHAL, 180f, 1920, -5, 1f));
    }
}
