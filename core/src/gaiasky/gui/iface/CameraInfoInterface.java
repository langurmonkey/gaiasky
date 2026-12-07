/*
 * Copyright (c) 2023-2024 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.gui.iface;

import com.badlogic.ashley.core.Entity;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.EventListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import gaiasky.GaiaSky;
import gaiasky.data.util.GlobalResources;
import gaiasky.event.Event;
import gaiasky.event.EventManager;
import gaiasky.event.IObserver;
import gaiasky.gui.main.KeyBindings;
import gaiasky.gui.util.ExternalInformationUpdater;
import gaiasky.render.ComponentTypes.ComponentType;
import gaiasky.scene.Mapper;
import gaiasky.scene.api.IFocus;
import gaiasky.scene.api.IVisibilitySwitch;
import gaiasky.scene.camera.CameraManager.CameraMode;
import gaiasky.scene.camera.ICamera;
import gaiasky.scene.component.Label.LabelDisplay;
import gaiasky.scene.view.FocusView;
import gaiasky.util.Constants;
import gaiasky.util.Nature;
import gaiasky.util.Pair;
import gaiasky.util.TextUtils;
import gaiasky.util.color.ColorUtils;
import gaiasky.util.coord.AbstractOrbitCoordinates;
import gaiasky.util.coord.AstroUtils;
import gaiasky.util.coord.Coordinates;
import gaiasky.util.i18n.I18n;
import gaiasky.util.math.MathUtilsDouble;
import gaiasky.util.math.Vector2D;
import gaiasky.util.math.Vector3D;
import gaiasky.util.math.Vector3Q;
import gaiasky.util.scene2d.*;

import java.text.DecimalFormat;
import java.util.Locale;
import java.util.Objects;

import static gaiasky.scene.component.Label.LabelDisplay.ALWAYS;

/**
 * Builds the pane that contains information on the current camera state.
 */
public class CameraInfoInterface extends TableGuiInterface implements IObserver {
    static private final int MAX_RULER_NAME_LEN = 9;
    private final FocusView view;
    private final Table focusInfo, moreInfo, rulerInfo, focusNames, content;
    private final Cell<Table> contentCell;
    private final Cell<?> focusInfoCell, rulerCell, logGLabelCell, logGCell, mhLabelCell, mhCell;
    private final Vector3D pos;
    private final Vector3Q posQ;
    protected Skin skin;
    protected OwnLabel focusName, focusType, focusId, focusRA, focusDEC, focusMuAlpha, focusMuDelta, focusRadVel, focusAngle, focusDistCam, focusDistSol,
            focusAppMagEarth, focusAppMagCamera, focusAbsMag, focusRadiusSpt, radiusSptLabel, focusTEff, tEffLabel, focusLogG, logGLabel, focusMh, mhLabel;
    protected OwnImage procgenImg;
    protected OwnTextIconButton goTo, landOn, landAt, refreshOrbit, proceduralPlanet, proceduralGalaxy;
    protected OwnImageButton objectVisibility, forceLabel, bookmark;
    protected OwnLabel pointerName, pointerLonLat, pointerRADEC, viewRADEC, camName, camVel, camTracking, camDistSol, lonLatLabel, RADECPointerLabel,
            RADECViewLabel, appMagEarthLabel, appMagCameraLabel, absMagLabel, rulerName, rulerName0, rulerName1, rulerDist;
    protected Link toggleSize;
    protected ITextTooltip toggleSizeTooltip;
    protected HorizontalGroup focusActionsGroup;
    protected FocusView currentFocus;
    DecimalFormat nf;
    float pad1, pad3, pad5, pad10, pad15, bw, iw;
    private ExternalInformationUpdater externalInfoUpdater;
    private boolean maximized;

    public CameraInfoInterface(Skin skin) {
        this(skin, false);
    }

