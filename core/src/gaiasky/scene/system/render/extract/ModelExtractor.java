/*
 * Copyright (c) 2023 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.scene.system.render.extract;

import com.badlogic.ashley.core.Entity;
import com.badlogic.ashley.core.Family;
import gaiasky.GaiaSky;
import gaiasky.render.ComponentTypes;
import gaiasky.render.RenderGroup;
import gaiasky.scene.Mapper;
import gaiasky.scene.camera.ICamera;
import gaiasky.scene.component.*;
import gaiasky.util.math.MathUtilsDouble;

/**
 * Extracts data for model entities.
 */
public class ModelExtractor extends AbstractExtractSystem {

    public ModelExtractor(Family family,
                          int priority) {
        super(family, priority);
    }

    @Override
    protected void processEntity(Entity entity,
                                 float deltaTime) {
        extractEntity(entity);
    }

    public void extractEntity(Entity entity) {
        addToRenderLists(entity, camera);
    }

    protected void addToRenderLists(Entity entity,
                                    ICamera camera) {
        var base = Mapper.base.get(entity);
        var graph = Mapper.graph.get(entity);
        if (graph.parent == null) {
            return;
        }
        var coord = Mapper.coordinates.get(entity);
        Coordinates parentCoord = Mapper.coordinates.get(graph.parent);

        if (mustRender(base) && isValidPosition(coord) && isValidPosition(parentCoord)) {
            var body = Mapper.body.get(entity);
            var model = Mapper.model.get(entity);
            var sa = Mapper.sa.get(entity);
            var scaffolding = Mapper.modelScaffolding.get(entity);
            var atmosphere = Mapper.atmosphere.get(entity);
            var cloud = Mapper.cloud.get(entity);
            var render = Mapper.render.get(entity);
            var label = Mapper.label.get(entity);
            var renderFlags = Mapper.renderFlags.get(entity);

            camera.checkClosestBody(entity);

            if (Mapper.volume.has(entity)) {
                // Volume models.
                addToRender(render, RenderGroup.VOLUME);
                var volume = Mapper.volume.get(entity);
                // Every volume that writes depth takes part: the pre-pass fills the per-volume mask
                // that this volume's colour pass tests against (see VolumeDepthMask), so skipping it
                // leaves the colour pass with no mask to compare and it draws in front of the scene.
                if (volume.writeDepth) {
                    // Depth-only pre-pass, run early enough to occlude the star, label and point
                    // passes. See RenderGroup.VOLUME_DEPTH and Volume#writeDepth.
                    // Depth always renders to full-res buffer.
                    addToRender(render, RenderGroup.VOLUME_DEPTH, true);
                }
                if (renderText(base, body, sa, label)) {
                    // Labels to full-res buffer.
                    addToRender(render, RenderGroup.FONT_LABEL, true);
                }

            } else if (Mapper.tagBillboardGalaxy.has(entity)) {
                // Billboard galaxies.
                double thPoint = (sa.thresholdQuad * camera.getFovFactor()) / scaffolding.sizeScaleFactor;
                if (body.solidAngleApparent >= thPoint) {
                    addToRender(render, RenderGroup.MODEL_DIFFUSE);
                } else if (base.opacity > 0) {
                    addToRender(render, RenderGroup.BILLBOARD_GAL);
                }

                if (renderText(base, body, sa, label)) {
                    // Labels to full-res buffer.
                    addToRender(render, RenderGroup.FONT_LABEL, true);
                }
            } else if (Mapper.tagBillboard.has(entity)) {
                // Simple billboards.
                if (body.solidAngleApparent >= sa.thresholdNone) {
                    addToRender(render, RenderGroup.MODEL_DIFFUSE);
                    if (label.renderLabel()) {
                        // Send labels to full resolution channel always.
                        addToRender(render, RenderGroup.FONT_LABEL, true);
                    }
                }
            } else {
                // Rest of models.
                double thPoint = (sa.thresholdPoint * camera.getFovFactor()) / scaffolding.sizeScaleFactor;
                if (body.solidAngleApparent >= thPoint) {
                    double thQuad2 = sa.thresholdQuad * camera.getFovFactor() * 2 / scaffolding.sizeScaleFactor;
                    double thQuad1 = thQuad2 / 8.0 / scaffolding.sizeScaleFactor;
                    if (body.solidAngleApparent < thPoint * 4) {
                        scaffolding.fadeOpacity = (float) MathUtilsDouble.flint(body.solidAngleApparent, thPoint, thPoint * 4, 1, 0);
                    } else {
                        scaffolding.fadeOpacity = (float) MathUtilsDouble.flint(body.solidAngleApparent, thQuad1, thQuad2, 0, 1);
                    }

                    if (body.solidAngleApparent < thQuad1) {
                        if (renderFlags == null || renderFlags.renderQuad) {
                            addToRender(render, RenderGroup.BILLBOARD_SSO);
                        }
                    } else if (body.solidAngleApparent > thQuad2) {
                        addToRenderModel(render, model, body);
                    } else {
                        // Both
                        if (renderFlags == null || renderFlags.renderQuad) {
                            addToRender(render, RenderGroup.BILLBOARD_SSO);
                        }
                        addToRenderModel(render, model, body);
                    }
                    if (renderText(base, body, sa, label)) {
                        // Fonts to full-res buffer.
                        addToRender(render, RenderGroup.FONT_LABEL, true);
                    }
                }
                if (!isInRender(render, RenderGroup.FONT_LABEL) && label.forceLabel()) {
                    addToRender(render, RenderGroup.FONT_LABEL);
                }

                // Atmosphere (only planets)
                if (atmosphere != null &&
                        atmosphere.atmosphere != null &&
                        isInRender(render, RenderGroup.MODEL_PBR, RenderGroup.MODEL_PBR_TESS) &&
                        !coord.timeOverflow) {
                    addToRender(render, RenderGroup.MODEL_ATM);
                }

                // Cloud (only planets)
                if (cloud != null &&
                        cloud.cloud != null &&
                        isInRender(render, RenderGroup.MODEL_PBR, RenderGroup.MODEL_PBR_TESS) &&
                        !coord.timeOverflow) {
                    // Volumetric clouds are a pass of their own and replace the shell, so drawing
                    // the body in both groups would draw it twice.
                    addToRender(render, cloud.cloud.volumetric ? RenderGroup.MODEL_CLOUD_VOLUMETRIC : RenderGroup.MODEL_CLOUD);
                }
            }
        }
    }

