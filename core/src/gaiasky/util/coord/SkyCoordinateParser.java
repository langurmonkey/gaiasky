/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.coord;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses sky coordinates typed as text. Both decimal degrees and sexagesimal hour angle notation are
 * accepted:
 * <ul>
 *     <li>{@code 286.228 50.014}, {@code 286.228, +50.014}</li>
 *     <li>{@code 19h04m54.7s +50d00m48.7s}, {@code 19h04m +50d}, {@code 19h +50d}</li>
 *     <li>{@code 19h 04m 54.7s, +50° 00' 48.7"}</li>
 *     <li>{@code 19:04:54.7 +50:00:48.7}</li>
 * </ul>
 * In sexagesimal notation the right ascension always starts at 0 and goes up to 24 hours, so it is
 * multiplied by 15 to get degrees.
 */
public final class SkyCoordinateParser {

    /** A pair of sky coordinates, in degrees. **/
    public record Result(double ra, double dec) {
    }

    /** Two decimal numbers, separated by whitespace and/or a comma. **/
    private static final Pattern DEGREES = Pattern.compile(
            "^\\s*([+-]?\\d+(?:\\.\\d+)?)\\s*°?\\s*(?:[,;]\\s*|\\s+)([+-]?\\d+(?:\\.\\d+)?)\\s*°?\\s*$");

    /** Two groups of up to three colon-separated numbers, e.g. {@code 19:04:54.7 +50:00:48.7}. **/
    private static final Pattern COLON = Pattern.compile(
            "^\\s*(\\d+(?:\\.\\d+)?(?::\\d+(?:\\.\\d+)?){1,2})\\s*(?:[,;]\\s*|\\s+)([+-]?\\d+(?:\\.\\d+)?(?::\\d+(?:\\.\\d+)?){1,2})\\s*$");

    /** Splits a sexagesimal group into its numbers, dropping capitals and unit markers. **/
    private static final Pattern GROUP_SPLIT = Pattern.compile("[^0-9.+-]+");

    /** Text that is certainly an attempt at typing coordinates, even if incomplete. **/
    private static final Pattern COORDINATE_LIKE = Pattern.compile("\\d\\s*[hHdD°]|\\d\\s*:\\s*\\d");

    private SkyCoordinateParser() {
    }

    /**
     * Parses the given text into sky coordinates.
     *
     * @param text The text to parse.
     * @return The coordinates, or {@code null} if the text does not contain complete, valid coordinates.
     */
    public static Result parse(String text) {
        if (text == null) {
            return null;
        }
        final String s = text.trim();
        if (s.isEmpty()) {
            return null;
        }

        // Decimal degrees: 286.228 50.014
        Matcher m = DEGREES.matcher(s);
        if (m.matches()) {
            return validate(toDouble(m.group(1)), toDouble(m.group(2)));
        }

        // Colon-separated sexagesimal: 19:04:54.7 +50:00:48.7
        m = COLON.matcher(s);
        if (m.matches()) {
            return validate(parseGroup(m.group(1)) * 15d, parseGroup(m.group(2)));
        }

        // Unit-marked sexagesimal: 19h04m54.7s +50d00m48.7s
        return parseWithMarkers(s);
    }

    /**
     * Whether the given text looks like an attempt at typing sky coordinates, even if they are not
     * complete or valid yet. Used to distinguish "still typing coordinates" from "searching a name".
     *
     * @param text The text to check.
     * @return True if the text contains coordinate markers.
     */
    public static boolean looksLikeCoordinates(String text) {
        return text != null && COORDINATE_LIKE.matcher(text).find();
    }

    /**
     * Formats a right ascension in degrees as sexagesimal hours.
     *
     * @param raDeg The right ascension, in degrees.
     * @return The formatted right ascension, e.g. {@code 19h04m54.70s}.
     */
    public static String formatRa(double raDeg) {
        double hours = (raDeg / 15d + 24d) % 24d;
        int h = (int) hours;
        double m = (hours - h) * 60d;
        int min = (int) m;
        double s = (m - min) * 60d;
        return String.format(Locale.ROOT, "%02dh%02dm%05.2fs", h, min, s);
    }

    /**
     * Formats a declination in degrees as sexagesimal degrees.
     *
     * @param decDeg The declination, in degrees.
     * @return The formatted declination, e.g. {@code +50°00'48.70"}.
     */
    public static String formatDec(double decDeg) {
        char sign = decDeg < 0 ? '-' : '+';
        double a = Math.abs(decDeg);
        int d = (int) a;
        double m = (a - d) * 60d;
        int min = (int) m;
        double s = (m - min) * 60d;
        return String.format(Locale.ROOT, "%c%02d°%02d'%05.2f\"", sign, d, min, s);
    }

    /**
     * Parses a sexagesimal string with unit markers, using them to tell the right ascension and the
     * declination apart.
     */
    private static Result parseWithMarkers(String s) {
        final int hIdx = indexOfAny(s, "hH", 0);
        if (hIdx < 0) {
            return null;
        }
        final int dIdx = indexOfAny(s, "dD°", hIdx + 1);
        if (dIdx < 0) {
            return null;
        }

        // Walk back from the degree marker to the start of the declination, i.e. past the number and its sign.
        int i = dIdx - 1;
        while (i >= 0 && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) {
            i--;
        }
        if (i >= 0 && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
            i--;
        }
        while (i >= 0 && (Character.isWhitespace(s.charAt(i)) || s.charAt(i) == ',' || s.charAt(i) == ';')) {
            i--;
        }
        final int decStart = i + 1;

        return validate(parseGroup(s.substring(0, decStart)) * 15d, parseGroup(s.substring(decStart)));
    }

    /**
     * Parses a group of one to three numbers, separated by unit markers or colons, into a decimal
     * value in the group's base unit (hours for right ascensions, degrees for declinations).
     */
    private static double parseGroup(String text) {
        final String s = text.trim();
        if (s.isEmpty()) {
            return Double.NaN;
        }
        double magnitude = 0;
        double div = 1;
        int n = 0;
        boolean negative = false;
        for (String part : GROUP_SPLIT.split(s)) {
            // Leading separators produce empty fields.
            if (part.isEmpty()) {
                continue;
            }
            if (part.equals("+") || part.equals("-")) {
                return Double.NaN;
            }
            final double v;
            try {
                v = Double.parseDouble(part);
            } catch (NumberFormatException e) {
                return Double.NaN;
            }
            if (n == 0) {
                // The sign of the leading field applies to the whole group: -50°00'48.7" is -50.0135°.
                negative = v < 0;
                magnitude += Math.abs(v);
            } else {
                // Minutes and seconds must be in [0, 60).
                if (v < 0 || v >= 60) {
                    return Double.NaN;
                }
                magnitude += v / div;
            }
            div *= 60;
            if (++n > 3) {
                return Double.NaN;
            }
        }
        if (n == 0) {
            return Double.NaN;
        }
        return negative ? -magnitude : magnitude;
    }

    /** Validates the given coordinates and normalises the right ascension. **/
    private static Result validate(double raDeg, double decDeg) {
        if (!Double.isFinite(raDeg) || !Double.isFinite(decDeg)) {
            return null;
        }
        if (raDeg < 0d || raDeg > 360d || decDeg < -90d || decDeg > 90d) {
            return null;
        }
        return new Result(raDeg % 360d, decDeg);
    }

    private static double toDouble(String s) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static int indexOfAny(String s, String chars, int from) {
        for (int i = from; i < s.length(); i++) {
            if (chars.indexOf(s.charAt(i)) >= 0) {
                return i;
            }
        }
        return -1;
    }
}
