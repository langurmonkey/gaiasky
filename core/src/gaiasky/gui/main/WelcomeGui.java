/*
 * Copyright (c) 2023-2024 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.gui.main;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.assets.AssetManager;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.controllers.Controllers;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Cursor.SystemCursor;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputEvent.Type;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.*;
import com.badlogic.gdx.utils.Timer.Task;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import gaiasky.GaiaSky;
import gaiasky.data.util.GlobalResources;
import gaiasky.event.Event;
import gaiasky.event.EventManager;
import gaiasky.gui.datasets.DatasetManagerWindow;
import gaiasky.gui.iface.PopupNotificationsInterface;
import gaiasky.gui.window.*;
import gaiasky.input.AbstractGamepadListener;
import gaiasky.input.GuiKbdListener;
import gaiasky.util.*;
import gaiasky.util.Logger;
import gaiasky.util.Logger.Log;
import gaiasky.util.color.ColorUtils;
import gaiasky.util.datadesc.*;
import gaiasky.render.gdx.loader.OwnTextureLoader;
import gaiasky.util.i18n.I18n;
import gaiasky.util.scene2d.*;
import gaiasky.util.urlprotocol.URLProtocolHandler;
import gaiasky.vr.openxr.XrLoadStatus;
import net.jafama.FastMath;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Manages the interface that shows up immediately after starting Gaia Sky. Coordinates access to the dataset manager window, and
 * provides access to start the application.
 */
public class WelcomeGui extends AbstractGui {
    private static final Log logger = Logger.getLogger(WelcomeGui.class);
    private static final AtomicReference<DatasetGroup> localDatasets = new AtomicReference<>();

    private final XrLoadStatus vrStatus;
    private final boolean skipWelcome;
    private final WelcomeGuiGamepadListener gamepadListener;
    protected DatasetManagerWindow datasetManager;
    private AboutWindow aboutWindow;
    private PreferencesWindow preferencesWindow;
    private FileHandle dataDescriptor;
    private boolean downloadError;
    private Texture bgTex;
    private DatasetGroup serverDatasets;
    private Array<Button> buttonList;
    private int currentSelected;
    private PopupNotificationsInterface popupInterface;
    private WelcomeGuiKbdListener kbdListener;
    private Table datasetsContainer;
    private boolean preventRecommended;
    private float dsScrollY;

    /**
     * Creates an initial GUI.
     *
     * @param skipWelcome Skips the welcome screen if possible.
     * @param vrStatus    The status of VR.
     */
    public WelcomeGui(Skin skin,
                      Graphics graphics,
                      Float unitsPerPixel,
                      boolean skipWelcome,
                      XrLoadStatus vrStatus) {
        super(graphics, unitsPerPixel);
        this.skin = skin;
        this.skipWelcome = skipWelcome;
        this.vrStatus = vrStatus;
        this.vr = vrStatus.vrInitOk();
        this.gamepadListener = new WelcomeGuiGamepadListener(GaiaSky.settings().controls.gamepad.mappingsFile);
    }

    @Override
    public void initialize(AssetManager assetManager,
                           SpriteBatch sb) {
        // User interface
        ScreenViewport vp = new ScreenViewport();
        vp.setUnitsPerPixel(unitsPerPixel);
        this.stage = new Stage(vp, sb);
        var inputMultiplexer = GaiaSky.instance.inputMultiplexer;
        if (inputMultiplexer != null) {
            inputMultiplexer.addProcessor(this.stage);
        }
        this.kbdListener = new WelcomeGuiKbdListener(stage);

        popupInterface = new PopupNotificationsInterface(skin);
        popupInterface.top()
                .right();
        popupInterface.setFillParent(true);

        if (DatasetUtils.dataLocationOldVersionDatasetsCheck()) {
            var fsCheck = new DataLocationCheckWindow(I18n.msg("gui.dscheck.title"), skin, stage);
            fsCheck.setAcceptListener(() -> {
                // Clean old datasets in a thread in the background.
                GaiaSky.instance.getExecutorService()
                        .execute(DatasetUtils::cleanDataLocationOldDatasets);
                // Continue immediately.
                continueWelcomeGui01();
            });
            fsCheck.setCancelListener(this::continueWelcomeGui01);
            fsCheck.show(stage);
        } else {
            continueWelcomeGui01();
        }

    }

    private void continueWelcomeGui01() {
        if (vrStatus.vrInitFailed()) {
            if (vrStatus.equals(XrLoadStatus.ERROR_NO_CONTEXT))
                GaiaSky.postRunnable(() -> GuiUtils.addNoVRConnectionExit(skin, stage));
            else if (vrStatus.equals(XrLoadStatus.ERROR_RENDERMODEL))
                GaiaSky.postRunnable(() -> GuiUtils.addNoVRDataExit(skin, stage));
        } else if (GaiaSky.settings().program.net.slave.active || GaiaSky.instance.isHeadless()) {
            // If we are a slave or running headless, data load can start
            startLoading();
        } else {
            // Otherwise, check for updates, etc.
            clearGui();

            if (Controllers.getControllers().size > 0) {
                // Detected controllers -> schedule notification.
                Task notification = new Task() {
                    @Override
                    public void run() {
                        EventManager.publish(Event.POST_POPUP_NOTIFICATION, this,
                                             I18n.msg("gui.welcome.gamepad.notification", Controllers.getControllers().size),
                                             10f);
                    }
                };
                Timer.schedule(notification, 2);
            }

            buildWaitingUI();

            // Test mirrors in order and select the first working one.
            testMirrorConnectionChain(0,
                                      this::continueWelcomeGui02,
                                      this::connectionError);

        }
    }

    private void checkDataMirror(){
        // If no data mirror was selected, choose first.
        if (GaiaSky.settings().program.url.currentMirror == null) {
            GaiaSky.settings().program.url.currentMirror = GaiaSky.settings().program.url.dataMirrors[0];
        }
    }
    private void checkDescriptorMirror() {
        // If no descriptor mirror was selected, choose first.
        if (GaiaSky.settings().program.url.currentDescriptor == null) {
            GaiaSky.settings().program.url.currentDescriptor = GaiaSky.settings().program.url.dataDescriptors[0];
        }
    }

    /**
     * Tests and selects the best data descriptor mirror, or displays an error if no mirror could be contacted.
     * If successful, proceeds with {@link #continueWelcomeGui03()}.
     */
    private void continueWelcomeGui02() {
        checkDataMirror();
        // Select working data descriptor mirror, in order.
        testDataDescMirrorConnectionChain(0,
                                          this::continueWelcomeGui03,
                                          this::connectionError);
    }

