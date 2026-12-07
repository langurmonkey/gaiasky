/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.coord;

import org.junit.Assert;
import org.junit.Test;

/**
 * Pins the sky coordinate parser used by the search dialog. Incomplete or invalid input must return
 * null, so that the search dialog keeps doing name lookups instead of hijacking the camera.
 */
public class SkyCoordinateParserTest {

    private static final double EPS = 1e-9;

    private static void assertCoords(String text, double ra, double dec) {
        var r = SkyCoordinateParser.parse(text);
        Assert.assertNotNull("'" + text + "' should parse", r);
        Assert.assertEquals("ra of '" + text + "'", ra, r.ra(), EPS);
        Assert.assertEquals("dec of '" + text + "'", dec, r.dec(), EPS);
    }

    @Test
    public void decimalDegrees() {
        assertCoords("286.228 50.014", 286.228, 50.014);
        assertCoords("286.228, 50.014", 286.228, 50.014);
        assertCoords("286.228,+50.014", 286.228, 50.014);
        assertCoords("  286.228   50.014  ", 286.228, 50.014);
        assertCoords("286.228° 50.014°", 286.228, 50.014);
        assertCoords("286 50", 286, 50);
        assertCoords("0 -0.5", 0, -0.5);
    }

    @Test
    public void sexagesimalWithMarkers() {
        // 19h04m54.7s = 19.0818611h = 286.2279166°
        assertCoords("19h04m54.7s +50d00m48.7s", 286.22791666666666, 50.01352777777778);
        assertCoords("19h 04m 54.7s, +50° 00' 48.7\"", 286.22791666666666, 50.01352777777778);
        assertCoords("19h04m54.7s50d00m48.7s", 286.22791666666666, 50.01352777777778);
        assertCoords("19h04m54.7s -50d00m48.7s", 286.22791666666666, -50.01352777777778);
        // Hours and degrees only.
        assertCoords("19h +50d", 285, 50);
        assertCoords("19h04m +50d00m", 286, 50);
        // Lower case and upper case markers.
        assertCoords("19H04M54.7S +50D00M48.7S", 286.22791666666666, 50.01352777777778);
    }

    @Test
    public void sexagesimalWithColons() {
        assertCoords("19:04:54.7 +50:00:48.7", 286.22791666666666, 50.01352777777778);
        assertCoords("19:04:54.7 -50:00:48.7", 286.22791666666666, -50.01352777777778);
        assertCoords("19:04 +50:00", 286, 50);
    }

    @Test
    public void roundTripWithFormatters() {
        double ra = 286.22791666666666, dec = -50.01352777777778;
        String text = SkyCoordinateParser.formatRa(ra) + " " + SkyCoordinateParser.formatDec(dec);
        assertCoords(text, ra, dec);
    }

    @Test
    public void incompleteIsNotParsed() {
        // Still typing: no complete pair of coordinates.
        Assert.assertNull(SkyCoordinateParser.parse("19h04m54.7s"));
        Assert.assertNull(SkyCoordinateParser.parse("19h"));
        Assert.assertNull(SkyCoordinateParser.parse("19h04m"));
        Assert.assertNull(SkyCoordinateParser.parse("286.228"));
        Assert.assertNull(SkyCoordinateParser.parse("19:04:54.7"));
        Assert.assertNull(SkyCoordinateParser.parse(""));
        Assert.assertNull(SkyCoordinateParser.parse(null));
        // Invalid values.
        Assert.assertNull(SkyCoordinateParser.parse("19.5h +95d"));
        Assert.assertNull(SkyCoordinateParser.parse("25h +50d"));
        Assert.assertNull(SkyCoordinateParser.parse("19h +50d60m"));
        Assert.assertNull(SkyCoordinateParser.parse("400 50"));
    }

    @Test
    public void looksLikeCoordinates() {
        Assert.assertTrue(SkyCoordinateParser.looksLikeCoordinates("19h04m"));
        Assert.assertTrue(SkyCoordinateParser.looksLikeCoordinates("19:04"));
        Assert.assertTrue(SkyCoordinateParser.looksLikeCoordinates("+50d"));

        // Names must not be mistaken for coordinates.
        Assert.assertFalse(SkyCoordinateParser.looksLikeCoordinates("HD 12345"));
        Assert.assertFalse(SkyCoordinateParser.looksLikeCoordinates("2MASS J01033563-5515561 A"));
        Assert.assertFalse(SkyCoordinateParser.looksLikeCoordinates("51 Peg b"));
        Assert.assertFalse(SkyCoordinateParser.looksLikeCoordinates("286.228"));
        Assert.assertFalse(SkyCoordinateParser.looksLikeCoordinates(null));
    }
}
