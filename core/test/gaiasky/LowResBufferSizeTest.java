/*
 * Copyright (c) 2023-2025 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky;

import gaiasky.render.postprocess.PostProcessor;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Tests the sizing of the low-resolution buffer: scale, cap on the height, and never bigger than the
 * full-resolution buffer.
 */
public class LowResBufferSizeTest {

    private static void assertSize(int[] size, int expectedWidth, int expectedHeight) {
        assertEquals("width", expectedWidth, size[0]);
        assertEquals("height", expectedHeight, size[1]);
    }

    @Test
    public void testScaleOnlyBelowCap() {
        // 1080p, 0.6 -> 1152x648, under the 900 cap.
        assertSize(PostProcessor.lowResBufferSize(1920, 1080, 0.6, 900), 1152, 648);
    }

    @Test
    public void testCapKeeps1440pUnchanged() {
        // 1440p, 0.6 -> 1536x864, still under the cap.
        assertSize(PostProcessor.lowResBufferSize(2560, 1440, 0.6, 900), 1536, 864);
    }

    @Test
    public void testCapLimitsFourK() {
        // 4K, 0.6 -> 2304x1296 -> capped to 1600x900, keeping the 16:9 aspect ratio.
        assertSize(PostProcessor.lowResBufferSize(3840, 2160, 0.6, 900), 1600, 900);
    }

    @Test
    public void testCapLimitsEightK() {
        // 8K gives the same buffer as 4K: the cost stops growing.
        assertSize(PostProcessor.lowResBufferSize(7680, 4320, 0.6, 900), 1600, 900);
    }

    @Test
    public void testUltrawideNotCapped() {
        // 3440x1440, 0.6 -> 2064x864, under the cap in height.
        assertSize(PostProcessor.lowResBufferSize(3440, 1440, 0.6, 900), 2064, 864);
    }

    @Test
    public void testNeverBiggerThanFull() {
        assertSize(PostProcessor.lowResBufferSize(640, 480, 0.6, 900), 384, 288);
        assertSize(PostProcessor.lowResBufferSize(320, 240, 1.0, 900), 320, 240);
        // Small window, scale 1.0 and a cap below the window height.
        assertSize(PostProcessor.lowResBufferSize(800, 600, 1.0, 300), 400, 300);
    }

    @Test
    public void testNoCap() {
        assertSize(PostProcessor.lowResBufferSize(3840, 2160, 0.6, 0), 2304, 1296);
        assertSize(PostProcessor.lowResBufferSize(3840, 2160, 0.6, -1), 2304, 1296);
    }

    @Test
    public void testDegenerateScale() {
        // A scale out of range is clamped, not honoured. Above 1.0 the cap still applies.
        assertSize(PostProcessor.lowResBufferSize(1920, 1080, 0.0, 900), 19, 11);
        assertSize(PostProcessor.lowResBufferSize(1920, 1080, 2.0, 900), 1600, 900);
    }

    @Test
    public void testDegenerateSize() {
        assertSize(PostProcessor.lowResBufferSize(0, 1080, 0.6, 900), 1, 1);
        assertSize(PostProcessor.lowResBufferSize(1920, -5, 0.6, 900), 1, 1);
    }
}