    /**
     * Once the mirrors have been selected, we proceed with downloading the data descriptor and building the UI.
     */
    private void continueWelcomeGui03() {
        checkDescriptorMirror();
        // Fetch descriptor file.
        dataDescriptor = Gdx.files.absolute(SysUtils.getDataTempDir(GaiaSky.settings().data.location) + "/gaiasky-data.json.gz");
        DownloadHelper.downloadFile(GaiaSky.settings().program.url.getCurrentDataDescriptor(),
                                    dataDescriptor,
                                    GaiaSky.settings().program.offlineMode,
                                    null,
                                    null,
                                    (digest) -> GaiaSky.postRunnable(() -> {
                                        // Data descriptor ok.
                                        if (skipWelcome) {
                                            // No base data means no datasets to load, so the recommended
                                            // datasets screen would be shown. There is nothing to skip
                                            // to, so tell the user and exit.
                                            if (!baseDataPresent()) {
                                                logger.info(I18n.msg("gui.welcome.skipwelcome.nodatasets"));
                                                GaiaSky.postRunnable(Gdx.app::exit);
                                            } else {
                                                startLoading();
                                            }
                                        } else {
                                            buildWelcomeUI();
                                        }
                                    }),
                                    this::connectionError, null);

        /* CAPTURE SCROLL FOCUS */
        stage.addListener(event -> {
            if (event instanceof InputEvent ie) {

                if (ie.getType() == Type.keyUp) {
                    if (ie.getKeyCode() == Input.Keys.ESCAPE) {
                        Gdx.app.exit();
                    } else if (ie.getKeyCode() == Input.Keys.ENTER) {
                        if (baseDataPresent()) {
                            startLoading();
                        } else {
                            addDatasetManagerWindow(serverDatasets);
                        }
                    }
                }
            }
            return false;
        });
    }

    private void connectionError() {
        // Fail?
        downloadError = true;
        if (GaiaSky.settings().program.offlineMode) {
            logger.warn(I18n.msg("gui.welcome.error.offlinemode"));
        } else {
            logger.error(I18n.msg("gui.welcome.error.nointernet"));
        }
        if (baseDataPresent()) {
            // Nothing to download, so we can go on directly.
            if (skipWelcome) {
                GaiaSky.postRunnable(this::startLoading);
                return;
            }
            // Just post a tooltip and go on.
            GaiaSky.postRunnable(() -> {
                var title = I18n.msg("gui.download.noconnection.continue");
                if (GaiaSky.settings().program.offlineMode) {
                    title = I18n.msg("gui.system.offlinemode.tooltip");
                }
                EventManager.publish(Event.POST_POPUP_NOTIFICATION, this, title, 10f);
                checkDataMirror();
                checkDescriptorMirror();
                buildWelcomeUI();
            });
        } else {
            // Error and exit.
            logger.error(I18n.msg("gui.welcome.error.nobasedata"));
            GaiaSky.postRunnable(() -> GuiUtils.addNoConnectionExit(skin, stage));
        }
    }

    private void testMirrorConnectionChain(int index, Runnable success, Runnable fail) {
        var mirrors = GaiaSky.settings().program.url.dataMirrors;
        var n = mirrors.length;
        DownloadHelper.testConnection(mirrors[index] + "index.html",
                                      (url) -> {
                                          logger.info("Selected data mirror: " + url);
                                          GaiaSky.settings().program.url.currentMirror = mirrors[index];
                                          success.run();
                                      },
                                      () -> {
                                          // Fail, try next.
                                          if (index + 1 < n) {
                                              testMirrorConnectionChain(index + 1, success, fail);
                                          } else {
                                              fail.run();
                                          }
                                      });
    }

    private void testDataDescMirrorConnectionChain(int index, Runnable success, Runnable fail) {
        var mirrors = GaiaSky.settings().program.url.dataDescriptors;
        var n = mirrors.length;
        DownloadHelper.testConnection(mirrors[index],
                                      (url) -> {
                                          logger.info("Selected data descriptor mirror: " + url);
                                          GaiaSky.settings().program.url.currentDescriptor = mirrors[index];
                                          success.run();
                                      },
                                      () -> {
                                          // Fail, try next.
                                          if (index + 1 < n) {
                                              testDataDescMirrorConnectionChain(index + 1, success, fail);
                                          } else {
                                              fail.run();
                                          }
                                      });
    }

    private void buildWaitingUI() {
        if (!GaiaSky.settings().program.offlineMode) {
            this.updateUnitsPerPixel(1.6f);

            // Prepare the background image.
            if (bgTex == null) {
                bgTex = new Texture(OwnTextureLoader.Factory.loadFromFile(Gdx.files.internal("img/splash/splash.jpg"), false));
                bgTex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            }

            Image bgImage = new OwnImage(bgTex, false);
            bgImage.setScaling(Scaling.fit);
            bgImage.setAlign(Align.center);

            // Central table
            Table centerContainer = new Table(skin);
            centerContainer.bottom().right();

            var table = new Table(skin);
            var gaiaSky = new OwnLabel(GaiaSky.settings().getApplicationTitle(GaiaSky.settings().runtime.openXr), skin, "main-title");
            table.add(gaiaSky).row();
            var msg = new OwnLabel(I18n.msg("gui.welcome.datasets.updates"), skin);
            table.add(msg);

            centerContainer.add(table)
                    .bottom()
                    .right()
                    .padBottom(30f)
                    .padRight(30f);

            // Create a Stack to layer them.
            Stack stack = new Stack();
            stack.setFillParent(true);

            // Background in layer 0.
            stack.add(bgImage);
            // Container in layer 1.
            stack.add(centerContainer);

            stage.addActor(stack);
        }
    }

