/*
 * Copyright (c) 2023-2024 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.render.postprocess.effects;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.GLFrameBuffer;
import gaiasky.GaiaSky;
import gaiasky.render.postprocess.ExposureMeter;
import gaiasky.render.postprocess.PostProcessorEffect;
import gaiasky.render.postprocess.filters.LevelsFilter;
import gaiasky.render.postprocess.filters.LumaFilter;
import gaiasky.render.util.GaiaSkyFrameBuffer;
import gaiasky.util.Logger;
import gaiasky.util.Logger.Log;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL30;

import java.nio.FloatBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Levels extends PostProcessorEffect {
    private static final Log logger = Logger.getLogger(Levels.class);
    /** Side of the buffer the luma pass renders to, in samples. **/
    private static final int LUMA_SIZE = 200;
    /** Number of channels of a sample in the luma buffer. **/
    private static final int LUMA_CHANNELS = 3;
    /** Number of frames between two measurements of the luma. **/
    private static final int LUMA_INTERVAL_FRAMES = 4;

    private final LumaFilter lumaFilter;
    private final FrameBuffer lumaBuffer;
    /**
     * Is the max/avg process running?
     **/
    private final AtomicBoolean processRunning;
    private final FloatBuffer pixels = BufferUtils.createFloatBuffer(LUMA_SIZE * LUMA_SIZE * LUMA_CHANNELS);
    private final LevelsFilter levels;
    /** Measures the scene and works out the exposure. **/
    private final ExposureMeter meter;
    /** Time elapsed since the last measurement, in seconds. **/
    private double lumaDt = 0;
    private long lastFrame;

    /**
     * Creates the effect
     */
    public Levels() {
        levels = new LevelsFilter();
        lumaFilter = new LumaFilter();

        // The tunables of the automatic exposure live in the settings and only there.
        var toneMapping = GaiaSky.settings().postprocess.toneMapping;
        meter = new ExposureMeter(toneMapping.autoKey, toneMapping.autoStops, toneMapping.autoAdaptUp, toneMapping.autoAdaptDown);

        processRunning = new AtomicBoolean(false);
        lastFrame = -LUMA_INTERVAL_FRAMES;

        GLFrameBuffer.FrameBufferBuilder builder = new GLFrameBuffer.FrameBufferBuilder(LUMA_SIZE, LUMA_SIZE);
        // The buffer holds a measurement, not a color, so it must stay linear even when the chain is sRGB.
        builder.addColorTextureAttachment(GL30.GL_RGB16F, GL30.GL_RGB, GL30.GL_FLOAT);
        lumaBuffer = new GaiaSkyFrameBuffer(builder, 0);
        lumaBuffer.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);

        lumaFilter.setImageSize(LUMA_SIZE, LUMA_SIZE);
        lumaFilter.setTexelSize(1f / LUMA_SIZE, 1f / LUMA_SIZE);

        disposables.addAll(lumaFilter, levels, lumaBuffer);
    }

    public LumaFilter getLuma() {
        return lumaFilter;
    }

    public FrameBuffer getLumaBuffer() {
        return lumaBuffer;
    }

    /** The meter, for display and debugging. **/
    public ExposureMeter getExposureMeter() {
        return meter;
    }

    /** Luminance the mean of the scene is mapped to by the automatic exposure. **/
    public void setAutoExposureKey(float key) {
        meter.setKey(key);
    }

    /** Range of the automatic exposure either way, in stops. **/
    public void setAutoExposureStops(float stops) {
        meter.setStops(stops);
    }

    /** Time constant of the automatic exposure when the scene gets brighter, in seconds. **/
    public void setAutoExposureAdaptUp(float tauUp) {
        meter.setTauUp(tauUp);
    }

    /** Time constant of the automatic exposure when the scene gets darker, in seconds. **/
    public void setAutoExposureAdaptDown(float tauDown) {
        meter.setTauDown(tauDown);
    }

    /**
     * Set the brightness
     *
     * @param value The brightness value in [-1..1]
     */
    public void setBrightness(float value) {
        levels.setBrightness(value);
    }

    /**
     * Set the saturation
     *
     * @param value The saturation value in [0..2]
     */
    public void setSaturation(float value) {
        levels.setSaturation(value);
    }

    /**
     * Set the hue
     *
     * @param value The hue value in [0..2]
     */
    public void setHue(float value) {
        levels.setHue(value);
    }

    /**
     * Set the contrast
     *
     * @param value The contrast value in [0..2]
     */
    public void setContrast(float value) {
        levels.setContrast(value);
    }

    /**
     * Sets the gamma correction value
     *
     * @param value The gamma value in [0..3]
     */
    public void setGamma(float value) {
        levels.setGamma(value);
    }

    /**
     * Sets the exposure tone mapping value
     *
     * @param value The exposure value in [0..n]
     */
    public void setExposure(float value) {
        levels.setExposure(value);
    }

    public void enableToneMappingExposure() {
        levels.enableToneMappingExposure();
    }

    public void enableToneMappingAuto() {
        levels.enableToneMappingAuto();
    }

    public void enableToneMappingACES() {
        levels.enableToneMappingACES();
    }

    public void enableToneMappingUncharted() {
        levels.enableToneMappingUncharted();
    }

    public void enableToneMappingFilmic() {
        levels.enableToneMappingFilmic();
    }

    public void disableToneMapping() {
        levels.disableToneMapping();
    }

    @Override
    public void rebind() {
        levels.rebind();
    }

    @Override
    public void render(FrameBuffer src, FrameBuffer dest, GaiaSkyFrameBuffer full, GaiaSkyFrameBuffer half) {
        restoreViewport(dest);

        if (levels.isToneMappingAuto()) {
            // Measurements are taken every few frames, so the time that has to be fed to the adaptation
            // is the time elapsed since the previous one, not the time of a single frame.
            lumaDt += Gdx.graphics.getDeltaTime();
            // Compute luminance texture and use it to work out the exposure
            computeLumaValuesCPU(src);
        }
        // Actual levels
        levels.setInput(src).setOutput(dest).render();
    }

    private void computeLumaValuesCPU(FrameBuffer src) {
        // Launch process every 4th frame
        if (processRunning.get() || GaiaSky.instance.frames - lastFrame < LUMA_INTERVAL_FRAMES) {
            return;
        }
        processRunning.set(true);
        lastFrame = GaiaSky.instance.frames;
        final float dt = (float) lumaDt;
        lumaDt = 0;

        try {
            // Render as is
            lumaFilter.enableProgramLuma();
            lumaFilter.setInput(src).setOutput(lumaBuffer).render();
            lumaBuffer.getColorBufferTexture().bind();
            // Get the luma values and compute the statistics in the CPU
            pixels.clear();
            GL30.glGetTexImage(lumaBuffer.getColorBufferTexture().glTarget, 0, GL30.GL_RGB, GL30.GL_FLOAT, pixels);
        } catch (Exception e) {
            logger.error(e, "Error reading back the luma buffer");
            processRunning.set(false);
            return;
        }

        // Launch asynchronously.
        GaiaSky.instance.getExecutorService().execute(() -> {
            try {
                if (meter.measure(pixels, LUMA_CHANNELS) && meter.update(dt)) {
                    // The flag is cleared before posting, so a lost post delays the exposure by one
                    // measurement instead of freezing the effect for good.
                    processRunning.set(false);
                    final float exposure = meter.exposure();
                    final float whiteLuma = meter.whiteLuma();
                    GaiaSky.postRunnable(() -> levels.setAutoExposure(exposure, whiteLuma));
                } else {
                    processRunning.set(false);
                }
            } catch (Exception e) {
                logger.error(e, "Error computing the exposure");
                processRunning.set(false);
            }
        });
    }

}