    public CameraInfoInterface(Skin skin,
                               boolean vr) {
        super(skin);
        this.setBackground("bg-pane");
        this.maximized = false;
        this.skin = skin;
        this.content = new Table(skin);
        // Widget width
        float width = 300f;

        nf = new DecimalFormat("##0.##");

        view = new FocusView();

        pad15 = 24f;
        pad10 = 16f;
        pad5 = 8f;
        pad3 = 4.8f;
        pad1 = 1.6f;
        // Button size.
        bw = 41f;
        // Icon size.
        iw = 30f;

        focusInfo = new Table();
        Table cameraInfo = new Table();
        Table pointerInfo = new Table();
        moreInfo = new Table();
        rulerInfo = new Table();

        // FOCUS_MODE
        focusName = new OwnLabel("", skin, "hud-header");
        focusType = new OwnLabel("", skin, "hud-subheader");
        focusId = new OwnLabel("", skin, "hud");
        focusNames = new Table(skin);
        focusRA = new OwnLabel("", skin, "hud");
        focusDEC = new OwnLabel("", skin, "hud");
        focusMuAlpha = new OwnLabel("", skin, "hud");
        focusMuDelta = new OwnLabel("", skin, "hud");
        focusRadVel = new OwnLabel("", skin, "hud");
        focusAppMagEarth = new OwnLabel("", skin, "hud");
        focusAppMagCamera = new OwnLabel("", skin, "hud");
        focusAbsMag = new OwnLabel("", skin, "hud");
        focusAngle = new OwnLabel("", skin, "hud");
        focusDistSol = new OwnLabel("", skin, "hud");
        focusDistCam = new OwnLabel("", skin, "hud");
        focusRadiusSpt = new OwnLabel("", skin, "hud");
        focusTEff = new OwnLabel("", skin, "hud");
        focusLogG = new OwnLabel("", skin, "hud");
        focusMh = new OwnLabel("", skin, "hud");

        // Procgen image
        procgenImg = new OwnImage(skin.getDrawable("icon-process"));
        procgenImg.setSize(20f, 20f);
        procgenImg.setColor(ColorUtils.gBlueC);
        procgenImg.setTooltip(I18n.msg("gui.focusinfo.procedural"), skin);
        procgenImg.setVisible(false);

        var typeTable = new Table(skin);
        typeTable.add(focusType).left().padRight(pad10);
        typeTable.add(procgenImg);

        // Labels
        appMagEarthLabel = new OwnLabel(I18n.msg("gui.focusinfo.appmag.earth"), skin, "hud");
        appMagCameraLabel = new OwnLabel(I18n.msg("gui.focusinfo.appmag.camera"), skin, "hud");
        absMagLabel = new OwnLabel(I18n.msg("gui.focusinfo.absmag"), skin, "hud");

        // Pointer
        float pointerWidth = 100f;
        pointerName = new OwnLabel(I18n.msg("gui.pointer"), skin, "hud-header");
        pointerRADEC = new OwnLabel("", skin, "hud");
        pointerRADEC.setWidth(pointerWidth);
        pointerLonLat = new OwnLabel("", skin, "hud");
        pointerLonLat.setWidth(pointerWidth);
        viewRADEC = new OwnLabel("", skin, "hud");
        viewRADEC.setWidth(pointerWidth);
        float labelWidth = 80f;
        lonLatLabel = new OwnLabel(I18n.msg("gui.focusinfo.latlon"), skin, "hud");
        lonLatLabel.setWidth(labelWidth);
        RADECPointerLabel = new OwnLabel(I18n.msg("gui.focusinfo.alpha") + "/" + I18n.msg("gui.focusinfo.delta"), skin, "hud");
        RADECPointerLabel.setWidth(labelWidth);
        RADECViewLabel = new OwnLabel(I18n.msg("gui.focusinfo.alpha") + "/" + I18n.msg("gui.focusinfo.delta"), skin, "hud");
        RADECViewLabel.setWidth(labelWidth);
        Button pointerImgBtn1 = new OwnTextIconButton("", skin, "pointer");
        pointerImgBtn1.setSize(bw, bw);
        pointerImgBtn1.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.pointer"), skin));
        Button pointerImgBtn2 = new OwnTextIconButton("", skin, "pointer");
        pointerImgBtn2.setSize(bw, bw);
        pointerImgBtn2.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.pointer"), skin));
        Button viewImgBtn = new OwnTextIconButton("", skin, "eye");
        viewImgBtn.setSize(bw, bw);
        viewImgBtn.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.view"), skin));

        // Camera
        camName = new OwnLabel(I18n.msg("gui.camera"), skin, "hud-header");
        camTracking = new OwnLabel("-", skin, "hud");
        camVel = new OwnLabel("", skin, "hud");
        camDistSol = new OwnLabel("", skin, "hud");

        // Ruler
        rulerName = new OwnLabel(I18n.msg("gui.ruler.title"), skin, "hud-header");
        rulerName0 = new OwnLabel("-", skin, "hud");
        rulerName1 = new OwnLabel("-", skin, "hud");
        HorizontalGroup rulerNameGroup = new HorizontalGroup();
        rulerNameGroup.space(pad5);
        rulerNameGroup.addActor(rulerName0);
        rulerNameGroup.addActor(new OwnLabel("<-->", skin, "hud"));
        rulerNameGroup.addActor(rulerName1);
        rulerDist = new OwnLabel("-", skin, "hud");

        // Bookmark
        bookmark = new OwnImageButton(skin, "bookmark");
        bookmark.setSize(iw, iw);
        bookmark.addListener(new OwnTextTooltip(I18n.msg("gui.bookmark"), skin));
        bookmark.addListener(event -> {
            if (currentFocus != null && event instanceof ChangeEvent) {
                if (bookmark.isChecked())
                    EventManager.publish(Event.BOOKMARKS_ADD, bookmark, currentFocus.getName(), false);
                else
                    EventManager.publish(Event.BOOKMARKS_REMOVE_ALL, bookmark, currentFocus.getName());
            }
            return false;
        });

        float bw = iw * 0.9f;
        float btw = iw * 1.3f;
        // GoTo, LandOn and LandAt
        goTo = new OwnTextIconButton("", skin, "go-to");
        goTo.setSize(btw, btw);
        goTo.setIconSize(bw, bw);
        goTo.addListener((event) -> {
            if (currentFocus != null && event instanceof ChangeEvent) {
                EventManager.publish(Event.NAVIGATE_TO_OBJECT, goTo, currentFocus);
                return true;
            }
            return false;

        });
        goTo.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.goto"), skin));
        goTo.setDisabled(!isGoToEnabled());

        landOn = new OwnTextIconButton("", skin, "land-on");
        landOn.setSize(btw, btw);
        landOn.setIconSize(bw, bw);
        landOn.addListener((event) -> {
            if (currentFocus != null && event instanceof ChangeEvent) {
                EventManager.publish(Event.LAND_ON_OBJECT, landOn, currentFocus);
                return true;
            }
            return false;

        });
        landOn.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.landon"), skin));

        landAt = new OwnTextIconButton("", skin, "land-at");
        landAt.setSize(btw, btw);
        landAt.setIconSize(bw, bw);
        landAt.addListener((event) -> {
            if (currentFocus != null && event instanceof ChangeEvent) {
                EventManager.publish(Event.SHOW_LAND_AT_LOCATION_CMD, landAt, currentFocus);
                return true;
            }
            return false;
        });
        landAt.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.landat"), skin));

        refreshOrbit = new OwnTextIconButton("", skin, "reload");
        refreshOrbit.setSize(btw, btw);
        refreshOrbit.setIconSize(bw, bw);
        // This is filled later on.

        proceduralPlanet = new OwnTextIconButton("", skin, "generate");
        proceduralPlanet.setSize(btw, btw);
        proceduralPlanet.setIconSize(bw, bw);
        proceduralPlanet.addListener((event) -> {
            var view = currentFocus;
            if (currentFocus != null && Mapper.atmosphere.has(view.getEntity()) && event instanceof ChangeEvent) {
                EventManager.publish(Event.SHOW_PROCEDURAL_GEN_CMD, proceduralPlanet, currentFocus);
                return true;
            }
            return false;
        });
        proceduralPlanet.addListener(new OwnTextTooltip(I18n.msg("gui.ui.procedural"), skin));

        proceduralGalaxy = new OwnTextIconButton("", skin, "generate");
        proceduralGalaxy.setSize(btw, btw);
        proceduralGalaxy.setIconSize(bw, bw);
        proceduralGalaxy.addListener((event) -> {
            var view = currentFocus;
            var bb = Mapper.billboardSet.get(view.getEntity());
            if (currentFocus != null && bb != null && bb.procedural && event instanceof ChangeEvent) {
                EventManager.publish(Event.SHOW_PROCEDURAL_GALAXY_CMD, proceduralGalaxy, currentFocus);
                return true;
            }
            return false;
        });
        proceduralGalaxy.addListener(new OwnTextTooltip(I18n.msg("gui.ui.procedural"), skin));

        objectVisibility = new OwnImageButton(skin, "eye-toggle");
        objectVisibility.setSize(iw, iw);
        objectVisibility.addListener(event -> {
            if (event instanceof ChangeEvent) {
                // Toggle visibility
                EventManager.publish(Event.PER_OBJECT_VISIBILITY_CMD,
                                     objectVisibility,
                                     currentFocus,
                                     currentFocus.getName(),
                                     !objectVisibility.isChecked());
                return true;
            }
            return false;
        });

        forceLabel = new OwnImageButton(skin, "label-toggle");
        forceLabel.setSize(iw * 0.9f, iw * 0.9f);
        forceLabel.addListener(event -> {
            if (event instanceof ChangeEvent) {
                // Toggle visibility
                var state = forceLabel.isChecked() ? ALWAYS : LabelDisplay.AUTO;
                EventManager.publish(Event.LABEL_DISPLAY_CMD, forceLabel, currentFocus, currentFocus.getName(), state);
                return true;
            }
            return false;
        });

        focusActionsGroup = new HorizontalGroup();
        focusActionsGroup.space(pad5);
        focusActionsGroup.addActor(objectVisibility);
        focusActionsGroup.addActor(forceLabel);
        focusActionsGroup.addActor(bookmark);
        focusActionsGroup.addActor(goTo);
        focusActionsGroup.addActor(landOn);
        focusActionsGroup.addActor(landAt);
        focusActionsGroup.addActor(refreshOrbit);
        focusActionsGroup.addActor(proceduralPlanet);
        focusActionsGroup.addActor(proceduralGalaxy);

        float w = 170f;
        focusId.setWidth(w);

        focusRA.setWidth(w);
        focusDEC.setWidth(w);
        focusMuAlpha.setWidth(w);
        focusMuDelta.setWidth(w);
        focusRadVel.setWidth(w);
        focusAngle.setWidth(w);
        focusDistSol.setWidth(w);
        focusDistCam.setWidth(w);
        camTracking.setWidth(w);
        camVel.setWidth(w);

        // FOCUS INFO
        focusInfo.add(focusName).width(width).left().colspan(2).padBottom(pad5).row();
        focusInfo.add(focusActionsGroup).width(width).left().colspan(2).padBottom(pad5).row();
        focusInfo.add(typeTable).left().padBottom(pad5).colspan(2).row();
        focusInfo.add(new OwnLabel(I18n.msg("gui.focusinfo.id"), skin, "hud")).left();
        focusInfo.add(focusId).left().padLeft(pad15).row();
        focusInfo.add(new OwnLabel(I18n.msg("gui.focusinfo.names"), skin, "hud")).left().padBottom(pad5);
        focusInfo.add(focusNames).left().padBottom(pad5).padLeft(pad15).row();
        if (!vr) {
            focusInfo.add(new OwnLabel(I18n.msg("gui.focusinfo.alpha"), skin, "hud")).left();
            focusInfo.add(focusRA).left().padLeft(pad15).row();
            focusInfo.add(new OwnLabel(I18n.msg("gui.focusinfo.delta"), skin, "hud")).left();
            focusInfo.add(focusDEC).left().padLeft(pad15).row();
            focusInfo.add(new OwnLabel(I18n.msg("gui.focusinfo.mualpha"), skin, "hud")).left();
            focusInfo.add(focusMuAlpha).left().padLeft(pad15).row();
            focusInfo.add(new OwnLabel(I18n.msg("gui.focusinfo.mudelta"), skin, "hud")).left();
            focusInfo.add(focusMuDelta).left().padLeft(pad15).row();
            focusInfo.add(new OwnLabel(I18n.msg("gui.focusinfo.radvel"), skin, "hud")).left();
            focusInfo.add(focusRadVel).left().padLeft(pad15).row();
            focusInfo.add(appMagEarthLabel).left();
            focusInfo.add(focusAppMagEarth).left().padLeft(pad15).row();
            focusInfo.add(appMagCameraLabel).left();
            focusInfo.add(focusAppMagCamera).left().padLeft(pad15).row();
            focusInfo.add(absMagLabel).left();
            focusInfo.add(focusAbsMag).left().padLeft(pad15).row();
        }
        focusInfo.add(new OwnLabel(I18n.msg("gui.focusinfo.angle"), skin, "hud")).left();
        focusInfo.add(focusAngle).left().padLeft(pad15).row();
        focusInfo.add(new OwnLabel(I18n.msg("gui.focusinfo.distance.sol"), skin, "hud")).left();
        focusInfo.add(focusDistSol).left().padLeft(pad15).row();
        focusInfo.add(new OwnLabel(I18n.msg("gui.focusinfo.distance.cam"), skin, "hud")).left();
        focusInfo.add(focusDistCam).left().padLeft(pad15).row();
        focusInfo.add(radiusSptLabel = new OwnLabel(I18n.msg("gui.focusinfo.radius"), skin, "hud")).left();
        focusInfo.add(focusRadiusSpt).left().padLeft(pad15).row();
        focusInfo.add(tEffLabel = new OwnLabel(I18n.msg("gui.focusinfo.teff"), skin, "hud")).left();
        focusInfo.add(focusTEff).left().padLeft(pad15).row();
        logGLabelCell = focusInfo.add(logGLabel = new OwnLabel(I18n.msg("gui.focusinfo.logg"), skin, "hud")).left();
        logGCell = focusInfo.add(focusLogG).left().padLeft(pad15);
        logGCell.row();
        mhLabelCell = focusInfo.add(mhLabel = new OwnLabel(I18n.msg("gui.focusinfo.mh"), skin, "hud")).left();
        mhCell = focusInfo.add(focusMh).left().padLeft(pad15);
        mhCell.row();
        focusInfo.add(moreInfo).left().colspan(2).padBottom(pad10);

        // POINTER INFO
        if (!vr) {
            pointerInfo.add(pointerName).width(width).left().colspan(3).row();
            pointerInfo.add(pointerImgBtn1).left().padRight(pad3);
            pointerInfo.add(RADECPointerLabel).left();
            pointerInfo.add(pointerRADEC).expandX().left().padLeft(pad5).row();
            pointerInfo.add(pointerImgBtn2).left().padRight(pad3);
            pointerInfo.add(lonLatLabel).left();
            pointerInfo.add(pointerLonLat).expandX().left().padLeft(pad5).row();
            pointerInfo.add(viewImgBtn).left().padRight(pad3).padBottom(pad10);
            pointerInfo.add(RADECViewLabel).left().padBottom(pad10);
            pointerInfo.add(viewRADEC).expandX().left().padLeft(pad5).padBottom(pad10);
        }

        // CAMERA INFO
        cameraInfo.add(camName).width(width).left().colspan(2).row();
        cameraInfo.add(new OwnLabel(I18n.msg("gui.camera.track"), skin, "hud")).left();
        cameraInfo.add(camTracking).left().padLeft(pad15).row();
        cameraInfo.add(new OwnLabel(I18n.msg("gui.camera.vel"), skin, "hud")).left();
        cameraInfo.add(camVel).left().padLeft(pad15).row();
        cameraInfo.add(new OwnLabel(I18n.msg("gui.focusinfo.distance.sol"), skin, "hud")).left();
        cameraInfo.add(camDistSol).left().padLeft(pad15);

        // RULER INFO
        rulerInfo.add(rulerName).left().row();
        rulerInfo.add(rulerNameGroup).left().row();
        rulerInfo.add(rulerDist).left();

        // MINIMIZE/MAXIMIZE
        toggleSize = new Link(maximized ? "▼" : "▲", skin, null);
        String[] hotkeys = KeyBindings.instance.getStringKeys("action.expandcollapse.pane/gui.caminfo", true);
        String title = I18n.msg("gui.minimize.pane");
        if (hotkeys != null && hotkeys.length > 0) {
            toggleSizeTooltip = new OwnTextHotkeyTooltip(title, hotkeys, skin);
        } else {
            toggleSizeTooltip = new OwnTextTooltip(title, skin);
        }
        toggleSize.addListener((EventListener) toggleSizeTooltip);
        toggleSize.addListener(new ClickListener() {
            public void clicked(InputEvent event,
                                float x,
                                float y) {
                toggleState();
            }
        });

        focusInfoCell = content.add(focusInfo).left();
        content.row();
        content.add(pointerInfo).left();
        content.row();
        content.add(cameraInfo).left();
        content.row();
        rulerCell = content.add(rulerInfo).left();
        if (maximized) {
            contentCell = add(content);
        } else
            contentCell = add();
        row();
        add(toggleSize).right().pad(pad5).row();
        pack();
        rulerCell.clearActor();

        if (!vr) {
            externalInfoUpdater = new ExternalInformationUpdater();
            externalInfoUpdater.setParameters(moreInfo, skin, pad10);
        }

        pos = new Vector3D();
        posQ = new Vector3Q();
        EventManager.instance.subscribe(this,
                                        Event.TOGGLE_EXPANDCOLLAPSE_PANE_CMD,
                                        Event.FOCUS_CHANGED,
                                        Event.FOCUS_INFO_UPDATED,
                                        Event.CAMERA_MOTION_UPDATE,
                                        Event.CAMERA_TRACKING_OBJECT_UPDATE,
                                        Event.CAMERA_MODE_CMD,
                                        Event.LON_LAT_UPDATED,
                                        Event.RA_DEC_UPDATED,
                                        Event.RULER_ATTACH_0,
                                        Event.RULER_ATTACH_1,
                                        Event.RULER_CLEAR,
                                        Event.RULER_DIST,
                                        Event.PER_OBJECT_VISIBILITY_CMD,
                                        Event.LABEL_DISPLAY_CMD);
    }