    private void buildWelcomeUI() {
        stage.clear();
        addOwnListeners();
        buttonList = new Array<>();
        serverDatasets = !downloadError ? DatasetUtils.instance()
                .buildServerDatasets(dataDescriptor) : null;
        reloadLocalDatasets();
        handleDatasetUrl();

        // Central table
        if (bgTex == null) {
            bgTex = new Texture(OwnTextureLoader.Factory.loadFromFile(Gdx.files.internal("img/splash/splash.jpg"), false));
                bgTex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        }
        Image bgImage = new OwnImage(bgTex, false);
        bgImage.setScaling(Scaling.fit);
        bgImage.setAlign(Align.center);

        // Central table
        Table centerContainer = new Table(skin);
        centerContainer.setFillParent(true);
        centerContainer.center();

        // Create a Stack to layer them
        Stack stack = new Stack();
        stack.setFillParent(true); // The stack fills the stage

        // Background image.
        stack.add(bgImage);
        // Center container.
        stack.add(centerContainer);

        stage.addActor(stack);

        float pad16 = 16f;
        float pad18 = 18f;
        float pad28 = 28f;
        float pad32 = 32f;

        float buttonWidth = 460f;
        float buttonHeight = 110f;

        EventManager.instance.subscribe(this, Event.UI_RELOAD_CMD, Event.UI_SCALE_RECOMPUTE_CMD, Event.ENABLED_DATASETS_RELOAD_CMD);
        EventManager.publish(Event.UI_SCALE_RECOMPUTE_CMD, this);

        // CENTRAL TABLE
        // Contains the logo and the start/dataset/exit buttons.
        Table center = new Table(skin);
        center.center();
        center.setBackground("bg-pane");
        center.pad(pad32);
        center.padLeft(pad32 * 5f);
        center.padRight(pad32 * 5f);

        Set<String> removed = removeNonExistent();
        if (!removed.isEmpty()) {
            logger.warn(I18n.msg("gui.welcome.warn.nonexistent", removed.size()));
            logger.warn(TextUtils.setToStr(removed));
        }
        int numCatalogsAvailable = numCatalogsAvailable();
        int numGaiaDRCatalogsEnabled = numGaiaDRCatalogsEnabled();
        int numStarCatalogsEnabled = numStarCatalogsEnabled();
        int numTotalCatalogsEnabled = numTotalDatasetsEnabled();
        boolean baseDataPresent = baseDataPresent();

        // Logo and title.
        Table titleGroup = new Table(skin);

        FileHandle gsIcon = Gdx.files.internal("icon/gs_icon_256.png");
        Texture iconTex = new Texture(gsIcon);
        iconTex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        Image logo = new Image(iconTex);
        logo.setScale(0.9f);
        logo.setOrigin(Align.center);

        OwnLabel gaiaSky = new OwnLabel(GaiaSky.settings().getApplicationTitle(GaiaSky.settings().runtime.openXr), skin, "main-title");
        gaiaSky.setFontScale(1.5f);
        OwnLabel version = new OwnLabel(GaiaSky.settings().version.version, skin, "main-title");
        version.setColor(skin.getColor("theme"));
        Table title = new Table(skin);
        title.add(gaiaSky)
                .bottom()
                .left()
                .padBottom(pad16)
                .row();
        title.add(version)
                .bottom()
                .left()
                .padRight(pad16);

        titleGroup.add(logo)
                .center()
                .padLeft(pad28)
                .padRight(pad28 * 4f);
        titleGroup.add(new Separator(skin, "default"))
                .fillY()
                .padRight(pad28 * 2f);
        titleGroup.add(title)
                .expandX();

        String textStyle = "title-s";


        // Add title to center.
        center.add(titleGroup)
                .expandX()
                .center()
                .padBottom(pad18 * 5f)
                .colspan(2)
                .row();


        int numLocalDatasets = localDatasets.get().datasets.size() + (baseDataPresent ? 1 : 0);
        boolean regularStart = numLocalDatasets > 0 || preventRecommended;

        if (regularStart) {
            // Regular Welcome screen options: Start Gaia Sky, Dataset Manager, Dataset List
            // Start Gaia Sky button
            OwnTextIconButton startButton = new OwnTextIconButton(I18n.msg("gui.welcome.start", Settings.APPLICATION_NAME), skin,
                                                                  "start");
            startButton.setSpace(pad18);
            startButton.setPad(pad16);
            startButton.setContentAlign(Align.center);
            startButton.align(Align.center);
            startButton.setHeight(buttonHeight);
            startButton.pack();
            startButton.setWidth(Math.max(startButton.getWidth(), buttonWidth));
            startButton.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    // Check base data is enabled
                    startLoading();
                }
                return true;
            });
            buttonList.add(startButton);

            Table startGroup = new Table(skin);
            OwnLabel startLabel = new OwnLabel(I18n.msg("gui.welcome.start.desc", Settings.APPLICATION_NAME), skin, textStyle);
            startGroup.add(startLabel)
                    .top()
                    .left()
                    .padBottom(pad16)
                    .row();
            if (!baseDataPresent) {
                // No basic data, can't start!
                startButton.setDisabled(true);
                var text = TextUtils.breakCharacters(I18n.msg("gui.welcome.start.nobasedata"), 50);
                OwnLabel noBaseData = new OwnLabel(text, skin, textStyle);
                noBaseData.setColor(ColorUtils.gRedC);
                startGroup.add(noBaseData)
                        .bottom()
                        .left();
            } else if (numCatalogsAvailable > 0 && numTotalCatalogsEnabled == 0) {
                var text = TextUtils.breakCharacters(I18n.msg("gui.welcome.start.nocatalogs"), 50);
                OwnLabel noCatsSelected = new OwnLabel(text, skin, textStyle);
                noCatsSelected.setColor(ColorUtils.gRedC);
                startGroup.add(noCatsSelected)
                        .bottom()
                        .left();
            } else if (numGaiaDRCatalogsEnabled > 1 || numStarCatalogsEnabled == 0) {
                var text = TextUtils.breakCharacters(I18n.msg("gui.welcome.start.check"), 50);
                OwnLabel tooManyDR = new OwnLabel(text, skin, textStyle);
                tooManyDR.setColor(ColorUtils.gRedC);
                startGroup.add(tooManyDR)
                        .bottom()
                        .left();
            } else {
                var text = TextUtils.breakCharacters(I18n.msg("gui.welcome.start.ready"), 50);
                OwnLabel ready = new OwnLabel(text, skin, textStyle);
                ready.setColor(ColorUtils.gGreenC);
                startGroup.add(ready)
                        .bottom()
                        .left();
            }

            // Dataset manager button
            OwnTextIconButton datasetManagerButton = new OwnTextIconButton(I18n.msg("gui.welcome.dsmanager"), skin,
                                                                           "cloud-download");
            datasetManagerButton.setSpace(pad18);
            datasetManagerButton.setPad(pad16);
            datasetManagerButton.setContentAlign(Align.center);
            datasetManagerButton.align(Align.center);
            datasetManagerButton.setHeight(buttonHeight);
            datasetManagerButton.pack();
            datasetManagerButton.setWidth(Math.max(datasetManagerButton.getWidth(), buttonWidth));
            datasetManagerButton.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    addDatasetManagerWindow(serverDatasets);
                }
                return true;
            });
            buttonList.add(datasetManagerButton);

            Table datasetManagerInfo = new Table(skin);
            OwnLabel downloadLabel = new OwnLabel(I18n.msg("gui.welcome.dsmanager.desc"), skin, textStyle);
            datasetManagerInfo.add(downloadLabel)
                    .top()
                    .left()
                    .padBottom(pad16);
            if (serverDatasets != null && serverDatasets.updatesAvailable) {
                datasetManagerInfo.row();
                OwnLabel updates = new OwnLabel(I18n.msg("gui.welcome.dsmanager.updates", serverDatasets.numUpdates), skin,
                                                textStyle);
                updates.setColor(ColorUtils.gYellowC);
                datasetManagerInfo.add(updates)
                        .bottom()
                        .left();
            } else if (!baseDataPresent) {
                datasetManagerInfo.row();
                OwnLabel getBasedata = new OwnLabel(I18n.msg("gui.welcome.dsmanager.info"), skin, textStyle);
                getBasedata.setColor(ColorUtils.gGreenC);
                datasetManagerInfo.add(getBasedata)
                        .bottom()
                        .left();
            } else {
                // Number selected
                OwnLabel numCatalogsEnabled = new OwnLabel(
                        I18n.msg("gui.welcome.enabled", numTotalCatalogsEnabled, numCatalogsAvailable), skin,
                        textStyle);
                numCatalogsEnabled.setColor(ColorUtils.gBlueC);
                datasetManagerInfo.row()
                        .padBottom(pad16);
                datasetManagerInfo.add(numCatalogsEnabled)
                        .left()
                        .padBottom(pad18);
            }

            // Selection problems/issues
            Table selectionInfo = new Table(skin);
            if (numCatalogsAvailable == 0) {
                // No catalog files, disable and add notice
                OwnLabel noCatalogs = new OwnLabel(I18n.msg("gui.welcome.catalogsel.nocatalogs"), skin, textStyle);
                noCatalogs.setColor(ColorUtils.aOrangeC);
                selectionInfo.add(noCatalogs);
            } else if (numGaiaDRCatalogsEnabled > 1) {
                OwnLabel tooManyDR = new OwnLabel(I18n.msg("gui.welcome.catalogsel.manydrcatalogs"), skin, textStyle);
                tooManyDR.setColor(ColorUtils.gRedC);
                selectionInfo.add(tooManyDR);
            } else if (numStarCatalogsEnabled > 1) {
                OwnLabel warn2Star = new OwnLabel(I18n.msg("gui.welcome.catalogsel.manystarcatalogs"), skin, textStyle);
                warn2Star.setColor(ColorUtils.aOrangeC);
                selectionInfo.add(warn2Star);
            } else if (numStarCatalogsEnabled == 0) {
                OwnLabel noStarCatalogs = new OwnLabel(I18n.msg("gui.welcome.catalogsel.nostarcatalogs"), skin, textStyle);
                noStarCatalogs.setColor(ColorUtils.aOrangeC);
                selectionInfo.add(noStarCatalogs);
            }

            Table vrOptionsTable = null;
            if (vrStatus.vrInitOk()) {
                vrOptionsTable = new Table(skin);
                // VR demo mode.
                var vrDemo = new OwnCheckBox(I18n.msg("gui.vr.demo"), skin, 10f);
                vrDemo.setChecked(GaiaSky.settings().runtime.vrDemoMode);
                vrDemo.connect(Event.VR_DEMO_MODE_CMD);
                OwnImageButton vrDemoTooltip = new OwnImageButton(skin, "tooltip");
                vrDemoTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.vr.demo.info"), skin));
                // VR desktop mirror.
                var vrMirror = new OwnCheckBox(I18n.msg("gui.vr.mirror"), skin, 10f);
                vrMirror.setChecked(GaiaSky.settings().runtime.vrDesktopMirror);
                vrMirror.connect(Event.VR_DESKTOP_MIRROR_CMD);
                OwnImageButton vrMirrorTooltip = new OwnImageButton(skin, "tooltip");
                vrMirrorTooltip.addListener(new OwnTextTooltip(I18n.msg("gui.vr.mirror.info"), skin));
                // Add to table.
                vrOptionsTable.add(vrDemo)
                        .left()
                        .padRight(pad16);
                vrOptionsTable.add(vrDemoTooltip)
                        .left().row();
                vrOptionsTable.add(vrMirror)
                        .left()
                        .padRight(pad16);
                vrOptionsTable.add(vrMirrorTooltip)
                        .left();
            }


            // Start button
            center.add(startButton)
                    .right()
                    .top()
                    .padBottom(pad18 * 6f)
                    .padRight(pad28 * 2f);
            center.add(startGroup)
                    .top()
                    .left()
                    .padBottom(pad18 * 6f)
                    .row();

            // Dataset manager
            center.add(datasetManagerButton)
                    .right()
                    .top()
                    .padBottom(pad32)
                    .padRight(pad28 * 2f);
            center.add(datasetManagerInfo)
                    .left()
                    .top()
                    .padBottom(pad32)
                    .row();

            center.add(selectionInfo)
                    .colspan(2)
                    .center()
                    .top()
                    .padBottom(pad32 * (vrOptionsTable != null ? 1f : 2f))
                    .row();

            if (vrOptionsTable != null) {
                center.add(vrOptionsTable)
                        .colspan(2)
                        .center()
                        .top()
                        .padBottom(pad32 * 2f)
                        .row();
            }

            if (numLocalDatasets == 0 && preventRecommended) {
                // Add back button
                OwnTextIconButton backButton = new OwnTextIconButton(I18n.msg("gui.back"), skin, "back");
                backButton.addListener(new OwnTextTooltip(I18n.msg("gui.back.prev"), skin, 10));
                backButton.setHeight(buttonHeight * 0.6f);
                backButton.setWidth(buttonWidth * 0.5f);
                backButton.addListener(new ClickListener() {
                    public void clicked(InputEvent event,
                                        float x,
                                        float y) {
                        preventRecommended = false;
                        reloadView();
                    }
                });
                backButton.pack();

                center.add(backButton)
                        .colspan(2)
                        .left()
                        .bottom()
                        .padBottom(pad32);
            }

        } else {
            // Recommended datasets
            OwnTextIconButton recommendedDatasetsButton = new OwnTextIconButton(I18n.msg("gui.welcome.recommended"), skin,
                                                                                "start");
            recommendedDatasetsButton.setSpace(pad18);
            recommendedDatasetsButton.setPad(pad16);
            recommendedDatasetsButton.setContentAlign(Align.center);
            recommendedDatasetsButton.align(Align.center);
            recommendedDatasetsButton.setHeight(buttonHeight);
            recommendedDatasetsButton.pack();
            recommendedDatasetsButton.setWidth(Math.max(recommendedDatasetsButton.getWidth(), buttonWidth));
            recommendedDatasetsButton.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    // Download recommended datasets view.
                    Set<String> recommendedDatasets;
                    if (serverDatasets.recommended != null && serverDatasets.recommended.length > 0) {
                        recommendedDatasets = Set.of(serverDatasets.recommended);
                    } else {
                        recommendedDatasets = GaiaSky.settings().program.recommendedDatasets;
                    }
                    var recommended = serverDatasets.datasets.stream()
                            .filter(ds -> recommendedDatasets.contains(ds.key))
                            .sorted(Comparator.comparing(datasetDesc -> datasetDesc.name))
                            .toList();
                    var bdwTitle = I18n.msg("gui.batch.recommended.title");
                    var bdwInfo = I18n.msg("gui.batch.recommended.info");
                    var bdw = new BatchDownloadWindow(bdwTitle, bdwInfo, skin, stage, recommended);
                    bdw.setSuccessRunnable(() -> {
                        bdw.closeCancel();
                        bdw.dispose();
                        startLoading();
                    });
                    bdw.setErrorRunnable(() -> {
                        EventManager.publish(Event.POST_POPUP_NOTIFICATION, this, I18n.msg("gui.batch.error.global"));
                        bdw.closeCancel();
                        bdw.dispose();
                        reloadView();
                    });
                    bdw.show(stage);
                    bdw.downloadDatasets();
                }
                return true;
            });
            buttonList.add(recommendedDatasetsButton);

            // Full control
            OwnTextIconButton customizeButton = new OwnTextIconButton(I18n.msg("gui.welcome.custom"), skin, "cloud-download");
            customizeButton.setSpace(pad18);
            customizeButton.setPad(pad16);
            customizeButton.setContentAlign(Align.center);
            customizeButton.align(Align.center);
            customizeButton.setHeight(buttonHeight);
            customizeButton.pack();
            customizeButton.setWidth(Math.max(recommendedDatasetsButton.getWidth(), buttonWidth));
            customizeButton.addListener((event) -> {
                if (event instanceof ChangeEvent) {
                    preventRecommended = true;
                    reloadView();
                }
                return true;
            });
            buttonList.add(customizeButton);

            // Recommended datasets button
            center.add(recommendedDatasetsButton)
                    .expandX()
                    .center()
                    .top()
                    .padBottom(pad18 * 3f)
                    .row();

            // Customize datasets button
            center.add(customizeButton)
                    .expandX()
                    .center()
                    .top()
                    .padBottom(pad32 * 5f)
                    .row();
        }

        // Add to center container
        centerContainer.add(center)
                .center();

        // Enabled DATASETS
        datasetsContainer = new Table(skin);
        datasetsContainer.setFillParent(true);

        Table datasetsTable = new Table(skin);
        datasetsTable.setBackground("bg-pane");
        datasetsTable.right()
                .pad(pad16);
        Table datasets = new Table(skin);
        datasets.left();

        var enabledDatasets = getEnabledDatasets();
        int count = enabledDatasets != null ? enabledDatasets.size() : 0;

        datasetsTable.add(new OwnLabel(I18n.msg("gui.welcome.datasets.enabled", count), skin, "header"))
                .left()
                .padBottom(pad16)
                .row();

        if (enabledDatasets != null && !enabledDatasets.isEmpty()) {
            enabledDatasets.stream()
                    .sorted()
                    .forEach(ds -> {
                        var typeIcon = new OwnImage(skin.getDrawable(DatasetType.getTypeIcon(ds.type)));
                        typeIcon.setSize(30f, 30f);
                        var disable = new OwnTextIconButton("", skin, "select-none");
                        disable.setIconSize(25f, 25f);
                        disable.setSize(40f, 35f);
                        disable.addListener(new OwnTextTooltip(I18n.msg("gui.download.disable") + " " + ds.name, skin, 40));
                        disable.addListener(new ChangeListener() {
                            @Override
                            public void changed(ChangeEvent event, Actor actor) {
                                GaiaSky.settings().data.disableDataset(ds);
                                reloadView();
                            }
                        });
                        var dsName = new OwnLabel(TextUtils.capString(ds.name, 32), skin);
                        dsName.setWidth(410f);
                        var g = hg(typeIcon, dsName);
                        datasets.add(disable)
                                .center()
                                .padRight(pad16 / 2f)
                                .left()
                                .padBottom(pad16);
                        datasets.add(g)
                                .left()
                                .padBottom(pad16)
                                .row();
                    });
        } else {
            var noDatasets = new OwnLabel(I18n.msg("gui.welcome.datasets.enabled.no"), skin);
            noDatasets.setWidth(410f);
            datasets.add(noDatasets)
                    .padLeft(5f)
                    .left();
        }
        datasets.pack();

        var datasetsScroll = getOwnScrollPane(datasets);
        datasetsTable.add(datasetsScroll)
                .top()
                .left();

        datasetsContainer.add(datasetsTable)
                .right()
                .expandX()
                .padRight(pad32);

        // TOP INFO - VERSION LINE
        Table topLeft = new VersionLineTable(skin);

        // Screen mode button
        Table screenMode = new Table(skin);
        screenMode.setFillParent(true);
        screenMode.top()
                .right();
        screenMode.pad(pad16);
        OwnTextIconButton screenModeButton = new OwnTextIconButton("", skin, "screen-mode");
        screenModeButton.addListener(new OwnTextTooltip(I18n.msg("gui.fullscreen"), skin, 10));
        screenModeButton.addListener(event -> {
            if (event instanceof ChangeEvent) {
                GaiaSky.settings().graphics.fullScreen.active = !GaiaSky.settings().graphics.fullScreen.active;
                EventManager.publish(Event.SCREEN_MODE_CMD, screenModeButton);
                return true;
            }
            return false;
        });
        screenMode.add(screenModeButton);

        // Bottom icons
        float bw = 60f;
        float bh = 60f;

        // About button
        OwnTextIconButton about = new OwnTextIconButton("", skin, "help");
        about.setSize(bw, bh);
        about.addListener(new OwnTextTooltip(I18n.msg("gui.help.about"), skin, 10));
        about.addListener((event) -> {
            if (event instanceof ChangeEvent) {
                if (aboutWindow == null) {
                    aboutWindow = new AboutWindow(stage, skin);
                }
                if (!aboutWindow.isVisible() || !aboutWindow.hasParent()) {
                    aboutWindow.show(stage);
                }
                return true;
            }
            return false;
        });
        about.pack();

        // Preferences button
        OwnTextIconButton preferences = new OwnTextIconButton("", skin, "preferences");
        preferences.setSize(bw, bh);
        preferences.addListener(new OwnTextTooltip(I18n.msg("gui.preferences"), skin, 10));
        preferences.addListener((event) -> {
            if (event instanceof ChangeEvent) {
                if (preferencesWindow == null) {
                    preferencesWindow = new PreferencesWindow(stage, skin, GaiaSky.instance.getGlobalResources(), true);
                }
                if (!preferencesWindow.isVisible() || !preferencesWindow.hasParent()) {
                    preferencesWindow.show(stage);
                }
                return true;
            }
            return false;
        });
        preferences.pack();

        // Exit button
        OwnTextIconButton exit = new OwnTextIconButton("", skin, "quit");
        exit.setSize(bw, bh);
        exit.addListener(new OwnTextTooltip(I18n.msg("context.quit"), skin, 10));
        exit.addListener((event) -> {
            if (event instanceof ChangeEvent) {
                GaiaSky.postRunnable(Gdx.app::exit);
                return true;
            }
            return false;
        });
        exit.pack();


        // Add to button list.
        buttonList.add(preferences);
        buttonList.add(about);
        buttonList.add(exit);
        buttonList.add(screenModeButton);

        HorizontalGroup bottomRight = new HorizontalGroup();
        bottomRight.space(pad18);
        bottomRight.addActor(preferences);
        bottomRight.addActor(about);
        bottomRight.addActor(exit);
        bottomRight.setFillParent(true);
        bottomRight.bottom()
                .right()
                .pad(pad28);

        stage.addActor(centerContainer);
        stage.addActor(datasetsContainer);
        stage.addActor(topLeft);
        stage.addActor(screenMode);
        stage.addActor(bottomRight);
        stage.addActor(popupInterface);

        if (baseDataPresent) {
            // Check if there is an update for the base data, and show a notice if so
            if (serverDatasets != null && serverDatasets.updatesAvailable) {
                Dataset baseData = serverDatasets.findDatasetByKey(Constants.DEFAULT_DATASET_KEY);
                if (baseData != null && baseData.myVersion < baseData.serverVersion) {
                    // We have a base data update, show notice.
                    GenericDialog baseDataNotice = new GenericDialog(I18n.msg("gui.basedata.title"), skin, stage) {

                        @Override
                        protected void build() {
                            content.clear();
                            content.pad(pad34, pad28 * 2f, pad34, pad28 * 2f);
                            content.add(
                                            new OwnLabel(
                                                    I18n.msg("gui.basedata.default", baseData.name, I18n.msg("gui.welcome.dsmanager")),
                                                    skin, "huge"))
                                    .left()
                                    .colspan(
                                            3)
                                    .padBottom(pad34 * 2f)
                                    .row();
                            content.add(new OwnLabel(I18n.msg("gui.basedata.version", baseData.myVersion), skin, "header-large"))
                                    .center()
                                    .padRight(pad34);
                            content.add(new OwnLabel("->", skin, "title-s"))
                                    .center()
                                    .padRight(pad34);
                            content.add(
                                            new OwnLabel(I18n.msg("gui.basedata.version", baseData.serverVersion), skin, "header-large"))
                                    .center()
                                    .padRight(pad34);
                        }

                        @Override
                        protected boolean accept() {
                            // Nothing
                            return true;
                        }

                        @Override
                        protected void cancel() {
                            // Nothing
                        }

                        @Override
                        public void dispose() {
                            // Nothing
                        }
                    };
                    baseDataNotice.setAcceptText(I18n.msg("gui.ok"));
                    baseDataNotice.buildSuper();
                    baseDataNotice.show(stage);
                }
            }
        }
        updateFocused();
        resize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    @Override
    public void render(int rw, int rh) {
        clearScreen();
        super.render(rw, rh);
    }


    private OwnScrollPane getOwnScrollPane(Table datasets) {
        var datasetsScroll = new OwnScrollPane(datasets, skin, "minimalist-nobg");
        datasetsScroll.setScrollbarsVisible(true);
        datasetsScroll.setForceScroll(false, true);
        datasetsScroll.setScrollingDisabled(true, false);
        datasetsScroll.setOverscroll(false, false);
        datasetsScroll.setSmoothScrolling(true);
        datasetsScroll.setHeight(FastMath.min(Gdx.graphics.getHeight() * getUnitsPerPixel() * 0.8f, datasets.getHeight()));
        datasetsScroll.setWidth(520f);
        datasetsScroll.pack();

        datasetsScroll.addListener(event -> {
            if (event instanceof InputEvent) {
                dsScrollY = datasetsScroll.getScrollY();
            }
            return false;
        });

        datasetsScroll.setScrollY(dsScrollY);
        return datasetsScroll;
    }

    private void ensureBaseDataEnabled(DatasetGroup dd) {
        if (dd != null) {
            Dataset base = null;
            for (Dataset dataset : dd.datasets) {
                if (dataset.baseData) {
                    base = dataset;
                    break;
                }
            }
            if (base != null) {
                if (!GaiaSky.settings().data.dataFiles.contains(base.checkStr)) {
                    GaiaSky.settings().data.dataFiles.addFirst(base.checkStr);
                }
            }
        }
    }

    /**
     * Starts gaia sky.
     */
    public void startLoading() {
        EventManager.instance.removeAllSubscriptions(this);
        removeOwnListeners();
        ensureBaseDataEnabled(serverDatasets);
        // Persist current settings (and datasets).
        var settingsManager = new SettingsManager();
        settingsManager.persist(GaiaSky.settings());

        if (popupInterface != null) {
            popupInterface.remove();
            popupInterface.dispose();
        }

        if (bgTex != null)
            bgTex.dispose();

        Gdx.graphics.setSystemCursor(SystemCursor.Arrow);
        EventManager.publish(Event.LOAD_DATA_CMD, this);
    }

    /**
     * Reloads the view completely
     */
    private void reloadView() {
        clearGui();
        Gdx.graphics.setSystemCursor(SystemCursor.Arrow);
        buildWelcomeUI();
    }

    /**
     * Handles the dataset URL from the CLI arguments, if any. This is called
     * once the welcome UI has been built, so that the stage, skin and dataset
     * metadata are available.
     */
    private void handleDatasetUrl() {
        // CLI argument (Linux/Windows path).
        var cliArgs = GaiaSky.instance.getCliArgs();
        if (cliArgs != null && URLProtocolHandler.isDatasetUrl(cliArgs.parameter)) {
            handleDatasetUrl(cliArgs.parameter, false);
        } else {
            // macOS: URL arrived via the open-URL Apple event before the UI
            // was ready, and was stored by the startup listener.
            var pending = URLProtocolHandler.consumePendingUrl();
            if (pending != null) {
                handleDatasetUrl(pending, false);
            }
        }
    }

    /**
     * Handles the given dataset URL. This must be called once the welcome UI
     * has been built, so that the stage, skin and dataset metadata are
     * available.
     *
     * @param url     The URL.
     * @param hotLoad True to hot-load the dataset (running instance), false to
     *                only enable it (startup path).
     */
    public void handleDatasetUrl(String url,
                                 boolean hotLoad) {
        Gdx.app.postRunnable(() -> URLProtocolHandler.handle(url, skin, stage, hotLoad));
    }

    private static void reloadLocalDatasets() {
        localDatasets.set(DatasetUtils.instance()
                                  .buildLocalDatasets(null));
    }

    private int numTotalDatasetsEnabled() {
        return localDatasets.get() != null ? (int) localDatasets.get().datasets.stream()
                .filter(ds -> GaiaSky.settings().data.dataFiles.contains(ds.checkStr))
                .count() : 0;
    }

    private Collection<Dataset> getEnabledDatasets() {
        return localDatasets.get() != null ? localDatasets.get().datasets.stream()
                .filter(ds -> GaiaSky.settings().data.dataFiles.contains(ds.checkStr))
                .sorted(Comparator.comparing(a -> a.type))
                .collect(Collectors.toList()) : null;
    }

    private int numCatalogsAvailable() {
        return localDatasets.get() != null ? localDatasets.get().datasets.size() : 0;
    }

    private int numGaiaDRCatalogsEnabled() {
        int matches = 0;
        for (String f : GaiaSky.settings().data.dataFiles) {
            String path = GaiaSky.settings().data.dataFile(f);
            if (isGaiaDRCatalogFile(path)) {
                matches++;
            }
        }
        return matches;
    }

    private boolean isGaiaDRCatalogFile(String name) {
        return name.matches("^\\S*catalog-[e]?dr\\d+(int\\d+)?-\\S+(\\.json)$");
    }

    private int numStarCatalogsEnabled() {
        int matches = 0;
        if (serverDatasets == null && localDatasets.get() == null) {
            return 0;
        }

        for (String f : GaiaSky.settings().data.dataFiles) {
            // File name with no extension
            Path path = GaiaSky.settings().data.dataPath(f);
            String filenameExt = path.getFileName()
                    .toString();
            try {
                Dataset dataset = null;
                // Try with server description
                if (serverDatasets != null) {
                    dataset = serverDatasets.findDatasetByDescriptor(path);
                }
                // Try local description
                if (dataset == null && localDatasets.get() != null) {
                    dataset = localDatasets.get()
                            .findDatasetByDescriptor(path);
                }
                if ((dataset != null && dataset.isStarDataset()) || isGaiaDRCatalogFile(filenameExt)) {
                    matches++;
                }
            } catch (Exception e) {
                logger.error(e);
            }
        }

        return matches;
    }

    private Set<String> removeNonExistent() {
        Set<String> toRemove = new HashSet<>();
        FileHandleResolver dataResolver = fileName -> GaiaSky.settings().data.dataFileHandle(fileName);
        for (String f : GaiaSky.settings().data.dataFiles) {
            // File name with no extension
            FileHandle fh = dataResolver.resolve(f);
            if (!fh.exists()) {
                // File does not exist, remove from selected list!
                toRemove.add(f);
            }
        }

        // Remove non-existent files
        for (String out : toRemove) {
            GaiaSky.settings().data.dataFiles.remove(out);
        }

        return toRemove;
    }

    /**
     * Checks if the basic Gaia Sky data folders are present
     * in the default data folder
     *
     * @return True if basic data is found
     */
    public boolean baseDataPresent() {
        Array<Path> defaultDatasetFiles = new Array<>();
        fillDefaultDatasetFiles(defaultDatasetFiles);

        for (Path p : defaultDatasetFiles) {
            if (!Files.exists(p) || !Files.isReadable(p)) {
                logger.info("Data files not found: " + p);
                return false;
            }
        }

        return true;
    }

    private void fillDefaultDatasetFiles(Array<Path> newFiles) {
        // Fill in new data format.
        Path location = Paths.get(GaiaSky.settings().data.location)
                .normalize();
        newFiles.add(location.resolve(Constants.DEFAULT_DATASET_KEY));
        newFiles.add(location.resolve(Constants.DEFAULT_DATASET_KEY)
                             .resolve("dataset.json"));
    }

    @Override
    public void doneLoading(AssetManager assetManager) {
    }

    private void addDatasetManagerWindow(DatasetGroup dd) {
        if (datasetManager == null) {
            datasetManager = new DatasetManagerWindow(stage, skin, dd);
            datasetManager.setAcceptListener(() -> {
                if (datasetManager != null) {
                    // Run with slight delay to wait for hide animation.
                    Timer.schedule(new Task() {
                        @Override
                        public void run() {
                            reloadView();
                        }
                    }, 0.5f);

                }
            });
        } else {
            datasetManager.refresh();
        }
        datasetManager.show(stage);
    }

    public void clearGui() {
        if (stage != null) {
            stage.clear();
        }
        if (datasetManager != null) {
            datasetManager.remove();
            datasetManager = null;
        }
        if (preferencesWindow != null) {
            preferencesWindow.remove();
            preferencesWindow = null;
        }
        EventManager.instance.removeAllSubscriptions(this);
    }

    @Override
    public void update(double dt) {
        super.update(dt);
        if (kbdListener != null && kbdListener.isActive()) {
            kbdListener.update();
        }
        if (gamepadListener != null && gamepadListener.isActive()) {
            gamepadListener.update();
        }
    }

    @Override
    protected void rebuildGui() {
    }

    protected HorizontalGroup hg(Actor... actors) {
        var hg = new HorizontalGroup();
        hg.space(10f);
        for (Actor a : actors)
            hg.addActor(a);
        return hg;
    }

    @Override
    public void notify(Event event,
                       Object source,
                       Object... data) {
        switch (event) {
            case UI_RELOAD_CMD -> {
                GaiaSky.postRunnable(() -> {
                    var globalResources = (GlobalResources) data[0];
                    // UI theme reload broadcast
                    EventManager.publish(Event.UI_THEME_RELOAD_INFO, this, globalResources.getSkin());
                    EventManager.publish(Event.POST_POPUP_NOTIFICATION, this, I18n.msg("notif.ui.reload"));
                    // Reload window
                    this.skin = globalResources.getSkin();
                    reloadView();
                });
            }
            case UI_SCALE_RECOMPUTE_CMD -> {
                int height;
                if (data != null && data.length > 0) {
                    height = (Integer) data[0];
                } else {
                    height = Gdx.graphics.getHeight();
                }
                GaiaSky.instance.applyUIScale(height, this);
            }
            case ENABLED_DATASETS_RELOAD_CMD -> {
                reloadView();
            }
        }
    }

    private void addOwnListeners() {
        if (kbdListener != null) {
            var multiplexer = GaiaSky.instance.inputMultiplexer;
            if (multiplexer != null)
                multiplexer.addProcessor(0, kbdListener);
            kbdListener.activate();
        }

        if (gamepadListener != null) {
            GaiaSky.settings().controls.gamepad.addControllerListener(gamepadListener);
            gamepadListener.activate();
        }
    }

    private void removeOwnListeners() {
        if (kbdListener != null) {
            var multiplexer = GaiaSky.instance.inputMultiplexer;
            if (multiplexer != null)
                multiplexer.removeProcessor(kbdListener);
            kbdListener.deactivate();
        }

        if (gamepadListener != null) {
            GaiaSky.settings().controls.gamepad.removeControllerListener(gamepadListener);
            gamepadListener.deactivate();
        }
    }

    public boolean updateFocused() {
        if (buttonList != null && buttonList.size != 0) {
            Button actor = buttonList.get(currentSelected);
            stage.setKeyboardFocus(actor);
            return true;
        }
        return false;
    }

    private boolean up() {
        return moveSelection(-1);
    }

    private boolean down() {
        return moveSelection(1);
    }

    /** The buttons are laid out in a single column, so horizontal movement goes through the same list. **/
    private boolean left() {
        return moveSelection(-1);
    }

    private boolean right() {
        return moveSelection(1);
    }

    private boolean moveSelection(int delta) {
        if (buttonList == null || buttonList.size == 0) {
            return false;
        }
        currentSelected = Math.floorMod(currentSelected + delta, buttonList.size);
        return updateFocused();
    }

    public void fireChange() {
        if (buttonList != null) {
            Button b = buttonList.get(currentSelected);
            ChangeEvent event = POOLS.obtain(ChangeEvent.class);
            event.setTarget(b);
            b.fire(event);
            POOLS.free(event);
        }
    }

    private class WelcomeGuiKbdListener extends GuiKbdListener {

        protected WelcomeGuiKbdListener(Stage stage) {
            super(stage);
        }

        @Override
        public boolean close() {
            GaiaSky.postRunnable(Gdx.app::exit);
            return true;
        }

        @Override
        public boolean accept() {
            startLoading();
            return true;
        }

        @Override
        public boolean select() {
            return false;
        }

        @Override
        public boolean tabLeft() {
            return false;
        }

        @Override
        public boolean tabRight() {
            return false;
        }

        @Override
        public boolean moveUp() {
            return up();
        }

        @Override
        public boolean moveDown() {
            return down();
        }

        @Override
        public boolean moveLeft() {
            return left();
        }

        @Override
        public boolean moveRight() {
            return right();
        }

        @Override
        protected boolean pollKeys() {
            // The base class only repeats the vertical arrows.
            if (super.pollKeys()) {
                return true;
            }
            if (isKeyPressed(Keys.LEFT)) {
                return left();
            } else if (isKeyPressed(Keys.RIGHT)) {
                return right();
            }
            return false;
        }

    }

    /**
     * Enable controller button selection.
     */
    private class WelcomeGuiGamepadListener extends AbstractGamepadListener {

        public WelcomeGuiGamepadListener(String mappingsFile) {
            super(mappingsFile);
        }

        @Override
        public void connected(Controller controller) {

        }

        @Override
        public void disconnected(Controller controller) {

        }

        @Override
        public boolean pollAxes() {
            if (lastControllerUsed != null) {
                float value = (float) applyZeroPoint(lastControllerUsed.getAxis(mappings.getAxisLstickV()));
                if (value > 0) {
                    down();
                    return true;
                } else if (value < 0) {
                    up();
                    return true;
                }
                value = (float) applyZeroPoint(lastControllerUsed.getAxis(mappings.getAxisLstickH()));
                if (value > 0) {
                    right();
                    return true;
                } else if (value < 0) {
                    left();
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean pollButtons() {
            if (isKeyPressed(mappings.getButtonDpadUp())) {
                up();
                return true;
            } else if (isKeyPressed(mappings.getButtonDpadDown())) {
                down();
                return true;
            } else if (isKeyPressed(mappings.getButtonDpadLeft())) {
                left();
                return true;
            } else if (isKeyPressed(mappings.getButtonDpadRight())) {
                right();
                return true;
            }
            return false;
        }

        @Override
        public boolean buttonDown(Controller controller,
                                  int buttonCode) {
            long now = TimeUtils.millis();
            if (buttonCode == mappings.getButtonStart()) {
                startLoading();
                lastButtonPollTime = now;
            } else if (buttonCode == mappings.getButtonA()) {
                fireChange();
                lastButtonPollTime = now;
            } else if (buttonCode == mappings.getButtonDpadUp()) {
                up();
                lastButtonPollTime = now;
            } else if (buttonCode == mappings.getButtonDpadDown()) {
                down();
                lastButtonPollTime = now;
            } else if (buttonCode == mappings.getButtonDpadLeft()) {
                left();
                lastButtonPollTime = now;
            } else if (buttonCode == mappings.getButtonDpadRight()) {
                right();
                lastButtonPollTime = now;
            }
            lastControllerUsed = controller;
            return true;
        }

        @Override
        public boolean buttonUp(Controller controller,
                                int buttonCode) {
            lastControllerUsed = controller;
            return true;
        }

        @Override
        public boolean axisMoved(Controller controller,
                                 int axisCode,
                                 float value) {
            long now = TimeUtils.millis();
            if (now - lastAxisEvtTime > axisEventDelay) {
                // Event-based
                if (axisCode == mappings.getAxisLstickV()) {
                    value = (float) applyZeroPoint(value);
                    // LEFT STICK vertical - move vertically
                    if (value > 0) {
                        down();
                        lastAxisEvtTime = now;
                    } else if (value < 0) {
                        up();
                        lastAxisEvtTime = now;
                    }
                } else if (axisCode == mappings.getAxisLstickH()) {
                    value = (float) applyZeroPoint(value);
                    // LEFT STICK horizontal - move along the same list, which is laid out in a column
                    if (value > 0) {
                        right();
                        lastAxisEvtTime = now;
                    } else if (value < 0) {
                        left();
                        lastAxisEvtTime = now;
                    }
                }
            }
            lastControllerUsed = controller;
            return true;
        }

    }

    public static AtomicReference<DatasetGroup> getLocalDatasets() {
        return localDatasets;
    }

    @Override
    public void resize(int width, int height) {
        if (preferencesWindow != null) {
            preferencesWindow.resize(width, height);
        }
        // Hide/show datasets container depending on aspect ratio.
        // Must ensure enough space is left on the right side.
        if (datasetsContainer != null) {
            datasetsContainer.setVisible(!((float) width / (float) height < 1.7));
        }
        super.resize(width, height);
    }
}
