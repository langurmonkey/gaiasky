/*
 * Copyright (c) 2023-2024 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.render.postprocess.filters;

import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import gaiasky.render.util.ShaderLoader;

public final class LevelsFilter extends Filter<LevelsFilter> {
    private final ShaderProgram programRegular;
    private final ShaderProgram programToneMappingExposure;
    private final ShaderProgram programToneMappingAuto;
    private final ShaderProgram programToneMappingACES;
    private final ShaderProgram programToneMappingUncharted;
    private final ShaderProgram programToneMappingFilmic;
    private float brightness;
    private float contrast = 1.0f;
    private float saturation = 1.0f;
    private float hue = 1.0f;
    private float gamma = 1.0f;
    private float exposure = 1.0f;
    /** Luminance of the whitest part of the scene, for the automatic exposure. **/
    private float whiteLuma = 1.0f;

    public LevelsFilter() {
        super(ShaderLoader.fromFile("screenspace", "levels"));
        programRegular = program;
        programToneMappingExposure = ShaderLoader.fromFile("screenspace", "levels", "#define toneMappingExposure");
        programToneMappingAuto = ShaderLoader.fromFile("screenspace", "levels", "#define toneMappingAuto");
        programToneMappingACES = ShaderLoader.fromFile("screenspace", "levels", "#define toneMappingACES");
        programToneMappingUncharted = ShaderLoader.fromFile("screenspace", "levels", "#define toneMappingUncharted");
        programToneMappingFilmic = ShaderLoader.fromFile("screenspace", "levels", "#define toneMappingFilmic");
        rebind();
    }

    /**
     * Sets the contrast level
     *
     * @param contrast The contrast value in [0..2]
     */
    public void setContrast(float contrast) {
        this.contrast = contrast;
        setParam(Param.Contrast, this.contrast);
    }

    /**
     * Sets the brightness level
     *
     * @param brightness The brightness value in [-1..1]
     */
    public void setBrightness(float brightness) {
        this.brightness = brightness;
        setParam(Param.Brightness, this.brightness);
    }

    /**
     * Sets the saturation
     *
     * @param saturation The saturation level in [0..2]
     */
    public void setSaturation(float saturation) {
        this.saturation = saturation;
        setParam(Param.Saturation, this.saturation);
    }

    /**
     * Sets the hue
     *
     * @param hue The hue level in [0..2]
     */
    public void setHue(float hue) {
        this.hue = hue;
        setParam(Param.Hue, this.hue);
    }

    /**
     * Sets the gamma correction value
     *
     * @param gamma Gamma value in [0..3]
     */
    public void setGamma(float gamma) {
        this.gamma = gamma;
        setParam(Param.Gamma, this.gamma);
    }

    /**
     * Sets the exposure tone mapping value
     *
     * @param exposure Exposure value in [0..n]
     */
    public void setExposure(float exposure) {
        this.exposure = exposure;
        setParam(Param.Exposure, this.exposure);
    }

    /**
     * Sets the values of the automatic exposure.
     *
     * @param exposure  Gain that maps the mean luminance of the scene onto the key.
     * @param whiteLuma Luminance of the whitest part of the scene, in scene units.
     */
    public void setAutoExposure(float exposure,
                                float whiteLuma) {
        this.exposure = exposure;
        this.whiteLuma = whiteLuma;
        setParam(Param.Exposure, this.exposure);
        setParam(Param.WhiteLuma, this.whiteLuma);
    }

    public void enableToneMappingExposure() {
        this.program = programToneMappingExposure;
        rebind();
    }

    public void enableToneMappingAuto() {
        this.program = programToneMappingAuto;
        rebind();
    }

    public void enableToneMappingACES() {
        this.program = programToneMappingACES;
        rebind();
    }

    public void enableToneMappingUncharted() {
        this.program = programToneMappingUncharted;
        rebind();
    }

    public void enableToneMappingFilmic() {
        this.program = programToneMappingFilmic;
        rebind();
    }

    public boolean isToneMappingAuto() {
        return this.program == programToneMappingAuto;
    }

    public void disableToneMapping() {
        this.program = programRegular;
        rebind();
    }

    @Override
    public void rebind() {
        // reimplement super to batch every parameter
        setParams(Param.Texture, u_texture0);
        setParams(Param.Brightness, brightness);
        setParams(Param.Contrast, contrast);
        setParams(Param.Saturation, saturation);
        setParams(Param.Hue, hue);
        setParams(Param.Gamma, gamma);
        if (programToneMappingExposure != null && program == programToneMappingExposure) {
            setParams(Param.Exposure, exposure);
        }
        if (programToneMappingAuto != null && program == programToneMappingAuto) {
            setParams(Param.Exposure, exposure);
            setParams(Param.WhiteLuma, whiteLuma);
        }
        endParams();
    }

    @Override
    protected void onBeforeRender() {
        inputTexture.bind(u_texture0);
    }

    public enum Param implements Parameter {
        // @formatter:off
        Texture("u_texture0", 0),
        Brightness("u_brightness", 0),
        Contrast("u_contrast", 0),
        Saturation("u_saturation", 0),
        Hue("u_hue", 0),
        Exposure("u_exposure", 0),
        WhiteLuma("u_whiteLuma", 0),
        Gamma("u_gamma", 0);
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