    private void addToRenderModel(Render render,
                                  Model model,
                                  Body body) {
        RenderGroup rg;
        var rt = Mapper.render.get(render.entity);
        if (rt != null && rt.renderGroup != null) {
            rg = rt.renderGroup;
        } else {
            if (GaiaSky.settings().scene.renderer.elevation.shaderMethod && isProcedural(model)) {
                rg = RenderGroup.MODEL_PROCEDURAL_TESS;
            } else {
                var transparency = model.model.hasIntrinsicTransparency();
                rg = needsTessellation(model) ? RenderGroup.MODEL_PBR_TESS : (transparency ? RenderGroup.MODEL_PBR_TRANSPARENT : RenderGroup.MODEL_PBR);
            }
        }
        addToRender(render, rg);

        if (model.model != null && model.model.lodSphere != null && false) {
            var graph = Mapper.graph.get(render.entity);
            // Gather visible nodes from current position.
            model.model.lodSphere.update(GaiaSky.instance.getICamera(), body.size, graph.localTransform);
            // Update meshes.
            model.model.lodSphere.buildVisibleMeshes(4, body.size);
        }
    }

    private boolean isProcedural(Model model){
        return model.model.mtc != null && model.model.mtc.nc != null;
    }

    private boolean needsTessellation(Model model) {
        return GaiaSky.settings().scene.renderer.elevation.type.isTessellation() && model.model.isTessellated();
    }

    private boolean renderText(Base base,
                               Body body,
                               SolidAngle sa,
                               Label label) {
        return base.names != null
                && label.globalEnableFlag
                && label.renderLabel()
                && renderer.isOn(ComponentTypes.ComponentType.Labels)
                && (label.forceLabel() || body.solidAngleApparent >= sa.thresholdLabel / label.labelBias);
    }

    private boolean isValidPosition(Coordinates coord) {
        return coord == null || !coord.timeOverflow;
    }
}
