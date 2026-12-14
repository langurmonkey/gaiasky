/*
 * Copyright (c) 2023-2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.render.postprocess.filters;

import com.badlogic.gdx.math.Vector2;
import gaiasky.render.util.ShaderLoader;

/**
 * Builds the light mask of the frame for the light shafts effect: the lit halo around each light,
 * dropped where other geometry stands in front of it. Each light gets one of the RGB channels.
 *
 * @see gaiasky.render.postprocess.effects.LightShafts
 */
public final class LightShaftsMaskFilter extends Filter<LightShaftsMaskFilter> {
    /** Lights per pass. They are packed in the RGB channels of the mask, one each. */
    public static final int MAX_LIGHTS = 3;

    private final float[] lightPositions = new float[MAX_LIGHTS * 2];
    private final float[] lightDepths = new float[MAX_LIGHTS];
    private final Vector2 zFarK = new Vector2();
    private int nLights;
    private float lightRadius = 0.06f;

    public LightShaftsMaskFilter() {
        super(ShaderLoader.fromFile("screenspace", "lightshaftsmask"));
        rebind();
    }

    /**
     * Sets the lights of the frame: position on screen in [0,1], distance along the view direction,
     * and the radius of the lit halo, in uv, which is shared by all of them.
     */
    public void setLights(int nLights, float[] positions, float[] depths, float radius) {
        this.nLights = Math.min(Math.max(nLights, 0), MAX_LIGHTS);
        this.lightRadius = radius;
        System.arraycopy(positions, 0, lightPositions, 0, this.nLights * 2);
        System.arraycopy(depths, 0, lightDepths, 0, this.nLights);
        setParam(Param.NLights, this.nLights);
        setParam(Param.LightRadius, radius);
        if (this.nLights > 0) {
            setParamv(Param.LightPositions, lightPositions, 0, this.nLights * 2);
            setParamv(Param.LightDepths, lightDepths, 0, this.nLights);
        }
    }

    /** Sets the z-far and K of the logarithmic depth buffer. */
    public void setZFarK(float zfar, float k) {
        this.zFarK.set(zfar, k);
        setParam(Param.ZFarK, this.zFarK);
    }

    @Override
    public void rebind() {
        setParams(Param.Texture0, u_texture0);
        setParams(Param.NLights, nLights);
        if (nLights > 0) {
            setParamsv(Param.LightPositions, lightPositions, 0, nLights * 2);
            setParamsv(Param.LightDepths, lightDepths, 0, nLights);
        }
        setParams(Param.LightRadius, lightRadius);
        setParams(Param.ZFarK, zFarK);
        endParams();
    }

    @Override
    protected void onBeforeRender() {
        if (inputTexture != null) {
            inputTexture.bind(u_texture0);
        }
    }

    public enum Param implements Parameter {
        // @formatter:off
        Texture0("u_texture0", 0),
        NLights("u_nLights", 0),
        LightPositions("u_lightPositions", 2),
        LightDepths("u_lightDepths", 1),
        LightRadius("u_lightRadius", 0),
        ZFarK("u_zFarK", 2);
        // @formatter:on

        private final String mnemonic;
        private final int elementSize;

        Param(String mnemonic, int arrayElementSize) {
            this.mnemonic = mnemonic;
            this.elementSize = arrayElementSize;
        }

        @Override
        public String mnemonic() {
            return this.mnemonic;
        }

        @Override
        public int arrayElementSize() {
            return this.elementSize;
        }
    }
}
