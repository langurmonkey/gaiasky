/*
 * Copyright (c) 2023 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.render.process;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import gaiasky.GaiaSky;
import gaiasky.event.Event;
import gaiasky.event.EventManager;
import gaiasky.event.IObserver;
import gaiasky.render.api.IPostProcessor.PostProcessBean;
import gaiasky.render.api.IRenderMode;
import gaiasky.render.api.ISceneRenderer;
import gaiasky.render.postprocess.effects.CubmeapProjectionEffect;
import gaiasky.render.postprocess.effects.CubmeapProjectionEffect.CubemapProjection;
import gaiasky.render.postprocess.effects.WarpingMesh;
import gaiasky.render.postprocess.filters.CopyFilter;
import gaiasky.scene.camera.ICamera;
import gaiasky.util.Logger;
import gaiasky.util.Logger.Log;
import gaiasky.render.gdx.loader.WarpMeshReader;
import gaiasky.util.i18n.I18n;
import gaiasky.util.screenshot.ImageRenderer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Set;

/**
 * Projects a cubemap using a specific projection algorithm.
 */
public class RenderModeCubemapProjections extends RenderModeCubemap implements IRenderMode, IObserver {
    private static final Log logger = Logger.getLogger(RenderModeCubemapProjections.class);
    /** Extra tag of the projection output buffers, clear of the cubemap side tags (0-5). */
    private static final int OUTPUT_EXTRA = 6;

    private final CubmeapProjectionEffect cubemapProjection;
    private WarpingMesh geometryWarp;
    private final CopyFilter copyFilter;
    private int outputW = -1, outputH = -1;

    public RenderModeCubemapProjections() {
        super();

        // Geometry warp, if needed.
        var cubemapSettings = GaiaSky.settings().program.modeCubemap;
        initializeGeometryWarp(cubemapSettings.planetarium.sphericalMirrorWarp);

        // Cubemap projection.
        cubemapProjection = new CubmeapProjectionEffect(0, 0);
        setPlanetariumAngle(GaiaSky.settings().program.modeCubemap.planetarium.angle);
        setPlanetariumAperture(GaiaSky.settings().program.modeCubemap.planetarium.aperture);
        setProjection(GaiaSky.settings().program.modeCubemap.projection);
        setCelestialSphereIndexOfRefraction(GaiaSky.settings().program.modeCubemap.celestialSphereIndexOfRefraction);
        copyFilter = new CopyFilter();

        EventManager.instance.subscribe(this, Event.CUBEMAP_PROJECTION_CMD, Event.PLANETARIUM_PROJECTION_CMD,
                Event.CUBEMAP_CMD, Event.PLANETARIUM_APERTURE_CMD, Event.PLANETARIUM_ANGLE_CMD, Event.INDEXOFREFRACTION_CMD,
                Event.PLANETARIUM_GEOMETRYWARP_FILE_CMD, Event.SCREENSHOT_CUBEMAP_CMD);
    }

    private void setProjection(CubemapProjection projection) {
        if (cubemapProjection != null) {
            cubemapProjection.setProjection(projection);
        }
        if (projection.isPlanetarium()) {// In planetarium mode we only render back iff aperture > 180
            xPosFlag = true;
            xNegFlag = true;
            yPosFlag = true;
            yNegFlag = true;
            zPosFlag = true;
            assert cubemapProjection != null;
            zNegFlag = cubemapProjection.getPlanetariumAperture() > 180f;
            setPlanetariumAngle(GaiaSky.settings().program.modeCubemap.planetarium.angle);
        } else {// In 360 mode we always need all sides
            xPosFlag = true;
            xNegFlag = true;
            yPosFlag = true;
            yNegFlag = true;
            zPosFlag = true;
            zNegFlag = true;
            setPlanetariumAngle(0);
        }
    }

    private void setPlanetariumAngle(float planetariumAngle) {
        // We do not use the planetarium angle in the effect because
        // we optimize the rendering of the cubemap sides when
        // using planetarium mode and the aperture is <= 180 by
        // skipping the -Z direction (back). We manipulate
        // the cameras before rendering instead.

        //cubemapEffect.setPlanetariumAngle(planetariumAngle);
        this.angleFromZenith = planetariumAngle;
    }

    private void setPlanetariumAperture(float planetariumAperture) {
        cubemapProjection.setPlanetariumAperture(planetariumAperture);
    }

    private void setCelestialSphereIndexOfRefraction(float ior) {
        cubemapProjection.setCelestialSphereIndexOfRefraction(ior);
    }