    /**
     * Toggles the collapse state (maximized/minimized) of this pane.
     */
    private void toggleState() {
        if (maximized) {
            // Minimize.
            maximized = false;
            content.addAction(Actions.sequence(Actions.alpha(1f),
                                               Actions.fadeOut(GaiaSky.settings().program.ui.getAnimationSeconds()),
                                               Actions.run(() -> {
                                                   contentCell.setActor(null);
                                                   toggleSize.setText("▲");
                                                   toggleSizeTooltip.setText(I18n.msg("gui.maximize.pane"));
                                               })));
        } else {
            // Maximize.
            maximized = true;
            contentCell.setActor(content);
            content.addAction(Actions.sequence(Actions.alpha(0f),
                                               Actions.fadeIn(GaiaSky.settings().program.ui.getAnimationSeconds()),
                                               Actions.run(() -> {
                                                   toggleSize.setText("▼");
                                                   toggleSizeTooltip.setText(I18n.msg("gui.minimize.pane"));
                                               })));
        }
        pack();
    }

    /**
     * Only enabled for particle grups if they are indexed, as the go-to operation uses the index.
     *
     * @return Whether the go-to button should be enabled.
     */
    private boolean isGoToEnabled() {
        return currentFocus != null && (!currentFocus.isParticleSet() || currentFocus.getSet().generateIndex);
    }

