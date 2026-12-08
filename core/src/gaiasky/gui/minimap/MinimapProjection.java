/*
 * Copyright (c) 2023-2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.gui.minimap;

/**
 * Converts between the internal units of the minimap scales and their framebuffer pixels.
 * These functions depend on nothing but numbers, so they can be used (and tested) without any graphics context.
 */
public final class MinimapProjection {

    private MinimapProjection() {
    }

    /**
     * Converts a value in internal units into a framebuffer pixel coordinate, with the center of the
     * map at the given half extent.
     *
     * @param units    The value, in internal units.
     * @param halfSide Half the size of the target axis, in pixels.
     * @param extentUp The extent of the map, in internal units.
     *
     * @return The pixel coordinate, measured from the left/top edge of the framebuffer.
     */
    public static double unitsToPx(double units, double halfSide, double extentUp) {
        return units / extentUp * halfSide + halfSide;
    }

    /**
     * Converts a framebuffer pixel coordinate (measured from the left/top edge of the framebuffer) into
     * internal units. This is the inverse of {@link #unitsToPx(double, double, double)}.
     *
     * @param px       The pixel coordinate.
     * @param halfSide Half the size of the axis, in pixels.
     * @param extentUp The extent of the map, in internal units.
     *
     * @return The value, in internal units.
     */
    public static double pxToUnits(double px, double halfSide, double extentUp) {
        return (px - halfSide) / halfSide * extentUp;
    }
}