    @Override
    public void render(ISceneRenderer sgr, ICamera camera, double t, int rw, int rh, int tw, int th, FrameBuffer fb, PostProcessBean ppb) {
        // Projects the cubemap.
        super.renderCubemapSides(sgr, camera, t, rw, rh, ppb);

        if (rw != outputW || rh != outputH) {
            // Output size changed: drop the projection buffers of the previous size.
            disposeOutputBuffers();
            outputW = rw;
            outputH = rh;
        }

        if (cubemapProjection.getProjection().isSphericalMirror() && geometryWarp != null) {
            // Spherical mirror, we need two buffers.
            FrameBuffer middleBuffer = getFrameBuffer(rw, rh, OUTPUT_EXTRA + 1);
            resultBuffer = fb == null ? getFrameBuffer(rw, rh, OUTPUT_EXTRA) : fb;
            // Project cubemap.
            cubemapProjection.setViewportSize(tw, th);
            cubemapProjection.setSides(xPosFb, xNegFb, yPosFb, yNegFb, zPosFb, zNegFb);
            cubemapProjection.render(null, middleBuffer, null, null);
            // Geometry warp.
            geometryWarp.setViewportSize(tw, th);
            geometryWarp.render(middleBuffer, resultBuffer, null, null);
        } else {
            // Render only cubemap projection.
            resultBuffer = fb == null ? getFrameBuffer(rw, rh, OUTPUT_EXTRA) : fb;
            cubemapProjection.setViewportSize(tw, th);
            cubemapProjection.setSides(xPosFb, xNegFb, yPosFb, yNegFb, zPosFb, zNegFb);
            cubemapProjection.render(null, resultBuffer, null, null);
        }

        // To screen
        if (fb == null)
            copyFilter.setInput(resultBuffer).setOutput(null).render();

        // Post render actions
        super.postRender(fb);
    }

    @Override
    public void resize(int rw, int rh, int tw, int th) {
        if (geometryWarp != null) {
            geometryWarp.setViewportSize(rw, rh);
        }
    }

    @Override
    public void dispose() {
        disposeFaceBuffers();
        currentFaceResolution = -1;
        disposeOutputBuffers();
        outputW = -1;
        outputH = -1;
        Set<Long> keySet = frameBufferCubeMap.keySet();
        for (Long key : keySet) {
            frameBufferCubeMap.get(key).dispose();
        }
        frameBufferCubeMap.clear();
    }

    /** Disposes the buffers the cubemap is projected into. */
    private void disposeOutputBuffers() {
        if (outputW > 0 && outputH > 0) {
            for (int i = 0; i < 2; i++) {
                FrameBuffer fb = frameBufferCubeMap.remove(getKey(outputW, outputH, OUTPUT_EXTRA + i));
                if (fb != null) {
                    fb.dispose();
                }
            }
        }
    }

    @Override
    public void notify(Event event, Object source, Object... data) {
        if (!GaiaSky.settings().runtime.openXr) {
            switch (event) {
            case CUBEMAP_CMD -> {
                CubemapProjection projection = (CubemapProjection) data[1];
                GaiaSky.postRunnable(() -> setProjection(projection));
            }
            case CUBEMAP_PROJECTION_CMD, PLANETARIUM_PROJECTION_CMD -> {
                CubemapProjection projection = (CubemapProjection) data[0];
                GaiaSky.postRunnable(() -> setProjection(projection));
            }
            case PLANETARIUM_APERTURE_CMD -> {
                // Update projection, we may not need -Z anymore!
                GaiaSky.postRunnable(() -> {
                    setPlanetariumAperture((float) data[0]);
                    setProjection(GaiaSky.settings().program.modeCubemap.projection);
                });
            }
            case PLANETARIUM_ANGLE_CMD -> setPlanetariumAngle((float) data[0]);
            case INDEXOFREFRACTION_CMD -> GaiaSky.postRunnable(() -> setCelestialSphereIndexOfRefraction((float) data[0]));
            case PLANETARIUM_GEOMETRYWARP_FILE_CMD -> GaiaSky.postRunnable(() -> initializeGeometryWarp((Path) data[0]));
            case SCREENSHOT_CUBEMAP_CMD -> {
                if(GaiaSky.instance.sceneRenderer.isCubemapRenderMode()) {
                    Path directory = Path.of((String) data[0]);
                    var date = getCurrentTimeStamp();
                    var name = "_cubemap_";
                    GaiaSky.postRunnable(()->{
                        // +Z
                        saveFrameBufferToImage(zPosFb, directory, date + name + "zp" );
                        // -Z
                        saveFrameBufferToImage(zNegFb, directory, date + name + "zm" );
                        // +X
                        saveFrameBufferToImage(xPosFb, directory, date + name + "xp" );
                        // -X
                        saveFrameBufferToImage(xNegFb, directory, date + name + "xm" );
                        // +Y
                        saveFrameBufferToImage(yPosFb, directory, date + name + "yp" );
                        // -Y
                        saveFrameBufferToImage(yNegFb, directory, date + name + "ym" );

                        Logger.getLogger(RenderModeCubemap.class).info(I18n.msg("gui.360.screenshot.ok", directory.resolve(date+name+"[...]")));
                    });
                } else {
                    Logger.getLogger(RenderModeCubemap.class).warn(I18n.msg("gui.360.screenshot.nomode"));
                }
            }

            default -> {
            }
            }
        }
    }

    private static String getCurrentTimeStamp() {
        SimpleDateFormat sdfDate = new SimpleDateFormat("yyyyMMdd_HHmmss");//dd/MM/yyyy
        Date now = new Date();
        return sdfDate.format(now);
    }

    private void saveFrameBufferToImage(FrameBuffer fb, Path location, String filename) {
        var settings = GaiaSky.settings();
        fb.begin();
        ImageRenderer.renderToImageGl20(location.toString(), filename, fb.getWidth(), fb.getHeight(), settings.screenshot.format, settings.screenshot.quality);
        fb.end();
    }

    private void initializeGeometryWarp(Path file) {
        if (file != null && Files.exists(file)) {
            var warp = WarpMeshReader.readWarpMeshAscii(Gdx.files.absolute(file.toString()));
            geometryWarp = new WarpingMesh(warp, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
            logger.info("Spherical mirror geometry warp initialized with: " + file);
        }
    }
}
