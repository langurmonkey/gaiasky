/*
 * Copyright (c) 2023-2024 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.gui.api;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import gaiasky.util.math.Vector3D;

public interface IMinimapScale {
    boolean isActive(Vector3D campos, double distanceFromSun);

    void update();

    /**
     * Converts a point of the minimap framebuffer into a world position. This is the inverse of the
     * projection used to draw the map, so clicking on a given spot travels to the position drawn there.
     *
     * @param px         The x coordinate, in framebuffer pixels from the left edge.
     * @param py         The y coordinate, in framebuffer pixels from the top edge.
     * @param topView    Whether the point belongs to the top projection (true) or the side projection (false).
     * @param currentPos The current camera position, in internal units. Used for the coordinate that the
     *                   projection does not contain, so the result stays on the current plane.
     * @param out        The out vector, in internal units. Must not be one of the internal aux vectors.
     *
     * @return The world position, in internal units.
     */
    Vector3D screenToWorld(double px, double py, boolean topView, Vector3D currentPos, Vector3D out);

    void initialize(OrthographicCamera ortho, SpriteBatch sb, ShapeRenderer sr, BitmapFont font, int side, int sideshort);

    void renderSideProjection(FrameBuffer fb);

    void renderTopProjection(FrameBuffer fb);

    String getName();

    void dispose();
}
