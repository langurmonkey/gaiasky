/*
 * Copyright (c) 2023-2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.render.postprocess.filters;

import com.badlogic.gdx.graphics.Texture;
import gaiasky.GaiaSky;
import gaiasky.render.util.ShaderLoader;

/**
 * Marches the light masks towards their lights and adds the result to the frame, which turns the
 * partially occluded masks into shafts. Each light is marched along its own direction, so the
 * contributes add up as independent scattering does.
 *
 * @see gaiasky.render.postprocess.effects.LightShafts
 */
public final class LightShaftsFilter extends Filter<LightShaftsFilter> {
    private final float[] lightPositions = new float[LightShaftsMaskFilter.MAX_LIGHTS * 2];
    private final float[] lightColors = new float[LightShaftsMaskFilter.MAX_LIGHTS * 3];
    private final float[] lightWeights = new float[LightShaftsMaskFilter.MAX_LIGHTS];
    private Texture maskTexture;
    private int nLights;
    private float strength = 1f;
    private float density = 1f;
    private float decay = 0.97f;
    private int samples = 32;

    public LightShaftsFilter() {
        super(ShaderLoader.fromFile("screenspace", "lightshafts"));
        rebind();
    }

    /** Sets the mask built by the first pass. */
    public void setMaskTexture(Texture tex) {
        this.maskTexture = tex;
        setParam(Param.Texture1, u_texture1);
    }

    /**
     * Sets the lights of the frame: position on screen in [0,1], color, and weight of each one of
     * them, in the order of the channels of the mask.
     */
    public void setLights(int nLights, float[] positions, float[] colors, float[] weights) {
        this.nLights = Math.min(Math.max(nLights, 0), LightShaftsMaskFilter.MAX_LIGHTS);
        System.arraycopy(positions, 0, lightPositions, 0, this.nLights * 2);
        System.arraycopy(colors, 0, lightColors, 0, this.nLights * 3);
        System.arraycopy(weights, 0, lightWeights, 0, this.nLights);
        setParam(Param.NLights, this.nLights);
        if (this.nLights > 0) {
            setParamv(Param.LightPositions, lightPositions, 0, this.nLights * 2);
            setParamv(Param.LightColors, lightColors, 0, this.nLights * 3);
            setParamv(Param.LightWeights, lightWeights, 0, this.nLights);
        }
    }

    /** Sets the strength of the effect. At or below zero the frame is copied through. */
    public void setStrength(float strength) {
        this.strength = strength;
        setParam(Param.Strength, strength);
    }

    public float getStrength() {
        return strength;
    }

    /** Sets the number of samples along each ray. */
    public void setSamples(int samples) {
        this.samples = Math.max(4, samples);
        setParam(Param.Samples, this.samples);
    }

    /** Sets the fraction of the ray to the light that is marched, in [0,1]. */
    public void setDensity(float density) {
        this.density = density;
        setParam(Param.Density, density);
    }

    /** Sets the attenuation of a sample against the previous one. */
    public void setDecay(float decay) {
        this.decay = decay;
        setParam(Param.Decay, decay);
    }

    @Override
    public void rebind() {
        setParams(Param.Texture0, u_texture0);
        setParams(Param.Texture1, u_texture1);
        setParams(Param.NLights, nLights);
        if (nLights > 0) {
            setParamsv(Param.LightPositions, lightPositions, 0, nLights * 2);
            setParamsv(Param.LightColors, lightColors, 0, nLights * 3);
            setParamsv(Param.LightWeights, lightWeights, 0, nLights);
        }
        setParams(Param.Strength, strength);
        setParams(Param.Density, density);
        setParams(Param.Decay, decay);
        setParams(Param.Samples, samples);
        endParams();
    }

    @Override
    protected void onBeforeRender() {
        if (maskTexture != null) {
            maskTexture.bind(u_texture1);
        }
        inputTexture.bind(u_texture0);
        // Animates the dithering that hides the banding of the accumulation.
        setParam(Param.Time, (float) GaiaSky.instance.getT());
    }

    public enum Param implements Parameter {
        // @formatter:off
        Texture0("u_texture0", 0),
        Texture1("u_texture1", 0),
        NLights("u_nLights", 0),
        LightPositions("u_lightPositions", 2),
        LightColors("u_lightColors", 3),
        LightWeights("u_lightWeights", 1),
        Strength("u_strength", 0),
        Density("u_density", 0),
        Decay("u_decay", 0),
        Samples("u_samples", 0),
        Time("u_time", 0);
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
