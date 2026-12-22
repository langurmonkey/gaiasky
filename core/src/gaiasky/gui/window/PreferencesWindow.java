/*
 * Copyright (c) 2023-2024 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.gui.window;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Graphics.DisplayMode;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.controllers.Controllers;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Action;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.EventListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import gaiasky.GaiaSky;
import gaiasky.data.util.GlobalResources;
import gaiasky.event.Event;
import gaiasky.event.EventManager;
import gaiasky.event.IObserver;
import gaiasky.gui.beans.*;
import gaiasky.gui.datasets.DatasetManagerWindow;
import gaiasky.gui.main.GSKeys;
import gaiasky.gui.main.GamepadMappings;
import gaiasky.gui.main.KeyBindings;
import gaiasky.gui.main.KeyBindings.ProgramAction;
import gaiasky.render.ElementsPath;
import gaiasky.render.gdx.loader.WarpMeshReader;
import gaiasky.render.process.CubemapResolution;
import gaiasky.util.*;
import gaiasky.util.Logger.Log;
import gaiasky.util.Settings.*;
import gaiasky.util.Settings.PostprocessSettings.AntialiasType;
import gaiasky.util.Settings.ProgramSettings.ModeCubemapSettings.ResolutionMode;
import gaiasky.util.color.ColorUtils;
import gaiasky.util.datadesc.DatasetGroup;
import gaiasky.util.datadesc.DatasetUtils;
import gaiasky.util.i18n.I18n;
import gaiasky.util.math.MathUtilsDouble;
import gaiasky.util.parse.Parser;
import gaiasky.util.scene2d.*;
import gaiasky.util.screenshot.ImageRenderer;
import gaiasky.util.validator.*;
import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;

/**
 * The preferences window exposes the system settings to the user.
 */
public class PreferencesWindow extends GenericDialog implements IObserver {
    private static final Log logger = Logger.getLogger(PreferencesWindow.class);
    /** Quality factors offered for the automatic cubemap side resolution. */
    private static final float[] CUBEMAP_QUALITIES = {0.7f, 0.85f, 1f, 1.25f};
    private static final String[] CUBEMAP_QUALITY_NAMES = {"0.7", "0.85", "1.0", "1.25"};

    private final Array<OwnLabel> labels;

    private final DecimalFormat nf3;
    private final GlobalResources globalResources;
    // This flag is active when the dialog is called from the welcome screen.
    private final boolean welcomeScreen;
    private OwnCheckBox fullScreen;
    private OwnCheckBox windowed;
    private OwnCheckBox maxFps;
    private OwnCheckBox multithreadCb;
    private OwnCheckBox lodFadeCb;
    private OwnCheckBox cbAutoFrameOutput;
    private OwnCheckBox cbAutoHideUI;
    private OwnCheckBox real;
    private OwnCheckBox invertX;
    private OwnCheckBox invertY;
    private OwnSliderReset gamepadSmoothing;
    private OwnCheckBox highAccuracyPositions;
    private OwnCheckBox showNameConflicts;
    private OwnCheckBox pullCloudData;
    private OwnCheckBox shadowsCb;
    private OwnCheckBox displayNotifications;
    private OwnCheckBox displayTimeNoUi;
    private OwnCheckBox pointerCoords;
    private OwnCheckBox modeChangeInfo;
    private OwnCheckBox debugInfo;
    private OwnCheckBox crosshairFocus;
    private OwnCheckBox crosshairClosest;
    private OwnCheckBox crosshairHome;
    private OwnCheckBox pointerGuides;
    private OwnCheckBox newUI;
    private OwnCheckBox exitConfirmation;
    private OwnCheckBox recGridProjectionLines;
    private OwnCheckBox frameCoordinates;
    private OwnCheckBox dynamicResolution;
    private OwnCheckBox ssr;
    private OwnCheckBox eclipses;
    private OwnCheckBox eclipseOutlines;
    private OwnCheckBox starDistanceScaling;
    private OwnCheckBox motionTrails;
    private OwnCheckBox shaderCache;
    private OwnCheckBox saveTextures;
    private OwnCheckBox restEnabled;
    private OwnCheckBox restLoopbackOnly;
    private OwnSelectBox<DisplayMode> fullScreenResolutions;
    private OwnSelectBox<ComboBoxBean<Integer>> graphicsQuality;
    private OwnSelectBox<ComboBoxBean<Integer>> antiAlias;
    private OwnSelectBox<ComboBoxBean<Integer>> lineRenderer;
    private OwnSelectBox<ComboBoxBean<Integer>> numThreads;
    private OwnSelectBox<ComboBoxBean<Integer>> screenshotMode;
    private OwnSelectBox<ComboBoxBean<Integer>> screenshotFormat;
    private OwnSelectBox<ComboBoxBean<Integer>> frameOutputMode;
    private OwnSelectBox<ComboBoxBean<Integer>> frameOutputFormat;
    private OwnSelectBox<ComboBoxBean<Integer>> nShadows;
    private OwnSelectBox<ComboBoxBean<Integer>> distUnitsSelect;
    private OwnSelectBox<ComboBoxBean<Integer>> toneMappingSelect;
    private OwnSelectBox<ComboBoxBean<Integer>> starTexIndex;
    private OwnSelectBox<ComboBoxBean<Integer>> glowTexIndex;
    private OwnSelectBox<LangComboBoxBean> lang;
    private OwnSelectBox<ElevationComboBoxBean> elevationSb;
    private OwnSelectBox<String> recGridOrigin, recGridStyle, elementsPathSelect;
    private OwnSelectBox<FileComboBoxBean> gamepadMappings;
    private OwnSelectBox<ReprojectionMode> reprojectionMode;
    private OwnSelectBox<UpscaleFilter> upscaleFilter;
    private OwnTextField fadeTimeField, widthField, heightField, ssWidthField, ssHeightField, frameOutputPrefix, frameOutputFps, foWidthField, foHeightField, camRecFps, smResolution, maxFpsInput, evwField, evhField;
    private OwnSliderReset minimapSize;
    private OwnSliderReset uiScale;
    private OwnSliderReset lensFlare;
    private OwnSliderReset bloomEffect;
    private OwnSliderReset unsharpMask;
    private OwnSliderReset chromaticAberration;
    private OwnSliderReset filmGrain;
    private OwnSliderReset svtCacheSize;
    private OwnSliderReset backBufferScale;
    private OwnSliderReset lowResBufferScale;
    private OwnSliderReset lowResBufferMaxHeight;
    private OwnSliderReset motionBlur;
    private OwnSliderReset tessQuality;
    private OwnSliderReset celestialSphereIndexOfRefraction;
    private OwnSliderReset pointerGuidesWidth;
    private OwnSliderReset lodTransitions;
    private OwnSliderReset velocityVectors;
    private OwnSliderReset screenshotQuality;
    private OwnSliderReset frameQuality;
    private OwnSliderReset pgResolution;
    private OwnSliderReset cmResolution;
    private OwnSliderReset plResolution;
    private OwnSelectBox<ComboBoxBean<ResolutionMode>> cmResolutionMode, plResolutionMode;
    private OwnSelectBox<ComboBoxBean<Float>> cmResolutionQuality, plResolutionQuality;
    private OwnLabel cmResolutionModeLabel, plResolutionModeLabel, cmQualityLabel, plQualityLabel, cmResolutionLabel, plResolutionLabel;
    // Last automatic/manual state shown, and the manual value before switching to automatic.
    private Boolean cubemapResolutionAuto;
    private int cubemapManualResolution = -1;
    private OwnTextButton screenshotsLocation, frameOutputLocation, meshWarpFileLocation;
    private OwnTextField restPort, urlTap, urlSingleSource, urlSimbad, sesameUrl;
    /** Text area that holds the data mirrors, one per line. */
    private OwnTextArea dataMirrors;
    /** Single line that reports the result of the URL tests. */
    private OwnLabel urlTestResult;
    /** Value of each URL field that last passed its connectivity test, by field or mirror. */
    private final Map<Object, String> validatedUrls = new HashMap<>();
    /** Value of each data mirror that last failed its test, so it is not requested in a loop. */
    private final Map<Object, String> failedUrls = new HashMap<>();
    /** Whether a batch of URL tests is running, so the accept waits for it. */
    private boolean urlTestsRunning;
    /** Data descriptor URL that answered in each data mirror that passed its test. */
    private final Map<String, String> mirrorDescriptors = new HashMap<>();
    /** Data mirrors that failed the running batch. */
    private final Set<String> mirrorsFailed = new HashSet<>();
    /** Data mirrors as they were when the dialog opened, so unchanged ones need no test. */
    private List<String> initialMirrors = new ArrayList<>();
    private OwnCheckBox sesameNameDiscovery;
    private Path screenshotsPath, frameOutputPath, meshWarpFilePath;
    private OwnLabel frameSequenceNumber, tessQualityLabel;
    private ColorPicker pointerGuidesColor, anaglyphCustomLeft, anaglyphCustomRight, accentColor;
    private Cell<?> noticeHiResCell, restServerStatusCell;
    private Table controllersTable;
    // Backup values.
    private ToneMapping toneMappingBak;
    private float brightnessBak, contrastBak, hueBak, saturationBak, gammaBak, exposureBak, bloomBak, unsharpMaskBak, aberrationBak,
            lensFlareBak, filmGrainBak, stereoKBak, stereoIpdBak, stereoSdBak, plApertureBak, plAngleBak,
            autoKeyBak, autoStopsBak, autoAdaptUpBak, autoAdaptDownBak;
    private boolean lightGlowBak, lightShaftsBak, debugInfoBak, frameCoordinatesBak;
    private float[] accentColorBak;
    private int aaQuality, AAQualityBak;
    private ReprojectionMode reprojectionBak;
    private UpscaleFilter upscaleFilterBak;
    private AtomicBoolean vsyncValue;

    public PreferencesWindow(Stage stage,
                             Skin skin,
                             GlobalResources globalResources) {
        this(stage, skin, globalResources, false);
    }

    public PreferencesWindow(Stage stage,
                             Skin skin,
                             GlobalResources globalResources,
                             boolean welcomeScreen) {
        super(I18n.msg("gui.settings") + " - " + GaiaSky.settings().version.version + " - " + I18n.msg("gui.build", GaiaSky.settings().version.build),
              skin,
              stage);

        this.tabContents = new Array<>();
        this.labels = new Array<>();
        this.globalResources = globalResources;
        this.welcomeScreen = welcomeScreen;

        this.nf3 = new DecimalFormat("0.000");

        setAcceptText(I18n.msg("gui.saveprefs"));
        setCancelText(I18n.msg("gui.cancel"));

        // Build UI.
        buildSuper();

        EventManager.instance.subscribe(this, Event.CONTROLLER_CONNECTED_INFO, Event.CONTROLLER_DISCONNECTED_INFO);
        EventManager.instance.subscribe(this, Event.INVERT_Y_CMD, Event.INVERT_X_CMD, Event.GAMEPAD_SMOOTHING_CMD, Event.WINDOW_RESOLUTION_INFO);
        EventManager.instance.subscribe(this, Event.REST_SERVER_STATUS_INFO);
    }

    private OwnTextIconButton createTab(String title,
                                        Image img,
                                        Skin skin) {
        OwnTextIconButton tab = new OwnTextIconButton(TextUtils.capString(title, 26), Align.left, img, skin, "toggle-big");
        tab.setTooltip(title);
        tab.pad(pad10);
        tab.setWidth(480f);
        return tab;
    }

    /**
     * Adds a new group to the given container with the given label and content.
     *
     * @param container The container table.
     * @param title     The title label.
     * @param content   The content group.
     * @param padTop    Padding to the above element.
     */
    private void addContentGroup(Table container,
                                 Label title,
                                 WidgetGroup content,
                                 float padTop) {
        container.add(title).left().padTop(padTop).row();
        container.add(new Separator(skin, "small")).bottom().left().expandX().fillX().padBottom(pad20).row();
        container.add(content).left().row();
    }

    /**
     * Adds a new group to the given container with the given label and content.
     *
     * @param container The container table.
     * @param title     The title label.
     * @param content   The content group.
     */
    private void addContentGroup(Table container,
                                 Label title,
                                 WidgetGroup content) {
        addContentGroup(container, title, content, pad34 * 2f);
    }

