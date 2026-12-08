/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.gui.minimap;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import gaiasky.util.Constants;
import gaiasky.util.coord.Coordinates;
import gaiasky.util.math.Matrix4D;
import gaiasky.util.math.Vector3D;
import org.junit.Assert;
import org.junit.Test;

/**
 * Tests the inverse projection of the minimap scales: that clicking on the pixel where a position is
 * drawn returns that position, that clicks outside the map are clamped to its extent and that the
 * offset of the galactocentric Milky Way scale is undone properly.
 */
public class MinimapScreenToWorldTest {
    private static final int SIDE = 280;
    private static final int SIDE_SHORT = 140;

    /**
     * A scale with no rendering, used to set the geometry and the rotation of each real scale.
     */
    private static class TestScale extends AbstractMinimapScale {
        TestScale(double to, double from, double extentUp, double extentDown, Matrix4D trans) {
            super();
            initialize(to, from, extentUp, extentDown, SIDE, SIDE_SHORT);
            this.trans = trans;
        }

        @Override
        protected void updateLocal() {
        }

        @Override
        public void renderSideProjection(FrameBuffer fb) {
        }

        @Override
        public void renderTopProjection(FrameBuffer fb) {
        }

        @Override
        public String getName() {
            return "test";
        }

        @Override
        public void initialize(OrthographicCamera ortho, SpriteBatch sb, ShapeRenderer sr, BitmapFont font, int side, int sideshort) {
        }
    }

    /** All the frames used by the real scales, with their extents. **/
    private static TestScale[] scales() {
        return new TestScale[]{
                new TestScale(Constants.AU_TO_U, Constants.U_TO_AU, 2.2, -1, Coordinates.eqToEcl()),
                new TestScale(Constants.AU_TO_U, Constants.U_TO_AU, 50, 2.2, Coordinates.eqToEcl()),
                new TestScale(Constants.AU_TO_U, Constants.U_TO_AU, 1000, 50, new Matrix4D()),
                new TestScale(Constants.AU_TO_U, Constants.U_TO_AU, 100000, 1000, new Matrix4D()),
                new TestScale(Constants.PC_TO_U, Constants.U_TO_PC, 500, 1000, Coordinates.eqToGal()),
                new TestScale(Constants.PC_TO_U, Constants.U_TO_PC, 16000, 1000, Coordinates.eqToGal()),
                new TestScale(Constants.PC_TO_U, Constants.U_TO_PC, 5E6, 16000, Coordinates.eqToGal()),
                new TestScale(Constants.PC_TO_U, Constants.U_TO_PC, 25E6, 5E6, Coordinates.eqToGal()),
                new TestScale(Constants.PC_TO_U, Constants.U_TO_PC, 20E8, 25E6, Coordinates.eqToGal())
        };
    }

    private static double tolerance(AbstractMinimapScale s) {
        // Two pixels of slack, plus the rounding of the integer pixel coordinates.
        return 2.5 * s.extentUp / s.from / Math.min(s.side2, s.sideshort2) + 1e-9 * s.extentUp / s.from;
    }

    @Test
    public void roundTripAllScales() {
        // Positions at different fractions of the map, in the equatorial frame of the scene.
        double[][] fractions = {{0, 0}, {0.5, 0}, {0, -0.5}, {0.3, 0.4}, {-0.2, -0.7}, {0.6, -0.6}};
        for (TestScale s : scales()) {
            double tol = tolerance(s);
            for (double[] f : fractions) {
                // Build the position in the rotated frame, then take it to the world frame.
                Vector3D rotated = new Vector3D(f[0] * s.extentUp / s.from, f[1] * s.extentUp / s.from, 0.1 * s.extentUp / s.from);
                Vector3D world = rotated.mul(new Matrix4D().set(s.trans).inv());

                float[] px = s.position(world, new float[4]);

                // Side projection uses x (z) and y.
                Vector3D side = s.screenToWorld(px[0], px[1], false, world, new Vector3D());
                Assert.assertEquals("side x, scale " + s.extentUp, world.x, side.x, tol);
                Assert.assertEquals("side y, scale " + s.extentUp, world.y, side.y, tol);
                Assert.assertEquals("side z, scale " + s.extentUp, world.z, side.z, tol);

                // Top projection uses z (y) and x.
                Vector3D top = s.screenToWorld(px[2], px[3], true, world, new Vector3D());
                Assert.assertEquals("top x, scale " + s.extentUp, world.x, top.x, tol);
                Assert.assertEquals("top y, scale " + s.extentUp, world.y, top.y, tol);
                Assert.assertEquals("top z, scale " + s.extentUp, world.z, top.z, tol);
            }
        }
    }

    @Test
    public void clicksOutsideTheMapAreClamped() {
        TestScale s = scales()[0];
        Vector3D current = new Vector3D();
        // Corners are at sqrt(2) times the extent if not clamped.
        for (float[] corner : new float[][]{{0, 0}, {SIDE, 0}, {0, SIDE}, {SIDE, SIDE}}) {
            Vector3D p = s.screenToWorld(corner[0], corner[1], true, current, new Vector3D());
            double r = Math.sqrt(p.x * p.x + p.y * p.y + p.z * p.z);
            Assert.assertEquals("corner " + corner[0] + "," + corner[1], s.extentUp / s.from, r, 1e-6 * s.extentUp / s.from);
        }
        // The center of the map is the position of the current camera.
        Vector3D center = s.screenToWorld(SIDE / 2d, SIDE / 2d, true, current, new Vector3D());
        Assert.assertEquals(0, center.len(), 1e-9);
    }

    @Test
    public void milkyWayOffsetIsUndone() {
        MilkyWayMinimapScale mw = new MilkyWayMinimapScale();
        mw.initialize(Constants.PC_TO_U, Constants.U_TO_PC, 16000, 100000 * Constants.AU_TO_U * Constants.U_TO_PC, SIDE, SIDE_SHORT);
        mw.trans = Coordinates.eqToGal();

        // The center of the top projection is the galactic center, 8 kpc from the Sun.
        Vector3D gc = mw.screenToWorld(SIDE / 2d, SIDE / 2d, true, new Vector3D(), new Vector3D());
        Assert.assertEquals(8000 * Constants.PC_TO_U, gc.len(), 1e-6 * 8000 * Constants.PC_TO_U);

        // The pixel where the Sun is drawn must go back to the origin.
        float[] sun = {0, 0, 0, 0};
        mw.position(new Vector3D(), sun);
        Vector3D back = mw.screenToWorld(sun[2], sun[3], true, new Vector3D(), new Vector3D());
        Assert.assertEquals(0, back.len(), tolerance(mw));

        // And the round trip holds for any other position too.
        Vector3D pos = new Vector3D(1000 * Constants.PC_TO_U, -2000 * Constants.PC_TO_U, 3000 * Constants.PC_TO_U);
        float[] px = mw.position(pos, new float[4]);
        Vector3D round = mw.screenToWorld(px[0], px[1], false, pos, new Vector3D());
        Assert.assertEquals(pos.x, round.x, tolerance(mw));
        Assert.assertEquals(pos.y, round.y, tolerance(mw));
        Assert.assertEquals(pos.z, round.z, tolerance(mw));
    }
}