    private void unsubscribe() {
        EventManager.instance.removeAllSubscriptions(this);
    }

    private EventListener lastRefreshListener;

    @Override
    public void notify(Event event,
                       Object source,
                       Object... data) {
        String deg = I18n.msg("gui.unit.deg");
        var settings = GaiaSky.settings();
        switch (event) {
            case TOGGLE_EXPANDCOLLAPSE_PANE_CMD -> {
                var name = (String) data[0];
                if (Objects.equals(name, "CameraInfoPane")) {
                    toggleState();
                }
            }
            case FOCUS_CHANGED -> {
                if (data[0] instanceof String) {
                    var entity = GaiaSky.instance.scene.getEntity((String) data[0]);
                    view.setEntity(entity);
                } else {
                    FocusView v = (FocusView) data[0];
                    view.setEntity(v.getEntity());
                }
                currentFocus = view;
                final int focusFieldMaxLength = 18;

                // ID
                String id = "";
                if (view.isStar() || view.isStarSet() || view.hasId()) {
                    if (view.getId() > 0) {
                        id = String.valueOf(view.getId());
                    } else if (view.getHip() > 0) {
                        id = "HIP " + view.getHip();
                    }
                }
                if (id.isEmpty()) {
                    id = "-";
                }
                var idString = TextUtils.capString(id, focusFieldMaxLength - 4);

                boolean planet = Mapper.atmosphere.has(view.getEntity());
                focusActionsGroup.removeActor(landOn);
                focusActionsGroup.removeActor(landAt);
                focusActionsGroup.removeActor(proceduralPlanet);
                if (planet) {
                    focusActionsGroup.addActor(landOn);
                    focusActionsGroup.addActor(landAt);
                    focusActionsGroup.addActor(proceduralPlanet);
                }

                var bb = Mapper.billboardSet.get(view.getEntity());
                boolean proceduralBillboardSet = bb != null && bb.procedural;
                focusActionsGroup.removeActor(proceduralGalaxy);
                if (proceduralBillboardSet) {
                    focusActionsGroup.addActor(proceduralGalaxy);
                }

                // Refresh orbit
                focusActionsGroup.removeActor(refreshOrbit);
                if (lastRefreshListener != null) {
                    refreshOrbit.removeListener(lastRefreshListener);
                    lastRefreshListener = null;
                }

                var entity = view.getEntity();
                var coordinates = Mapper.coordinates.get(entity);
                if (coordinates != null && coordinates.coordinates instanceof AbstractOrbitCoordinates aoc && aoc.getOrbitName() != null) {
                    var orbitEntity = GaiaSky.instance.scene.getEntity(aoc.getOrbitName());
                    var trajectory = Mapper.trajectory.get(orbitEntity);
                    if (trajectory != null && trajectory.mustRefresh) {
                        focusActionsGroup.addActor(refreshOrbit);
                        refreshOrbit.addListener(lastRefreshListener = (evt) -> {
                            if (evt instanceof ChangeEvent) {
                                GaiaSky.postRunnable(() -> EventManager.publish(Event.ORBIT_REFRESH_CMD, refreshOrbit, orbitEntity));
                                return true;
                            }
                            return false;
                        });
                        refreshOrbit.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.refreshorbit"), skin));
                    }
                }

                // Type
                try {
                    focusType.setText(I18n.msg("element." + ComponentType.values()[view.getCt().getFirstOrdinal()].toString()
                            .toLowerCase(Locale.ROOT) + ".singular"));
                } catch (Exception e) {
                    focusType.setText("");
                }
                // Procgen image.
                procgenImg.setVisible(view.isProcedurallyGenerated());

                // Coordinates
                pointerLonLat.setText("-/-");

                // Bookmark
                bookmark.setProgrammaticChangeEvents(false);
                bookmark.setChecked(GaiaSky.instance.getBookmarksManager().containsName(currentFocus.getName()));
                bookmark.setProgrammaticChangeEvents(true);

                // Visible
                objectVisibility.setCheckedNoFire(!((IVisibilitySwitch) currentFocus).isVisible(true));
                objectVisibility.addListener(new OwnTextTooltip(I18n.msg("action.visibility", currentFocus.getName()), skin));

                // Force label
                forceLabel.setCheckedNoFire(currentFocus.isForceLabel(currentFocus.getName()));
                forceLabel.addListener(new OwnTextTooltip(I18n.msg("action.forcelabel", currentFocus.getName()), skin));

                // ID, names
                focusId.setText(idString);
                focusId.clearListeners();
                focusId.addListener(new OwnTextTooltip(id, skin));
                String objectName = TextUtils.capString(view.getLocalizedName(), focusFieldMaxLength);
                focusName.setText(objectName);
                focusName.clearListeners();
                focusName.addListener(new OwnTextTooltip(view.getLocalizedName(), skin));
                focusNames.clearChildren();
                String[] names = view.getNames();
                if (names != null && names.length > 0) {
                    for (String name : names) {
                        String nameCapped = TextUtils.capString(name, focusFieldMaxLength);
                        OwnLabel nl = new OwnLabel(nameCapped, skin, "object-name");
                        if (nameCapped.length() != name.length())
                            nl.addListener(new OwnTextTooltip(name, skin));
                        focusNames.add(nl).left().row();
                    }
                } else {
                    focusNames.add(new OwnLabel("-", skin));
                }
                Vector2D posSph = view.getPosSph();
                if (posSph != null && posSph.len() > 0f) {
                    focusRA.setText(nf.format(posSph.x) + deg);
                    focusDEC.setText(nf.format(posSph.y) + deg);
                } else {
                    Coordinates.cartesianToSpherical(view.getAbsolutePosition(posQ), pos);

                    focusRA.setText(nf.format(MathUtilsDouble.radDeg * pos.x % 360) + deg);
                    focusDEC.setText(nf.format(MathUtilsDouble.radDeg * pos.y % 360) + deg);
                }
                if (view.hasProperMotion()) {
                    focusMuAlpha.setText(nf.format(view.getMuAlpha()) + " " + I18n.msg("gui.unit.masyr"));
                    focusMuDelta.setText(nf.format(view.getMuDelta()) + " " + I18n.msg("gui.unit.masyr"));
                    double rv = view.getRadialVelocity();
                    if (Double.isFinite(rv)) {
                        focusRadVel.setText(nf.format(view.getRadialVelocity()) + " " + I18n.msg("gui.unit.kms"));
                    } else {
                        focusRadVel.setText(I18n.msg("gui.focusinfo.na"));
                    }
                } else {
                    focusMuAlpha.setText("-");
                    focusMuDelta.setText("-");
                    focusRadVel.setText("-");
                }
                if (view.isCluster()) {
                    // Some star clusters have the number of stars
                    // Magnitudes make not sense
                    var cluster = Mapper.cluster.get(view.getEntity());
                    if (cluster.numStars > 0) {
                        appMagEarthLabel.setText("# " + I18n.msg("element.stars"));
                        focusAppMagEarth.setText(Integer.toString(cluster.numStars));
                    } else {
                        appMagEarthLabel.setText("");
                        focusAppMagEarth.setText("");
                    }
                    focusAppMagCamera.setText("");
                    appMagCameraLabel.setText("");
                    focusAbsMag.setText("");
                    absMagLabel.setText("");

                } else if (view.isCelestial()) {
                    // Planets, satellites, etc.
                    // Apparent magnitude depends on absolute magnitude
                    // We need to compute the apparent magnitude from earth and camera

                    // Apparent magnitude (earth)
                    appMagEarthLabel.setText(I18n.msg("gui.focusinfo.appmag.earth"));
                    float appMag = view.getAppmag();
                    var appMagStr = Float.isFinite(appMag) ? nf.format(appMag) : "-";
                    focusAppMagEarth.setText(appMagStr);

                    // Apparent magnitude (camera)
                    appMagCameraLabel.setText(I18n.msg("gui.focusinfo.appmag.camera"));

                    // Absolute magnitude
                    absMagLabel.setText(I18n.msg("gui.focusinfo.absmag"));
                    focusAbsMag.setText(nf.format(view.getAbsmag()));

                    appMagEarthLabel.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.appmag.earth.tooltip"), skin));
                    focusAppMagEarth.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.appmag.earth.tooltip"), skin));
                    appMagCameraLabel.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.appmag.camera.tooltip"), skin));
                    focusAppMagCamera.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.appmag.camera.tooltip"), skin));
                    absMagLabel.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.absmag.tooltip"), skin));
                    focusAbsMag.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.absmag.tooltip"), skin));
                } else {
                    // Stars, particles, etc. Apparent magnitude form Earth is fixed, from camera not so much.

                    // Apparent magnitude (earth)
                    appMagEarthLabel.setText(I18n.msg("gui.focusinfo.appmag.earth"));
                    float appMag = view.getAppmag();
                    focusAppMagEarth.setText(nf.format(appMag));

                    // Apparent magnitude (cam)
                    appMagCameraLabel.setText(I18n.msg("gui.focusinfo.appmag.camera"));

                    // Absolute magnitude
                    absMagLabel.setText(I18n.msg("gui.focusinfo.absmag"));
                    focusAbsMag.setText(nf.format(view.getAbsmag()));

                    // Tooltips
                    appMagEarthLabel.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.appmag.earth.tooltip"), skin));
                    focusAppMagEarth.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.appmag.earth.tooltip"), skin));
                    appMagCameraLabel.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.appmag.camera.tooltip"), skin));
                    focusAppMagCamera.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.appmag.camera.tooltip"), skin));
                    absMagLabel.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.absmag.tooltip"), skin));
                    focusAbsMag.addListener(new OwnTextTooltip(I18n.msg("gui.focusinfo.absmag.tooltip"), skin));
                }
                if (ComponentType.values()[view.getCt().getFirstOrdinal()] == ComponentType.Stars) {
                    tEffLabel.setVisible(true);
                    focusTEff.setVisible(true);

                    radiusSptLabel.setText(I18n.msg("gui.focusinfo.sptype"));

                    // T_eff, spectral type
                    var tEff = view.getTEff();
                    if (Double.isFinite(tEff) && tEff > 0) {
                        focusTEff.setText(GlobalResources.formatNumber(tEff) + " " + I18n.msg("gui.unit.kelvin"));
                        focusRadiusSpt.setText(AstroUtils.getSpectralType((float) tEff));
                    } else {
                        focusRadiusSpt.setText("?");
                        focusTEff.setText("?");
                    }
                    // Log(g)
                    var logG = view.getLogG();
                    if (Double.isFinite(logG) && logG > 0) {
                        logGLabelCell.setActor(logGLabel);
                        logGCell.setActor(focusLogG);
                        focusLogG.setText(GlobalResources.formatNumber(logG) + " " + I18n.msg("gui.unit.logg"));
                    } else {
                        logGLabelCell.clearActor();
                        logGCell.clearActor();
                    }
                    // MH
                    var mh = view.getMh();
                    if (Double.isFinite(mh) && mh > 0) {
                        mhLabelCell.setActor(mhLabel);
                        mhCell.setActor(focusMh);
                        focusMh.setText(GlobalResources.formatNumber(mh) + " " + I18n.msg("gui.unit.dex"));
                    } else {
                        mhLabelCell.clearActor();
                        mhCell.clearActor();
                    }
                } else {
                    radiusSptLabel.setText(I18n.msg("gui.focusinfo.radius"));
                    var rad = GlobalResources.doubleToDistanceString(view.getRadius(), settings.program.ui.distanceUnits);
                    focusRadiusSpt.setText(GlobalResources.formatNumber(Math.max(0d, rad.getFirst())) + " " + rad.getSecond());

                    tEffLabel.setVisible(false);
                    focusTEff.setVisible(false);
                    logGLabelCell.clearActor();
                    logGCell.clearActor();
                    mhLabelCell.clearActor();
                    mhCell.clearActor();
                }
                focusInfo.pack();


                // Go-to button status.
                goTo.setDisabled(!isGoToEnabled());

                // Update more info table
                moreInfo.clear();
                if (externalInfoUpdater != null)
                    externalInfoUpdater.update(view);
            }
            case FOCUS_INFO_UPDATED -> {
                focusAngle.setText(GlobalResources.formatNumber(Math.toDegrees((double) data[1]) % 360) + deg);

                // Dist to cam
                Pair<Double, String> distCam = GlobalResources.doubleToDistanceString((double) data[0], settings.program.ui.distanceUnits);
                focusDistCam.setText(GlobalResources.formatNumber(Math.max(0d, distCam.getFirst())) + " " + distCam.getSecond());

                // Dist to sol
                if (data.length > 4) {
                    Pair<Double, String> distSol = GlobalResources.doubleToDistanceString((double) data[4], settings.program.ui.distanceUnits);
                    focusDistSol.setText(GlobalResources.formatNumber(Math.max(0d, distSol.getFirst())) + " " + distSol.getSecond());
                }

                // Apparent magnitude from camera
                focusAppMagCamera.setText(nf.format((double) data[5]));

                // Apparent magnitude from Earth (for planets, etc.)
                if (data.length > 6 && Double.isFinite((double) data[6])) {
                    // Apparent magnitude from Earth
                    focusAppMagEarth.setText(nf.format((double) data[6]));
                }
                focusRA.setText(nf.format((double) data[2] % 360) + deg);
                focusDEC.setText(nf.format((double) data[3] % 360) + deg);
            }
            case CAMERA_MOTION_UPDATE -> {
                Vector3Q campos = (Vector3Q) data[0];
                double velInternalPerSecond = (double) data[1] * Constants.KM_TO_U * Nature.S_TO_H;
                Pair<Double, String> velStr = GlobalResources.doubleToVelocityString(velInternalPerSecond,
                                                                                     GaiaSky.settings().program.ui.distanceUnits);
                camVel.setText(GlobalResources.formatNumber(velStr.getFirst()) + " " + velStr.getSecond());
                Pair<Double, String> distSol = GlobalResources.doubleToDistanceString(campos.lenDouble(), settings.program.ui.distanceUnits);
                camDistSol.setText(GlobalResources.formatNumber(Math.max(0d, distSol.getFirst())) + " " + distSol.getSecond());
            }
            case CAMERA_TRACKING_OBJECT_UPDATE -> {
                IFocus trackingObject = (IFocus) data[0];
                String trackingName = (String) data[1];
                if (trackingObject == null && trackingName == null) {
                    camTracking.setText("-");
                } else {
                    camTracking.setText(trackingName);
                }
            }
            case CAMERA_MODE_CMD -> {
                // Update camera mode selection
                CameraMode mode = (CameraMode) data[0];
                if (mode.equals(CameraMode.FOCUS_MODE)) {
                    displayInfo(focusInfoCell, focusInfo);
                } else {
                    hideInfo(focusInfoCell);
                }
            }
            case LON_LAT_UPDATED -> {
                Double lon = (Double) data[0];
                Double lat = (Double) data[1];
                pointerLonLat.setText(nf.format(lat) + deg + "/" + nf.format(lon) + deg);
            }
            case RA_DEC_UPDATED -> {
                Double pmRa = (Double) data[0];
                Double pmDec = (Double) data[1];
                Double vRa = (Double) data[2];
                Double vDec = (Double) data[3];
                pointerRADEC.setText(nf.format(pmRa) + deg + "/" + nf.format(pmDec) + deg);
                viewRADEC.setText(nf.format(vRa) + deg + "/" + nf.format(vDec) + deg);
            }
            case RULER_ATTACH_0 -> {
                String n0 = (String) data[0];
                rulerName0.setText(TextUtils.capString(n0, MAX_RULER_NAME_LEN));
                displayInfo(rulerCell, rulerInfo);
            }
            case RULER_ATTACH_1 -> {
                String n1 = (String) data[0];
                rulerName1.setText(TextUtils.capString(n1, MAX_RULER_NAME_LEN));
                displayInfo(rulerCell, rulerInfo);
            }
            case RULER_CLEAR -> {
                rulerName0.setText("-");
                rulerName1.setText("-");
                rulerDist.setText(I18n.msg("gui.sc.distance") + ": -");
                hideInfo(rulerCell);
            }
            case RULER_DIST -> {
                String rd = (String) data[1];
                rulerDist.setText(I18n.msg("gui.sc.distance") + ": " + rd);
            }
            case PER_OBJECT_VISIBILITY_CMD -> {
                if (source != objectVisibility) {
                    if (data[0] instanceof IVisibilitySwitch vs) {
                        String name = (String) data[1];
                        if (vs == currentFocus && currentFocus.hasName(name)) {
                            boolean visible = (boolean) data[2];
                            objectVisibility.setCheckedNoFire(!visible);
                        }
                    }

                    if (data[0] instanceof Entity entity) {
                        String name = (String) data[1];
                        if (currentFocus == view && view.getEntity() == entity && currentFocus.hasName(name)) {
                            boolean visible = (boolean) data[2];
                            objectVisibility.setCheckedNoFire(!visible);
                        }
                    }
                }
            }
            case LABEL_DISPLAY_CMD -> {
                if (source != forceLabel) {
                    if (data[0] instanceof Entity entity) {
                        String name = (String) data[1];
                        if (currentFocus == view && view.getEntity() == entity && (name == null || currentFocus.hasName(name))) {
                            var newState = (LabelDisplay) data[2];
                            this.forceLabel.setCheckedNoFire(newState == LabelDisplay.ALWAYS);
                        }
                    }
                }

            }
            default -> {
            }
        }

    }

    public void programmaticUpdate() {
        ICamera camera = GaiaSky.instance.getICamera();
        notify(Event.CAMERA_MODE_CMD, this, camera.getMode());
        if (camera.getMode().isFocus()) {
            notify(Event.FOCUS_CHANGED, this, camera.getFocus());
        }
    }

    private void displayInfo(Cell<?> cell,
                             Actor info) {
        cell.setActor(info);
        pack();
    }

    @SuppressWarnings({"rawtypes"})
    private void hideInfo(Cell cell) {
        cell.clearActor();
        pack();
    }

    public void dispose() {
        unsubscribe();
    }

    @Override
    public void update() {

    }

}