    @Override
    protected void build() {
        final float taWidth = 960f;
        final float inputSmallWidth = 283f;
        final float inputWidth = 600f;
        final float selectWidth = 600f;
        final float scrollHeight = 640f;
        final float controlsScrollWidth = 1430f;
        final float controlsScrollHeight = 600f;
        final float sliderWidth = 600f;
        final float buttonHeight = 40f;

        var settings = GaiaSky.settings();
        boolean safeMode = settings.program.safeMode;
        boolean vr = settings.runtime.openXr;

        // Create the tab buttons
        Table tabsTable = new Table(skin);
        tabsTable.align(Align.left | Align.top);

        OwnTextIconButton tabGraphics = createTab(I18n.msg("gui.graphics"), new Image(skin.getDrawable("iconic-bolt")), skin);
        OwnTextIconButton tabScene = createTab(I18n.msg("gui.ui.scene.settings"), new Image(skin.getDrawable("iconic-compass")), skin);
        OwnTextIconButton tabUI = createTab(I18n.msg("gui.ui.interface"), new Image(skin.getDrawable("iconic-browser")), skin);
        OwnTextIconButton tabPerformance = createTab(I18n.msg("gui.performance"), new Image(skin.getDrawable("iconic-dial")), skin);
        OwnTextIconButton tabControls = createTab(I18n.msg("gui.controls"), new Image(skin.getDrawable("iconic-laptop")), skin);
        OwnTextIconButton tabScreenshots = createTab(I18n.msg("gui.screenshots"), new Image(skin.getDrawable("iconic-image")), skin);
        OwnTextIconButton tabFrames = createTab(I18n.msg("gui.frameoutput.title"), new Image(skin.getDrawable("iconic-layers")), skin);
        OwnTextIconButton tabCamera = createTab(I18n.msg("gui.camerarec.title"), new Image(skin.getDrawable("iconic-camera-slr")), skin);
        OwnTextIconButton tabStereo = createTab(I18n.msg("gui.stereo.title"), new Image(skin.getDrawable("3d-icon")), skin);
        OwnTextIconButton tab360 = createTab(I18n.msg("gui.360.title"), new Image(skin.getDrawable("cubemap-icon")), skin);
        OwnTextIconButton tabPlanetarium = createTab(I18n.msg("gui.planetarium.title"), new Image(skin.getDrawable("dome-icon")), skin);
        OwnTextIconButton tabData = createTab(I18n.msg("gui.data"), new Image(skin.getDrawable("iconic-clipboard")), skin);
        OwnTextIconButton tabConnections = createTab(I18n.msg("gui.connections"), new Image(skin.getDrawable("iconic-wifi")), skin);
        OwnTextIconButton tabSystem = createTab(I18n.msg("gui.system"), new Image(skin.getDrawable("iconic-terminal")), skin);

        tabsTable.add(tabGraphics).row();
        tabsTable.add(tabScene).row();
        tabsTable.add(tabUI).row();
        tabsTable.add(tabPerformance).row();
        tabsTable.add(tabControls).row();
        tabsTable.add(tabScreenshots).row();
        tabsTable.add(tabFrames).row();
        tabsTable.add(tabCamera).row();
        tabsTable.add(tabStereo).row();
        tabsTable.add(tab360).row();
        tabsTable.add(tabPlanetarium).row();
        tabsTable.add(tabData).row();
        tabsTable.add(tabConnections).row();
        tabsTable.add(tabSystem).row();
        content.add(tabsTable).align(Align.left | Align.top).padLeft(pad10);

        tabButtons = new Array<>();
        tabButtons.add(tabGraphics);
        tabButtons.add(tabScene);
        tabButtons.add(tabUI);
        tabButtons.add(tabPerformance);
        tabButtons.add(tabControls);
        tabButtons.add(tabScreenshots);
        tabButtons.add(tabFrames);
        tabButtons.add(tabCamera);
        tabButtons.add(tabStereo);
        tabButtons.add(tab360);
        tabButtons.add(tabPlanetarium);
        tabButtons.add(tabData);
        tabButtons.add(tabConnections);
        tabButtons.add(tabSystem);

        // Create the tab content. Just using images here for simplicity.
        tabStack = new Stack();

        IValidator widthValidator = new IntValidator(100, 10000);
        IValidator heightValidator = new IntValidator(100, 10000);

        /*
         * ==== GRAPHICS ====
         */
        Table contentGraphicsTable = new Table(skin);
        OwnScrollPane contentGraphics = new OwnScrollPane(contentGraphicsTable, skin, "minimalist-nobg");
        contentGraphics.setHeight(scrollHeight);
        contentGraphics.setScrollingDisabled(true, false);
        contentGraphics.setFadeScrollBars(false);
        contentGraphicsTable.align(Align.top | Align.left);

        // PRESETS
        {
            Label titlePresets = new OwnLabel(I18n.msg("gui.presets"), skin, "header");
            Table presets = new Table();

            float buttonWidth = 200f;
            // Low
            OwnTextButton low = new OwnTextButton(I18n.msg("gui.presets.low"), skin);
            low.setWidth(buttonWidth);
            low.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event,
                                    Actor actor) {
                    /* PRESET LOW */

                    // Low graphics quality.
                    graphicsQuality.setSelectedIndex(GraphicsQuality.LOW.ordinal());
                    // No anti-aliasing.
                    antiAlias.setSelectedIndex(idxAa(AntialiasType.NONE));
                    aaQuality = 0;
                    // Legacy line style.
                    lineRenderer.setSelectedIndex(LineMode.GL_LINES.ordinal());
                    // Lens flare.
                    lensFlare.setValue(0f);
                    GaiaSky.settings().postprocess.lensFlare.type = LensFlareType.SIMPLE;
                    // No bloom.
                    bloomEffect.setValue(0f);
                    // No unsharp mask.
                    unsharpMask.setValue(0f);
                    // No chromatic aberration.
                    chromaticAberration.setValue(0f);
                    // No film grain.
                    filmGrain.setValue(0f);
                    // No elevation representation.
                    elevationSb.setSelectedIndex(ElevationType.NONE.ordinal());
                    // No shadows.
                    shadowsCb.setChecked(false);
                    // No motion blur.
                    motionBlur.setValue(0f);
                    // No HDR tone mapping.
                    toneMappingSelect.setSelectedIndex(ToneMapping.NONE.ordinal());
                }
            });
            low.pad(pad10, pad20, pad10, pad20);
            low.addListener(new OwnTextTooltip(I18n.msg("gui.presets.low.info"), skin));
            // Medium
            OwnTextButton medium = new OwnTextButton(I18n.msg("gui.presets.med"), skin);
            medium.setWidth(buttonWidth);
            medium.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event,
                                    Actor actor) {
                    /* PRESET MEDIUM */

                    // Normal graphics quality.
                    graphicsQuality.setSelectedIndex(GraphicsQuality.NORMAL.ordinal());
                    // SMAA anti-aliasing.
                    antiAlias.setSelectedIndex(idxAa(AntialiasType.SMAA));
                    aaQuality = 1;
                    // Polyline quadstrip line style.
                    lineRenderer.setSelectedIndex(LineMode.POLYLINE_QUADSTRIP.ordinal());
                    // Simple lens flare.
                    lensFlare.setValue(1f);
                    GaiaSky.settings().postprocess.lensFlare.type = LensFlareType.SIMPLE;
                    // Vertex displacement elevation representation.
                    elevationSb.setSelectedIndex(ElevationType.REGULAR.ordinal());
                    // 5 shadows, 1024.
                    shadowsCb.setChecked(true);
                    nShadows.setSelectedIndex(4);
                    if (smResolution.getDoubleValue(0) < 1024) {
                        smResolution.setText("1024");
                    }
                }
            });
            medium.pad(pad10, pad20, pad10, pad20);
            medium.addListener(new OwnTextTooltip(I18n.msg("gui.presets.med.info"), skin));
            // High
            OwnTextButton high = new OwnTextButton(I18n.msg("gui.presets.high"), skin);
            high.setWidth(buttonWidth);
            high.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event,
                                    Actor actor) {
                    /* PRESET HIGH */

                    // Normal graphics quality.
                    graphicsQuality.setSelectedIndex(GraphicsQuality.HIGH.ordinal());
                    // SMAA anti-aliasing.
                    antiAlias.setSelectedIndex(idxAa(AntialiasType.SMAA));
                    aaQuality = 2;
                    // Polyline quadstrip line style.
                    lineRenderer.setSelectedIndex(LineMode.POLYLINE_QUADSTRIP.ordinal());
                    // Complex lens flare.
                    lensFlare.setValue(1f);
                    GaiaSky.settings().postprocess.lensFlare.type = LensFlareType.COMPLEX;
                    // Tessellation elevation representation.
                    elevationSb.setSelectedIndex(settings.runtime.tessellation ? ElevationType.TESSELLATION.ordinal() : ElevationType.REGULAR.ordinal());
                    // 6 shadows, 2048.
                    shadowsCb.setChecked(true);
                    nShadows.setSelectedIndex(5);
                    if (smResolution.getDoubleValue(0) < 2048) {
                        smResolution.setText("2048");
                    }
                }
            });
            high.pad(pad10, pad20, pad10, pad20);
            high.addListener(new OwnTextTooltip(I18n.msg("gui.presets.high.info"), skin));

            presets.add(low).left().padRight(pad34).padBottom(pad10);
            presets.add(new OwnLabel(TextUtils.breakCharacters(I18n.msg("gui.presets.low.info"), 80), skin)).left().padBottom(pad10).padRight(pad34);
            presets.add(getRequiresRestartLabel()).left().padBottom(pad10).row();
            presets.add(medium).center().padRight(pad34).padBottom(pad10);
            presets.add(new OwnLabel(TextUtils.breakCharacters(I18n.msg("gui.presets.med.info"), 80), skin)).left().padBottom(pad10).padRight(pad34);
            presets.add(getRequiresRestartLabel()).left().padBottom(pad10).row();
            presets.add(high).center().padRight(pad34).padBottom(pad10);
            presets.add(new OwnLabel(TextUtils.breakCharacters(I18n.msg("gui.presets.high.info"), 80), skin)).left().padBottom(pad10).padRight(pad34);
            presets.add(getRequiresRestartLabel()).left().padBottom(pad10).row();

            // Add to content
            addContentGroup(contentGraphicsTable, titlePresets, presets, 0f);
        }

        // RESOLUTION/MODE
        {
            Label titleResolution = new OwnLabel(I18n.msg("gui.resolutionmode"), skin, "header");
            Table mode = new Table();

            // Full screen mode resolutions
            Array<DisplayMode> modes = new Array<>(Gdx.graphics.getDisplayModes());
            modes.sort((o1, o2) -> Integer.compare(o2.height * o2.width, o1.height * o1.width));
            fullScreenResolutions = new OwnSelectBox<>(skin);
            fullScreenResolutions.setWidth(selectWidth);
            fullScreenResolutions.setItems(modes);

            DisplayMode selectedMode = null;
            for (DisplayMode dm : modes) {
                if (dm.width == settings.graphics.fullScreen.resolution[0] && dm.height == settings.graphics.fullScreen.resolution[1] && dm.bitsPerPixel == settings.graphics.fullScreen.bitDepth && dm.refreshRate == settings.graphics.fullScreen.refreshRate) {
                    selectedMode = dm;
                    break;
                }
            }
            if (selectedMode != null) {
                fullScreenResolutions.setSelected(selectedMode);
            }

            // Get current resolution
            Table windowedResolutions = new Table(skin);
            widthField = new OwnTextField("", skin, widthValidator);
            widthField.setWidth(inputSmallWidth);
            heightField = new OwnTextField("", skin, heightValidator);
            heightField.setWidth(inputSmallWidth);
            OwnLabel xLabel = new OwnLabel("×", skin);
            populateWidthHeight(false);

            windowedResolutions.add(widthField).left().padRight(pad10);
            windowedResolutions.add(xLabel).left().padRight(pad10);
            windowedResolutions.add(heightField).left().row();

            // Radio buttons
            fullScreen = new OwnCheckBox(I18n.msg("gui.fullscreen"), skin, "radio", pad10);
            fullScreen.addListener(event -> {
                if (event instanceof ChangeEvent) {
                    selectFullscreen(fullScreen.isChecked(), widthField, heightField, fullScreenResolutions, xLabel);
                    return true;
                }
                return false;
            });
            fullScreen.setChecked(settings.graphics.fullScreen.active);

            windowed = new OwnCheckBox(I18n.msg("gui.windowed"), skin, "radio", pad10);
            windowed.addListener(event -> {
                if (event instanceof ChangeEvent) {
                    selectFullscreen(!windowed.isChecked(), widthField, heightField, fullScreenResolutions, xLabel);
                    return true;
                }
                return false;
            });
            windowed.setChecked(!settings.graphics.fullScreen.active);
            selectFullscreen(settings.graphics.fullScreen.active, widthField, heightField, fullScreenResolutions, xLabel);

            new ButtonGroup<>(fullScreen, windowed);

            // VSYNC
            OwnLabel vsyncLabel = new OwnLabel(I18n.msg("gui.vsync"), skin);
            OwnCheckBox vSync = new OwnCheckBox("", skin);
            vSync.setName("V-sync");
            vSync.setChecked(settings.graphics.vsync);
            vsyncValue = new AtomicBoolean(settings.graphics.vsync);
            vSync.addListener(e -> {
                if (e instanceof ChangeEvent ce) {
                    vsyncValue.set(((OwnCheckBox) ce.getTarget()).isChecked());
                    return true;
                }
                return false;
            });

            // LIMIT FPS
            IValidator limitFpsValidator = new DoubleValidator(Constants.MIN_FPS, Constants.MAX_FPS);
            double limitFps = settings.graphics.fpsLimit <= 0 ? 60 : settings.graphics.fpsLimit;
            this.maxFpsInput = new OwnTextField(nf3.format(MathUtilsDouble.clamp(limitFps, Constants.MIN_FPS, Constants.MAX_FPS)),
                                                skin,
                                                limitFpsValidator);
            this.maxFpsInput.setDisabled(settings.graphics.fpsLimit <= 0);

            OwnLabel maxFpsLabel = new OwnLabel(I18n.msg("gui.limitfps"), skin);
            maxFps = new OwnCheckBox("", skin);
            maxFps.setChecked(settings.graphics.fpsLimit > 0);
            maxFps.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    enableComponents(maxFps.isChecked(), this.maxFpsInput);
                    return true;
                }
                return false;
            });
            HorizontalGroup maxFpsGroup = new HorizontalGroup();
            maxFpsGroup.space(pad18);
            maxFpsGroup.addActor(maxFps);
            maxFpsGroup.addActor(this.maxFpsInput);

            labels.addAll(vsyncLabel, maxFpsLabel);

            mode.add(fullScreen).left().padRight(pad18);
            mode.add(fullScreenResolutions).left().row();
            mode.add(windowed).left().padRight(pad18).padTop(pad18).padBottom(pad18);
            mode.add(windowedResolutions).left().padTop(pad18).padBottom(pad18).row();
            mode.add(vsyncLabel).left().padRight(pad34).padBottom(pad10);
            mode.add(vSync).left().padBottom(pad10).row();
            mode.add(maxFpsLabel).left().padRight(pad34).padBottom(pad10);
            mode.add(maxFpsGroup).left().padBottom(pad10).row();

            // Add to content
            addContentGroup(contentGraphicsTable, titleResolution, mode);
        }

        // EXTERNAL VIEW SETTINGS
        if (GaiaSky.instance.isExternalView()) {
            var externalView = GaiaSky.instance.gaiaSkyView;
            var titleExternal = new OwnLabel(I18n.msg("gui.extview.settings"), skin, "header");
            var extView = new Table();

            // Window Size
            var winSizeLabel = new OwnLabel(I18n.msg("gui.extview.windowsize"), skin);

            var extViewSize = new Table(skin);
            evwField = new OwnTextField("", skin, widthValidator);
            evwField.setWidth(inputSmallWidth);
            evhField = new OwnTextField("", skin, heightValidator);
            evhField.setWidth(inputSmallWidth);
            var xxLabel = new OwnLabel("×", skin);
            populateWidthHeight(true, evwField, evhField, externalView.graphics);

            extViewSize.add(evwField).left().padRight(pad10);
            extViewSize.add(xxLabel).left().padRight(pad10);
            extViewSize.add(evhField).left().row();

            // Resolution info
            var resolutionLabel = new OwnLabel(I18n.msg("gui.extview.resolution"), skin);

            float w = (float) (Gdx.graphics.getWidth() * GaiaSky.settings().graphics.backBufferScale);
            float h = (float) (Gdx.graphics.getHeight() * GaiaSky.settings().graphics.backBufferScale);
            var resInfo = TextUtils.breakCharacters(I18n.msg("gui.extview.resolution.info",
                                                             Integer.toString(MathUtils.round(w)),
                                                             Integer.toString(MathUtils.round(h))), 45);
            var infoLabel = new OwnLabel(resInfo, skin);

            labels.add(winSizeLabel, resolutionLabel);

            extView.add(winSizeLabel).left().padRight(pad18);
            extView.add(extViewSize).left().padBottom(pad18).row();
            extView.add(resolutionLabel).left().padTop(pad18).padRight(pad18);
            extView.add(infoLabel).left().padTop(pad18).row();

            addContentGroup(contentGraphicsTable, titleExternal, extView);
        }

        // GRAPHICS SETTINGS
        {
            var titleGraphics = new OwnLabel(I18n.msg("gui.graphicssettings"), skin, "header");
            var graphics = new Table();

            var graphicsQualityLabel = new OwnLabel(I18n.msg("gui.gquality"), skin);
            graphicsQualityLabel.addListener(new OwnTextTooltip(I18n.msg("gui.gquality.info"), skin));

            ComboBoxBean<Integer>[] gqs = new ComboBoxBean[GraphicsQuality.values().length];
            int i = 0;
            for (GraphicsQuality q : GraphicsQuality.values()) {
                gqs[i] = new ComboBoxBean<Integer>(I18n.msg(q.key), q.ordinal());
                i++;
            }
            graphicsQuality = new OwnSelectBox<>(skin);
            graphicsQuality.setItems(gqs);
            graphicsQuality.setWidth(selectWidth);
            graphicsQuality.setSelected(gqs[settings.graphics.quality.ordinal()]);
            graphicsQuality.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    ComboBoxBean<Integer> s = graphicsQuality.getSelected();
                    GraphicsQuality gq = GraphicsQuality.values()[s.value];
                    if ((DatasetGroup.localDataDescriptor == null || !DatasetGroup.localDataDescriptor.datasetPresent(Constants.HI_RES_TEXTURES_DATASET_KEY)) && (gq.isHigh() || gq.isUltra())) {
                        // Show notice
                        // Hi resolution textures notice
                        if (noticeHiResCell != null && noticeHiResCell.getActor() == null) {
                            String infoString = I18n.msg("gui.gquality.hires.info") + "\n";
                            int lines1 = GlobalResources.countOccurrences(infoString, '\n');
                            OwnTextArea noticeHiRes = new OwnTextArea(infoString, skin, "info");
                            noticeHiRes.setDisabled(true);
                            noticeHiRes.setPrefRows(lines1 + 1);
                            noticeHiRes.setWidth(1200f);
                            noticeHiRes.clearListeners();
                            noticeHiResCell.setActor(noticeHiRes);
                        }
                    } else {
                        // Hide notice
                        if (noticeHiResCell != null) {
                            noticeHiResCell.setActor(null);
                        }

                    }
                }
                return false;
            });

            OwnImageButton gQualityTooltip = new OwnImageButton(skin, "tooltip");
            gQualityTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.gquality.info"), skin));

            // AA
            OwnLabel aaLabel = new OwnLabel(I18n.msg("gui.aa"), skin);
            aaLabel.addListener(new OwnTextTooltip(I18n.msg("gui.aa.info"), skin));

            ComboBoxBean[] aas = new ComboBoxBean[]{new ComboBoxBean<>(I18n.msg("gui.aa.no"), AntialiasType.NONE.getAACode()),
                    new ComboBoxBean<>(I18n.msg("gui.aa.smaa"), AntialiasType.SMAA.getAACode()),
                    new ComboBoxBean<>(I18n.msg("gui.aa.fxaa"), AntialiasType.FXAA.getAACode()),
                    new ComboBoxBean<>(I18n.msg("gui.aa.nfaa"), AntialiasType.NFAA.getAACode())};
            antiAlias = new OwnSelectBox<>(skin);
            antiAlias.setItems(aas);
            antiAlias.setWidth(selectWidth);
            antiAlias.setSelected(aas[idxAa(settings.postprocess.antialiasing.type)]);
            aaQuality = settings.postprocess.antialiasing.quality;

            OwnImageButton aaTooltip = new OwnImageButton(skin, "tooltip");
            aaTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.aa.info"), skin));

            // LINE RENDERER
            OwnLabel lrLabel = new OwnLabel(I18n.msg("gui.linerenderer"), skin);
            ComboBoxBean[] lineRenderers = new ComboBoxBean[]{new ComboBoxBean(I18n.msg("gui.linerenderer.quads"),
                                                                               LineMode.POLYLINE_QUADSTRIP.ordinal()),
                    new ComboBoxBean(I18n.msg("gui.linerenderer.lines"), LineMode.GL_LINES.ordinal())};
            lineRenderer = new OwnSelectBox<>(skin);
            lineRenderer.setItems(lineRenderers);
            lineRenderer.setWidth(selectWidth);
            lineRenderer.setSelected(lineRenderers[settings.scene.renderer.line.mode.ordinal()]);
            // Disable in safe mode
            lrLabel.setDisabled(safeMode);
            lineRenderer.setDisabled(safeMode);

            // BLOOM
            OwnLabel bloomLabel = new OwnLabel(I18n.msg("gui.bloom"), skin, "default");
            bloomEffect = new OwnSliderReset("", Constants.MIN_BLOOM, Constants.MAX_BLOOM, Constants.SLIDER_STEP_TINY, 0f, skin);
            bloomEffect.setTooltip(I18n.msg("gui.bloom"));
            bloomEffect.setName("bloom effect");
            bloomEffect.setWidth(sliderWidth);
            bloomEffect.setValue(settings.postprocess.bloom.intensity);
            bloomEffect.connect(Event.BLOOM_CMD);

            // UNSHARP MASK
            OwnLabel unsharpMaskLabel = new OwnLabel(I18n.msg("gui.unsharpmask"), skin, "default");
            unsharpMask = new OwnSliderReset("",
                                             Constants.MIN_UNSHARP_MASK_FACTOR,
                                             Constants.MAX_UNSHARP_MASK_FACTOR,
                                             Constants.SLIDER_STEP_TINY,
                                             0f,
                                             skin);
            unsharpMask.setTooltip(I18n.msg("gui.unsharpmask"));
            unsharpMask.setName("unsharp mask factor");
            unsharpMask.setWidth(sliderWidth);
            unsharpMask.setValue(settings.postprocess.unsharpMask.factor);
            unsharpMask.connect(Event.UNSHARP_MASK_CMD);

            // CHROMATIC ABERRATION
            OwnLabel chromaticAberrationLabel = new OwnLabel(I18n.msg("gui.chromaticaberration"), skin, "default");
            chromaticAberration = new OwnSliderReset("",
                                                     Constants.MIN_CHROMATIC_ABERRATION_AMOUNT,
                                                     Constants.MAX_CHROMATIC_ABERRATION_AMOUNT,
                                                     Constants.SLIDER_STEP_TINY * 0.1f,
                                                     0.003f,
                                                     skin);
            chromaticAberration.setTooltip(I18n.msg("gui.chromaticaberration"));
            chromaticAberration.setName("chromatic aberration amount");
            chromaticAberration.setWidth(sliderWidth);
            chromaticAberration.setValue(settings.postprocess.chromaticAberration.amount);
            chromaticAberration.connect(Event.CHROMATIC_ABERRATION_CMD);

            // FILM GRAIN
            OwnLabel filmGrainLabel = new OwnLabel(I18n.msg("gui.filmgrain"), skin, "default");
            filmGrain = new OwnSliderReset("",
                                           Constants.MIN_FILM_GRAIN_INTENSITY,
                                           Constants.MAX_FILM_GRAIN_INTENSITY,
                                           Constants.SLIDER_STEP_TINY * 0.1f,
                                           0f,
                                           skin);
            filmGrain.setTooltip(I18n.msg("gui.filmgrain"));
            filmGrain.setName("film grain intensity");
            filmGrain.setWidth(sliderWidth);
            filmGrain.setValue(settings.postprocess.filmGrain.intensity);
            filmGrain.connect(Event.FILM_GRAIN_CMD);

            // LABELS
            labels.addAll(graphicsQualityLabel, aaLabel, lrLabel, bloomLabel, chromaticAberrationLabel, filmGrainLabel);

            // LENS FLARE
            OwnLabel lensFlareLabel = new OwnLabel(I18n.msg("gui.lensflare"), skin);
            lensFlare = new OwnSliderReset("",
                                           Constants.MIN_LENS_FLARE_STRENGTH,
                                           Constants.MAX_LENS_FLARE_STRENGTH,
                                           Constants.SLIDER_STEP_TINY,
                                           1f,
                                           skin);
            lensFlare.setTooltip(I18n.msg("gui.lensflare"));
            lensFlare.setName("lens flare strength");
            lensFlare.setWidth(sliderWidth);
            lensFlare.setValue(settings.postprocess.lensFlare.strength);
            lensFlare.connect(Event.LENS_FLARE_CMD);

            // FADE TIME
            OwnLabel fadeTimeLabel = new OwnLabel(I18n.msg("gui.fadetime"), skin, "default");
            IValidator fadeTimeValidator = new LongValidator(Constants.MIN_FADE_TIME_MS, Constants.MAX_FADE_TIME_MS);
            fadeTimeField = new OwnTextField(Long.toString(settings.scene.fadeMs), skin, fadeTimeValidator);
            fadeTimeField.setWidth(inputWidth);
            OwnImageButton fadeTimeTooltip = new OwnImageButton(skin, "tooltip");
            fadeTimeTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.fadetime.info"), skin));

            graphics.add(graphicsQualityLabel).left().padRight(pad34).padBottom(pad10);
            graphics.add(graphicsQuality).left().padRight(pad18).padBottom(pad10);
            graphics.add(gQualityTooltip).left().padBottom(pad10).padRight(pad10);
            graphics.add(getRequiresRestartLabel()).left().padBottom(pad10).row();
            noticeHiResCell = graphics.add();
            noticeHiResCell.colspan(4).left().row();
            graphics.add(aaLabel).left().padRight(pad34).padBottom(pad10);
            graphics.add(antiAlias).left().padRight(pad18).padBottom(pad10);
            graphics.add(aaTooltip).colspan(2).left().padBottom(pad10).row();
            OwnImageButton lineTooltip = new OwnImageButton(skin, "tooltip");
            lineTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.linerenderer.info"), skin));
            graphics.add(lrLabel).left().padRight(pad34).padBottom(pad10);
            graphics.add(lineRenderer).left().padBottom(pad10);
            graphics.add(lineTooltip).colspan(2).left().padRight(pad10).padBottom(pad10).row();
            graphics.add(lensFlareLabel).left().padRight(pad34).padBottom(pad10);
            graphics.add(lensFlare).colspan(3).left().padBottom(pad10).row();
            graphics.add(bloomLabel).left().padRight(pad34).padBottom(pad10);
            graphics.add(bloomEffect).colspan(3).left().padBottom(pad10).row();
            graphics.add(unsharpMaskLabel).left().padRight(pad34).padBottom(pad10);
            graphics.add(unsharpMask).colspan(3).left().padBottom(pad10).row();
            graphics.add(chromaticAberrationLabel).left().padRight(pad34).padBottom(pad10);
            graphics.add(chromaticAberration).colspan(3).left().padBottom(pad10).row();
            graphics.add(filmGrainLabel).left().padRight(pad34).padBottom(pad10);
            graphics.add(filmGrain).colspan(3).left().padBottom(pad10).row();
            graphics.add(fadeTimeLabel).left().padRight(pad34).padBottom(pad10);
            graphics.add(fadeTimeField).left().padRight(pad18).padBottom(pad10);
            graphics.add(fadeTimeTooltip).colspan(2).left().padRight(pad34).padBottom(pad10).row();

            // Add to content
            addContentGroup(contentGraphicsTable, titleGraphics, graphics);
        }

        // ELEVATION
        {
            Label titleElevation = new OwnLabel(I18n.msg("gui.elevation.title"), skin, "header");
            Table elevation = new Table();

            // ELEVATION TYPE
            OwnLabel elevationTypeLabel = new OwnLabel(I18n.msg("gui.elevation.type"), skin);
            int tn = settings.runtime.tessellation ? ElevationType.values().length : ElevationType.values().length - 1;
            ElevationComboBoxBean[] elevationValues = new ElevationComboBoxBean[tn];
            int i = 0;
            for (ElevationType et : ElevationType.values()) {
                if (et == ElevationType.TESSELLATION && !settings.runtime.tessellation) {
                    continue;
                }
                elevationValues[i] = new ElevationComboBoxBean(I18n.msg("gui.elevation.type." + et.toString().toLowerCase(Locale.ROOT)), et);
                i++;
            }
            elevationSb = new OwnSelectBox<>(skin);
            elevationSb.setItems(elevationValues);
            elevationSb.setWidth(selectWidth);
            elevationSb.setSelectedIndex(GaiaSky.settings().scene.renderer.elevation.type.ordinal());
            elevationSb.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    enableComponents(elevationSb.getSelected().type.isTessellation(), tessQuality, tessQualityLabel);
                }
                return false;
            });
            // Disable in safe mode.
            elevationTypeLabel.setDisabled(safeMode);
            elevationSb.setDisabled(safeMode);

            // TESSELLATION QUALITY
            tessQualityLabel = new OwnLabel(I18n.msg("gui.elevation.tessellation.quality"), skin);
            tessQualityLabel.setDisabled(!settings.scene.renderer.elevation.type.isTessellation() || !settings.runtime.tessellation);

            tessQuality = new OwnSliderReset("", Constants.MIN_TESS_QUALITY, Constants.MAX_TESS_QUALITY, 0.1f, 1.5f, skin);
            tessQuality.setTooltip(I18n.msg("gui.elevation.tessellation.quality"));
            tessQuality.setDisabled(!settings.scene.renderer.elevation.type.isTessellation() || !settings.runtime.tessellation);
            tessQuality.setWidth(sliderWidth);
            tessQuality.setValue((float) settings.scene.renderer.elevation.quality);

            // LABELS
            labels.add(elevationTypeLabel, tessQualityLabel);

            elevation.add(elevationTypeLabel).left().padRight(pad34).padBottom(pad10);
            elevation.add(elevationSb).left().padRight(pad18).padBottom(pad10);
            elevation.add(getRequiresRestartLabel()).left().padBottom(pad10).row();
            elevation.add(tessQualityLabel).left().padRight(pad34).padBottom(pad10);
            elevation.add(tessQuality).left().padRight(pad18).padBottom(pad10);

            // Add to content
            addContentGroup(contentGraphicsTable, titleElevation, elevation);
        }

        // SHADOWS
        {
            Label titleShadows = new OwnLabel(I18n.msg("gui.graphics.shadows"), skin, "header");
            Table shadows = new Table();

            // SHADOW MAP RESOLUTION
            OwnLabel smResolutionLabel = new OwnLabel(I18n.msg("gui.graphics.shadows.resolution"), skin);
            smResolutionLabel.setDisabled(!settings.scene.renderer.shadow.active);
            IntValidator smResValidator = new IntValidator(128, GaiaSky.instance.maxTextureSize);
            smResolution = new OwnTextField(Integer.toString(MathUtils.clamp(settings.scene.renderer.shadow.resolution,
                                                                             128,
                                                                             GaiaSky.instance.maxTextureSize)), skin, smResValidator);
            smResolution.setWidth(inputWidth);
            smResolution.setDisabled(!settings.scene.renderer.shadow.active);

            // N SHADOWS
            OwnLabel nShadowsLabel = new OwnLabel("#" + I18n.msg("gui.graphics.shadows"), skin);
            nShadowsLabel.setDisabled(!settings.scene.renderer.shadow.active);

            int nSh = 10;
            ComboBoxBean[] nsh = new ComboBoxBean[nSh];
            IntStream.rangeClosed(1, nSh).forEach(s -> nsh[s - 1] = new ComboBoxBean(String.valueOf(s), s));

            nShadows = new OwnSelectBox<>(skin);
            nShadows.setItems(nsh);
            nShadows.setWidth(selectWidth);
            nShadows.setSelected(nsh[settings.scene.renderer.shadow.number - 1]);
            nShadows.setDisabled(!settings.scene.renderer.shadow.active);

            // ENABLE SHADOWS
            OwnLabel shadowsLabel = new OwnLabel(I18n.msg("gui.graphics.shadows.enable"), skin);
            shadowsCb = new OwnCheckBox("", skin);
            shadowsCb.setChecked(settings.scene.renderer.shadow.active);
            shadowsCb.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    // Enable or disable resolution
                    enableComponents(shadowsCb.isChecked(), smResolution, smResolutionLabel, nShadows, nShadowsLabel);
                    return true;
                }
                return false;
            });

            // LABELS
            labels.add(smResolutionLabel);

            shadows.add(shadowsLabel).left().padRight(pad34).padBottom(pad10);
            shadows.add(shadowsCb).left().padRight(pad18).padBottom(pad10).row();
            shadows.add(smResolutionLabel).left().padRight(pad34).padBottom(pad10);
            shadows.add(smResolution).left().padRight(pad18).padBottom(pad10).row();
            shadows.add(nShadowsLabel).left().padRight(pad34).padBottom(pad10);
            shadows.add(nShadows).left().padRight(pad18).padBottom(pad10);

            // Add to content
            addContentGroup(contentGraphicsTable, titleShadows, shadows);
        }

        // IMAGE LEVELS
        {
            Label titleDisplay = new OwnLabel(I18n.msg("gui.graphics.imglevels"), skin, "header");
            Table imageLevels = new Table();


            /* Brightness */
            OwnLabel brightnessLabel = new OwnLabel(I18n.msg("gui.brightness"), skin, "default");
            var brightness = new OwnSliderReset("", Constants.MIN_BRIGHTNESS, Constants.MAX_BRIGHTNESS, Constants.SLIDER_STEP_TINY, 0f, skin);
            brightness.setTooltip(I18n.msg("gui.brightness"));
            brightness.setName("brightness");
            brightness.setWidth(sliderWidth);
            brightness.setValue(settings.postprocess.levels.brightness);
            brightness.connect(Event.BRIGHTNESS_CMD);

            imageLevels.add(brightnessLabel).left().padRight(pad34).padBottom(pad10);
            imageLevels.add(brightness).left().padRight(pad18).padBottom(pad10).row();

            /* Contrast */
            OwnLabel contrastLabel = new OwnLabel(I18n.msg("gui.contrast"), skin, "default");
            var contrast = new OwnSliderReset("", Constants.MIN_CONTRAST, Constants.MAX_CONTRAST, Constants.SLIDER_STEP_TINY, 1f, skin);
            contrast.setTooltip(I18n.msg("gui.contrast"));
            contrast.setName("contrast");
            contrast.setWidth(sliderWidth);
            contrast.setValue(settings.postprocess.levels.contrast);
            contrast.connect(Event.CONTRAST_CMD);

            imageLevels.add(contrastLabel).left().padRight(pad34).padBottom(pad10);
            imageLevels.add(contrast).left().padRight(pad18).padBottom(pad10).row();

            /* Hue */
            OwnLabel hueLabel = new OwnLabel(I18n.msg("gui.hue"), skin, "default");
            var hue = new OwnSliderReset("", Constants.MIN_HUE, Constants.MAX_HUE, Constants.SLIDER_STEP_TINY, 1f, skin);
            hue.setTooltip(I18n.msg("gui.hue"));
            hue.setName("hue");
            hue.setWidth(sliderWidth);
            hue.setValue(settings.postprocess.levels.hue);
            hue.connect(Event.HUE_CMD);

            imageLevels.add(hueLabel).left().padRight(pad34).padBottom(pad10);
            imageLevels.add(hue).left().padRight(pad18).padBottom(pad10).row();

            /* Saturation */
            OwnLabel saturationLabel = new OwnLabel(I18n.msg("gui.saturation"), skin, "default");
            var saturation = new OwnSliderReset("", Constants.MIN_SATURATION, Constants.MAX_SATURATION, Constants.SLIDER_STEP_WEENY, 1f, skin);
            saturation.setTooltip(I18n.msg("gui.saturation"));
            saturation.setName("saturation");
            saturation.setWidth(sliderWidth);
            saturation.setValue(settings.postprocess.levels.saturation);
            saturation.connect(Event.SATURATION_CMD);

            imageLevels.add(saturationLabel).left().padRight(pad34).padBottom(pad10);
            imageLevels.add(saturation).left().padRight(pad18).padBottom(pad10).row();

            /* Gamma */
            OwnLabel gammaLabel = new OwnLabel(I18n.msg("gui.gamma"), skin, "default");
            var gamma = new OwnSliderReset("", Constants.MIN_GAMMA, Constants.MAX_GAMMA, Constants.SLIDER_STEP_TINY, 1f, skin);
            gamma.setTooltip(I18n.msg("gui.gamma"));
            gamma.setName("gamma");
            gamma.setWidth(sliderWidth);
            gamma.setValue(settings.postprocess.levels.gamma);
            gamma.connect(Event.GAMMA_CMD);

            imageLevels.add(gammaLabel).left().padRight(pad34).padBottom(pad10);
            imageLevels.add(gamma).left().padRight(pad18).padBottom(pad10).row();

            /* Tone Mapping */
            OwnLabel toneMappingLabel = new OwnLabel(I18n.msg("gui.tonemapping.type"), skin, "default");
            int nToneMapping = ToneMapping.values().length;
            ComboBoxBean[] toneMappingTypes = new ComboBoxBean[nToneMapping];
            for (int itm = 0; itm < nToneMapping; itm++) {
                ToneMapping tm = ToneMapping.values()[itm];
                toneMappingTypes[itm] = new ComboBoxBean(I18n.msg("gui.tonemapping." + tm.name().toLowerCase(Locale.ROOT)), tm.ordinal());
            }

            toneMappingSelect = new OwnSelectBox<>(skin);
            toneMappingSelect.setItems(toneMappingTypes);
            toneMappingSelect.setWidth(selectWidth);
            toneMappingSelect.setSelectedIndex(settings.postprocess.toneMapping.type.ordinal());
            imageLevels.add(toneMappingLabel).left().padRight(pad34).padBottom(pad10);
            imageLevels.add(toneMappingSelect).left().padBottom(pad10).row();

            /* Exposure */
            OwnLabel exposureLabel = new OwnLabel(I18n.msg("gui.exposure"), skin, "default");
            exposureLabel.setDisabled(settings.postprocess.toneMapping.type != ToneMapping.EXPOSURE);
            var exposure = new OwnSliderPlus("", Constants.MIN_EXPOSURE, Constants.MAX_EXPOSURE, Constants.SLIDER_STEP_SMALL, skin);
            exposure.setTooltip(I18n.msg("gui.exposure"));
            exposure.setName("exposure");
            exposure.setWidth(sliderWidth);
            exposure.setValue(settings.postprocess.toneMapping.exposure);
            exposure.setDisabled(settings.postprocess.toneMapping.type != ToneMapping.EXPOSURE);
            exposure.connect(Event.EXPOSURE_CMD);
            imageLevels.add(exposureLabel).left().padRight(pad34).padBottom(pad10);
            imageLevels.add(exposure).left().padRight(pad18).padBottom(pad10).row();

            /* Automatic exposure: they are applied live as they are moved, so that the effect can be
             * tuned against the running scene instead of against a guessed constant. */
            boolean autoTM = settings.postprocess.toneMapping.type == ToneMapping.AUTO;

            OwnLabel autoKeyLabel = new OwnLabel(I18n.msg("gui.tonemapping.autokey"), skin, "default");
            var autoKey = new OwnSliderPlus("", Constants.MIN_AUTO_EXPOSURE_KEY, Constants.MAX_AUTO_EXPOSURE_KEY, Constants.SLIDER_STEP_TINY, skin);
            autoKey.setTooltip(I18n.msg("gui.tonemapping.autokey"));
            autoKey.setName("autoKey");
            autoKey.setWidth(sliderWidth);
            autoKey.setValue(settings.postprocess.toneMapping.autoKey);
            autoKey.setDisabled(!autoTM);
            autoKey.connect(Event.AUTOEXPOSURE_KEY_CMD);

            OwnLabel autoStopsLabel = new OwnLabel(I18n.msg("gui.tonemapping.autostops"), skin, "default");
            autoStopsLabel.setDisabled(!autoTM);
            var autoStops = new OwnSliderPlus("", Constants.MIN_AUTO_EXPOSURE_STOPS, Constants.MAX_AUTO_EXPOSURE_STOPS, Constants.SLIDER_STEP_SMALL, skin);
            autoStops.setTooltip(I18n.msg("gui.tonemapping.autostops"));
            autoStops.setName("autoStops");
            autoStops.setWidth(sliderWidth);
            autoStops.setValue(settings.postprocess.toneMapping.autoStops);
            autoStops.setDisabled(!autoTM);
            autoStops.connect(Event.AUTOEXPOSURE_STOPS_CMD);

            OwnLabel autoAdaptUpLabel = new OwnLabel(I18n.msg("gui.tonemapping.autoup"), skin, "default");
            autoAdaptUpLabel.setDisabled(!autoTM);
            var autoAdaptUp = new OwnSliderPlus("", Constants.MIN_AUTO_EXPOSURE_ADAPT, Constants.MAX_AUTO_EXPOSURE_ADAPT, 0.05f, skin);
            autoAdaptUp.setTooltip(I18n.msg("gui.tonemapping.autoup"));
            autoAdaptUp.setName("autoAdaptUp");
            autoAdaptUp.setWidth(sliderWidth);
            autoAdaptUp.setValue(settings.postprocess.toneMapping.autoAdaptUp);
            autoAdaptUp.setDisabled(!autoTM);
            autoAdaptUp.connect(Event.AUTOEXPOSURE_ADAPT_UP_CMD);

            OwnLabel autoAdaptDownLabel = new OwnLabel(I18n.msg("gui.tonemapping.autodown"), skin, "default");
            autoAdaptDownLabel.setDisabled(!autoTM);
            var autoAdaptDown = new OwnSliderPlus("", Constants.MIN_AUTO_EXPOSURE_ADAPT, Constants.MAX_AUTO_EXPOSURE_ADAPT, 0.05f, skin);
            autoAdaptDown.setTooltip(I18n.msg("gui.tonemapping.autodown"));
            autoAdaptDown.setName("autoAdaptDown");
            autoAdaptDown.setWidth(sliderWidth);
            autoAdaptDown.setValue(settings.postprocess.toneMapping.autoAdaptDown);
            autoAdaptDown.setDisabled(!autoTM);
            autoAdaptDown.connect(Event.AUTOEXPOSURE_ADAPT_DOWN_CMD);

            imageLevels.add(autoKeyLabel).left().padRight(pad34).padBottom(pad10);
            imageLevels.add(autoKey).left().padRight(pad18).padBottom(pad10).row();
            imageLevels.add(autoStopsLabel).left().padRight(pad34).padBottom(pad10);
            imageLevels.add(autoStops).left().padRight(pad18).padBottom(pad10).row();
            imageLevels.add(autoAdaptUpLabel).left().padRight(pad34).padBottom(pad10);
            imageLevels.add(autoAdaptUp).left().padRight(pad18).padBottom(pad10).row();
            imageLevels.add(autoAdaptDownLabel).left().padRight(pad34).padBottom(pad10);
            imageLevels.add(autoAdaptDown).left().padRight(pad18).padBottom(pad10).row();

            toneMappingSelect.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    ToneMapping newTM = ToneMapping.values()[toneMappingSelect.getSelectedIndex()];
                    EventManager.publish(Event.TONEMAPPING_TYPE_CMD, toneMappingSelect, newTM);
                    boolean disabled = newTM != ToneMapping.EXPOSURE;
                    exposureLabel.setDisabled(disabled);
                    exposure.setDisabled(disabled);
                    boolean autoDisabled = newTM != ToneMapping.AUTO;
                    autoKeyLabel.setDisabled(autoDisabled);
                    autoKey.setDisabled(autoDisabled);
                    autoStopsLabel.setDisabled(autoDisabled);
                    autoStops.setDisabled(autoDisabled);
                    autoAdaptUpLabel.setDisabled(autoDisabled);
                    autoAdaptUp.setDisabled(autoDisabled);
                    autoAdaptDownLabel.setDisabled(autoDisabled);
                    autoAdaptDown.setDisabled(autoDisabled);
                    return true;
                }
                return false;
            });

            // LABELS
            labels.addAll(brightnessLabel, contrastLabel, hueLabel, saturationLabel, gammaLabel,
                          autoKeyLabel, autoStopsLabel, autoAdaptUpLabel, autoAdaptDownLabel);

            // Add to content
            addContentGroup(contentGraphicsTable, titleDisplay, imageLevels);
        }

        if (!vr) {
            // VIRTUAL TEXTURES
            {
                Label titleSVT = new OwnLabel(I18n.msg("gui.svt"), skin, "header");
                Table svtTable = new Table();

                /* Cache size */
                OwnLabel svtCacheSizeLabel = new OwnLabel(I18n.msg("gui.svt.cachesize"), skin, "default");
                svtCacheSize = new OwnSliderReset("", Constants.MIN_TILE_CACHE, Constants.MAX_TILE_CACHE, 1, 10f, skin);
                svtCacheSize.setValueLabelTransform((val) -> {
                    var valInt = val.intValue();
                    var value = Integer.toString(valInt * valInt);
                    return value + " (" + valInt + "×" + valInt + ")";
                });
                svtCacheSize.setTooltip(I18n.msg("gui.svt.cachesize"));
                svtCacheSize.setName("cacheSize");
                svtCacheSize.setWidth(sliderWidth);
                svtCacheSize.setValue(settings.scene.renderer.virtualTextures.cacheSize);

                OwnImageButton cacheSizeTooltip = new OwnImageButton(skin, "tooltip");
                cacheSizeTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.svt.cachesize.info"), skin));

                svtTable.add(svtCacheSizeLabel).left().padRight(pad34).padBottom(pad10);
                svtTable.add(svtCacheSize).left().padRight(pad18).padBottom(pad10);
                svtTable.add(cacheSizeTooltip).left().padRight(pad10).padBottom(pad10);
                svtTable.add(getRequiresRestartLabel()).left().padBottom(pad10).row();

                labels.addAll(svtCacheSizeLabel);

                // Add to content
                addContentGroup(contentGraphicsTable, titleSVT, svtTable);
            }

            // EXPERIMENTAL
            {
                Label titleExperimental = new OwnLabel(I18n.msg("gui.experimental"), skin, "header");
                Table experimental = new Table();

                // Re-projection
                OwnLabel reprojectionLabel = new OwnLabel(I18n.msg("gui.reproj"), skin);
                ReprojectionMode[] reprojectionModes = ReprojectionMode.values();
                reprojectionMode = new OwnSelectBox<>(skin);
                reprojectionMode.setItems(reprojectionModes);
                reprojectionMode.setWidth(selectWidth);
                if (!settings.postprocess.reprojection.active) {
                    reprojectionMode.setSelected(reprojectionModes[ReprojectionMode.DISABLED.ordinal()]);
                } else {
                    reprojectionMode.setSelected(reprojectionModes[settings.postprocess.reprojection.mode.ordinal()]);
                }
                reprojectionMode.addListener((event) -> {
                    if (event instanceof ChangeEvent) {
                        var newMode = reprojectionMode.getSelected();
                        EventManager.publish(Event.REPROJECTION_CMD, this, newMode != ReprojectionMode.DISABLED, newMode);
                        return true;
                    }
                    return false;
                });

                experimental.add(reprojectionLabel).left().padRight(pad34).padBottom(pad10);
                experimental.add(reprojectionMode).left().padRight(pad18).padBottom(pad10).row();

                // Index of refraction of celestial sphere
                OwnLabel celestialSphereIndexOfRefractionLabel = new OwnLabel(I18n.msg("gui.indexofrefraction"), skin);
                celestialSphereIndexOfRefraction = new OwnSliderReset("", 1.f, 2.5f, 0.05f, 1f, skin);
                celestialSphereIndexOfRefraction.setTooltip(I18n.msg("gui.indexofrefraction"));
                celestialSphereIndexOfRefraction.setWidth(sliderWidth);
                celestialSphereIndexOfRefraction.setMappedValue(settings.program.modeCubemap.celestialSphereIndexOfRefraction);
                OwnImageButton celestialSphereIndexOfRefractionTooltip = new OwnImageButton(skin, "tooltip");
                celestialSphereIndexOfRefractionTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.indexofrefraction.info"), skin));

                experimental.add(celestialSphereIndexOfRefractionLabel).left().padRight(pad34).padBottom(pad10);
                experimental.add(celestialSphereIndexOfRefraction).left().padRight(pad18).padBottom(pad10);
                experimental.add(celestialSphereIndexOfRefractionTooltip).left().padBottom(pad10).row();

                // SSR
                OwnLabel ssrLabel = new OwnLabel(I18n.msg("gui.ssr"), skin);
                ssr = new OwnCheckBox("", skin);
                ssr.setChecked(!safeMode && settings.postprocess.ssr.active);
                ssr.setDisabled(safeMode);
                OwnImageButton ssrTooltip = new OwnImageButton(skin, "tooltip");
                ssrTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.ssr.info"), skin));

                experimental.add(ssrLabel).left().padRight(pad34).padBottom(pad10);
                experimental.add(ssr).left().padRight(pad18).padBottom(pad10);
                experimental.add(ssrTooltip).left().padBottom(pad10).row();

                // MOTION BLUR
                OwnLabel motionBlurLabel = new OwnLabel(I18n.msg("gui.motionblur"), skin);
                motionBlur = new OwnSliderReset("", Constants.MOTIONBLUR_MIN, Constants.MOTIONBLUR_MAX, Constants.SLIDER_STEP_TINY, 0f, skin);
                motionBlur.setTooltip(I18n.msg("gui.motionblur"));
                motionBlur.setWidth(sliderWidth);
                motionBlur.setMappedValue(settings.postprocess.motionBlur.strength);
                motionBlur.addListener(event -> {
                    if (event instanceof ChangeEvent ce) {
                        EventManager.publish(Event.MOTION_BLUR_CMD, this, motionBlur.getMappedValue());
                    }
                    return false;
                });

                experimental.add(motionBlurLabel).left().padRight(pad34).padBottom(pad10);
                experimental.add(motionBlur).left().padRight(pad18).padBottom(pad10);

                // LABELS
                labels.addAll(ssrLabel);

                // Add to content
                addContentGroup(contentGraphicsTable, titleExperimental, experimental);
            }
        }

        /*
         * ==== SCENE ====
         */
        Table contentSceneTable = new Table(skin);
        OwnScrollPane contentScene = new OwnScrollPane(contentSceneTable, skin, "minimalist-nobg");
        contentScene.setHeight(scrollHeight);
        contentScene.setScrollingDisabled(true, false);
        contentScene.setFadeScrollBars(false);
        contentSceneTable.align(Align.top | Align.left);

        // STARS
        {
            OwnLabel titleStars = new OwnLabel(I18n.msg("gui.ui.scene.stars"), skin, "header");
            Table starsTable = new Table();


            // Star texture index
            var starIndexLabel = new OwnLabel(I18n.msg("gui.ui.scene.star.texture"), skin);
            var p1 = getTextureWidget(settings.scene.star.textureIndex);
            if (p1 != null) {
                starTexIndex = p1.getSecond();
            }

            // Glow texture index
            var glowIndexLabel = new OwnLabel(I18n.msg("gui.ui.scene.glow.texture"), skin);
            var p2 = getTextureWidget(settings.scene.star.textureIndexLens);
            if (p2 != null) {
                glowTexIndex = p2.getSecond();
            }

            // Star glow over objects
            OwnLabel glowOverObjectsLabel = new OwnLabel(I18n.msg("gui.lightscattering"), skin);
            var glowOverObjects = new OwnCheckBox("", skin);
            glowOverObjects.setName("light scattering");
            glowOverObjects.setChecked(settings.postprocess.lightGlow.active);
            glowOverObjects.connect(Event.LIGHT_GLOW_CMD);

            // Light shafts over objects
            OwnLabel lightShaftsLabel = new OwnLabel(I18n.msg("gui.lightshafts"), skin);
            var lightShafts = new OwnCheckBox("", skin);
            lightShafts.setName("light shafts");
            lightShafts.setChecked(settings.postprocess.lightShafts.active);
            lightShafts.connect(Event.LIGHT_SHAFTS_CMD);

            // Motion trails
            OwnLabel motionTrailsLabel = new OwnLabel(I18n.msg("gui.ui.scene.star.trails"), skin);
            motionTrails = new OwnCheckBox("", skin);
            motionTrails.setChecked(settings.scene.particleGroups.motionTrails);

            // Star distance to compute camera speed scaling
            OwnLabel starDistanceScalingLabel = new OwnLabel(I18n.msg("gui.ui.scene.star.distance.scaling"), skin);
            starDistanceScaling = new OwnCheckBox("", skin);
            starDistanceScaling.setChecked(settings.scene.camera.starDistanceScaling);

            // Add labels
            labels.add(starIndexLabel, glowIndexLabel);
            labels.add(starDistanceScalingLabel, glowOverObjectsLabel);
            labels.add(lightShaftsLabel);

            // Add to table
            starsTable.add(glowOverObjectsLabel).left().padRight(pad34).padBottom(pad10);
            starsTable.add(glowOverObjects).left().padRight(pad18).padBottom(pad10).row();
            starsTable.add(lightShaftsLabel).left().padRight(pad34).padBottom(pad10);
            starsTable.add(lightShafts).left().padRight(pad18).padBottom(pad10).row();
            starsTable.add(motionTrailsLabel).left().padRight(pad34).padBottom(pad10);
            starsTable.add(motionTrails).left().padRight(pad18).padBottom(pad10).row();
            if (p1 != null) {
                starsTable.add(starIndexLabel).left().padRight(pad34).padBottom(pad10);
                starsTable.add(p1.getFirst()).left().padRight(pad18).padBottom(pad10).row();
            }
            if (p2 != null) {
                starsTable.add(glowIndexLabel).left().padRight(pad34).padBottom(pad10);
                starsTable.add(p2.getFirst()).left().padRight(pad18).padBottom(pad10).row();
            }
            starsTable.add(starDistanceScalingLabel).left().padRight(pad34).padBottom(pad10);
            starsTable.add(starDistanceScaling).left().padRight(pad18).padBottom(pad10).row();

            // Add to content
            addContentGroup(contentSceneTable, titleStars, starsTable, 0f);
        }

        // RECURSIVE GRID
        {
            OwnLabel titleRecgrid = new OwnLabel(I18n.msg("gui.ui.recursivegrid"), skin, "header");
            Table rg = new Table();

            // Origin
            OwnLabel originLabel = new OwnLabel(I18n.msg("gui.ui.recursivegrid.origin"), skin);
            String[] origins = new String[]{I18n.msg("gui.ui.recursivegrid.origin.refsys"), I18n.msg("gui.ui.recursivegrid.origin.focus")};
            recGridOrigin = new OwnSelectBox<>(skin);
            recGridOrigin.setWidth(selectWidth);
            recGridOrigin.setItems(origins);
            recGridOrigin.setSelectedIndex(settings.program.recursiveGrid.origin.ordinal());

            // Style
            OwnLabel styleLabel = new OwnLabel(I18n.msg("gui.ui.recursivegrid.style"), skin);
            String[] styles = new String[]{I18n.msg("gui.ui.recursivegrid.style.circular"), I18n.msg("gui.ui.recursivegrid.style.square")};
            recGridStyle = new OwnSelectBox<>(skin);
            recGridStyle.setWidth(selectWidth);
            recGridStyle.setItems(styles);
            recGridStyle.setSelectedIndex(settings.program.recursiveGrid.style.ordinal());

            // Projection lines
            OwnLabel recGridProjectionLinesLabel = new OwnLabel(I18n.msg("gui.ui.recursivegrid.projlines"), skin);
            recGridProjectionLines = new OwnCheckBox("", skin);
            recGridProjectionLines.setName("origin projection lines cb");
            recGridProjectionLines.setChecked(settings.program.recursiveGrid.projectionLines);

            labels.add(originLabel, styleLabel, recGridProjectionLinesLabel);

            // Add to table.
            rg.add(originLabel).left().padBottom(pad10).padRight(pad34);
            rg.add(recGridOrigin).left().padBottom(pad10).row();
            rg.add(styleLabel).left().padBottom(pad10).padRight(pad34);
            rg.add(recGridStyle).left().padBottom(pad10).row();
            rg.add(recGridProjectionLinesLabel).left().padBottom(pad10).padRight(pad34);
            rg.add(recGridProjectionLines).left().padBottom(pad10).row();

            // Add to content.
            addContentGroup(contentSceneTable, titleRecgrid, rg);
        }

        // ECLIPSES
        {
            Label titleEclipses = new OwnLabel(I18n.msg("gui.graphics.eclipses"), skin, "header");
            Table eclipsesTable = new Table();
            // Enable eclipses.
            OwnLabel eclipsesLabel = new OwnLabel(I18n.msg("gui.graphics.eclipses.enable"), skin);
            eclipses = new OwnCheckBox("", skin);
            eclipses.setChecked(settings.scene.renderer.eclipses.active);
            eclipses.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    // Enable or disable resolution
                    enableComponents(eclipses.isChecked(), eclipseOutlines);
                    return true;
                }
                return false;
            });
            // Eclipse outlines
            OwnLabel eclipsesOutlinesLabel = new OwnLabel(I18n.msg("gui.graphics.eclipses.outlines"), skin);
            eclipseOutlines = new OwnCheckBox("", skin);
            eclipseOutlines.setChecked(settings.scene.renderer.eclipses.outlines);

            labels.add(eclipsesLabel, eclipsesOutlinesLabel);

            eclipsesTable.add(eclipsesLabel).left().padRight(pad34).padBottom(pad10);
            eclipsesTable.add(eclipses).left().padRight(pad18).padBottom(pad10).row();
            eclipsesTable.add(eclipsesOutlinesLabel).left().padRight(pad34).padBottom(pad10);
            eclipsesTable.add(eclipseOutlines).left().padRight(pad18).padBottom(pad10);

            // Add to content
            addContentGroup(contentSceneTable, titleEclipses, eclipsesTable);
        }

        // PROCEDURAL GENERATION
        {
            OwnLabel titleProcedural = new OwnLabel(I18n.msg("gui.ui.procedural"), skin, "header");
            Table procGenTable = new Table();

            // Resolution
            OwnLabel pgResolutionLabel = new OwnLabel(I18n.msg("gui.ui.procedural.resolution"), skin);
            pgResolution = new OwnSliderReset("", Constants.PG_RESOLUTION_MIN, Constants.PG_RESOLUTION_MAX, 1, 1500f, skin);
            pgResolution.setTooltip(I18n.msg("gui.ui.procedural.resolution"));
            pgResolution.setValueLabelTransform((value) -> String.format("%d×%d", value.intValue() * 2, value.intValue()));
            pgResolution.setWidth(sliderWidth);
            pgResolution.setValue(settings.graphics.proceduralGenerationResolution[1]);

            labels.add(pgResolutionLabel);

            // Add to table.
            procGenTable.add(pgResolutionLabel).left().padBottom(pad10).padRight(pad34);
            procGenTable.add(pgResolution).left().padBottom(pad10).row();

            // Save textures to disk
            OwnLabel saveTexturesLabel = new OwnLabel(I18n.msg("gui.procedural.savetextures"), skin);
            saveTextures = new OwnCheckBox("", skin, pad10);
            saveTextures.setChecked(GaiaSky.settings().program.saveProceduralTextures);
            OwnImageButton saveTexturesTooltip = new OwnImageButton(skin, "tooltip");
            saveTexturesTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.procedural.info.savetextures",
                                                                        SysUtils.getProceduralPixmapDir().toString()), skin));
            HorizontalGroup saveTexturesGroup = new HorizontalGroup();
            saveTexturesGroup.space(pad10);
            saveTexturesGroup.addActor(saveTextures);
            saveTexturesGroup.addActor(saveTexturesTooltip);

            // Add to table.
            procGenTable.add(saveTexturesLabel).left().padBottom(pad10).padRight(pad34);
            procGenTable.add(saveTexturesGroup).left().padBottom(pad10).padRight(pad34);

            // Add to content.
            addContentGroup(contentSceneTable, titleProcedural, procGenTable);
        }


        /*
         * ==== UI ====
         */

        Table contentUITable = new Table(skin);
        OwnScrollPane contentUI = new OwnScrollPane(contentUITable, skin, "minimalist-nobg");
        contentUI.setHeight(scrollHeight);
        contentUI.setScrollingDisabled(true, false);
        contentUI.setFadeScrollBars(false);
        contentUITable.align(Align.top | Align.left);

        OwnLabel titleUI = new OwnLabel(I18n.msg("gui.ui.interface.settings"), skin, "header");

        Table ui = new Table();

        // LANGUAGE
        OwnLabel langLabel = new OwnLabel(I18n.msg("gui.ui.language"), skin);
        File i18nDir = new File(Settings.ASSETS_LOC + File.separator + "i18n");
        String i18nName = "gsbundle";
        String[] files = i18nDir.list();
        assert files != null;
        Array<LangComboBoxBean> langs = new Array<>();
        int i = 0;
        for (String file : files) {
            if (file.startsWith(i18nName) && file.endsWith(".properties")) {
                String locale = file.substring(i18nName.length(), file.length() - ".properties".length());
                // Default locale
                if (locale.isEmpty())
                    locale = "-en-GB";

                // Remove underscore _
                locale = locale.substring(1).replace("_", "-");
                Locale loc = Locale.forLanguageTag(locale);
                langs.add(new LangComboBoxBean(loc));
            }
            i++;
        }
        langs.sort();

        lang = new OwnSelectBox<>(skin);
        lang.setWidth(selectWidth);
        lang.setItems(langs);

        String locale = settings.program.getLocale();
        int localeIndex = idxLang(locale, langs);
        if (localeIndex < 0 || localeIndex >= langs.size) {
            // Default is en_GB
            localeIndex = 2;
        }
        lang.setSelected(langs.get(localeIndex));

        // THEME
        OwnLabel themeLabel = new OwnLabel(I18n.msg("gui.ui.theme"), skin);
        accentColor = new ColorPicker(GaiaSky.settings().program.ui.accentColor, stage, skin);
        accentColor.setNewColorRunnable(() -> {
            EventManager.publish(Event.UI_ACCENT_COLOR_CMD, accentColor, (Object) accentColor.getPickedColorArray());
        });

        // SCALING
        OwnLabel uiScaleLabel = new OwnLabel(I18n.msg("gui.ui.theme.scale"), skin);
        uiScale = new OwnSliderReset("", Constants.UI_SCALE_MIN, Constants.UI_SCALE_MAX, Constants.SLIDER_STEP_TINY, 1f, skin);
        uiScale.setTooltip(I18n.msg("gui.ui.theme.scale"));
        uiScale.setWidth(sliderWidth);
        uiScale.setValue(settings.program.ui.scale);
        Image applyImage = new Image(skin.getDrawable("iconic-check"));
        OwnTextIconButton applyUiScale = new OwnTextIconButton("", applyImage, skin);
        applyUiScale.setSize(buttonHeight, buttonHeight);
        applyUiScale.addListener(new OwnTextTooltip(I18n.msg("gui.apply"), skin));
        applyUiScale.addListener((event) -> {
            if (event instanceof ChangeEvent) {
                EventManager.publish(Event.UI_SCALE_FACTOR_CMD, uiScale, uiScale.getValue());
                EventManager.publish(Event.UI_SCALE_RECOMPUTE_CMD, uiScale);
                return true;
            }
            return false;
        });

        // MINIMAP SIZE
        OwnLabel minimapSizeLabel = new OwnLabel(I18n.msg("gui.ui.minimap.size"), skin, "default");
        minimapSize = new OwnSliderReset("", Constants.MIN_MINIMAP_SIZE, Constants.MAX_MINIMAP_SIZE, 1f, 200f, skin);
        minimapSize.setTooltip(I18n.msg("gui.ui.minimap.size"));
        minimapSize.setName("minimapSize");
        minimapSize.setWidth(sliderWidth);
        minimapSize.setValue(settings.program.minimap.size);

        // PREFERRED DISTANCE UNITS
        OwnLabel distUnitsLabel = new OwnLabel(I18n.msg("gui.ui.distance.units"), skin, "default");
        DistanceUnits[] dus = DistanceUnits.values();
        ComboBoxBean[] distUnits = new ComboBoxBean[dus.length];
        for (int idu = 0; idu < dus.length; idu++) {
            DistanceUnits du = dus[idu];
            distUnits[idu] = new ComboBoxBean(I18n.msg("gui.ui.distance.units." + du.name().toLowerCase(Locale.ROOT)), du.ordinal());
        }
        distUnitsSelect = new OwnSelectBox<>(skin);
        distUnitsSelect.setItems(distUnits);
        distUnitsSelect.setWidth(selectWidth);
        distUnitsSelect.setSelectedIndex(settings.program.ui.distanceUnits.ordinal());

        // DISPLAY NOTIFICATIONS
        OwnLabel displayNotificationsLabel = new OwnLabel(I18n.msg("gui.ui.notifications"), skin);
        displayNotifications = new OwnCheckBox("", skin);
        displayNotifications.setChecked(settings.program.ui.notifications);

        // DISPLAY TIME in NO-UI MODE
        OwnLabel displayTimeNoUiLabel = new OwnLabel(I18n.msg("gui.ui.nogui.time"), skin);
        displayTimeNoUi = new OwnCheckBox("", skin);
        displayTimeNoUi.setChecked(settings.program.displayTimeNoUi);

        // MODE CHANGE POP-UP CHECKBOX
        OwnLabel modeChangeInfoLabel = new OwnLabel(I18n.msg("gui.ui.modechangeinfo"), skin);
        modeChangeInfo = new OwnCheckBox("", skin);
        modeChangeInfo.setChecked(settings.program.ui.modeChangeInfo);

        // NEW UI
        OwnLabel newUILabel = new OwnLabel(I18n.msg("gui.ui.newui"), skin);
        newUI = new OwnCheckBox("", skin);
        newUI.setName("new ui cb");
        newUI.setChecked(settings.program.ui.newUI);
        OwnImageButton newUITooltip = new OwnImageButton(skin, "tooltip");
        newUITooltip.addListener(new OwnTextTooltip(I18n.msg("gui.ui.newui.info"), skin));
        HorizontalGroup newUIGroup = new HorizontalGroup();
        newUIGroup.space(pad18);
        newUIGroup.addActor(newUI);
        newUIGroup.addActor(newUITooltip);

        // LABELS
        labels.addAll(langLabel, themeLabel, uiScaleLabel, minimapSizeLabel, distUnitsLabel, modeChangeInfoLabel, newUILabel);

        // Add to table
        ui.add(langLabel).left().padRight(pad34).padBottom(pad18);
        ui.add(lang).colspan(2).left().padBottom(pad18).row();
        ui.add(themeLabel).left().padRight(pad34).padBottom(pad18);
        ui.add(accentColor).colspan(2).left().padBottom(pad18).row();
        ui.add(uiScaleLabel).left().padRight(pad34).padBottom(pad18);
        ui.add(uiScale).left().padRight(pad10).padBottom(pad18);
        ui.add(applyUiScale).left().padBottom(pad18).row();
        ui.add(minimapSizeLabel).left().padRight(pad10).padBottom(pad18);
        ui.add(minimapSize).colspan(2).left().padRight(pad10).padBottom(pad18).row();
        ui.add(distUnitsLabel).left().padRight(pad10).padBottom(pad18);
        ui.add(distUnitsSelect).colspan(2).left().padRight(pad10).padBottom(pad18).row();
        ui.add(displayNotificationsLabel).left().padRight(pad10).padBottom(pad18);
        ui.add(displayNotifications).colspan(2).left().padRight(pad10).padBottom(pad18).row();
        ui.add(displayTimeNoUiLabel).left().padRight(pad10).padBottom(pad18);
        ui.add(displayTimeNoUi).colspan(2).left().padRight(pad10).padBottom(pad18).row();
        ui.add(modeChangeInfoLabel).left().padRight(pad10).padBottom(pad18);
        ui.add(modeChangeInfo).colspan(2).left().padRight(pad10).padBottom(pad18).row();
        ui.add(newUILabel).left().padRight(pad10).padBottom(pad18);
        ui.add(newUIGroup).left().colspan(2).padBottom(pad10).row();


        /* CROSSHAIR AND MARKERS */
        OwnLabel titleCrosshair = new OwnLabel(I18n.msg("gui.ui.crosshair"), skin, "header");
        Table ch = new Table();

        // CROSSHAIR FOCUS
        OwnLabel crosshairFocusLabel = new OwnLabel(I18n.msg("gui.ui.crosshair.focus"), skin);
        crosshairFocus = new OwnCheckBox("", skin);
        crosshairFocus.setName("ch focus");
        crosshairFocus.setChecked(settings.scene.crosshair.focus);

        // CROSSHAIR CLOSEST
        OwnLabel crosshairClosestLabel = new OwnLabel(I18n.msg("gui.ui.crosshair.closest"), skin);
        crosshairClosest = new OwnCheckBox("", skin);
        crosshairClosest.setName("ch closest");
        crosshairClosest.setChecked(settings.scene.crosshair.closest);

        // CROSSHAIR HOME
        OwnLabel crosshairHomeLabel = new OwnLabel(I18n.msg("gui.ui.crosshair.home"), skin);
        crosshairHome = new OwnCheckBox("", skin);
        crosshairHome.setName("ch home");
        crosshairHome.setChecked(settings.scene.crosshair.home);

        labels.add(crosshairClosestLabel, crosshairHomeLabel, crosshairFocusLabel);

        // Add to table
        ch.add(crosshairFocusLabel).left().padRight(pad34).padBottom(pad10);
        ch.add(crosshairFocus).left().padBottom(pad10).row();
        ch.add(crosshairClosestLabel).left().padRight(pad34).padBottom(pad10);
        ch.add(crosshairClosest).left().padBottom(pad10).row();
        ch.add(crosshairHomeLabel).left().padRight(pad34).padBottom(pad10);
        ch.add(crosshairHome).left().padBottom(pad10).row();

        /* POINTER GUIDES */
        OwnLabel titleGuides = new OwnLabel(I18n.msg("gui.ui.pointer.guides"), skin, "header");
        Table pg = new Table();

        // POINTER COORDINATES CHECKBOX
        OwnLabel pointerCoordsLabel = new OwnLabel(I18n.msg("gui.ui.pointercoordinates"), skin);
        pointerCoords = new OwnCheckBox("", skin);
        pointerCoords.setChecked(settings.program.pointer.coordinates);

        // GUIDES CHECKBOX
        OwnLabel pointerGuidesLabel = new OwnLabel(I18n.msg("gui.ui.pointer.guides.display"), skin);
        pointerGuides = new OwnCheckBox("", skin);
        pointerGuides.setName("pointer guides cb");
        pointerGuides.setChecked(settings.program.pointer.guides.active);
        OwnImageButton guidesTooltip = new OwnImageButton(skin, "tooltip");
        guidesTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.ui.pointer.guides.info"), skin));
        HorizontalGroup pointerGuidesCbGroup = new HorizontalGroup();
        pointerGuidesCbGroup.space(pad18);
        pointerGuidesCbGroup.addActor(pointerGuides);
        pointerGuidesCbGroup.addActor(guidesTooltip);

        // GUIDES COLOR
        OwnLabel pointerGuidesColorLabel = new OwnLabel(I18n.msg("gui.ui.pointer.guides.color"), skin);
        float colorPickerSize = 32f;
        pointerGuidesColor = new ColorPicker(stage, skin);
        pointerGuidesColor.setPickedColor(settings.program.pointer.guides.color);

        // GUIDES WIDTH
        OwnLabel pointerGuidesWidthLabel = new OwnLabel(I18n.msg("gui.ui.pointer.guides.width"), skin, "default");
        pointerGuidesWidth = new OwnSliderReset("",
                                                Constants.MIN_POINTER_GUIDES_WIDTH,
                                                Constants.MAX_POINTER_GUIDES_WIDTH,
                                                Constants.SLIDER_STEP_TINY,
                                                1.5f,
                                                skin);
        pointerGuidesWidth.setTooltip(I18n.msg("gui.ui.pointer.guides.width"));
        pointerGuidesWidth.setName("pointerguideswidth");
        pointerGuidesWidth.setWidth(sliderWidth);
        pointerGuidesWidth.setValue(settings.program.pointer.guides.width);

        labels.add(pointerGuidesLabel, pointerGuidesColorLabel, pointerGuidesWidthLabel);

        // Add to table
        pg.add(pointerGuidesLabel).left().padBottom(pad10).padRight(pad34);
        pg.add(pointerGuidesCbGroup).left().colspan(2).padBottom(pad10).row();
        pg.add(pointerCoordsLabel).left().padRight(pad34).padBottom(pad18);
        pg.add(pointerCoords).left().padRight(pad10).padBottom(pad18).row();
        pg.add(pointerGuidesColorLabel).left().padBottom(pad10).padRight(pad34);
        pg.add(pointerGuidesColor).left().size(colorPickerSize).padBottom(pad10).row();
        pg.add(pointerGuidesWidthLabel).left().padBottom(pad10).padRight(pad34);
        pg.add(pointerGuidesWidth).left().padBottom(pad10).padRight(pad34).row();

        // UV GRIDS
        OwnLabel titleUVGrids = new OwnLabel(I18n.msg("gui.ui.uvgrid"), skin, "header");
        Table uvg = new Table();

        // FRAME COORDINATES
        OwnLabel frameCoordinatesLabel = new OwnLabel(I18n.msg("gui.ui.uvgrid.framecoords"), skin);
        frameCoordinates = new OwnCheckBox("", skin);
        frameCoordinates.setChecked(settings.program.uvGrid.frameCoordinates);
        frameCoordinates.addListener((event) -> {
            if (event instanceof ChangeEvent ce) {
                EventManager.publish(Event.UV_GRID_FRAME_COORDINATES_CMD, this, frameCoordinates.isChecked());
            }
            return false;
        });

        labels.add(frameCoordinatesLabel);

        // Add to table
        uvg.add(frameCoordinatesLabel).left().padBottom(pad10).padRight(pad34);
        uvg.add(frameCoordinates).left().padBottom(pad10);

        // Add to content
        addContentGroup(contentUITable, titleUI, ui, 0f);
        addContentGroup(contentUITable, titleCrosshair, ch);
        addContentGroup(contentUITable, titleGuides, pg);
        addContentGroup(contentUITable, titleUVGrids, uvg);


        /*
         * ==== PERFORMANCE ====
         */
        Table contentPerformanceTable = new Table(skin);
        OwnScrollPane contentPerformance = new OwnScrollPane(contentPerformanceTable, skin, "minimalist-nobg");
        contentPerformance.setHeight(scrollHeight);
        contentPerformance.setScrollingDisabled(true, false);
        contentPerformance.setFadeScrollBars(false);
        contentPerformanceTable.align(Align.top | Align.left);

        // BUFFERS AND RESOLUTION
        {
            OwnLabel titleBuffers = new OwnLabel(I18n.msg("gui.buffers"), skin, "header");
            Table buffers = new Table(skin);

            // Dynamic resolution
            OwnLabel dynamicResolutionLabel = new OwnLabel(I18n.msg("gui.dynamicresolution"), skin);
            dynamicResolution = new OwnCheckBox("", skin);
            dynamicResolution.setChecked(settings.graphics.dynamicResolution);
            OwnImageButton dynamicResolutionTooltip = new OwnImageButton(skin, "tooltip");
            dynamicResolutionTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.dynamicresolution.info"), skin));

            // Back-buffer scale
            OwnLabel backBufferScaleLabel = new OwnLabel(I18n.msg("gui.backbuffer.scale"), skin);
            backBufferScaleLabel.setDisabled(settings.graphics.dynamicResolution);
            backBufferScale = new OwnSliderReset("",
                                                 Constants.BACKBUFFER_SCALE_MIN,
                                                 Constants.BACKBUFFER_SCALE_MAX,
                                                 Constants.SLIDER_STEP_TINY,
                                                 1f,
                                                 skin);
            backBufferScale.setTooltip(I18n.msg("gui.backbuffer.scale.info"));
            backBufferScale.setWidth(sliderWidth);
            backBufferScale.setMappedValue(settings.graphics.backBufferScale);
            backBufferScale.setDisabled(settings.graphics.dynamicResolution);
            OwnImageButton backBufferTooltip = new OwnImageButton(skin, "tooltip");
            backBufferTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.backbuffer.scale.info"), skin));
            dynamicResolution.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    backBufferScale.setDisabled(dynamicResolution.isChecked());
                    backBufferScaleLabel.setDisabled(dynamicResolution.isChecked());
                    return true;
                }
                return false;
            });

            buffers.add(dynamicResolutionLabel).left().padRight(pad34).padBottom(pad10);
            buffers.add(dynamicResolution).left().padRight(pad18).padBottom(pad10);
            buffers.add(dynamicResolutionTooltip).left().padBottom(pad10).row();

            buffers.add(backBufferScaleLabel).left().padRight(pad34).padBottom(pad10);
            buffers.add(backBufferScale).left().padRight(pad18).padBottom(pad10);
            buffers.add(backBufferTooltip).left().padBottom(pad10).row();

            // Upscale filter
            OwnLabel upscaleFilterLabel = new OwnLabel(I18n.msg("gui.upscale.filter"), skin);
            UpscaleFilter[] upscaleFilterValues = UpscaleFilter.values();
            upscaleFilter = new OwnSelectBox<>(skin);
            upscaleFilter.setItems(upscaleFilterValues);
            upscaleFilter.setWidth(selectWidth);
            upscaleFilter.setSelected(upscaleFilterValues[settings.postprocess.upscaleFilter.ordinal()]);
            upscaleFilter.addListener(new OwnTextTooltip(I18n.msg("gui.upscale.filter.info"), skin));
            upscaleFilter.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    var newMode = upscaleFilter.getSelected();
                    EventManager.publish(Event.UPSCALE_FILTER_CMD, this, upscaleFilter.getSelected());
                    return true;
                }
                return false;
            });

            buffers.add(upscaleFilterLabel).left().padRight(pad34).padBottom(pad10);
            buffers.add(upscaleFilter).left().padRight(pad18).padBottom(pad10).row();

            // Low-res buffer scale
            var lowRes = settings.scene.renderer.lowResBuffer;
            OwnLabel lowResScaleLabel = new OwnLabel(I18n.msg("gui.lowresbuffer.scale"), skin);
            lowResBufferScale = new OwnSliderReset("",
                                                   Constants.LOWRES_BUFFER_SCALE_MIN,
                                                   Constants.LOWRES_BUFFER_SCALE_MAX,
                                                   Constants.LOWRES_BUFFER_SCALE_STEP,
                                                   (float) lowRes.fboScale,
                                                   skin);
            lowResBufferScale.setTooltip(I18n.msg("gui.lowresbuffer.scale.info"));
            lowResBufferScale.setValueSuffix("x");
            lowResBufferScale.setWidth(sliderWidth);
            lowResBufferScale.setValue((float) lowRes.fboScale);
            OwnImageButton lowResScaleTooltip = new OwnImageButton(skin, "tooltip");
            lowResScaleTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.lowresbuffer.scale.info"), skin));

            // Low-res buffer max height
            OwnLabel lowResMaxHeightLabel = new OwnLabel(I18n.msg("gui.lowresbuffer.maxheight"), skin);
            lowResBufferMaxHeight = new OwnSliderReset("",
                                                       Constants.LOWRES_BUFFER_MIN_HEIGHT,
                                                       Constants.LOWRES_BUFFER_MAX_HEIGHT,
                                                       Constants.LOWRES_BUFFER_HEIGHT_STEP,
                                                       lowRes.maxHeight,
                                                       skin);
            lowResBufferMaxHeight.setTooltip(I18n.msg("gui.lowresbuffer.maxheight.info"));
            lowResBufferMaxHeight.setValueSuffix(" px");
            lowResBufferMaxHeight.setWidth(sliderWidth);
            lowResBufferMaxHeight.setValue(lowRes.maxHeight);
            OwnImageButton lowResMaxHeightTooltip = new OwnImageButton(skin, "tooltip");
            lowResMaxHeightTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.lowresbuffer.maxheight.info"), skin));

            buffers.add(lowResScaleLabel).left().padRight(pad34).padBottom(pad10);
            buffers.add(lowResBufferScale).left().padRight(pad18).padBottom(pad10);
            buffers.add(lowResScaleTooltip).left().padBottom(pad10).row();
            buffers.add(lowResMaxHeightLabel).left().padRight(pad34).padBottom(pad10);
            buffers.add(lowResBufferMaxHeight).left().padRight(pad18).padBottom(pad10);
            buffers.add(lowResMaxHeightTooltip).left().padBottom(pad10).row();

            labels.addAll(dynamicResolutionLabel, backBufferScaleLabel, upscaleFilterLabel, lowResScaleLabel, lowResMaxHeightLabel);

            addContentGroup(contentPerformanceTable, titleBuffers, buffers, 0f);
        }

        // MULTITHREADING
        OwnLabel titleMultiThread = new OwnLabel(I18n.msg("gui.multithreading"), skin, "header");

        Table multiThread = new Table(skin);

        OwnLabel numThreadsLabel = new OwnLabel(I18n.msg("gui.thread.number"), skin);
        int maxThreads = Runtime.getRuntime().availableProcessors();
        ComboBoxBean[] cbs = new ComboBoxBean[maxThreads + 1];
        cbs[0] = new ComboBoxBean(I18n.msg("gui.letdecide"), 0);
        for (i = 1; i <= maxThreads; i++) {
            cbs[i] = new ComboBoxBean(I18n.msg("gui.thread", i), i);
        }
        numThreads = new OwnSelectBox<>(skin);
        numThreads.setWidth(selectWidth);
        numThreads.setItems(cbs);
        numThreads.setSelectedIndex(settings.performance.numberThreads);

        OwnLabel multithreadLabel = new OwnLabel(I18n.msg("gui.thread.enable"), skin);
        multithreadCb = new OwnCheckBox("", skin);
        multithreadCb.addListener(event -> {
            if (event instanceof ChangeEvent) {
                numThreads.setDisabled(!multithreadCb.isChecked());
                // Add notice
                return true;
            }
            return false;
        });
        multithreadCb.setChecked(settings.performance.multithreading);
        numThreads.setDisabled(!multithreadCb.isChecked());

        // Add to table
        multiThread.add(multithreadLabel).left().padRight(pad34).padBottom(pad10);
        multiThread.add(multithreadCb).left().padBottom(pad10).row();
        multiThread.add(numThreadsLabel).left().padRight(pad34).padBottom(pad10);
        multiThread.add(numThreads).left().padBottom(pad10).row();
        Cell<Actor> noticeMultiThreadCell = multiThread.add((Actor) null);
        noticeMultiThreadCell.colspan(2).left();

        multithreadCb.addListener(event -> {
            if (event instanceof ChangeEvent) {
                if (noticeMultiThreadCell.getActor() == null) {
                    String nextInfoStr = I18n.msg("gui.ui.info") + '\n';
                    int lines = GlobalResources.countOccurrences(nextInfoStr, '\n');
                    TextArea nextTimeInfo = new OwnTextArea(nextInfoStr, skin, "info");
                    nextTimeInfo.setDisabled(true);
                    nextTimeInfo.setWidth(400f);
                    nextTimeInfo.setPrefRows(lines + 1);
                    nextTimeInfo.clearListeners();
                    noticeMultiThreadCell.setActor(nextTimeInfo);
                }
                return true;
            }
            return false;
        });

        // Add to content
        addContentGroup(contentPerformanceTable, titleMultiThread, multiThread);

        // ORBITAL ELEMENTS PATH
        OwnLabel titleElementsPath = new OwnLabel(I18n.msg("gui.elementspath"), skin, "header");
        Table elementsPath = new Table(skin);

        OwnLabel elementsPathLabel = new OwnLabel(I18n.msg("gui.elementspath.mode"), skin);
        elementsPathSelect = new OwnSelectBox<>(skin);
        elementsPathSelect.setWidth(selectWidth);
        elementsPathSelect.setItems(I18n.msg("gui.elementspath.auto"),
                                     I18n.msg("gui.elementspath.cpu"),
                                     I18n.msg("gui.elementspath.gpu"));
        elementsPathSelect.setSelectedIndex(switch (settings.program.elementsPath) {
            case CPU -> 1;
            case GPU -> 2;
            default -> 0;
        });

        OwnTextArea elementsPathInfo = new OwnTextArea(I18n.msg("gui.elementspath.info"), skin, "info");
        elementsPathInfo.setDisabled(true);
        elementsPathInfo.setWidth(400f);
        elementsPathInfo.setPrefRows(4);
        elementsPathInfo.clearListeners();

        elementsPath.add(elementsPathLabel).left().padRight(pad34).padBottom(pad10);
        elementsPath.add(elementsPathSelect).left().padBottom(pad10).row();
        elementsPath.add(elementsPathInfo).colspan(2).left();

        addContentGroup(contentPerformanceTable, titleElementsPath, elementsPath);

        // DRAW DISTANCE
        OwnLabel titleLod = new OwnLabel(I18n.msg("gui.lod"), skin, "header");

        Table lod = new Table(skin);

        // Smooth transitions
        OwnLabel lodFadeLabel = new OwnLabel(I18n.msg("gui.lod.fade"), skin);
        lodFadeCb = new OwnCheckBox("", skin);
        lodFadeCb.setChecked(settings.scene.octree.fade);

        // Draw distance
        OwnLabel ddLabel = new OwnLabel(I18n.msg("gui.lod.thresholds"), skin);
        lodTransitions = new OwnSliderReset("",
                                            Constants.MIN_SLIDER,
                                            Constants.MAX_SLIDER,
                                            0.1f,
                                            Constants.MIN_LOD_TRANS_ANGLE_DEG,
                                            Constants.MAX_LOD_TRANS_ANGLE_DEG,
                                            65.0f,
                                            skin);
        lodTransitions.setTooltip(I18n.msg("gui.lod.thresholds"));
        lodTransitions.setValueSuffix("°");
        lodTransitions.setDisplayValueMapped(true);
        lodTransitions.setWidth(sliderWidth);
        lodTransitions.setMappedValue(settings.scene.octree.threshold[0] * MathUtilsDouble.radDeg);

        OwnImageButton lodTooltip = new OwnImageButton(skin, "tooltip");
        lodTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.lod.thresholds.info"), skin));

        // Add to table
        lod.add(lodFadeLabel).left().padRight(pad34).padBottom(pad10);
        lod.add(lodFadeCb).colspan(2).left().padBottom(pad10).row();
        lod.add(ddLabel).left().padRight(pad34).padBottom(pad10);
        lod.add(lodTransitions).left().padRight(pad18).padBottom(pad10);
        lod.add(lodTooltip).left().padBottom(pad10);

        // Add to content
        addContentGroup(contentPerformanceTable, titleLod, lod);

        // VELOCITY VECTORS
        OwnLabel titleVelVectors = new OwnLabel(I18n.msg("gui.velvec"), skin, "header");

        Table velVectors = new Table(skin);

        // Max num of velocity vectors per star set.
        OwnLabel velVectorsLabel = new OwnLabel(I18n.msg("gui.velvec.num"), skin);
        velocityVectors = new OwnSliderReset("",
                                             Constants.MIN_VELOCITY_VECTORS_STAR_GROUP,
                                             Constants.MAX_VELOCITY_VECTORS_STAR_GROUP,
                                             Constants.SLIDER_STEP,
                                             50f,
                                             skin);
        velocityVectors.setTooltip(I18n.msg("gui.velvec.num"));
        velocityVectors.setWidth(sliderWidth);
        velocityVectors.setValue(settings.scene.star.group.numVelocityVector);

        OwnImageButton velVectorsTooltip = new OwnImageButton(skin, "tooltip");
        velVectorsTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.velvec.num.info"), skin));

        // LABELS
        labels.addAll(numThreadsLabel, ddLabel, lodFadeLabel, velVectorsLabel, elementsPathLabel);

        // Add to table
        velVectors.add(velVectorsLabel).left().padRight(pad34).padBottom(pad10);
        velVectors.add(velocityVectors).left().padRight(pad18).padBottom(pad10);
        velVectors.add(velVectorsTooltip).left().padBottom(pad10);

        // Add to content
        addContentGroup(contentPerformanceTable, titleVelVectors, velVectors);

        /*
         * ==== CONTROLS ====
         */
        Table contentControls = new Table(skin);
        contentControls.align(Align.top | Align.left);

        // VR
        Table vrTable = null;
        OwnLabel titleVR = null;
        if (vr) {
            titleVR = new OwnLabel(I18n.msg("gui.vr"), skin, "header");
            // Demo mode
            var vrDemoLabel = new OwnLabel(I18n.msg("gui.vr.demo"), skin);
            var vrDemo = new OwnCheckBox("", skin);
            vrDemo.setChecked(settings.runtime.vrDemoMode);
            vrDemo.connect(Event.VR_DEMO_MODE_CMD);
            var vrDemoTooltip = new OwnImageButton(skin, "tooltip");
            vrDemoTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.vr.demo.info"), skin));

            labels.add(vrDemoLabel);

            vrTable = new Table(skin);
            vrTable.add(vrDemoLabel).left().padBottom(pad18).padRight(pad18);
            vrTable.add(vrDemo).left().padBottom(pad18).padRight(pad18).fillX();
            vrTable.add(vrDemoTooltip).right().padBottom(pad18).row();
        }

        // GAMEPAD
        OwnLabel titleController = new OwnLabel(I18n.msg("gui.controller"), skin, "header");

        // Detected controller names
        controllersTable = new Table(skin);
        OwnLabel detectedLabel = new OwnLabel(I18n.msg("gui.controller.detected"), skin);
        generateGamepadsList(controllersTable);

        // Controller mappings
        OwnLabel mappingsLabel = new OwnLabel(I18n.msg("gui.controller.mappingsfile"), skin);
        gamepadMappings = new OwnSelectBox<>(skin);
        reloadGamepadMappings(null);

        // Invert X
        OwnLabel invertXLabel = new OwnLabel(I18n.msg("gui.controller.axis.invert", "X"), skin);
        invertX = new OwnCheckBox("", skin);
        invertX.setChecked(settings.controls.gamepad.invertX);
        // Invert Y
        OwnLabel invertYLabel = new OwnLabel(I18n.msg("gui.controller.axis.invert", "Y"), skin);
        invertY = new OwnCheckBox("", skin);
        invertY.setChecked(settings.controls.gamepad.invertY);
        // Input smoothing
        OwnLabel smoothingLabel = new OwnLabel(I18n.msg("gui.controller.axis.smoothing"), skin);
        gamepadSmoothing = new OwnSliderReset("",
                                              Constants.MIN_GAMEPAD_SMOOTHING,
                                              Constants.MAX_GAMEPAD_SMOOTHING,
                                              Constants.SLIDER_STEP_TINY,
                                              0.35f,
                                              skin);
        gamepadSmoothing.setTooltip(I18n.msg("gui.controller.axis.smoothing.info"));
        gamepadSmoothing.setName("gamepad input smoothing");
        gamepadSmoothing.setWidth(sliderWidth);
        gamepadSmoothing.setValue((float) settings.controls.gamepad.smoothing);

        labels.addAll(detectedLabel, mappingsLabel, invertXLabel, invertYLabel, smoothingLabel);

        Table controller = new Table(skin);
        controller.add(detectedLabel).left().padBottom(pad18).padRight(pad18);
        controller.add(controllersTable).left().padBottom(pad18).row();
        controller.add(mappingsLabel).left().padBottom(pad18).padRight(pad18);
        controller.add(gamepadMappings).left().padBottom(pad18).row();
        controller.add(invertXLabel).left().padBottom(pad18).padRight(pad18);
        controller.add(invertX).left().padBottom(pad18).row();
        controller.add(invertYLabel).left().padBottom(pad34).padRight(pad18);
        controller.add(invertY).left().padBottom(pad34).row();
        controller.add(smoothingLabel).left().padBottom(pad18).padRight(pad18);
        controller.add(gamepadSmoothing).left().padBottom(pad18).row();

        // KEY BINDINGS
        OwnLabel titleKeybindings = new OwnLabel(I18n.msg("gui.keymappings"), skin, "header");

        Map<ProgramAction, Array<TreeSet<Integer>>> keyboardMappings = KeyBindings.instance.getSortedMappingsInv();
        String[][] data = new String[keyboardMappings.size()][];

        i = 0;
        for (ProgramAction action : keyboardMappings.keySet()) {
            Array<TreeSet<Integer>> keys = keyboardMappings.get(action);

            if (keys != null) {
                String[] act = new String[1 + keys.size];
                act[0] = action.actionName;
                for (int j = 0; j < keys.size; j++) {
                    act[j + 1] = keysToString(keys.get(j));
                }

                data[i] = act;
            } else {
                data[i] = new String[]{"?"};
            }
            i++;
        }

        Table controls = new Table(skin);
        controls.align(Align.left | Align.top);
        // Header
        controls.add(new OwnLabel(I18n.msg("gui.keymappings.action"), skin, "header")).padBottom(pad18).left();
        controls.add(new OwnLabel(I18n.msg("gui.keymappings.keys"), skin, "header")).padBottom(pad18).left().row();

        controls.add(new OwnLabel(I18n.msg("action.forward"), skin)).left().padRight(pad34).padBottom(pad10);
        controls.add(new OwnLabel(GSKeys.toString(Keys.UP).toUpperCase(Locale.ROOT), skin, "default-pink")).padBottom(pad10).left().row();
        controls.add(new OwnLabel(I18n.msg("action.backward"), skin)).left().padRight(pad34).padBottom(pad10);
        controls.add(new OwnLabel(GSKeys.toString(Keys.DOWN).toUpperCase(Locale.ROOT), skin, "default-pink")).padBottom(pad10).left().row();
        controls.add(new OwnLabel(I18n.msg("action.left"), skin)).left().padRight(pad34).padBottom(pad10);
        controls.add(new OwnLabel(GSKeys.toString(Keys.LEFT).toUpperCase(Locale.ROOT), skin, "default-pink")).padBottom(pad10).left().row();
        controls.add(new OwnLabel(I18n.msg("action.right"), skin)).left().padRight(pad34).padBottom(pad10);
        controls.add(new OwnLabel(GSKeys.toString(Keys.RIGHT).toUpperCase(Locale.ROOT), skin, "default-pink")).padBottom(pad10).left().row();

        // Controls
        for (String[] action : data) {
            HorizontalGroup keysGroup = new HorizontalGroup();
            keysGroup.space(pad10);
            for (int j = 1; j < action.length; j++) {
                String[] keys = action[j].split("\\+");
                for (int k = 0; k < keys.length; k++) {
                    keysGroup.addActor(new OwnLabel(keys[k].trim().replace('_', '-').replace("PL", "+"), skin, "default-pink"));
                    if (k < keys.length - 1)
                        keysGroup.addActor(new OwnLabel("+", skin));
                }
                if (j < action.length - 1)
                    keysGroup.addActor(new OwnLabel("/", skin));
            }
            controls.add(new OwnLabel(action[0], skin)).left().padRight(pad34).padBottom(pad10);
            controls.add(keysGroup).padBottom(pad10).left().row();
        }

        OwnScrollPane controlsScroll = new OwnScrollPane(controls, skin, "minimalist-nobg");
        controlsScroll.setWidth(controlsScrollWidth);
        controlsScroll.setHeight(controlsScrollHeight);
        controlsScroll.setScrollingDisabled(true, false);
        controlsScroll.setSmoothScrolling(true);
        controlsScroll.setFadeScrollBars(false);
        scrolls.add(controlsScroll);

        // Add to content
        if (titleVR != null && vrTable != null) {
            addContentGroup(contentControls, titleVR, vrTable, 0f);
            addContentGroup(contentControls, titleController, controller);
        } else {
            addContentGroup(contentControls, titleController, controller, 0f);
        }
        addContentGroup(contentControls, titleKeybindings, controlsScroll);

        /*
         * ==== SCREENSHOTS ====
         */
        Table contentScreenshots = new Table(skin);
        contentScreenshots.align(Align.top | Align.left);

        // SCREEN CAPTURE
        OwnLabel titleScreenshots = new OwnLabel(I18n.msg("gui.screencapture"), skin, "header");

        Table screenshots = new Table(skin);

        // Info
        String ssInfoStr = I18n.msg("gui.screencapture.info") + '\n';
        int ssLines = GlobalResources.countOccurrences(ssInfoStr, '\n');
        TextArea screenshotsInfo = new OwnTextArea(ssInfoStr, skin, "info");
        screenshotsInfo.setDisabled(true);
        screenshotsInfo.setPrefRows(ssLines + 1);
        screenshotsInfo.setWidth(taWidth);
        screenshotsInfo.clearListeners();

        // Save location
        OwnLabel screenshotsLocationLabel = new OwnLabel(I18n.msg("gui.screenshots.save"), skin);
        screenshotsLocation = new OwnTextButton(TextUtils.capString(settings.screenshot.location, 45, true), skin);
        screenshotsLocation.addListener(new OwnTextTooltip(settings.screenshot.location, skin));
        screenshotsLocation.setWidth(inputWidth);
        screenshotsPath = Path.of(settings.screenshot.location);
        screenshotsLocation.pad(pad10);
        screenshotsLocation.addListener(event -> {
            if (event instanceof ChangeEvent) {
                FilePicker fc = new FilePicker(I18n.msg("gui.screenshots.directory.choose"),
                                               skin,
                                               stage,
                                               Paths.get(settings.screenshot.location),
                                               FilePickerComponent.FilePickerTarget.DIRECTORIES);
                fc.setShowHidden(settings.program.fileChooser.showHidden);
                fc.setShowHiddenConsumer((showHidden) -> settings.program.fileChooser.showHidden = showHidden);
                fc.setResultListener((success, result) -> {
                    if (success) {
                        // do stuff with result
                        screenshotsLocation.setText(TextUtils.capString(result.toString(), 45, true));
                        screenshotsPath = result;
                        screenshotsLocation.addListener(new OwnTextTooltip(result.toString(), skin));
                    }
                    return true;
                });
                fc.show(stage);

                return true;
            }
            return false;
        });

        // Size
        OwnLabel screenshotsSizeLabel = new OwnLabel(I18n.msg("gui.screenshots.size"), skin);
        screenshotsSizeLabel.setDisabled(settings.screenshot.isSimpleMode());
        OwnLabel xScreenshotsLabel = new OwnLabel("×", skin);
        IValidator screenshotsSizeValidator = new IntValidator(ScreenshotSettings.MIN_SCREENSHOT_SIZE, ScreenshotSettings.MAX_SCREENSHOT_SIZE);
        ssWidthField = new OwnTextField(Integer.toString(MathUtils.clamp(settings.screenshot.resolution[0],
                                                                         ScreenshotSettings.MIN_SCREENSHOT_SIZE,
                                                                         ScreenshotSettings.MAX_SCREENSHOT_SIZE)), skin, screenshotsSizeValidator);
        ssWidthField.setWidth(inputSmallWidth);
        ssWidthField.setDisabled(settings.screenshot.isSimpleMode());
        ssHeightField = new OwnTextField(Integer.toString(MathUtils.clamp(settings.screenshot.resolution[1],
                                                                          ScreenshotSettings.MIN_SCREENSHOT_SIZE,
                                                                          ScreenshotSettings.MAX_SCREENSHOT_SIZE)), skin, screenshotsSizeValidator);
        ssHeightField.setWidth(inputSmallWidth);
        ssHeightField.setDisabled(settings.screenshot.isSimpleMode());
        HorizontalGroup ssSizeGroup = new HorizontalGroup();
        ssSizeGroup.space(pad10);
        ssSizeGroup.addActor(ssWidthField);
        ssSizeGroup.addActor(xScreenshotsLabel);
        ssSizeGroup.addActor(ssHeightField);

        // Mode
        OwnLabel ssModeLabel = new OwnLabel(I18n.msg("gui.screenshots.mode"), skin);
        ComboBoxBean<Integer>[] screenshotModes = new ComboBoxBean[]{new ComboBoxBean<Integer>(I18n.msg("gui.screenshots.mode.simple"),
                                                                                               0), new ComboBoxBean<Integer>(I18n.msg(
                "gui.screenshots.mode.redraw"), 1)};
        screenshotMode = new OwnSelectBox<>(skin);
        screenshotMode.setItems(screenshotModes);
        screenshotMode.setWidth(selectWidth);
        screenshotMode.addListener(event -> {
            if (event instanceof ChangeEvent) {
                // Simple
                // Redraw
                enableComponents(screenshotMode.getSelected().value != 0, ssWidthField, ssHeightField, screenshotsSizeLabel, xScreenshotsLabel);
                return true;
            }
            return false;
        });
        screenshotMode.setSelected(screenshotModes[settings.screenshot.mode.ordinal()]);
        screenshotMode.addListener(new OwnTextTooltip(I18n.msg("gui.tooltip.screenshotmode"), skin));

        // Quality
        OwnLabel ssQualityLabel = new OwnLabel(I18n.msg("gui.screenshots.quality"), skin);
        screenshotQuality = new OwnSliderReset("",
                                               Constants.MIN_SCREENSHOT_QUALITY,
                                               Constants.MAX_SCREENSHOT_QUALITY,
                                               Constants.SLIDER_STEP,
                                               93f,
                                               skin);
        screenshotQuality.setTooltip(I18n.msg("gui.screenshots.quality"));
        screenshotQuality.setName("screenshot quality");
        screenshotQuality.setWidth(sliderWidth);
        screenshotQuality.setValue(settings.screenshot.quality * 100f);

        // Format
        OwnLabel ssFormatLabel = new OwnLabel(I18n.msg("gui.screenshots.format"), skin);
        ComboBoxBean[] screenshotFormats = new ComboBoxBean[]{new ComboBoxBean(I18n.msg("gui.screenshots.format.png"), 0), new ComboBoxBean(I18n.msg(
                "gui.screenshots.format.jpg"), 1)};
        screenshotFormat = new OwnSelectBox<>(skin);
        screenshotFormat.setItems(screenshotFormats);
        screenshotFormat.setWidth(selectWidth);
        screenshotFormat.addListener(event -> {
            if (event instanceof ChangeEvent) {
                enableComponents(screenshotFormat.getSelected().value == 1, screenshotQuality, ssQualityLabel);
                return true;
            }
            return false;
        });
        screenshotFormat.setSelected(screenshotFormats[settings.screenshot.format.ordinal()]);
        enableComponents(screenshotFormat.getSelected().value == 1, screenshotQuality, ssQualityLabel);

        OwnImageButton screenshotsModeTooltip = new OwnImageButton(skin, "tooltip");
        screenshotsModeTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.tooltip.screenshotmode"), skin));

        HorizontalGroup ssModeGroup = new HorizontalGroup();
        ssModeGroup.space(pad10);
        ssModeGroup.addActor(screenshotMode);
        ssModeGroup.addActor(screenshotsModeTooltip);

        // LABELS
        labels.addAll(screenshotsLocationLabel, ssModeLabel, screenshotsSizeLabel, ssFormatLabel, ssQualityLabel);

        // Add to table
        screenshots.add(screenshotsInfo).colspan(2).left().padBottom(pad10).row();
        screenshots.add(screenshotsLocationLabel).left().padRight(pad34).padBottom(pad10);
        screenshots.add(screenshotsLocation).left().padBottom(pad10).row();
        screenshots.add(ssModeLabel).left().padRight(pad34).padBottom(pad10);
        screenshots.add(ssModeGroup).left().padBottom(pad10).row();
        screenshots.add(screenshotsSizeLabel).left().padRight(pad34).padBottom(pad10);
        screenshots.add(ssSizeGroup).left().padBottom(pad10).row();
        screenshots.add(ssFormatLabel).left().padRight(pad34).padBottom(pad10);
        screenshots.add(screenshotFormat).left().padBottom(pad10).row();
        screenshots.add(ssQualityLabel).left().padRight(pad34).padBottom(pad10);
        screenshots.add(screenshotQuality).left().padBottom(pad10).row();

        // Add to content
        addContentGroup(contentScreenshots, titleScreenshots, screenshots, 0f);

        /*
         * ==== FRAME OUTPUT ====
         */
        Table contentFrames = new Table(skin);
        contentFrames.align(Align.top | Align.left);

        // FRAME OUTPUT CONFIG
        OwnLabel titleFrameOutput = new OwnLabel(I18n.msg("gui.frameoutput"), skin, "header");

        Table frameOutput = new Table(skin);

        // Info
        String frameOutputInfoString = I18n.msg("gui.frameoutput.info") + '\n';
        ssLines = GlobalResources.countOccurrences(frameOutputInfoString, '\n');
        TextArea frameOutputInfo = new OwnTextArea(frameOutputInfoString, skin, "info");
        frameOutputInfo.setDisabled(true);
        frameOutputInfo.setPrefRows(ssLines + 1);
        frameOutputInfo.setWidth(taWidth);
        frameOutputInfo.clearListeners();

        // Save location
        OwnLabel frameOutputLocationLabel = new OwnLabel(I18n.msg("gui.frameoutput.location"), skin);
        frameOutputLocation = new OwnTextButton(TextUtils.capString(settings.frame.location, 45, true), skin);
        frameOutputLocation.setWidth(inputWidth);
        frameOutputLocation.addListener(new OwnTextTooltip(settings.frame.location, skin));
        frameOutputPath = Path.of(settings.frame.location);
        frameOutputLocation.pad(pad10);
        frameOutputLocation.addListener(event -> {
            if (event instanceof ChangeEvent) {
                FilePicker fc = new FilePicker(I18n.msg("gui.frameoutput.directory.choose"),
                                               skin,
                                               stage,
                                               Paths.get(settings.frame.location),
                                               FilePickerComponent.FilePickerTarget.DIRECTORIES);
                fc.setShowHidden(settings.program.fileChooser.showHidden);
                fc.setShowHiddenConsumer((showHidden) -> settings.program.fileChooser.showHidden = showHidden);
                fc.setResultListener((success, result) -> {
                    if (success) {
                        // do stuff with result
                        frameOutputLocation.setText(TextUtils.capString(result.toString(), 45, true));
                        frameOutputPath = result;
                        frameOutputLocation.addListener(new OwnTextTooltip(result.toString(), skin));
                    }
                    return true;
                });
                fc.show(stage);

                return true;
            }
            return false;
        });

        // Prefix
        OwnLabel prefixLabel = new OwnLabel(I18n.msg("gui.frameoutput.prefix"), skin);
        frameOutputPrefix = new OwnTextField(settings.frame.prefix, skin, new RegexpValidator("^\\w+$"));
        frameOutputPrefix.setWidth(inputWidth);

        // FPS
        OwnLabel fpsLabel = new OwnLabel(I18n.msg("gui.target.fps"), skin);
        frameOutputFps = new OwnTextField(nf3.format(settings.frame.targetFps), skin, new DoubleValidator(Constants.MIN_FPS, Constants.MAX_FPS));
        frameOutputFps.setWidth(inputWidth);

        // Size
        OwnLabel frameoutputSizeLabel = new OwnLabel(I18n.msg("gui.frameoutput.size"), skin);
        frameoutputSizeLabel.setDisabled(settings.frame.isSimpleMode());
        OwnLabel xFrameLabel = new OwnLabel("×", skin);
        IValidator frameoutputSizeValidator = new IntValidator(ScreenshotSettings.MIN_SCREENSHOT_SIZE, ScreenshotSettings.MAX_SCREENSHOT_SIZE);
        foWidthField = new OwnTextField(Integer.toString(MathUtils.clamp(settings.frame.resolution[0],
                                                                         ScreenshotSettings.MIN_SCREENSHOT_SIZE,
                                                                         ScreenshotSettings.MAX_SCREENSHOT_SIZE)), skin, frameoutputSizeValidator);
        foWidthField.setWidth(inputSmallWidth);
        foWidthField.setDisabled(settings.frame.isSimpleMode());
        foHeightField = new OwnTextField(Integer.toString(MathUtils.clamp(settings.frame.resolution[1],
                                                                          ScreenshotSettings.MIN_SCREENSHOT_SIZE,
                                                                          ScreenshotSettings.MAX_SCREENSHOT_SIZE)), skin, frameoutputSizeValidator);
        foHeightField.setWidth(inputSmallWidth);
        foHeightField.setDisabled(settings.frame.isSimpleMode());
        HorizontalGroup foSizeGroup = new HorizontalGroup();
        foSizeGroup.space(pad10);
        foSizeGroup.addActor(foWidthField);
        foSizeGroup.addActor(xFrameLabel);
        foSizeGroup.addActor(foHeightField);

        // Quality
        OwnLabel foQualityLabel = new OwnLabel(I18n.msg("gui.screenshots.quality"), skin);
        frameQuality = new OwnSliderReset("", Constants.MIN_SCREENSHOT_QUALITY, Constants.MAX_SCREENSHOT_QUALITY, Constants.SLIDER_STEP, 93f, skin);
        frameQuality.setTooltip(I18n.msg("gui.screenshots.quality"));
        frameQuality.setName("frame quality");
        frameQuality.setWidth(sliderWidth);
        frameQuality.setValue(settings.frame.quality * 100f);

        // Format
        OwnLabel foFormatLabel = new OwnLabel(I18n.msg("gui.screenshots.format"), skin);
        ComboBoxBean[] frameFormats = new ComboBoxBean[]{new ComboBoxBean(I18n.msg("gui.screenshots.format.png"), 0), new ComboBoxBean(I18n.msg(
                "gui.screenshots.format.jpg"), 1)};
        frameOutputFormat = new OwnSelectBox<>(skin);
        frameOutputFormat.setItems(screenshotFormats);
        frameOutputFormat.setWidth(selectWidth);
        frameOutputFormat.addListener(event -> {
            if (event instanceof ChangeEvent) {
                enableComponents(frameOutputFormat.getSelected().value == 1, frameQuality, foQualityLabel);
                return true;
            }
            return false;
        });
        frameOutputFormat.setSelected(screenshotFormats[settings.frame.format.ordinal()]);
        enableComponents(frameOutputFormat.getSelected().value == 1, frameQuality, foQualityLabel);

        // Mode
        OwnLabel fomodeLabel = new OwnLabel(I18n.msg("gui.screenshots.mode"), skin);
        ComboBoxBean[] frameoutputModes = new ComboBoxBean[]{new ComboBoxBean(I18n.msg("gui.screenshots.mode.simple"), 0), new ComboBoxBean(I18n.msg(
                "gui.screenshots.mode.redraw"), 1)};
        frameOutputMode = new OwnSelectBox<>(skin);
        frameOutputMode.setItems(frameoutputModes);
        frameOutputMode.setWidth(selectWidth);
        frameOutputMode.addListener(event -> {
            if (event instanceof ChangeEvent) {
                // Simple
                // Redraw
                enableComponents(frameOutputMode.getSelected().value != 0, foWidthField, foHeightField, frameoutputSizeLabel, xFrameLabel);
                return true;
            }
            return false;
        });
        frameOutputMode.setSelected(frameoutputModes[settings.frame.mode.ordinal()]);
        frameOutputMode.addListener(new OwnTextTooltip(I18n.msg("gui.tooltip.screenshotmode"), skin));

        OwnImageButton frameoutputModeTooltip = new OwnImageButton(skin, "tooltip");
        frameoutputModeTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.tooltip.screenshotmode"), skin));

        HorizontalGroup foModeGroup = new HorizontalGroup();
        foModeGroup.space(pad10);
        foModeGroup.addActor(frameOutputMode);
        foModeGroup.addActor(frameoutputModeTooltip);

        // Counter
        OwnLabel counterLabel = new OwnLabel(I18n.msg("gui.frameoutput.sequence"), skin);
        HorizontalGroup counterGroup = new HorizontalGroup();
        counterGroup.space(pad10);
        frameSequenceNumber = new OwnLabel(Integer.toString(ImageRenderer.getSequenceNumber()), skin);
        frameSequenceNumber.setWidth(inputWidth);
        OwnTextButton resetCounter = new OwnTextButton(I18n.msg("gui.frameoutput.sequence.reset"), skin);
        resetCounter.pad(pad18);
        resetCounter.addListener((event) -> {
            if (event instanceof ChangeEvent) {
                ImageRenderer.resetSequenceNumber();
                frameSequenceNumber.setText("0");
            }
            return false;
        });

        counterGroup.addActor(frameSequenceNumber);

        // LABELS
        labels.addAll(frameOutputLocationLabel, prefixLabel, fpsLabel, fomodeLabel, frameoutputSizeLabel);

        // Add to table
        frameOutput.add(frameOutputInfo).colspan(2).left().padBottom(pad10).row();
        frameOutput.add(frameOutputLocationLabel).left().padRight(pad34).padBottom(pad10);
        frameOutput.add(frameOutputLocation).left().padBottom(pad10).row();
        frameOutput.add(prefixLabel).left().padRight(pad34).padBottom(pad10);
        frameOutput.add(frameOutputPrefix).left().padBottom(pad10).row();
        frameOutput.add(fpsLabel).left().padRight(pad34).padBottom(pad10);
        frameOutput.add(frameOutputFps).left().padBottom(pad10).row();
        frameOutput.add(fomodeLabel).left().padRight(pad34).padBottom(pad10);
        frameOutput.add(foModeGroup).left().padBottom(pad10).row();
        frameOutput.add(frameoutputSizeLabel).left().padRight(pad34).padBottom(pad10);
        frameOutput.add(foSizeGroup).left().padBottom(pad10).row();
        frameOutput.add(foFormatLabel).left().padRight(pad34).padBottom(pad10);
        frameOutput.add(frameOutputFormat).left().padBottom(pad10).row();
        frameOutput.add(foQualityLabel).left().padRight(pad34).padBottom(pad10);
        frameOutput.add(frameQuality).left().padBottom(pad10).row();
        frameOutput.add(counterLabel).left().padRight(pad34).padBottom(pad10);
        frameOutput.add(counterGroup).left().padBottom(pad10).row();
        frameOutput.add().padRight(pad34);
        frameOutput.add(resetCounter).left();

        // Add to content
        addContentGroup(contentFrames, titleFrameOutput, frameOutput, 0f);

        /*
         * ==== CAMERA ====
         */
        Table contentCamera = new Table(skin);
        contentCamera.align(Align.top | Align.left);

        // CAMERA RECORDING
        Table camrec = new Table(skin);

        OwnLabel titleCamrec = new OwnLabel(I18n.msg("gui.camerarec.title"), skin, "header");

        // fps
        OwnLabel camfpsLabel = new OwnLabel(I18n.msg("gui.target.fps"), skin);
        camRecFps = new OwnTextField(nf3.format(settings.camrecorder.targetFps), skin, new DoubleValidator(Constants.MIN_FPS, Constants.MAX_FPS));
        camRecFps.setWidth(inputWidth);
        OwnImageButton camrecFpsTooltip = new OwnImageButton(skin, "tooltip");
        camrecFpsTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.tooltip.playcamera.targetfps"), skin));

        // Keyframe preferences
        Button keyframePrefs = new OwnTextIconButton(I18n.msg("gui.keyframes.preferences"), skin, "preferences");
        keyframePrefs.setName("keyframe preferences");
        keyframePrefs.pad(pad18);
        keyframePrefs.addListener(new OwnTextTooltip(I18n.msg("gui.tooltip.kf.editprefs"), skin));
        keyframePrefs.addListener((event) -> {
            if (event instanceof ChangeListener.ChangeEvent) {
                KeyframePreferencesWindow kpw = new KeyframePreferencesWindow(stage, skin);
                kpw.setAcceptListener(() -> {
                    if (kpw.camcorderFps != null && kpw.camcorderFps.isValid()) {
                        camRecFps.setText(kpw.camcorderFps.getText());
                    }
                });
                kpw.show(stage);
                return true;
            }
            return false;
        });

        // Activate frame output automatically
        OwnLabel autoFrameOutputLabel = new OwnLabel(I18n.msg("gui.camerarec.frameoutput"), skin);
        cbAutoFrameOutput = new OwnCheckBox("", skin);
        cbAutoFrameOutput.setChecked(settings.camrecorder.frameOutput);
        cbAutoFrameOutput.addListener(new OwnTextTooltip(I18n.msg("gui.camerarec.frameoutput.tooltip"), skin));
        var autoFrameOutputTooltip = new OwnImageButton(skin, "tooltip");
        autoFrameOutputTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.camerarec.frameoutput.tooltip"), skin));

        // Hide UI automatically
        OwnLabel autoHideUILabel = new OwnLabel(I18n.msg("gui.camerarec.hideui"), skin);
        cbAutoHideUI = new OwnCheckBox("", skin);
        cbAutoHideUI.setChecked(settings.camrecorder.hideUI);
        cbAutoHideUI.addListener(new OwnTextTooltip(I18n.msg("gui.camerarec.hideui.tooltip"), skin));
        var autoHideUITooltip = new OwnImageButton(skin, "tooltip");
        autoHideUITooltip.addListener(new OwnTextTooltip(I18n.msg("gui.camerarec.hideui.tooltip"), skin));

        // LABELS
        labels.add(autoFrameOutputLabel, autoHideUILabel);

        // Add to table
        camrec.add(camfpsLabel).left().padRight(pad34).padBottom(pad10);
        camrec.add(camRecFps).left().fillX().padBottom(pad10);
        camrec.add(camrecFpsTooltip).left().padLeft(pad10).padBottom(pad10).row();
        camrec.add(autoFrameOutputLabel).left().padRight(pad34).padBottom(pad10);
        camrec.add(cbAutoFrameOutput).left().padBottom(pad10);
        camrec.add(autoFrameOutputTooltip).left().padLeft(pad10).padBottom(pad10).row();
        camrec.add(autoHideUILabel).left().padRight(pad34).padBottom(pad10);
        camrec.add(cbAutoHideUI).left().padBottom(pad10);
        camrec.add(autoHideUITooltip).left().padLeft(pad10).padBottom(pad10).row();
        camrec.add(keyframePrefs).colspan(3).left().padTop(pad34 * 2f).row();

        // Add to content
        addContentGroup(contentCamera, titleCamrec, camrec, 0f);

        /*
         * ===== STEREO ======
         */
        Table contentStereo = new Table(skin);
        contentStereo.align(Align.top | Align.left);

        // STEREO 3D
        OwnLabel title3D = new OwnLabel(I18n.msg("gui.stereo"), skin, "header");
        Table stereoTable = new Table(skin);

        // K
        var stereoKLabel = new OwnLabel(I18n.msg("gui.stereo.k"), skin);
        OwnSliderReset stereoK = new OwnSliderReset("", Constants.MIN_STEREO_K, Constants.MAX_STEREO_K, Constants.SLIDER_STEP_TINY, 0.2f, skin);
        stereoK.setTooltip(I18n.msg("gui.stereo.k"));
        stereoK.setName("stereo k");
        stereoK.setWidth(sliderWidth);
        stereoK.setValue((float) settings.program.modeStereo.k);
        stereoK.connect(Event.STEREO_K_CMD);

        var nf = new DecimalFormat("###0");
        // IPD
        var ipdLabel = new OwnLabel(I18n.msg("gui.stereo.ipd"), skin);
        OwnSliderReset ipd = new OwnSliderReset("", Constants.MIN_STEREO_IPD, Constants.MAX_STEREO_IPD, Constants.SLIDER_STEP_TINY, 64f, skin);
        ipd.setTooltip(I18n.msg("gui.stereo.ipd"));
        ipd.setName("stereo ipd");
        ipd.setWidth(sliderWidth);
        ipd.setValueLabelTransform((val) -> nf.format(val) + " " + I18n.msg("gui.unit.mm"));
        ipd.setValue((float) settings.program.modeStereo.ipd);
        ipd.connect(Event.STEREO_IPD_CMD);
        // Screen dist
        var screenDistLabel = new OwnLabel(I18n.msg("gui.stereo.screen"), skin);
        OwnSliderReset screenDistance = new OwnSliderReset("", Constants.MIN_STEREO_SD, Constants.MAX_STEREO_SD, true, 600f, skin);
        screenDistance.setTooltip(I18n.msg("gui.stereo.screen"));
        screenDistance.setLogarithmicExponent(3.0);
        screenDistance.setName("stereo screen dist");
        screenDistance.setWidth(sliderWidth);
        screenDistance.setValueLabelTransform((val) -> nf.format(val) + " " + I18n.msg("gui.unit.mm"));
        screenDistance.setMappedValue((float) settings.program.modeStereo.screenDistance);
        screenDistance.connect(Event.STEREO_SCREEN_DIST_CMD);
        // Anaglyph custom colors
        var customColorsLabel = new OwnLabel(I18n.msg("gui.stereo.anaglyph.custom"), skin);
        // Left
        anaglyphCustomLeft = new ColorPicker(GaiaSky.settings().program.modeStereo.customColorLeft, stage, skin);
        anaglyphCustomLeft.setNewColorRunnable(() -> {
            EventManager.publish(Event.STEREO_ANAGLYPH_CUSTOM_COLOR_LEFT_CMD, anaglyphCustomLeft, anaglyphCustomLeft.getPickedColor());
        });

        // Right
        anaglyphCustomRight = new ColorPicker(GaiaSky.settings().program.modeStereo.customColorRight, stage, skin);
        anaglyphCustomRight.setNewColorRunnable(() -> {
            EventManager.publish(Event.STEREO_ANAGLYPH_CUSTOM_COLOR_RIGHT_CMD, anaglyphCustomRight, anaglyphCustomRight.getPickedColor());
        });
        // Table
        var customColorsTable = new Table(skin);
        customColorsTable.add(new OwnLabel(I18n.msg("gui.left"), skin)).left().padRight(pad18);
        customColorsTable.add(anaglyphCustomLeft).left().padRight(pad34 * 2f);
        customColorsTable.add(new OwnLabel(I18n.msg("gui.right"), skin)).left().padRight(pad18);
        customColorsTable.add(anaglyphCustomRight).left().padRight(pad34);

        labels.add(stereoKLabel, ipdLabel, screenDistLabel, customColorsLabel);

        // Add to table
        stereoTable.add(stereoKLabel).left().padRight(pad34).padBottom(pad18 * 3f);
        stereoTable.add(stereoK).left().fillX().padBottom(pad18 * 3f).row();
        stereoTable.add(new Separator(skin, "gray")).colspan(2).bottom().left().expandX().fillX().padBottom(pad20).row();
        stereoTable.add(ipdLabel).left().padRight(pad34).padBottom(pad18);
        stereoTable.add(ipd).left().fillX().padBottom(pad18).row();
        stereoTable.add(screenDistLabel).left().padRight(pad34).padBottom(pad18);
        stereoTable.add(screenDistance).left().fillX().padBottom(pad18).row();
        stereoTable.add(customColorsLabel).left().padRight(pad34).padBottom(pad18);
        stereoTable.add(customColorsTable).left().padBottom(pad18).row();

        // Add to content
        addContentGroup(contentStereo, title3D, stereoTable, 0f);

        /*
         * ==== PANORAMA ====
         */
        Table content360 = new Table(skin);
        content360.align(Align.top | Align.left);

        // CUBEMAP
        var titleCubemap = new OwnLabel(I18n.msg("gui.360"), skin, "header");
        Table cubemap = new Table(skin);

        // Info
        String cminfostr = I18n.msg("gui.360.info") + '\n';
        ssLines = GlobalResources.countOccurrences(cminfostr, '\n');
        TextArea cmInfo = new OwnTextArea(cminfostr, skin, "info");
        cmInfo.setDisabled(true);
        cmInfo.setPrefRows(ssLines + 1);
        cmInfo.setWidth(taWidth);
        cmInfo.clearListeners();

        // Resolution mode and quality choices, shared by the panorama and planetarium tabs
        ComboBoxBean<ResolutionMode>[] resolutionModes = new ComboBoxBean[ResolutionMode.values().length];
        resolutionModes[ResolutionMode.AUTO.ordinal()] = new ComboBoxBean<>(I18n.msg("gui.360.resolution.auto"), ResolutionMode.AUTO);
        resolutionModes[ResolutionMode.MANUAL.ordinal()] = new ComboBoxBean<>(I18n.msg("gui.360.resolution.manual"), ResolutionMode.MANUAL);
        ComboBoxBean<Float>[] resolutionQualities = new ComboBoxBean[CUBEMAP_QUALITIES.length];
        for (int qi = 0; qi < CUBEMAP_QUALITIES.length; qi++) {
            resolutionQualities[qi] = new ComboBoxBean<>(CUBEMAP_QUALITY_NAMES[qi], CUBEMAP_QUALITIES[qi]);
        }

        // Resolution: automatic (from the output resolution) or manual
        cmResolutionModeLabel = new OwnLabel(I18n.msg("gui.360.resolution"), skin);
        cmResolutionMode = new OwnSelectBox<>(skin);
        cmResolutionMode.setItems(resolutionModes);
        cmResolutionMode.setWidth(selectWidth);
        cmResolutionMode.setSelected(resolutionModes[settings.program.modeCubemap.resolutionMode.ordinal()]);
        cmResolutionMode.addListener(event -> {
            if (event instanceof ChangeEvent) {
                plResolutionMode.setSelected(cmResolutionMode.getSelected());
                updateCubemapResolutionWidgets();
                return true;
            }
            return false;
        });
        cmResolutionMode.addListener(new OwnTextTooltip(I18n.msg("gui.360.resolution.tooltip"), skin));

        // Quality of the automatic resolution
        cmQualityLabel = new OwnLabel(I18n.msg("gui.360.resolution.quality"), skin);
        cmResolutionQuality = new OwnSelectBox<>(skin);
        cmResolutionQuality.setItems(resolutionQualities);
        cmResolutionQuality.setWidth(selectWidth);
        cmResolutionQuality.setSelectedIndex(cubemapQualityIndex(settings.program.modeCubemap.faceResolutionQuality));
        cmResolutionQuality.addListener(event -> {
            if (event instanceof ChangeEvent) {
                plResolutionQuality.setSelected(cmResolutionQuality.getSelected());
                updateCubemapResolutionWidgets();
                return true;
            }
            return false;
        });
        cmResolutionQuality.addListener(new OwnTextTooltip(I18n.msg("gui.360.resolution.quality.tooltip"), skin));

        // Manual resolution, which also shows the computed one in automatic mode
        cmResolutionLabel = new OwnLabel(I18n.msg("gui.360.resolution.manual.label"), skin);
        cmResolution = new OwnSliderReset("", Constants.MIN_CUBEMAP_RES, Constants.MAX_CUBEMAP_RES, Constants.SLIDER_STEP, 1500f, skin);
        cmResolution.setTooltip(I18n.msg("gui.360.resolution.manual.label"));
        cmResolution.setWidth(sliderWidth);
        cmResolution.setValueLabelTransform((value) -> String.format("%d×%d", value.intValue(), value.intValue()));
        cmResolution.setValue(settings.program.modeCubemap.faceResolution);
        cmResolution.addListener((event) -> {
            if (event instanceof ChangeEvent) {
                plResolution.setValue(cmResolution.getValue());
                return true;
            }
            return false;
        });
        cmResolution.addListener(new OwnTextTooltip(I18n.msg("gui.360.resolution.manual.label"), skin));

        // LABELS
        labels.add(cmResolutionModeLabel, cmQualityLabel, cmResolutionLabel);

        // Add to table
        cubemap.add(cmInfo).colspan(2).left().padBottom(pad10).row();
        cubemap.add(cmResolutionModeLabel).left().padRight(pad34).padBottom(pad10);
        cubemap.add(cmResolutionMode).left().fillX().padBottom(pad10).row();
        cubemap.add(cmQualityLabel).left().padRight(pad34).padBottom(pad10);
        cubemap.add(cmResolutionQuality).left().fillX().padBottom(pad10).row();
        cubemap.add(cmResolutionLabel).left().padRight(pad34).padBottom(pad10);
        cubemap.add(cmResolution).left().fillX().padBottom(pad10).row();

        // Add to content
        addContentGroup(content360, titleCubemap, cubemap, 0f);

        /*
         * ==== PLANETARIUM ====
         */
        Table contentPlanetarium = new Table(skin);
        contentPlanetarium.align(Align.top | Align.left);

        // Planetarium title
        var titlePlanetarium = new OwnLabel(I18n.msg("gui.planetarium"), skin, "header");
        var planetarium = new Table(skin);

        // Aperture
        var apertureLabel = new OwnLabel(I18n.msg("gui.planetarium.aperture"), skin);
        OwnSliderReset plAperture = new OwnSliderReset("", Constants.MIN_PL_APERTURE, Constants.MAX_PL_APERTURE, Constants.SLIDER_STEP, 180f, skin);
        plAperture.setTooltip(I18n.msg("gui.planetarium.aperture"));
        plAperture.setValueLabelTransform((value) -> String.format("%.1f°", value));
        plAperture.setValue(settings.program.modeCubemap.planetarium.aperture);
        plAperture.connect(Event.PLANETARIUM_APERTURE_CMD);
        plAperture.setWidth(sliderWidth);

        // Skew angle
        var plAngleLabel = new OwnLabel(I18n.msg("gui.planetarium.angle"), skin);
        OwnSliderReset plAngle = new OwnSliderReset("",
                                                    Constants.MIN_PL_ZENITH_ANGLE,
                                                    Constants.MAX_PL_ZENITH_ANGLE,
                                                    Constants.SLIDER_STEP,
                                                    50f,
                                                    skin);
        plAngle.setTooltip(I18n.msg("gui.planetarium.angle"));
        plAngle.setValueLabelTransform((value) -> String.format("%.1f°", value));
        plAngle.setValue(settings.program.modeCubemap.planetarium.angle);
        plAngle.connect(Event.PLANETARIUM_ANGLE_CMD);
        plAngle.setWidth(sliderWidth);

        // Info
        var plInfoStr = I18n.msg("gui.planetarium.info") + '\n';
        ssLines = GlobalResources.countOccurrences(plInfoStr, '\n');
        var plInfo = new OwnTextArea(plInfoStr, skin, "info");
        plInfo.setDisabled(true);
        plInfo.setPrefRows(ssLines + 1);
        plInfo.setWidth(taWidth);
        plInfo.clearListeners();

        // Resolution: automatic or manual
        plResolutionModeLabel = new OwnLabel(I18n.msg("gui.360.resolution"), skin);
        plResolutionMode = new OwnSelectBox<>(skin);
        plResolutionMode.setItems(resolutionModes);
        plResolutionMode.setWidth(selectWidth);
        plResolutionMode.setSelectedIndex(settings.program.modeCubemap.resolutionMode.ordinal());
        plResolutionMode.addListener(event -> {
            if (event instanceof ChangeEvent) {
                cmResolutionMode.setSelected(plResolutionMode.getSelected());
                updateCubemapResolutionWidgets();
                return true;
            }
            return false;
        });
        plResolutionMode.addListener(new OwnTextTooltip(I18n.msg("gui.360.resolution.tooltip"), skin));

        // Quality of the automatic resolution
        plQualityLabel = new OwnLabel(I18n.msg("gui.360.resolution.quality"), skin);
        plResolutionQuality = new OwnSelectBox<>(skin);
        plResolutionQuality.setItems(resolutionQualities);
        plResolutionQuality.setWidth(selectWidth);
        plResolutionQuality.setSelectedIndex(cubemapQualityIndex(settings.program.modeCubemap.faceResolutionQuality));
        plResolutionQuality.addListener(event -> {
            if (event instanceof ChangeEvent) {
                cmResolutionQuality.setSelected(plResolutionQuality.getSelected());
                updateCubemapResolutionWidgets();
                return true;
            }
            return false;
        });
        plResolutionQuality.addListener(new OwnTextTooltip(I18n.msg("gui.360.resolution.quality.tooltip"), skin));

        // Manual resolution, which also shows the computed one in automatic mode
        plResolutionLabel = new OwnLabel(I18n.msg("gui.360.resolution.manual.label"), skin);
        plResolution = new OwnSliderReset("", Constants.MIN_CUBEMAP_RES, Constants.MAX_CUBEMAP_RES, Constants.SLIDER_STEP, 1500f, skin);
        plResolution.setTooltip(I18n.msg("gui.360.resolution.manual.label"));
        plResolution.setWidth(sliderWidth);
        plResolution.setValueLabelTransform((value) -> String.format("%d×%d", value.intValue(), value.intValue()));
        plResolution.setValue(settings.program.modeCubemap.faceResolution);
        plResolution.addListener((event) -> {
            if (event instanceof ChangeEvent) {
                cmResolution.setValue(plResolution.getValue());
                return true;
            }
            return false;
        });
        plResolution.addListener(new OwnTextTooltip(I18n.msg("gui.360.resolution.manual.label"), skin));

        // LABELS
        labels.add(plResolutionModeLabel, plQualityLabel, plResolutionLabel, plAngleLabel);

        // Add to table
        planetarium.add(apertureLabel).left().padRight(pad34).padBottom(pad18 * 3f);
        planetarium.add(plAperture).left().fillX().padBottom(pad18 * 3f).row();
        planetarium.add(plAngleLabel).left().padRight(pad34).padBottom(pad18 * 3f);
        planetarium.add(plAngle).left().fillX().padBottom(pad18 * 3f).row();
        planetarium.add(plInfo).colspan(2).left().padBottom(pad10).row();
        planetarium.add(plResolutionModeLabel).left().padRight(pad34).padBottom(pad10);
        planetarium.add(plResolutionMode).left().fillX().padBottom(pad10).row();
        planetarium.add(plQualityLabel).left().padRight(pad34).padBottom(pad10);
        planetarium.add(plResolutionQuality).left().fillX().padBottom(pad10).row();
        planetarium.add(plResolutionLabel).left().padRight(pad34).padBottom(pad10);
        planetarium.add(plResolution).left().fillX().padBottom(pad10).row();

        // Both tabs are built: show the widgets that apply to the selected mode
        updateCubemapResolutionWidgets();

        // Spherical mirror
        OwnLabel titleSphericalMirror = new OwnLabel(I18n.msg("gui.planetarium.sphericalmirror"), skin, "header");
        Table sphericalMirror = new Table(skin);

        // Warp file
        OwnLabel warpFileLabel = new OwnLabel(I18n.msg("gui.planetarium.sphericalmirror.warpfile"), skin);
        var currentMeshWarp = settings.program.modeCubemap.planetarium.sphericalMirrorWarp;
        var meshWarpText = currentMeshWarp != null ? currentMeshWarp.getFileName().toString() : I18n.msg(
                "gui.planetarium.sphericalmirror.warpfile.select");
        var meshWarpPath = currentMeshWarp != null ? currentMeshWarp.getParent() : SysUtils.getUserHome();
        meshWarpFileLocation = new OwnTextButton(TextUtils.capString(meshWarpText, 45), skin);
        meshWarpFileLocation.pad(pad10, pad34, pad10, pad34);
        meshWarpFileLocation.addListener(new OwnTextTooltip(currentMeshWarp != null ? currentMeshWarp.toString() : I18n.msg(
                "gui.planetarium.sphericalmirror.warpfile.select"), skin));
        meshWarpFilePath = settings.program.modeCubemap.planetarium.sphericalMirrorWarp;
        meshWarpFileLocation.addListener(event -> {
            if (event instanceof ChangeEvent) {
                FilePicker fc = new FilePicker(I18n.msg("gui.planetarium.sphericalmirror.warpfile"),
                                               skin,
                                               stage,
                                               meshWarpPath,
                                               FilePickerComponent.FilePickerTarget.FILES);
                fc.setShowHidden(settings.program.fileChooser.showHidden);
                fc.setShowHiddenConsumer((showHidden) -> settings.program.fileChooser.showHidden = showHidden);
                fc.setFileFilter(pathname -> Files.exists(pathname) && Files.isRegularFile(pathname));
                fc.setAcceptedFiles("*.*");
                fc.setResultListener((success, result) -> {
                    if (success) {
                        if (WarpMeshReader.isValidWarpMeshAscii(result)) {
                            // do stuff with result
                            meshWarpFileLocation.setText(TextUtils.capString(result.getFileName().toString(), 45));
                            meshWarpFilePath = result;
                            meshWarpFileLocation.addListener(new OwnTextTooltip(result.toString(), skin));
                        } else {
                            EventManager.publish(Event.POST_POPUP_NOTIFICATION,
                                                 this,
                                                 I18n.msg("gui.planetarium.sphericalmirror.warpfile.invalid", result.toString()));
                        }
                    }
                    return true;
                });
                fc.show(stage);

                return true;
            }
            return false;
        });
        OwnImageButton meshWarpTooltip = new OwnImageButton(skin, "tooltip");
        meshWarpTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.planetarium.sphericalmirror.warpfile.tooltip"), skin));

        // LABELS
        labels.add(warpFileLabel);

        // Add to table
        sphericalMirror.add(warpFileLabel).left().padRight(pad34).padBottom(pad18 * 3f);
        sphericalMirror.add(meshWarpFileLocation).left().fillX().padBottom(pad18 * 3f).padRight(pad18);
        sphericalMirror.add(meshWarpTooltip).left().padBottom(pad18 * 3f);

        // Add to content
        addContentGroup(contentPlanetarium, titlePlanetarium, planetarium, 0f);
        addContentGroup(contentPlanetarium, titleSphericalMirror, sphericalMirror);


        /*
         * ==== DATA ====
         */
        var contentDataTable = new Table(skin);
        contentDataTable.align(Align.top | Align.left);
        var contentData = new OwnScrollPane(contentDataTable, skin, "minimalist-nobg");
        contentData.setHeight(scrollHeight);
        contentData.setScrollingDisabled(true, false);
        contentData.setFadeScrollBars(false);

        // GENERAL OPTIONS
        var titleGeneralData = new OwnLabel(I18n.msg("gui.data.options"), skin, "header");

        // High accuracy positions
        var highAccuracyPositionsLabel = new OwnLabel(I18n.msg("gui.data.highaccuracy"), skin);
        highAccuracyPositions = new OwnCheckBox("", skin);
        highAccuracyPositions.setChecked(settings.data.highAccuracy);
        highAccuracyPositions.addListener(new OwnTextTooltip(I18n.msg("gui.tooltip.data.highaccuracy"), skin));
        var highAccTooltip = new OwnImageButton(skin, "tooltip");
        highAccTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.tooltip.data.highaccuracy"), skin));

        // Pull cloud data
        var pullCloudDataLabel = new OwnLabel(I18n.msg("gui.data.clouds.pull"), skin);
        pullCloudData = new OwnCheckBox("", skin);
        pullCloudData.setChecked(settings.data.pullCloudData);

        // Name conflicts
        var nameConflictsLabel = new OwnLabel(I18n.msg("gui.conflicts.confirmation"), skin);
        showNameConflicts = new OwnCheckBox("", skin);
        showNameConflicts.setChecked(settings.program.showNameConflicts);

        labels.add(highAccuracyPositionsLabel, pullCloudDataLabel, nameConflictsLabel);

        // DATA SOURCE
        OwnLabel titleData = new OwnLabel(I18n.msg("gui.data.source"), skin, "header");

        // Info
        String dsInfoStr = I18n.msg("gui.data.source.info") + '\n';
        int dsLines = GlobalResources.countOccurrences(dsInfoStr, '\n');
        TextArea dataSourceInfo = new OwnTextArea(dsInfoStr, skin, "info");
        dataSourceInfo.setDisabled(true);
        dataSourceInfo.setPrefRows(dsLines + 1);
        dataSourceInfo.setWidth(taWidth);
        dataSourceInfo.clearListeners();

        OwnTextButton dataDownload = new OwnTextButton(I18n.msg("gui.download.title"), skin);
        dataDownload.pad(pad34, pad34 * 2f, pad34, pad34 * 2f);
        dataDownload.setHeight(buttonHeight);
        dataDownload.addListener((event) -> {
            if (event instanceof ChangeEvent) {
                if (DatasetGroup.serverDataDescriptor != null || DatasetGroup.localDataDescriptor != null) {
                    DatasetGroup dd = DatasetGroup.serverDataDescriptor != null ? DatasetGroup.serverDataDescriptor : DatasetGroup.localDataDescriptor;
                    DatasetManagerWindow ddw = new DatasetManagerWindow(stage, skin, dd, false, I18n.msg("gui.save"));
                    ddw.setModal(true);
                    ddw.show(stage);
                } else {
                    // No data descriptor? Try to download it.
                    FileHandle dataDescriptor = Gdx.files.absolute(SysUtils.getDataTempDir(settings.data.location) + "/" + descriptorFileName());
                    DownloadHelper.downloadFile(settings.program.url.getCurrentDataDescriptor(),
                                                dataDescriptor,
                                                GaiaSky.settings().program.offlineMode,
                                                null,
                                                null,
                                                (digest) -> {
                                                    DatasetGroup dd = DatasetUtils.instance().buildServerDatasets(dataDescriptor);
                                                    DatasetManagerWindow ddw = new DatasetManagerWindow(stage, skin, dd, false, null);
                                                    ddw.setModal(true);
                                                    ddw.show(stage);
                                                },
                                                () -> {
                                                    // Fail?
                                                    logger.error("No internet connection or server is down!");
                                                    GuiUtils.addNoConnectionWindow(skin, stage);
                                                },
                                                null);
                }
                return true;
            }
            return false;
        });

        // ATTITUDE
        OwnLabel titleAttitude = new OwnLabel(I18n.msg("gui.gaia.attitude"), skin, "header");
        Table attitude = new Table(skin);

        real = new OwnCheckBox(I18n.msg("gui.gaia.real"), skin, "radio", pad10);
        real.setChecked(settings.data.realGaiaAttitude);
        OwnCheckBox nsl = new OwnCheckBox(I18n.msg("gui.gaia.nsl"), skin, "radio", pad10);
        nsl.setChecked(!settings.data.realGaiaAttitude);

        new ButtonGroup<>(real, nsl);

        // Add to table
        attitude.add(nsl).left().padBottom(pad10).padRight(pad20);
        attitude.add(getRequiresRestartLabel()).left().padBottom(pad10).row();
        attitude.add(real).left().padBottom(pad10).padRight(pad20);
        attitude.add(getRequiresRestartLabel()).left().padBottom(pad10).row();
        Cell<Actor> noticeAttCell = attitude.add((Actor) null);
        noticeAttCell.colspan(2).left();

        EventListener attNoticeListener = event -> {
            if (event instanceof ChangeEvent) {
                if (noticeAttCell.getActor() == null) {
                    String nextInfoStr = I18n.msg("gui.ui.info") + '\n';
                    int lines1 = GlobalResources.countOccurrences(nextInfoStr, '\n');
                    TextArea nextTimeInfo = new OwnTextArea(nextInfoStr, skin, "info");
                    nextTimeInfo.setDisabled(true);
                    nextTimeInfo.setPrefRows(lines1 + 1);
                    nextTimeInfo.setWidth(taWidth);
                    nextTimeInfo.clearListeners();
                    noticeAttCell.setActor(nextTimeInfo);
                }
                return true;
            }
            return false;
        };
        real.addListener(attNoticeListener);
        nsl.addListener(attNoticeListener);

        Table generalData = new Table(skin);
        generalData.add(highAccuracyPositionsLabel).left().padBottom(pad10);
        generalData.add(highAccuracyPositions).left().padRight(pad34).padBottom(pad10);
        generalData.add(highAccTooltip).left().padBottom(pad10).row();
        generalData.add(pullCloudDataLabel).left().padBottom(pad34);
        generalData.add(pullCloudData).left().padRight(pad34).padBottom(pad34).row();
        generalData.add(nameConflictsLabel).left().padBottom(pad34);
        generalData.add(showNameConflicts).left().padRight(pad34).padBottom(pad34).row();

        // Add to content
        addContentGroup(contentDataTable, titleGeneralData, generalData, 0f);

        if (!welcomeScreen) {
            Table dataSource = new Table(skin);
            dataSource.add(dataSourceInfo).left().padBottom(pad10).row();
            dataSource.add(dataDownload).left().padBottom(pad34).row();

            addContentGroup(contentDataTable, titleData, dataSource);
        }
        addContentGroup(contentDataTable, titleAttitude, attitude);

        /*
         * ==== CONNECTIONS ====
         */
        var contentConnectionsTable = new Table(skin);
        var contentConnections = new OwnScrollPane(contentConnectionsTable, skin, "minimalist-nobg");
        // Leaves room for the result line of the URL tests, which sits under the pane.
        contentConnections.setHeight(scrollHeight + 280f);
        contentConnections.setScrollingDisabled(true, false);
        contentConnections.setFadeScrollBars(false);
        contentConnectionsTable.align(Align.top | Align.left);

        OwnLabel titleRest = new OwnLabel(I18n.msg("gui.rest"), skin, "header");

        var restTable = new Table(skin);

        // Port.
        var currentPort = settings.program.net.restPort;
        var portLabel = new OwnLabel(I18n.msg("gui.rest.port"), skin);
        restPort = new OwnTextField(Integer.toString(currentPort), skin, new PortValidator());
        var portTooltip = new OwnImageButton(skin, "tooltip");
        portTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.rest.port.info"), skin));

        // REST enabled checkbox.
        var restEnabledLabel = new OwnLabel(I18n.msg("gui.rest.enable"), skin);
        restEnabled = new OwnCheckBox("", skin);
        restEnabled.setChecked(settings.program.net.restEnabled);
        restEnabled.addListener((event) -> {
            if (event instanceof ChangeEvent) {
                restPort.setDisabled(!restEnabled.isChecked());
            }
            return true;
        });
        restPort.setDisabled(!restEnabled.isChecked());

        // Loopback only.
        var restLoopbackLabel = new OwnLabel(I18n.msg("gui.rest.loopback"), skin);
        restLoopbackOnly = new OwnCheckBox("", skin);
        restLoopbackOnly.setChecked(settings.program.net.restLoopbackOnly);
        var restLoopbackTooltip = new OwnImageButton(skin, "tooltip");
        restLoopbackTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.rest.loopback.info"), skin));

        // Apply.
        OwnTextButton applyRESTSettings = new OwnTextButton(I18n.msg("gui.apply"), skin);
        applyRESTSettings.addListener(event -> {
            if (event instanceof ChangeEvent) {
                applyRESTSettings(true);
                return true;
            } else {
                return false;
            }
        });
        applyRESTSettings.pad(0, pad34, 0, pad34);
        applyRESTSettings.setHeight(buttonHeight);

        labels.add(portLabel, restEnabledLabel, restLoopbackLabel);

        restTable.add(restEnabledLabel).left().padBottom(pad10);
        restTable.add(restEnabled).left().padBottom(pad10).row();
        restTable.add(portLabel).left().padBottom(pad10);
        restTable.add(restPort).left().padBottom(pad10).padRight(pad34);
        restTable.add(portTooltip).left().padBottom(pad10).row();
        restTable.add(restLoopbackLabel).left().padBottom(pad10);
        restTable.add(restLoopbackOnly).left().padBottom(pad10).padRight(pad34);
        restTable.add(restLoopbackTooltip).left().padBottom(pad10).row();
        // Only add 'apply' when not in welcome screen mode.
        if (!welcomeScreen)
            restTable.add(applyRESTSettings).left().padBottom(pad34).row();

        restServerStatusCell = restTable.add().left();
        updateRESTServerStatus(true);

        addContentGroup(contentConnectionsTable, titleRest, restTable, 0f);

        /*
         * ==== URLS ====
         */
        OwnLabel titleUrls = new OwnLabel(I18n.msg("gui.connections.urls"), skin, "header");
        var urlsTable = new Table(skin);
        var urlSettings = settings.program.url;

        // Data mirrors, one per line.
        var dataMirrorLabel = new OwnLabel(I18n.msg("gui.connections.mirror"), skin);
        dataMirrors = new OwnTextArea(String.join("\n", urlSettings.dataMirrors == null ? new String[0] : urlSettings.dataMirrors), skin, "default");
        dataMirrors.setWidth(inputWidth);
        dataMirrors.setHeight(90f);
        var dataMirrorTest = createTestButton(this::testDataMirrors);
        var dataMirrorTooltip = new OwnImageButton(skin, "tooltip");
        dataMirrorTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.connections.mirror.info"), skin));

        // External URLs.
        var tapLabel = new OwnLabel(I18n.msg("gui.connections.tap"), skin);
        urlTap = new OwnTextField(urlSettings.tap, skin);
        urlTap.setWidth(inputWidth);
        var tapTest = createUrlTestButton(urlTap);
        var tapTooltip = new OwnImageButton(skin, "tooltip");
        tapTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.connections.tap.info"), skin));

        var singleSourceLabel = new OwnLabel(I18n.msg("gui.connections.singlesource"), skin);
        urlSingleSource = new OwnTextField(urlSettings.singleSource, skin);
        urlSingleSource.setWidth(inputWidth);
        var singleSourceTest = createUrlTestButton(urlSingleSource);
        var singleSourceTooltip = new OwnImageButton(skin, "tooltip");
        singleSourceTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.connections.singlesource.info"), skin));

        var simbadLabel = new OwnLabel(I18n.msg("gui.connections.simbad"), skin);
        urlSimbad = new OwnTextField(urlSettings.simbad, skin);
        urlSimbad.setWidth(inputWidth);
        var simbadTest = createUrlTestButton(urlSimbad);
        var simbadTooltip = new OwnImageButton(skin, "tooltip");
        simbadTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.connections.simbad.info"), skin));

        labels.addAll(dataMirrorLabel, tapLabel, singleSourceLabel, simbadLabel);

        addUrlRow(urlsTable, dataMirrorLabel, dataMirrors, dataMirrorTest, dataMirrorTooltip);
        addUrlRow(urlsTable, tapLabel, urlTap, tapTest, tapTooltip);
        addUrlRow(urlsTable, singleSourceLabel, urlSingleSource, singleSourceTest, singleSourceTooltip);
        addUrlRow(urlsTable, simbadLabel, urlSimbad, simbadTest, simbadTooltip);

        addContentGroup(contentConnectionsTable, titleUrls, urlsTable);

        /*
         * ==== SESAME ====
         */
        OwnLabel titleSesame = new OwnLabel(I18n.msg("gui.connections.sesame"), skin, "header");
        var sesameTable = new Table(skin);
        var searchSettings = settings.program.search;

        // Enable Sesame name discovery.
        var sesameEnableLabel = new OwnLabel(I18n.msg("gui.connections.sesame.enable"), skin);
        sesameNameDiscovery = new OwnCheckBox("", skin);
        sesameNameDiscovery.setChecked(searchSettings.sesameNameDiscovery);
        var sesameEnableTooltip = new OwnImageButton(skin, "tooltip");
        sesameEnableTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.connections.sesame.enable.info"), skin));

        // Sesame resolver URL.
        var sesameUrlLabel = new OwnLabel(I18n.msg("gui.connections.sesame.url"), skin);
        sesameUrl = new OwnTextField(searchSettings.sesameUrl, skin);
        sesameUrl.setWidth(inputWidth);
        var sesameUrlTest = createUrlTestButton(sesameUrl);
        var sesameUrlTooltip = new OwnImageButton(skin, "tooltip");
        sesameUrlTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.connections.sesame.url.info"), skin));

        labels.addAll(sesameEnableLabel, sesameUrlLabel);

        sesameTable.add(sesameEnableLabel).left().padBottom(pad10).padRight(pad18);
        sesameTable.add(sesameNameDiscovery).left().padBottom(pad10).padRight(pad18);
        sesameTable.add().padBottom(pad10).padRight(pad18);
        sesameTable.add(sesameEnableTooltip).left().padBottom(pad10).row();

        addUrlRow(sesameTable, sesameUrlLabel, sesameUrl, sesameUrlTest, sesameUrlTooltip);

        addContentGroup(contentConnectionsTable, titleSesame, sesameTable);

        // Whatever is already configured counts as tested, so only changed values are requested.
        initialMirrors = mirrorLines();
        for (var field : new OwnTextField[]{urlTap, urlSingleSource, urlSimbad, sesameUrl}) {
            var configured = urlCheckFor(field);
            if (configured != null) {
                validatedUrls.put(field, configured.value);
            }
        }

        // Single result line for all URL tests, pinned under the scroll pane.
        urlTestResult = new OwnLabel("", skin);
        urlTestResult.setWrap(true);

        var contentConnectionsWrapper = new Table(skin);
        contentConnectionsWrapper.align(Align.top | Align.left);
        contentConnectionsWrapper.add(contentConnections).growX().row();
        // Fixed min height, so the pane above does not jump when a message appears.
        contentConnectionsWrapper.add(urlTestResult).left().padTop(pad10).growX().minHeight(30f);



        /*
         * ==== SYSTEM ====
         */
        Table contentSystem = new Table(skin);
        contentSystem.align(Align.top | Align.left);

        // SYSTEM PREFERENCES
        OwnLabel titleSystemPrefs = new OwnLabel(I18n.msg("gui.system.reporting"), skin, "header");
        Table stats = new Table(skin);

        // DEBUG INFO
        OwnLabel debugInfoLabel = new OwnLabel(I18n.msg("gui.system.debuginfo"), skin);
        debugInfo = new OwnCheckBox("", skin);
        debugInfo.setChecked(settings.program.debugInfo);
        debugInfo.addListener((event) -> {
            if (event instanceof ChangeEvent) {
                EventManager.publish(Event.SHOW_DEBUG_CMD, debugInfo, !settings.program.debugInfo);
                return true;
            }
            return false;
        });

        // SHADER CACHE
        OwnLabel cacheLabel = new OwnLabel(I18n.msg("gui.system.shader.cache"), skin);
        shaderCache = new OwnCheckBox("", skin);
        shaderCache.setChecked(settings.program.shaderCache);
        OwnImageButton shaderCacheTooltip = new OwnImageButton(skin, "tooltip");
        shaderCacheTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.system.shader.cache.info"), skin));

        // CLEAR SHADER CACHE BUTTON
        OwnTextButton clearCache = new OwnTextButton(I18n.msg("gui.system.shader.cache.clear"), skin);
        clearCache.addListener(event -> {
            if (event instanceof ChangeEvent ce) {
                var path = SysUtils.getShaderCacheDir();
                try {
                    FileUtils.cleanDirectory(path.toFile());
                    EventManager.publish(Event.POST_POPUP_NOTIFICATION, clearCache, I18n.msg("gui.system.shader.cache.clean", path.toString()), 4f);
                } catch (IOException e) {
                    logger.error(e);
                }
                return true;
            } else {
                return false;
            }
        });
        clearCache.pad(0, pad34, 0, pad34);
        clearCache.setHeight(buttonHeight);

        // EXIT CONFIRMATION
        OwnLabel exitConfirmationLabel = new OwnLabel(I18n.msg("gui.quit.confirmation"), skin);
        exitConfirmation = new OwnCheckBox("", skin);
        exitConfirmation.setChecked(settings.program.exitConfirmation);

        labels.addAll(debugInfoLabel, cacheLabel, exitConfirmationLabel);

        // RELOAD DEFAULTS
        OwnTextButton reloadDefaults = new OwnTextButton(I18n.msg("gui.system.reloaddefaults"), skin);
        reloadDefaults.addListener(event -> {
            if (event instanceof ChangeEvent) {
                reloadDefaultPreferences();
                me.hide();
                // Prevent saving current state
                GaiaSky.instance.saveState = false;
                Gdx.app.exit();
                return true;
            }

            return false;
        });
        reloadDefaults.pad(0, pad34, 0, pad34);
        reloadDefaults.setHeight(buttonHeight);

        OwnLabel warningLabel = new OwnLabel(I18n.msg("gui.system.reloaddefaults.warn"), skin, "default-red");

        // Add to table
        stats.add(debugInfoLabel).left().padBottom(pad10);
        stats.add(debugInfo).left().padBottom(pad10).row();
        stats.add(exitConfirmationLabel).left().padBottom(pad10);
        stats.add(exitConfirmation).left().padBottom(pad10).row();
        stats.add(cacheLabel).left().padBottom(pad10);
        stats.add(shaderCache).left().padBottom(pad10).padRight(pad18);
        stats.add(shaderCacheTooltip).left().padBottom(pad10).row();
        stats.add(clearCache).left().colspan(2).padBottom(pad34 * 3f).row();
        stats.add(warningLabel).left().colspan(2).padBottom(pad34).row();
        stats.add(reloadDefaults).left().colspan(2);

        // Add to content
        addContentGroup(contentSystem, titleSystemPrefs, stats, 0f);

        /* COMPUTE LABEL WIDTH */
        float maxLabelWidth = inputSmallWidth * 2.5f;
        for (OwnLabel l : labels) {
            l.pack();
            if (l.getWidth() > maxLabelWidth)
                maxLabelWidth = l.getWidth();
        }
        for (OwnLabel l : labels) {
            l.setWidth(maxLabelWidth);
        }

        /* ADD ALL CONTENT */
        addTabContent(contentGraphics);
        addTabContent(contentScene);
        addTabContent(contentUI);
        addTabContent(contentPerformance);
        addTabContent(contentControls);
        addTabContent(contentScreenshots);
        addTabContent(contentFrames);
        addTabContent(contentCamera);
        addTabContent(contentStereo);
        addTabContent(content360);
        addTabContent(contentPlanetarium);
        addTabContent(contentData);
        addTabContent(contentConnectionsWrapper);
        addTabContent(contentSystem);

        /* ADD TO MAIN TABLE */
        content.add(tabStack).left().padLeft(pad20).expand().fill();

        // Set tab listeners.
        setUpTabListeners();
    }

    Array<Texture> starTextures;

    private void initStarTextures(IntArray indices) {
        if (starTextures == null) {
            starTextures = new Array<>(indices.size);
            var ss = GaiaSky.settings().scene.star;

            for (int i = 0; i < indices.size; i++) {
                var path = ss.getStarTexture(indices.get(i));
                var tex = new Texture(GaiaSky.settings().data.dataFileHandle(path), true);
                tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                starTextures.add(tex);
            }
        }
    }

    private Pair<WidgetGroup, OwnSelectBox> getTextureWidget(int selectedIndex) {
        var indexList = GaiaSky.settings().scene.star.getStarTextureIndices();
        initStarTextures(indexList);

        Array<ComboBoxBean<Integer>> indices = new Array<>(indexList.size);

        ComboBoxBean<Integer> selectedStar = null;
        for (int i = 0; i < indexList.size; i++) {
            var idx = indexList.get(i);
            var cbb = new ComboBoxBean(Integer.toString(idx), idx);
            indices.add(cbb);
            if (idx == selectedIndex) {
                selectedStar = cbb;
            }
        }
        // Do not show texture index if we did not find any texture (i.e. the base data package is not downloaded yet).
        if (!indexList.isEmpty()) {
            OwnSelectBox<ComboBoxBean<Integer>> selectBox = new OwnSelectBox<>(skin);
            selectBox.setWidth(300f);
            selectBox.setItems(indices);

            OwnImage texImg = new OwnImage(starTextures.get(selectedIndex - 1), false);
            texImg.setSize(160f, 160f);

            selectBox.addListener(event -> {
                if (event instanceof ChangeEvent) {
                    var idx = selectBox.getSelected().value;
                    texImg.setTexture(starTextures.get(idx - 1));
                }
                return false;
            });

            if (selectedStar != null)
                selectBox.setSelected(selectedStar);

            Table t = new Table(skin);
            t.add(selectBox).padRight(pad18);
            t.add(texImg);
            return new Pair<>(t, selectBox);
        }
        return null;
    }

    private void populateWidthHeight(boolean force) {
        populateWidthHeight(force, widthField, heightField, Gdx.graphics);
    }

    private void populateWidthHeight(boolean force,
                                     OwnTextField w,
                                     OwnTextField h,
                                     Graphics g) {
        if (force || w != null && w.getText().isBlank()) {
            w.setText(Integer.toString(MathUtils.clamp(g.getWidth(), 100, 10000)));
        }
        if (force || h != null && h.getText().isBlank()) {
            h.setText(Integer.toString(MathUtils.clamp(g.getHeight(), 100, 10000)));
        }
    }

    private Label getRequiresRestartLabel() {
        OwnLabel restart = new OwnLabel("*", skin, "header-red");
        restart.addListener(new OwnTextTooltip(I18n.msg("gui.restart"), skin));
        return restart;
    }

    private void applyRESTSettings(boolean showPopupOnError) {
        int port = GaiaSky.settings().program.net.restPort;
        if (restEnabled.isChecked()) {
            if (restPort.isValid()) {
                port = Parser.parseInt(restPort.getText());
            } else {
                if (showPopupOnError) {
                    var err = I18n.msg("gui.rest.port.error", restPort.getText());
                    EventManager.publish(Event.POST_POPUP_NOTIFICATION, this, err);
                }
                return;
            }
        }
        EventManager.publish(Event.REST_SERVER_LOOPBACK_CMD, this, restLoopbackOnly.isChecked());
        EventManager.publish(Event.REST_SERVER_CMD, this, restEnabled.isChecked(), port);
    }

    /** Creates the Test button of one URL field. */
    private OwnTextButton createUrlTestButton(OwnTextField field) {
        return createTestButton(() -> testUrlField(field));
    }

    /** Creates a button that runs the given test action, labelled as a connection test. */
    private OwnTextButton createTestButton(Runnable action) {
        var button = new OwnTextButton(I18n.msg("gui.connections.test"), skin);
        button.setHeight(40f);
        button.pad(0, pad34, 0, pad34);
        button.addListener(event -> {
            if (event instanceof ChangeEvent) {
                action.run();
                return true;
            }
            return false;
        });
        return button;
    }

    /** Adds one row of the connections tables: label, field, test button and tooltip. */
    private static void addUrlRow(Table table,
                                  OwnLabel label,
                                  Actor field,
                                  OwnTextButton test,
                                  OwnImageButton tooltip) {
        table.add(label).left().padBottom(pad10).padRight(pad18);
        table.add(field).left().padBottom(pad10).padRight(pad18);
        table.add(test).left().padBottom(pad10).padRight(pad18);
        table.add(tooltip).left().padBottom(pad10).row();
    }

    /**
     * One pending URL test. A check may consist of several groups of URLs, in order: every group
     * must have at least one URL that answers. A data mirror uses one group for the repository
     * itself and one for the data descriptor inside it.
     */
    private static final class UrlCheck {
        /** Key into the validated map: the field, or the mirror URL for mirrors. */
        final Object key;
        /** Normalized value that this check validates. */
        final String value;
        /** URL shown if the check fails. */
        final String display;
        /** Groups of alternative URLs: every group needs a URL that answers. */
        final List<List<String>> groups;
        /** A failure does not abort the batch, as long as some other check passes. */
        final boolean optional;
        /** The data mirror tested by this check, or null if it is not a mirror check. */
        final String mirror;

        UrlCheck(Object key,
                 String value,
                 String display,
                 List<List<String>> groups,
                 boolean optional,
                 String mirror) {
            this.key = key;
            this.value = value;
            this.display = display;
            this.groups = groups;
            this.optional = optional;
            this.mirror = mirror;
        }
    }

    /** Whether the given mirror is known to work: it passed its test, or it is unchanged. */
    private boolean isMirrorGood(String mirror) {
        return mirrorDescriptors.containsKey(mirror) || initialMirrors.contains(mirror);
    }

    /** Mirrors in the text area that are known to work, in order, without duplicates. */
    private List<String> goodMirrors() {
        var good = new ArrayList<String>();
        for (var mirror : mirrorLines()) {
            if (isMirrorGood(mirror)) {
                good.add(mirror);
            }
        }
        return good;
    }

    /** Splits the data mirror area into the list of mirrors, normalized and without blanks. */
    private List<String> mirrorLines() {
        var list = new ArrayList<String>();
        if (dataMirrors != null && dataMirrors.getText() != null) {
            for (var line : dataMirrors.getText().split("\\R")) {
                var mirror = Settings.ProgramSettings.UrlSettings.normalizeDataMirror(line);
                if (!mirror.isEmpty() && !list.contains(mirror)) {
                    list.add(mirror);
                }
            }
        }
        return list;
    }

    /** Builds one check per line of the data mirror area. */
    private List<UrlCheck> mirrorChecks() {
        var checks = new ArrayList<UrlCheck>();
        var names = GaiaSky.settings().program.url.getDataDescriptorNames();
        for (var mirror : mirrorLines()) {
            var groups = new ArrayList<List<String>>();
            // A local mirror has no index to probe.
            if (!mirror.startsWith("file://")) {
                groups.add(List.of(mirror + "index.html"));
            }
            var descriptors = new ArrayList<String>();
            for (var name : names) {
                descriptors.add(mirror + name);
            }
            groups.add(descriptors);
            checks.add(new UrlCheck(mirror, mirror, mirror, groups, true, mirror));
        }
        return checks;
    }

    /** Builds the check of a single-line URL field, or null if it has no value. */
    private UrlCheck urlCheckFor(OwnTextField field) {
        if (field == null) {
            return null;
        }
        String value = stripTrailingSlash(field.getText());
        if (value.isEmpty()) {
            return null;
        }
        return new UrlCheck(field, value, value, List.of(List.of(value)), false, null);
    }

    /**
     * Collects the checks of the URLs that changed since their last successful test, so the
     * unchanged ones are not requested again.
     */
    private List<UrlCheck> pendingUrlChecks() {
        var checks = new ArrayList<UrlCheck>();
        for (var check : mirrorChecks()) {
            // Unchanged mirrors need no test; tested ones, good or bad, are not requested again.
            if (!initialMirrors.contains(check.value)
                    && !check.value.equals(validatedUrls.get(check.key))
                    && !check.value.equals(failedUrls.get(check.key))) {
                checks.add(check);
            }
        }
        for (var field : new OwnTextField[]{urlTap, urlSingleSource, urlSimbad, sesameUrl}) {
            var check = urlCheckFor(field);
            if (check != null && !check.value.equals(validatedUrls.get(field))) {
                checks.add(check);
            }
        }
        return checks;
    }

    /** Tests the given URL field on its own and shows the outcome in the result line. */
    private void testUrlField(OwnTextField field) {
        if (urlTestsRunning) {
            return;
        }
        var check = urlCheckFor(field);
        if (check == null) {
            setUrlTestResult(I18n.msg("gui.connections.test.empty"), ColorUtils.gYellowC);
            return;
        }
        var checks = new ArrayList<UrlCheck>();
        checks.add(check);
        runUrlChecks(checks, null);
    }

    /** Tests all the data mirrors in the area, in order. */
    private void testDataMirrors() {
        if (urlTestsRunning) {
            return;
        }
        var checks = mirrorChecks();
        if (checks.isEmpty()) {
            setUrlTestResult(I18n.msg("gui.connections.test.empty"), ColorUtils.gYellowC);
            return;
        }
        runUrlChecks(checks, null);
    }

    /**
     * Runs the given checks one after the other. When they all pass, {@code onAllOk} runs on the
     * render thread; otherwise the result line shows what failed and it does not run.
     */
    private void runUrlChecks(List<UrlCheck> checks,
                              Runnable onAllOk) {
        urlTestsRunning = true;
        mirrorsFailed.clear();
        runUrlCheck(checks, 0, onAllOk);
    }

    private void runUrlCheck(List<UrlCheck> checks,
                             int i,
                             Runnable onAllOk) {
        if (i >= checks.size()) {
            urlTestsRunning = false;
            var mirrors = mirrorLines();
            int passed = goodMirrors().size();
            // With no mirrors listed there is nothing to require; only the other URLs were tested.
            boolean ok = mirrors.isEmpty() || passed > 0;
            if (!ok) {
                setUrlTestResult(I18n.msg("gui.connections.test.mirrorsfail"), ColorUtils.gRedC);
            } else if (!mirrorsFailed.isEmpty()) {
                // Some mirrors are down, but others work: fine, just a warning.
                setUrlTestResult(I18n.msg("gui.connections.test.mirrorspartial", String.valueOf(passed), String.valueOf(mirrors.size())), ColorUtils.gYellowC);
            } else {
                setUrlTestResult(I18n.msg("gui.connections.test.allok"), ColorUtils.gGreenC);
            }
            if (ok && onAllOk != null) {
                onAllOk.run();
            }
            return;
        }
        var check = checks.get(i);
        // DownloadHelper reports back on an HTTP thread: hop to the render thread to touch the UI.
        DownloadHelper.testConnectionChain(check.groups,
                                           url -> GaiaSky.postRunnable(() -> setUrlTestResult(I18n.msg("gui.connections.test.running", url), null)),
                                           descriptorUrl -> GaiaSky.postRunnable(() -> {
                                               validatedUrls.put(check.key, check.value);
                                               failedUrls.remove(check.key);
                                               if (check.mirror != null) {
                                                   mirrorDescriptors.put(check.mirror, descriptorUrl);
                                                   mirrorsFailed.remove(check.mirror);
                                               }
                                               runUrlCheck(checks, i + 1, onAllOk);
                                           }),
                                           () -> GaiaSky.postRunnable(() -> {
                                               if (check.optional) {
                                                   mirrorDescriptors.remove(check.mirror);
                                                   mirrorsFailed.add(check.mirror);
                                                   // Remembered per value: it is retried only if the line changes.
                                                   failedUrls.put(check.key, check.value);
                                                   runUrlCheck(checks, i + 1, onAllOk);
                                               } else {
                                                   urlTestsRunning = false;
                                                   setUrlTestResult(I18n.msg("gui.connections.test.fail", check.display), ColorUtils.gRedC);
                                               }
                                           }));
    }

    private void setUrlTestResult(String msg,
                                  Color color) {
        if (urlTestResult == null) {
            return;
        }
        urlTestResult.setText(msg);
        if (color != null) {
            urlTestResult.setColor(color);
        }
    }

    /** Writes the data mirrors and the external URLs to the settings. */
    private void applyURLSettings() {
        var url = GaiaSky.settings().program.url;
        // Only the mirrors known to work are saved; failed ones are dropped.
        var mirrors = goodMirrors();
        if (!mirrors.isEmpty()) {
            url.setDataMirrors(mirrors.toArray(new String[0]));
            // The first mirror that passed its test, or the first one kept if none was tested.
            String mirror = mirrors.get(0);
            String descriptor = mirrorDescriptors.get(mirror);
            for (var m : mirrors) {
                if (mirrorDescriptors.containsKey(m)) {
                    mirror = m;
                    descriptor = mirrorDescriptors.get(m);
                    break;
                }
            }
            if (descriptor == null) {
                descriptor = mirror + url.getDataDescriptorNames()[0];
            }
            url.currentMirror = mirror;
            url.currentDescriptor = descriptor;
        }
        if (urlTap != null) {
            url.tap = stripTrailingSlash(urlTap.getText());
        }
        if (urlSingleSource != null) {
            url.singleSource = stripTrailingSlash(urlSingleSource.getText());
        }
        if (urlSimbad != null) {
            url.simbad = stripTrailingSlash(urlSimbad.getText());
        }
        // Sesame name resolver.
        var search = GaiaSky.settings().program.search;
        if (sesameNameDiscovery != null) {
            search.sesameNameDiscovery = sesameNameDiscovery.isChecked();
        }
        if (sesameUrl != null) {
            String u = text(sesameUrl);
            if (!u.isEmpty()) {
                search.sesameUrl = u;
            }
        }
    }

    /** File name of the current data descriptor, used for the local temp copy. */
    private static String descriptorFileName() {
        var url = GaiaSky.settings().program.url;
        var current = url.getCurrentDataDescriptor();
        if (current != null && !current.isEmpty()) {
            return current.substring(current.lastIndexOf('/') + 1);
        }
        return url.getDataDescriptorNames()[0];
    }

    /** Text of the field, trimmed, or an empty string when there is none. */
    private static String text(OwnTextField field) {
        return field == null || field.getText() == null ? "" : field.getText().trim();
    }

    private static String stripTrailingSlash(String url) {
        var s = url == null ? "" : url.trim();
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    private void updateRESTServerStatus(boolean status) {
        if (welcomeScreen
                || restServerStatusCell == null
                || GaiaSky.instance.gaiaSkyAssets == null) {
            return;
        }
        var server = GaiaSky.instance.gaiaSkyAssets.restServer;
        if (server == null) {
            return;
        }

        boolean online = server.isRunning() && status;
        int port = server.getPort();

        restServerStatusCell.clearActor();
        var statusTable = new Table(skin);

        // Actual status
        var statusLabel = new OwnLabel(I18n.msg("gui.rest.status"), skin);
        var statusInfo = new OwnLabel(I18n.msg("gui.rest.status." + (online ? "online" : "offline")), skin);
        if (online) {
            statusInfo.setColor(ColorUtils.gGreenC);
        } else {
            statusInfo.setColor(ColorUtils.gRedC);
        }

        statusTable.add(statusLabel).left().padRight(pad18).padBottom(pad34);
        statusTable.add(statusInfo).left().padBottom(pad34).row();

        // Endpoints
        if (online) {
            var endpoints = new OwnLabel(I18n.msg("gui.rest.endpoints"), skin, "header-s");
            var endpointsHelp = new OwnLabel(I18n.msg("gui.rest.endpoints.help"), skin, "header-s");

            var base = String.format("http://localhost:%s", port);

            var epV1 = new Link(String.format("%s/api", base), skin);
            var epV2 = new Link(String.format("%s/apiv2", base), skin);

            var helpV1 = new Link(String.format("%s/api/help", base), skin);
            var helpV2 = new Link(String.format("%s/apiv2/$MODULE_NAME/help", base), skin);

            statusTable.add(endpoints).colspan(2).left().padBottom(pad20).row();
            statusTable.add(epV1).colspan(2).left().padBottom(pad10).row();
            statusTable.add(epV2).colspan(2).left().padBottom(pad34).row();

            statusTable.add(endpointsHelp).colspan(2).left().padBottom(pad20).row();
            statusTable.add(helpV1).colspan(2).left().padBottom(pad10).row();
            statusTable.add(helpV2).colspan(2).left().padBottom(pad34).row();
        }

        restServerStatusCell.setActor(statusTable);
        pack();
    }

    @Override
    public GenericDialog show(Stage stage,
                              Action action) {
        GenericDialog result = super.show(stage, action);
        updateBackupValues();
        populateWidthHeight(true);
        return result;
    }

    @Override
    public void touch() {
        var settings = GaiaSky.settings();
        // Effects
        setSlider(bloomEffect, settings.postprocess.bloom.intensity);
        setSlider(unsharpMask, settings.postprocess.unsharpMask.factor);
        setSlider(chromaticAberration, settings.postprocess.chromaticAberration.amount);
        setSlider(tessQuality, (float) settings.scene.renderer.elevation.quality);

        // Screen mode
        boolean fullscreen = settings.graphics.fullScreen.active;
        setCheckBox(fullScreen, fullscreen);
        setCheckBox(windowed, !fullscreen);
        enableComponents(!fullscreen, widthField, heightField);
        enableComponents(fullscreen, fullScreenResolutions);
    }

    private void setSlider(OwnSliderReset slider,
                           float value) {
        slider.setProgrammaticChangeEvents(false);
        slider.setValue(value);
        slider.setProgrammaticChangeEvents(true);
    }

    private void setCheckBox(CheckBox cb,
                             boolean checked) {
        cb.setProgrammaticChangeEvents(false);
        cb.setChecked(checked);
        cb.setProgrammaticChangeEvents(true);
    }

    private void updateBackupValues() {
        var settings = GaiaSky.settings();
        bloomBak = settings.postprocess.bloom.intensity;
        unsharpMaskBak = settings.postprocess.unsharpMask.factor;
        aberrationBak = settings.postprocess.chromaticAberration.amount;
        filmGrainBak = settings.postprocess.filmGrain.intensity;
        lensFlareBak = settings.postprocess.lensFlare.strength;
        lightGlowBak = settings.postprocess.lightGlow.active;
        lightShaftsBak = settings.postprocess.lightShafts.active;
        brightnessBak = settings.postprocess.levels.brightness;
        contrastBak = settings.postprocess.levels.contrast;
        hueBak = settings.postprocess.levels.hue;
        saturationBak = settings.postprocess.levels.saturation;
        gammaBak = settings.postprocess.levels.gamma;
        toneMappingBak = settings.postprocess.toneMapping.type;
        exposureBak = settings.postprocess.toneMapping.exposure;
        autoKeyBak = settings.postprocess.toneMapping.autoKey;
        autoStopsBak = settings.postprocess.toneMapping.autoStops;
        autoAdaptUpBak = settings.postprocess.toneMapping.autoAdaptUp;
        autoAdaptDownBak = settings.postprocess.toneMapping.autoAdaptDown;
        debugInfoBak = settings.program.debugInfo;
        reprojectionBak = settings.postprocess.reprojection.mode;
        upscaleFilterBak = settings.postprocess.upscaleFilter;
        frameCoordinatesBak = settings.program.uvGrid.frameCoordinates;
        AAQualityBak = settings.postprocess.antialiasing.quality;
        stereoKBak = (float) settings.program.modeStereo.k;
        stereoIpdBak = (float) settings.program.modeStereo.ipd;
        stereoSdBak = (float) settings.program.modeStereo.screenDistance;
        accentColorBak = Arrays.copyOf(settings.program.ui.accentColor, 3);
        plApertureBak = (float) settings.program.modeCubemap.planetarium.aperture;
        plAngleBak = settings.program.modeCubemap.planetarium.angle;
    }

    protected void reloadGamepadMappings(Path selectedFile) {
        Array<FileComboBoxBean> gamepadMappingsFile = new Array<>();
        Path mappingsAssets = Path.of(Settings.ASSETS_LOC, SysUtils.getMappingsDirName());
        Path mappingsData = SysUtils.getDefaultMappingsDir();
        Array<Path> mappingFiles = new Array<>();
        GlobalResources.listRecursive(mappingsAssets, mappingFiles, ".inputListener", ".controller");
        GlobalResources.listRecursive(mappingsData, mappingFiles, ".inputListener", ".controller");
        FileComboBoxBean selected = null;
        for (Path path : mappingFiles) {
            FileComboBoxBean fileBean = new MappingFileComboBoxBean(path);
            gamepadMappingsFile.add(fileBean);
            if (selectedFile == null && GaiaSky.settings().controls.gamepad.mappingsFile.endsWith(path.getFileName().toString())) {
                selected = fileBean;
            } else if (selectedFile != null && selectedFile.toAbsolutePath().toString().endsWith(path.getFileName().toString())) {
                selected = fileBean;
            }
        }

        gamepadMappings.setItems(gamepadMappingsFile);
        gamepadMappings.setSelected(selected);
        gamepadMappings.pack();
    }

    protected void generateGamepadsList(Table table) {
        Array<Controller> controllers = Controllers.getControllers();

        Array<OwnLabel> controllerNames = new Array<>();
        for (Controller c : controllers) {
            OwnLabel cl = new OwnLabel(c.getName(), skin, "default-blue");
            cl.setName(c.getName());
            if (GaiaSky.settings().controls.gamepad.isControllerBlacklisted(c.getName())) {
                cl.setText(cl.getText() + " [*]");
                cl.setColor(1, 0, 0, 1);
                cl.addListener(new OwnTextTooltip(I18n.msg("gui.tooltip.controller.blacklist"), skin));
            }
            controllerNames.add(cl);
        }
        if (controllerNames.isEmpty()) {
            controllerNames.add(new OwnLabel(I18n.msg("gui.controller.nocontrollers"), skin));
        }

        if (table == null)
            table = new Table(skin);
        table.clear();
        int i = 0;
        for (OwnLabel cn : controllerNames) {
            String controllerName = cn.getName();
            table.add(cn).left().padBottom(i == controllerNames.size - 1 ? 0f : pad18).padRight(pad34);
            if (controllerName != null && !GaiaSky.settings().controls.gamepad.isControllerBlacklisted(controllerName)) {
                OwnTextButton config = new OwnTextButton(I18n.msg("gui.controller.configure"), skin);
                config.pad(pad10, pad18, pad10, pad18);
                config.addListener(event -> {
                    if (event instanceof ChangeEvent) {
                        // Get currently selected mappings
                        GamepadMappings cm = new GamepadMappings(controllerName, Path.of(gamepadMappings.getSelected().file));
                        GamepadConfigWindow ccw = new GamepadConfigWindow(controllerName, cm, stage, skin);
                        ccw.setAcceptListener(() -> {
                            if (ccw.savedFile != null) {
                                // File was saved, reload, select
                                reloadGamepadMappings(ccw.savedFile);
                            }
                        });
                        ccw.show(stage);
                        return true;
                    }
                    return false;
                });
                table.add(config).left().padBottom(i == controllerNames.size - 1 ? 0f : pad18).row();
            } else {
                table.add().left().row();
            }
            i++;
        }
        table.pack();

    }

    /** Index of the offered quality factor closest to the given one. */
    private static int cubemapQualityIndex(float quality) {
        int best = 0;
        for (int i = 1; i < CUBEMAP_QUALITIES.length; i++) {
            if (Math.abs(CUBEMAP_QUALITIES[i] - quality) < Math.abs(CUBEMAP_QUALITIES[best] - quality)) {
                best = i;
            }
        }
        return best;
    }

    /**
     * Updates the cubemap resolution widgets of both tabs: in automatic mode the manual slider is
     * disabled and shows the resolution computed for the current output, and the quality selector
     * is enabled; in manual mode it is the other way around.
     */
    private void updateCubemapResolutionWidgets() {
        var cm = GaiaSky.settings().program.modeCubemap;
        boolean auto = cmResolutionMode.getSelected().value == ResolutionMode.AUTO;
        float quality = cmResolutionQuality.getSelected().value;
        boolean wasAuto = cubemapResolutionAuto != null ? cubemapResolutionAuto : auto;
        int resolution;
        if (auto) {
            if (!wasAuto) {
                // Remember the manual value in case manual mode is chosen again.
                cubemapManualResolution = (int) cmResolution.getValue();
            }
            resolution = CubemapResolution.forCurrentWindow(cm, quality);
        } else if (wasAuto) {
            // Back to manual: restore the value the slider had before going automatic.
            resolution = cubemapManualResolution >= 0 ? cubemapManualResolution : cm.faceResolution;
        } else {
            resolution = (int) cmResolution.getValue();
        }
        cubemapResolutionAuto = auto;

        cmResolution.setValue(resolution);
        plResolution.setValue(resolution);
        enableComponents(!auto, cmResolution, plResolution, cmResolutionLabel, plResolutionLabel);
        enableComponents(auto, cmResolutionQuality, plResolutionQuality, cmQualityLabel, plQualityLabel);
    }

    @Override
    protected boolean accept() {
        // A running batch re-enters accept() itself once it passes; do not pile another one on top.
        if (urlTestsRunning) {
            return false;
        }
        // Changed URLs must pass their connectivity test before they are applied. The dialog stays
        // open meanwhile, and it accepts again on its own once they all pass.
        var pending = pendingUrlChecks();
        if (!pending.isEmpty()) {
            runUrlChecks(pending, this::closeAccept);
            return false;
        }
        // Some data mirror must work before the URLs are applied. If none does, nothing is saved
        // and the preferences keep the values they had when the dialog opened.
        if (!mirrorLines().isEmpty() && goodMirrors().isEmpty()) {
            setUrlTestResult(I18n.msg("gui.connections.test.mirrorsfail"), ColorUtils.gRedC);
            return false;
        }
        saveCurrentPreferences();
        unsubscribe();
        return true;
    }

    @Override
    public void cancel() {
        revertLivePreferences();
        unsubscribe();
    }

    @Override
    public void dispose() {
        unsubscribe();
    }

    private void reloadDefaultPreferences() {
        // User config file
        Path userFolder = SysUtils.getConfigDir();
        Path userFolderConfFile = userFolder.resolve("config.yaml");

        // Internal config
        Path confFolder = Paths.get(Settings.ASSETS_LOC, "conf" + File.separator);
        Path internalFolderConfFile = confFolder.resolve("config.yaml");

        // Delete current conf
        if (Files.exists(userFolderConfFile)) {
            try {
                Files.delete(userFolderConfFile);
            } catch (IOException e) {
                logger.error(e);
            }
        }

        // Copy file
        try {
            if (Files.exists(confFolder) && Files.isDirectory(confFolder)) {
                // Running released package
                GlobalResources.copyFile(internalFolderConfFile, userFolderConfFile, true);
                logger.info("Default configuration file applied successfully! Gaia Sky will shut down now");
            } else {
                throw new IOException("File " + confFolder + " does not exist!");
            }

        } catch (Exception e) {
            logger.error(e, "Error copying default preferences file to user folder: " + userFolderConfFile);
        }

    }

    private void saveCurrentPreferences() {
        // Add all properties to settings.instance
        var settings = GaiaSky.settings();

        boolean reloadFullScreenMode = fullScreen.isChecked() != settings.graphics.fullScreen.active;
        var selected = fullScreenResolutions.getSelected();
        boolean reloadScreenMode = reloadFullScreenMode || (settings.graphics.fullScreen.active && (settings.graphics.fullScreen.resolution[0] != selected.width || settings.graphics.fullScreen.resolution[1] != selected.height || settings.graphics.fullScreen.refreshRate != selected.refreshRate || settings.graphics.fullScreen.bitDepth != selected.bitsPerPixel)) || (!settings.graphics.fullScreen.active && (settings.graphics.resolution[0] != Integer.parseInt(
                widthField.getText()))
                || settings.graphics.resolution[1] != Integer.parseInt(heightField.getText()));

        settings.graphics.fullScreen.active = fullScreen.isChecked();

        // Full screen options
        settings.graphics.fullScreen.resolution[0] = selected.width;
        settings.graphics.fullScreen.resolution[1] = selected.height;
        settings.graphics.fullScreen.bitDepth = selected.bitsPerPixel;
        settings.graphics.fullScreen.refreshRate = selected.refreshRate;

        // Windowed options
        settings.graphics.resolution[0] = Integer.parseInt(widthField.getText());
        settings.graphics.resolution[1] = Integer.parseInt(heightField.getText());

        // Graphics
        ComboBoxBean<Integer> bean = graphicsQuality.getSelected();
        boolean restartDialog = settings.graphics.quality.ordinal() != bean.value;
        if (settings.graphics.quality.ordinal() != bean.value) {
            settings.graphics.quality = GraphicsQuality.values()[bean.value];
        }

        if (GaiaSky.instance.isExternalView()) {
            // Apply width/height of external view window.
            var ev = GaiaSky.instance.gaiaSkyView;
            ev.graphics.setWindowedMode((int) evwField.getIntValue(1920), (int) evhField.getIntValue(1080));
        }

        // Antialiasing
        bean = antiAlias.getSelected();
        AntialiasType newAntiAlias = settings.postprocess.getAntialias(bean.value);
        if (settings.postprocess.antialiasing.type != newAntiAlias) {
            EventManager.publish(Event.ANTIALIASING_CMD, this, newAntiAlias);
        }
        EventManager.publish(Event.AA_QUALITY_CMD, this, aaQuality);

        settings.graphics.vsync = vsyncValue.get();
        try {
            // Windows backend crashes for some reason
            Gdx.graphics.setVSync(settings.graphics.vsync);
        } catch (Exception e) {
            logger.error(e);
        }

        // FPS limiter
        if (maxFps.isChecked()) {
            EventManager.publish(Event.LIMIT_FPS_CMD, this, Parser.parseDouble(maxFpsInput.getText()));
        } else {
            EventManager.publish(Event.LIMIT_FPS_CMD, this, 0.0);
        }

        restartDialog = restartDialog || settings.data.realGaiaAttitude != real.isChecked();

        // Line renderer
        boolean reloadLineRenderer = settings.scene.renderer.line.mode != LineMode.values()[lineRenderer.getSelected().value];
        bean = lineRenderer.getSelected();
        settings.scene.renderer.line.mode = LineMode.values()[bean.value];

        // Elevation representation
        ElevationType newType = elevationSb.getSelected().type;
        if (SysUtils.isMac() && newType.isTessellation()) {
            newType = ElevationType.REGULAR;
            EventManager.publish(Event.POST_POPUP_NOTIFICATION, this, I18n.msg("gui.elevation.macos"));
            logger.info(I18n.msg("gui.elevation.macos"));
        }
        boolean reloadElevation = newType != settings.scene.renderer.elevation.type;
        settings.scene.renderer.elevation.type = newType;
        restartDialog = restartDialog || reloadElevation;

        // Tess quality
        EventManager.publish(Event.TESSELLATION_QUALITY_CMD, this, tessQuality.getValue());

        // Shadow mapping
        settings.scene.renderer.shadow.active = shadowsCb.isChecked();
        int newShadowResolution = Integer.parseInt(smResolution.getText());
        int newShadowNumber = nShadows.getSelected().value;
        boolean reloadShadows = shadowsCb.isChecked() && (settings.scene.renderer.shadow.resolution != newShadowResolution || settings.scene.renderer.shadow.number != newShadowNumber);
        // Persisted even with shadows off, so the values are not lost when they are disabled.
        settings.scene.renderer.shadow.resolution = newShadowResolution;
        settings.scene.renderer.shadow.number = newShadowNumber;

        // Procedural generation texture resolution
        int pgHeight = (int) pgResolution.getValue();
        int pgWidth = pgHeight * 2;
        EventManager.publish(Event.PROCEDURAL_GENERATION_RESOLUTION_CMD, this, pgWidth, pgHeight);

        // Procedural generation save textures.
        EventManager.publish(Event.PROCEDURAL_GENERATION_SAVE_TEXTURES_CMD, this, saveTextures.isChecked());

        // Eclipses
        boolean eclipsesActiveBefore = settings.scene.renderer.eclipses.active;
        settings.scene.renderer.eclipses.active = eclipses.isChecked();
        settings.scene.renderer.eclipses.outlines = eclipseOutlines.isChecked();
        if (eclipsesActiveBefore && !eclipses.isChecked()) {
            // We just deactivated eclipses!
            EventManager.publish(Event.ECLIPSES_CMD, this, eclipses.isChecked());
        }

        // Particle motion trails effect
        settings.scene.particleGroups.motionTrails = motionTrails.isChecked();

        // Star distance scaling
        settings.scene.camera.starDistanceScaling = starDistanceScaling.isChecked();

        // Star texture index
        if (starTexIndex != null && settings.scene.star.textureIndex != starTexIndex.getSelected().value) {
            EventManager.publish(Event.BILLBOARD_TEXTURE_IDX_CMD, this, starTexIndex.getSelected().value);
        }
        // Glow texture index
        if (glowTexIndex != null && settings.scene.star.textureIndexLens != glowTexIndex.getSelected().value) {
            EventManager.publish(Event.GLOW_TEXTURE_IDX_CMD, this, glowTexIndex.getSelected().value);
        }

        // Fade time
        settings.scene.fadeMs = MathUtils.clamp(fadeTimeField.getLongValue(settings.scene.fadeMs),
                                                Constants.MIN_FADE_TIME_MS,
                                                Constants.MAX_FADE_TIME_MS);

        // Dynamic resolution
        var prevDynRes = settings.graphics.dynamicResolution;
        settings.graphics.dynamicResolution = !settings.runtime.openXr && dynamicResolution.isChecked();
        if (prevDynRes != settings.graphics.dynamicResolution) {
            // Do this before the settings are persisted below, so the level and the scale are saved
            // consistently. The buffer rebuild is posted internally.
            if (settings.graphics.dynamicResolution) {
                // Enabling: start from the native scale. resetDynamicResolution() would switch it off.
                GaiaSky.instance.resetDynamicResolutionLevel();
            } else {
                GaiaSky.instance.resetDynamicResolution();
            }
        }

        // SVT cache size
        if (svtCacheSize != null) {
            var reloadSVT = (int) svtCacheSize.getValue() != settings.scene.renderer.virtualTextures.cacheSize;
            restartDialog = restartDialog || reloadSVT;
            if (reloadSVT) {
                GaiaSky.postRunnable(() -> EventManager.publish(Event.SVT_CACHE_SIZE_CMD, this, (int) svtCacheSize.getValue()));
            }
        }

        // SSR
        if (ssr != null) {
            var reloadSSR = settings.postprocess.ssr.active != ssr.isChecked();
            if (reloadSSR) {
                GaiaSky.postRunnable(() -> EventManager.publish(Event.SSR_CMD, ssr, ssr.isChecked()));
            }
        }

        // Back-buffer scale
        if (backBufferScale != null && !backBufferScale.isDisabled()) {
            if (settings.graphics.backBufferScale != backBufferScale.getValue()) {
                GaiaSky.postRunnable(() -> EventManager.publish(Event.BACKBUFFER_SCALE_CMD, backBufferScale, backBufferScale.getValue()));
            }
        }

        // Low-res buffer settings are read when the buffers are created, so rebuild the screen
        // post-processors to apply them, the same way dynamic resolution does.
        var lowRes = settings.scene.renderer.lowResBuffer;
        boolean lowResChanged = false;
        if (lowResBufferScale != null) {
            double newScale = MathUtilsDouble.clamp(lowResBufferScale.getValue(), Constants.LOWRES_BUFFER_SCALE_MIN, Constants.LOWRES_BUFFER_SCALE_MAX);
            lowResChanged = newScale != lowRes.fboScale;
            lowRes.fboScale = newScale;
        }
        if (lowResBufferMaxHeight != null) {
            int newMaxHeight = (int) MathUtils.clamp(lowResBufferMaxHeight.getValue(), Constants.LOWRES_BUFFER_MIN_HEIGHT, Constants.LOWRES_BUFFER_MAX_HEIGHT);
            lowResChanged = lowResChanged || newMaxHeight != lowRes.maxHeight;
            lowRes.maxHeight = newMaxHeight;
        }
        if (lowResChanged) {
            GaiaSky.postRunnable(() -> GaiaSky.instance.resizeImmediate(Gdx.graphics.getWidth(), Gdx.graphics.getHeight(), true, true, false, false));
        }

        // User Interface
        LangComboBoxBean languageBean = lang.getSelected();
        // UI scale
        float factor = uiScale.getMappedValue();
        EventManager.publish(Event.UI_SCALE_FACTOR_CMD, this, factor);
        EventManager.publish(Event.UI_SCALE_RECOMPUTE_CMD, this);

        // Interface language
        boolean reloadLang = !languageBean.locale.toLanguageTag().equals(settings.program.getLocale());
        boolean reloadUI = reloadLang || settings.program.minimap.size != minimapSize.getValue() || settings.program.ui.newUI != newUI.isChecked();

        settings.program.locale = languageBean.locale.toLanguageTag();
        I18n.forceInit(settings,
                       new FileHandle(Settings.ASSETS_LOC + File.separator + "i18n/gsbundle"),
                       new FileHandle(Settings.ASSETS_LOC + File.separator + "i18n/objects"));

        // UI theme
        boolean previousPointerCoords = settings.program.pointer.coordinates;
        settings.program.pointer.coordinates = pointerCoords.isChecked();
        if (previousPointerCoords != settings.program.pointer.coordinates) {
            EventManager.publish(Event.DISPLAY_POINTER_COORDS_CMD, this, settings.program.pointer.coordinates);
        }

        // Notifications
        EventManager.publish(Event.SHOW_NOTIFICATIONS_CMD, this, displayNotifications.isChecked());

        // Cross-hairs
        EventManager.publish(Event.CROSSHAIR_FOCUS_CMD, this, crosshairFocus.isChecked());
        EventManager.publish(Event.CROSSHAIR_CLOSEST_CMD, this, crosshairClosest.isChecked());
        EventManager.publish(Event.CROSSHAIR_HOME_CMD, this, crosshairHome.isChecked());

        // Pointer guides
        EventManager.publish(Event.POINTER_GUIDES_CMD,
                             this,
                             pointerGuides.isChecked(),
                             pointerGuidesColor.getPickedColorArray(),
                             pointerGuidesWidth.getMappedValue());

        // Recursive grid
        settings.program.recursiveGrid.origin = OriginType.values()[recGridOrigin.getSelectedIndex()];
        settings.program.recursiveGrid.style = GridStyle.values()[recGridStyle.getSelectedIndex()];
        settings.program.recursiveGrid.projectionLines = recGridProjectionLines.isChecked();

        // Minimap size
        settings.program.minimap.size = minimapSize.getValue();

        // New UI
        settings.program.ui.newUI = newUI.isChecked();

        // Distance units
        settings.program.ui.distanceUnits = DistanceUnits.values()[distUnitsSelect.getSelectedIndex()];

        // Display time in no-UI mode
        settings.program.displayTimeNoUi = displayTimeNoUi.isChecked();

        // Mode change info
        settings.program.ui.modeChangeInfo = modeChangeInfo.isChecked();

        // Performance
        bean = numThreads.getSelected();
        settings.performance.numberThreads = bean.value;
        settings.performance.multithreading = multithreadCb.isChecked();

        // Orbital elements path. Applies immediately: the meshes are rebuilt with the new layout.
        ElementsPath newElementsPath = switch (elementsPathSelect.getSelectedIndex()) {
            case 1 -> ElementsPath.CPU;
            case 2 -> ElementsPath.GPU;
            default -> ElementsPath.AUTO;
        };
        if (ElementsPath.resolve(newElementsPath) != ElementsPath.current()) {
            settings.program.elementsPath = newElementsPath;
            // Drop the cached resolution, then let the elements renderers rebuild their meshes.
            ElementsPath.reset();
            EventManager.publish(Event.GPU_DISPOSE_ORBITAL_ELEMENTS, null);
        } else {
            settings.program.elementsPath = newElementsPath;
        }

        settings.scene.octree.fade = lodFadeCb.isChecked();
        settings.scene.octree.threshold[0] = MathUtilsDouble.lint(lodTransitions.getValue(),
                                                                  Constants.MIN_SLIDER,
                                                                  Constants.MAX_SLIDER,
                                                                  Constants.MIN_LOD_TRANS_ANGLE_DEG,
                                                                  Constants.MAX_LOD_TRANS_ANGLE_DEG) * (float) MathUtilsDouble.degRad;
        // Here we use a 0.4 rad between the thresholds
        settings.scene.octree.threshold[1] = settings.scene.octree.fade ? settings.scene.octree.threshold[0] + 0.4f : settings.scene.octree.threshold[0];
        // Number of velocity vectors per star group.
        settings.scene.star.group.numVelocityVector = (int) velocityVectors.getValue();

        // Data
        // High accuracy positions.
        boolean highAccuracy = settings.data.highAccuracy;
        settings.data.highAccuracy = highAccuracyPositions.isChecked();
        if (highAccuracy != settings.data.highAccuracy) {
            // Event
            EventManager.publish(Event.HIGH_ACCURACY_CMD, this, settings.data.highAccuracy);
        }
        // Pull current cloud data.
        boolean pullCloud = pullCloudData.isChecked();
        if (pullCloud != settings.data.pullCloudData) {
            EventManager.publish(Event.PULL_CLOUD_DATA_CMD, this, pullCloud);
        }
        // Show name conflicts.
        boolean nameConflicts = showNameConflicts.isChecked();
        if (nameConflicts != settings.program.showNameConflicts) {
            EventManager.publish(Event.NAME_CONFLICTS_STARTUP_CMD, this, nameConflicts);
        }

        // Screenshots
        File ssFile = screenshotsPath.toFile();
        if (ssFile.exists() && ssFile.isDirectory())
            settings.screenshot.location = ssFile.getAbsolutePath();
        ScreenshotMode prev = settings.screenshot.mode;
        settings.screenshot.mode = ScreenshotMode.values()[screenshotMode.getSelectedIndex()];
        int ssw = Integer.parseInt(ssWidthField.getText());
        int ssh = Integer.parseInt(ssHeightField.getText());
        boolean ssUpdate = ssw != settings.screenshot.resolution[0] || ssh != settings.screenshot.resolution[1] || !prev.equals(settings.screenshot.mode);
        settings.screenshot.resolution[0] = ssw;
        settings.screenshot.resolution[1] = ssh;
        if (ssUpdate)
            EventManager.publish(Event.SCREENSHOT_SIZE_UPDATE, this, settings.screenshot.resolution[0], settings.screenshot.resolution[1]);
        // Format
        settings.screenshot.format = ImageFormat.values()[screenshotFormat.getSelected().value];
        // Quality
        settings.screenshot.quality = screenshotQuality.getValue() / 100f;

        // Frame output
        File foFile = frameOutputPath.toFile();
        if (foFile.exists() && foFile.isDirectory())
            settings.frame.location = foFile.getAbsolutePath();
        String text = frameOutputPrefix.getText();
        if (text.matches("^\\w+$")) {
            settings.frame.prefix = text;
        }
        prev = settings.frame.mode;
        settings.frame.mode = ScreenshotMode.values()[frameOutputMode.getSelectedIndex()];
        int fow = Integer.parseInt(foWidthField.getText());
        int foh = Integer.parseInt(foHeightField.getText());
        boolean frameOutputUpdate = fow != settings.frame.resolution[0] || foh != settings.frame.resolution[1] || !prev.equals(settings.frame.mode);
        settings.frame.resolution[0] = fow;
        settings.frame.resolution[1] = foh;
        settings.frame.targetFps = Parser.parseDouble(frameOutputFps.getText());
        if (frameOutputUpdate)
            EventManager.publish(Event.FRAME_SIZE_UPDATE, this, settings.frame.resolution[0], settings.frame.resolution[1]);
        // Format
        settings.frame.format = ImageFormat.values()[frameOutputFormat.getSelected().value];
        // Quality
        settings.frame.quality = frameQuality.getValue() / 100f;

        // Camera recording
        EventManager.publish(Event.CAMRECORDER_FPS_CMD, this, Parser.parseDouble(camRecFps.getText()));
        settings.camrecorder.frameOutput = cbAutoFrameOutput.isChecked();
        settings.camrecorder.hideUI = cbAutoHideUI.isChecked();

        // Cubemap resolution: mode and quality, and the manual value only when it applies
        ResolutionMode resolutionMode = cmResolutionMode.getSelected().value;
        settings.program.modeCubemap.resolutionMode = resolutionMode;
        settings.program.modeCubemap.faceResolutionQuality = cmResolutionQuality.getSelected().value;
        if (resolutionMode == ResolutionMode.MANUAL) {
            int newResolution = (int) cmResolution.getValue();
            if (newResolution != settings.program.modeCubemap.faceResolution)
                EventManager.publish(Event.CUBEMAP_RESOLUTION_CMD, this, newResolution);
        }

        // Spherical mirror projection warp mesh file
        if (settings.program.modeCubemap.planetarium.sphericalMirrorWarp != meshWarpFilePath) {
            EventManager.publish(Event.PLANETARIUM_GEOMETRYWARP_FILE_CMD, this, meshWarpFilePath);
        }

        // Index of refraction
        if (celestialSphereIndexOfRefraction != null) {
            EventManager.publish(Event.INDEXOFREFRACTION_CMD, this, celestialSphereIndexOfRefraction.getValue());
        }

        // Controllers
        if (gamepadMappings.getSelected() != null) {
            String mappingsFile = gamepadMappings.getSelected().file;
            if (!mappingsFile.equals(settings.controls.gamepad.mappingsFile) && !SysUtils.isAppImagePath(mappingsFile)) {
                settings.controls.gamepad.mappingsFile = mappingsFile;
                EventManager.publish(Event.RELOAD_CONTROLLER_MAPPINGS, this, mappingsFile);
            }
        }
        EventManager.publish(Event.INVERT_X_CMD, this, invertX.isChecked());
        EventManager.publish(Event.INVERT_Y_CMD, this, invertY.isChecked());
        EventManager.publish(Event.GAMEPAD_SMOOTHING_CMD, this, (double) gamepadSmoothing.getMappedValue());

        // Gaia attitude
        settings.data.realGaiaAttitude = real.isChecked();

        // REST server
        applyRESTSettings(true);

        // Connections: mirrors and external URLs
        applyURLSettings();

        // System
        if (settings.program.debugInfo != debugInfoBak) {
            EventManager.publish(Event.SHOW_DEBUG_CMD, this, !debugInfoBak);
        }

        // Shader cache
        settings.program.shaderCache = shaderCache.isChecked();

        // Exit confirmation
        settings.program.exitConfirmation = exitConfirmation.isChecked();

        // Save configuration
        var settingsManager = new SettingsManager();
        settingsManager.persist(settings);

        if (reloadScreenMode) {
            GaiaSky.postRunnable(() -> EventManager.publish(Event.SCREEN_MODE_CMD, this));
        }

        if (reloadLineRenderer) {
            GaiaSky.postRunnable(() -> EventManager.publish(Event.LINE_RENDERER_UPDATE, this));
        }

        if (reloadShadows) {
            GaiaSky.postRunnable(() -> EventManager.publish(Event.REBUILD_SHADOW_MAP_DATA_CMD, this));
        }

        if (reloadLang) {
            reloadLanguage();
        }

        if (reloadUI) {
            reloadUI(globalResources);
        }

        if (restartDialog) {
            showRestartDialog(I18n.msg("gui.restart.setting"));
        }

    }

    private void unsubscribe() {
        EventManager.instance.removeAllSubscriptions(this);
    }

    /**
     * Reverts preferences which have been modified live. It needs backup values.
     */
    private void revertLivePreferences() {
        EventManager.publish(Event.BRIGHTNESS_CMD, this, brightnessBak);
        EventManager.publish(Event.CONTRAST_CMD, this, contrastBak);
        EventManager.publish(Event.HUE_CMD, this, hueBak);
        EventManager.publish(Event.SATURATION_CMD, this, saturationBak);
        EventManager.publish(Event.GAMMA_CMD, this, gammaBak);
        EventManager.publish(Event.LENS_FLARE_CMD, this, lensFlareBak);
        EventManager.publish(Event.LIGHT_GLOW_CMD, this, lightGlowBak);
        EventManager.publish(Event.LIGHT_SHAFTS_CMD, this, lightShaftsBak);
        EventManager.publish(Event.BLOOM_CMD, this, bloomBak);
        EventManager.publish(Event.UNSHARP_MASK_CMD, this, unsharpMaskBak);
        EventManager.publish(Event.CHROMATIC_ABERRATION_CMD, this, aberrationBak);
        EventManager.publish(Event.FILM_GRAIN_CMD, this, filmGrainBak);
        EventManager.publish(Event.EXPOSURE_CMD, this, exposureBak);
        EventManager.publish(Event.AUTOEXPOSURE_KEY_CMD, this, autoKeyBak);
        EventManager.publish(Event.AUTOEXPOSURE_STOPS_CMD, this, autoStopsBak);
        EventManager.publish(Event.AUTOEXPOSURE_ADAPT_UP_CMD, this, autoAdaptUpBak);
        EventManager.publish(Event.AUTOEXPOSURE_ADAPT_DOWN_CMD, this, autoAdaptDownBak);
        EventManager.publish(Event.TONEMAPPING_TYPE_CMD, this, toneMappingBak);
        EventManager.publish(Event.SHOW_DEBUG_CMD, this, debugInfoBak);
        EventManager.publish(Event.REPROJECTION_CMD, this, reprojectionBak != ReprojectionMode.DISABLED, reprojectionBak);
        EventManager.publish(Event.UPSCALE_FILTER_CMD, this, upscaleFilterBak);
        EventManager.publish(Event.UV_GRID_FRAME_COORDINATES_CMD, this, frameCoordinatesBak);
        EventManager.publish(Event.AA_QUALITY_CMD, this, AAQualityBak);
        EventManager.publish(Event.STEREO_K_CMD, this, stereoKBak);
        EventManager.publish(Event.STEREO_IPD_CMD, this, stereoIpdBak);
        EventManager.publish(Event.STEREO_SCREEN_DIST_CMD, this, stereoSdBak);
        EventManager.publish(Event.UI_ACCENT_COLOR_CMD, this, (Object) accentColorBak);
        EventManager.publish(Event.PLANETARIUM_APERTURE_CMD, this, plApertureBak);
        EventManager.publish(Event.PLANETARIUM_ANGLE_CMD, this, plAngleBak);
    }

    private void reloadLanguage() {
        EventManager.publish(Event.SCENE_RELOAD_NAMES_CMD, this);
        // Reinitialize key bindings.
        KeyBindings.initialize(true);
    }

    private void reloadUI(GlobalResources globalResources) {
        EventManager.publish(Event.UI_RELOAD_CMD, this, globalResources);
    }

    @Override
    protected void showDialogHook(Stage stage) {
        if (frameSequenceNumber != null) {
            frameSequenceNumber.setText(Integer.toString(ImageRenderer.getSequenceNumber()));
        }
    }

    private void showRestartDialog(String text) {
        EventManager.publish(Event.SHOW_RESTART_ACTION, this, text);
    }

    private void selectFullscreen(boolean fullscreen,
                                  OwnTextField widthField,
                                  OwnTextField heightField,
                                  SelectBox<DisplayMode> fullScreenResolutions,
                                  OwnLabel xLabel) {
        var settings = GaiaSky.settings();
        if (fullscreen) {
            settings.graphics.resolution[0] = fullScreenResolutions.getSelected().width;
            settings.graphics.resolution[1] = fullScreenResolutions.getSelected().height;
        } else if (!widthField.getText().isBlank() && !heightField.getText().isBlank()) {
            settings.graphics.resolution[0] = Integer.parseInt(widthField.getText());
            settings.graphics.resolution[1] = Integer.parseInt(heightField.getText());
        } else {
            populateWidthHeight(true);
        }

        enableComponents(!fullscreen, widthField, heightField, xLabel);
        enableComponents(fullscreen, fullScreenResolutions);
    }

    private int idxAa(AntialiasType x) {
        if (x == AntialiasType.NONE)
            return 0;
        else if (x == AntialiasType.SMAA)
            return 1;
        else if (x == AntialiasType.FXAA)
            return 2;
        else if (x == AntialiasType.NFAA)
            return 3;
        return 1;
    }

    private int idxLang(String code,
                        Array<LangComboBoxBean> langs) {
        if (code == null || code.isEmpty()) {
            code = I18n.messages.getLocale().toLanguageTag();
        }
        for (int i = 0; i < langs.size; i++) {
            if (langs.get(i).locale.toLanguageTag().equals(code)) {
                return i;
            }
        }
        return -1;
    }

    private String keysToString(TreeSet<Integer> keys) {
        StringBuilder s = new StringBuilder();

        int i = 0;
        int n = keys.size();
        for (Integer key : keys) {
            s.append(keyToString(key).toUpperCase().replace(' ', '_'));
            if (i < n - 1) {
                s.append("+");
            }

            i++;
        }

        return s.toString();
    }

    private String keyToString(int key) {
        var str = Keys.toString(key);
        if (str.equals("+")) {
            str = "PL";
        }
        return str;
    }

    public void resize(int width,
                       int height) {
        populateWidthHeight(true);
    }

    @Override
    public void notify(Event event,
                       Object source,
                       Object... data) {
        switch (event) {
            case REST_SERVER_STATUS_INFO -> updateRESTServerStatus((Boolean) data[0]);
            case CONTROLLER_CONNECTED_INFO, CONTROLLER_DISCONNECTED_INFO -> generateGamepadsList(controllersTable);
            case INVERT_X_CMD -> {
                if (source != this && invertX != null) {
                    invertX.setProgrammaticChangeEvents(false);
                    invertX.setChecked((Boolean) data[0]);
                    invertX.setProgrammaticChangeEvents(true);
                }
            }
            case INVERT_Y_CMD -> {
                if (source != this && invertY != null) {
                    invertY.setProgrammaticChangeEvents(false);
                    invertY.setChecked((Boolean) data[0]);
                    invertY.setProgrammaticChangeEvents(true);
                }
            }
            case GAMEPAD_SMOOTHING_CMD -> {
                if (source != this && gamepadSmoothing != null) {
                    gamepadSmoothing.setValue(((Number) data[0]).floatValue());
                }
            }
            case WINDOW_RESOLUTION_INFO -> {
                if (source != this) {
                    var width = (Integer) data[0];
                    var height = (Integer) data[1];
                    widthField.setText(width.toString());
                    heightField.setText(height.toString());
                }
            }
            default -> {
            }
        }
    }

}
