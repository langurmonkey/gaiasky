/*
 * Copyright (c) 2023 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.desktop;

import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics.DisplayMode;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration.GLEmulation;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Files;
import com.badlogic.gdx.graphics.glutils.HdpiMode;
import com.badlogic.gdx.utils.Array;
import com.beust.jcommander.JCommander;
import com.beust.jcommander.Parameter;
import com.install4j.api.launcher.StartupNotification;
import gaiasky.ErrorDialog;
import gaiasky.GaiaSky;
import gaiasky.data.util.GlobalResources;
import gaiasky.event.EventManager;
import gaiasky.gui.main.ConsoleLogger;
import gaiasky.gui.main.KeyBindings;
import gaiasky.render.ScreenModeCmd;
import gaiasky.util.*;
import gaiasky.util.Logger.Log;
import gaiasky.util.Logger.LoggerLevel;
import gaiasky.util.Settings.ElevationType;
import gaiasky.util.camera.rec.Camcorder;
import gaiasky.util.urlprotocol.URLProtocolHandler;
import gaiasky.util.i18n.I18n;
import gaiasky.vr.openxr.XrDriver;
import net.jafama.FastMath;
import org.lwjgl.system.Configuration;
import org.yaml.snakeyaml.Yaml;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * Main entry point for Gaia Sky. This class takes care of initializing the settings and logging system, parsing
 * the CLI arguments, setting up the GDX configuration and starting the application.
 */
public class GaiaSkyDesktop {
    private static final Log logger = Logger.getLogger(GaiaSkyDesktop.class);
    /**
     * Minimum Java version required to run Gaia Sky.
     * Remember to keep this in sync with attribute <code>minJavaVersion</code> in <code>core/build.gradle</code>.
     **/
    private static final int MIN_JAVA_VERSION = 21;
    
    /**
     * Highest OpenGL version Gaia Sky itself makes use of (compute shaders, tessellation).
     **/
    private static final int[] MAX_OPENGL = {4, 3};
    /**
     * Highest OpenGL version macOS supports. GLFW creates its context through NSOpenGL there, so asking
     * for more prevents the app from starting, regardless of the driver or translation layer in use.
     **/
    private static final int[] MACOS_OPENGL = {4, 1};
    /**
     * Minimum required OpenGL major version for Gaia Sky to run. Used in safe mode.
     **/
    private static final int SAFE_OPENGL_MAJOR = 3;
    /**
     * Minimum required OpenGL minor version for Gaia Sky to run. Used in safe mode.
     **/
    private static final int SAFE_OPENGL_MINOR = 3;
    /**
     * OpenGL version string in safe mode.
     **/
    private static final String SAFE_OPENGL = SAFE_OPENGL_MAJOR + "." + SAFE_OPENGL_MINOR;
    /**
     * OpenGL versions Gaia Sky knows how to run on, in descending order of preference.
     **/
    private static final int[][] OPENGL_LADDER = {{4, 6}, {4, 5}, {4, 3}, {4, 1}, {SAFE_OPENGL_MAJOR, SAFE_OPENGL_MINOR}};

    /**
     * Minimum GLSL major version. Used in safe mode.
     **/
    private static final int SAFE_GLSL_MAJOR = 3;
    /**
     * Minimum GLSL minor version. Used in safe mode.
     **/
    private static final int SAFE_GLSL_MINOR = 3;
    /**
     * GLSL version string in safe mode.
     **/
    private static final String SAFE_GLSL = SAFE_GLSL_MAJOR + "." + SAFE_GLSL_MINOR;

    /**
     * CLI arguments.
     **/
    private static CLIArgs cliArgs;
    /**
     * Settings object.
     */
    private Settings settings;
    /**
     * UTF-8 output stream printer.
     **/
    private static PrintStream out;
    /**
     * The Gaia Sky application instance.
     **/
    private GaiaSky gs;

    public GaiaSkyDesktop() {
        super();
    }

    /**
     * Formats the regular usage so that it removes the left padding characters.
     * This is necessary so that <code>help2man</code> recognizes the OPTIONS block.
     *
     * @param jc The JCommander object.
     */
    private static void printUsage(JCommander jc) {
        jc.usage();
    }

    /**
     * Main method.
     *
     * @param args CLI arguments (see {@link CLIArgs}).
     */
    public static void main(String[] args) {
        // Set main thread name.
        Thread.currentThread().setName(Constants.MAIN_THREAD_NAME);

        out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        cliArgs = new CLIArgs();
        JCommander jc = JCommander.newBuilder().addObject(cliArgs).build();
        jc.setProgramName("gaiasky");
        try {
            jc.parse(args);

            if (cliArgs.help) {
                printUsage(jc);
                return;
            }
        } catch (Exception e) {
            out.print("gaiasky: bad program arguments\n\n");
            printUsage(jc);
            return;
        }

        int statusCode = 0;
        try {
            // Check java version.
            javaVersionCheck();

            // macOS specifics.
            if (SysUtils.isMac()) {
                // GLFW async runs the event loop off the main thread, which AppKit reserves for
                // itself. Must be set before GLFW is initialised; it does not depend on the config.
                Configuration.GLFW_LIBRARY_NAME.set("glfw_async");
            }

            // Single-instance handling. If a Gaia Sky instance is already
            // running and a dataset URL was passed, forward it and exit.
            if (URLProtocolHandler.isDatasetUrl(cliArgs.parameter)) {
                if (SingleInstanceManager.forwardToRunningInstance(cliArgs.parameter)) {
                    out.println("gaiasky: dataset URL forwarded to running instance, exiting");
                    return;
                }
            }

            // Experimental features.
            experimentalCheck();

            GaiaSkyDesktop gsd = new GaiaSkyDesktop();

            // Set properties file from arguments to VM params if needed.
            if (cliArgs.propertiesFile != null && !cliArgs.propertiesFile.isEmpty()) {
                System.setProperty("properties.file", cliArgs.propertiesFile);
            }

            // Set assets location to VM params if needed.
            if (cliArgs.assetsLocation != null && !cliArgs.assetsLocation.isEmpty()) {
                System.setProperty("assets.location", cliArgs.assetsLocation);
            }

            if (cliArgs.vr) {
                Settings.APPLICATION_NAME += " VR";
            }

            Gdx.files = new Lwjgl3Files();

            // Init Gaia Sky directories.
            SysUtils.mkdirs();

            // Init constants.
            // Init properties file.
            String props = System.getProperty("properties.file");
            if (props == null || props.isEmpty()) {
                initConfigFile(cliArgs.vr);
            }

            // Init global configuration.
            var settingsManager = new SettingsManager();
            gsd.settings = settingsManager.loadSettings(cliArgs.vr);

            // Safe mode active if specified in CLI arg, or in config.
            if (cliArgs.safeMode && !gsd.settings.program.safeMode) {
                gsd.settings.program.safeMode = true;
                gsd.settings.program.safeModeFlag = true;
            }

            // Force deactivation of safe graphics mode.
            if (cliArgs.noSafeMode) {
                gsd.settings.program.safeMode = false;
            }

            // Respond to custom URL protocol `gaiasky://` on macOS. This needs the
            // configuration, and must happen before the window is created.
            if (SysUtils.isMac() && gsd.settings.program.macos.urlProtocol) {
                initMacosUrlProtocol();
            }

            // Initialize I18n.
            I18n.initialize(gsd.settings,
                            Gdx.files.absolute(Settings.ASSETS_LOC + File.separator + "i18n/gsbundle"),
                            Gdx.files.absolute(Settings.ASSETS_LOC + File.separator + "i18n/objects"));

            // -v or --version
            if (cliArgs.version) {
                out.println(gsd.settings.getShortApplicationName());
                if (cliArgs.asciiArt) {
                    BufferedReader ascii = new BufferedReader(new InputStreamReader(Gdx.files.internal("icon/gsascii.txt").read()));
                    out.println();
                    String line;
                    while ((line = ascii.readLine()) != null) {
                        out.println(line);
                    }
                }
                out.println();
                out.println(I18n.msg("gui.help.license"));
                out.println(I18n.msg("gui.help.writtenby", Settings.AUTHOR_NAME, Settings.AUTHOR_EMAIL));
                out.println();
                out.println(I18n.msg("gui.help.homepage") + "\t<" + Settings.HOMEPAGE + ">");
                out.println(I18n.msg("gui.help.docs") + "\t<" + Settings.DOCUMENTATION + ">");
                out.println(I18n.msg("gui.help.repo") + "\t<" + Settings.REPOSITORY + ">");
                out.println();
                out.println(I18n.msg("gui.help.javaversion") + " " + System.getProperty("java.vm.version"));
                out.println();
                out.println("ZAH/DLR/BWT/DPAC");
                return;
            }

            // Set log level
            Logger.level = cliArgs.debug ? LoggerLevel.DEBUG : LoggerLevel.INFO;
            // Create logger
            ConsoleLogger consoleLogger = new ConsoleLogger();

            // Slave manager.
            SlaveManager.initialize(gsd.settings);

            // Full screen command.
            ScreenModeCmd.initialize();

            // Init cam recorder.
            Camcorder.initialize();

            // Key mappings.
            KeyBindings.initialize();

            consoleLogger.dispose();

            gsd.init();

            // Write session log.
            CrashReporter.writeLastSessionLog(logger);
        } catch (Exception e) {
            CrashReporter.reportCrash(e, logger);
            statusCode = 1;
        }

        // Shutdown JVM gracefully.
        System.exit(statusCode);
    }

    private static void checkLogger(ConsoleLogger consoleLogger) {
        EventManager.instance.clearAllSubscriptions();
        consoleLogger.subscribe();
    }

    /**
     * Initialises the configuration file. Tries to load first the file in
     * <code>$GS_CONFIG_DIR/config.yaml</code>. Checks the
     * <code>version</code> key and compares it with the version in
     * the default configuration file of this release
     * to determine whether the config file must be overwritten.
     *
     * @throws IOException If the file fails to be written successfully.
     */
    private static void initConfigFile(boolean vr) throws IOException {
        // Use user folder
        Path userFolderConfFile = SysUtils.getConfigDir().resolve(SettingsManager.getConfigFileName(vr));

        // Internal config
        Path confFolder = Settings.assetsPath("conf");
        Path internalFolderConfFile = confFolder.resolve(SettingsManager.getConfigFileName(vr));

        boolean overwrite = false;
        boolean userConfExists = Files.exists(userFolderConfFile);
        if (userConfExists) {
            Yaml yaml = new Yaml();
            Map<String, Object> userProps = yaml.load(Files.newInputStream(userFolderConfFile));
            int internalVersion = 0;
            if (Files.exists(internalFolderConfFile)) {
                Map<String, Object> internalProps = yaml.load(Files.newInputStream(internalFolderConfFile));
                internalVersion = (Integer) internalProps.get("configVersion");
            }

            // Check latest version.
            if (userProps == null) {
                out.println("Your current configuration file is corrupted! Overwriting...");
                userConfExists = false;
                overwrite = true;
            } else if (!userProps.containsKey("configVersion")) {
                out.println("Configuration file version not found, overwriting with new version (" + internalVersion + ")");
                overwrite = true;
            } else if ((Integer) userProps.get("configVersion") < internalVersion) {
                out.println("Configuration file version mismatch, overwriting with new version: found " + userProps.get("version") + ", required " + internalVersion);
                overwrite = true;
            }
        } else {
            // No user configuration exists, try to morph the old configuration into the new one.
            try {
                Path propertiesFile = SysUtils.getConfigDir().resolve(vr ? "global.vr.properties" : "global.properties");
                if (Files.exists(propertiesFile)) {
                    out.println("Old configuration file detected!");
                    out.println("    -> Converting " + propertiesFile + " to " + userFolderConfFile);
                    SettingsMorph.morphSettings(propertiesFile, userFolderConfFile);
                    // Move old properties file so that they are not converted on the next run.
                    Files.move(propertiesFile, SysUtils.getConfigDir().resolve(vr ? "global.vr.properties.old" : "global.properties.old"));
                    userConfExists = true;
                }
            } catch (Exception e) {
                // Failed!
            }
        }

        if (overwrite || !userConfExists) {
            // Copy file
            if (Files.exists(confFolder) && Files.isDirectory(confFolder)) {
                // Back up user configuration, if it exists and contains data.
                if (Files.exists(userFolderConfFile) && userFolderConfFile.toFile().length() > 0) {
                    Path backup = userFolderConfFile.getParent().resolve(
                            userFolderConfFile.getFileName() + "." + LocalDateTime.now().toString().replaceAll("[^a-zA-Z0-9_.\\-]", "_"));
                    GlobalResources.copyFile(userFolderConfFile, backup, true);
                }
                // Overwrite user configuration with internal configuration.
                GlobalResources.copyFile(internalFolderConfFile, userFolderConfFile, overwrite);
            } else {
                logger.warn("Configuration folder does not exist: " + confFolder);
            }
        }
        String props = userFolderConfFile.toAbsolutePath().toString();
        System.setProperty("properties.file", props);
    }

    /**
     * Registers the `gaiasky://` URL protocol handler on macOS, through install4j's
     * {@link StartupNotification}. AWT takes over NSApplication, so window controls stop working.
     */
    private static void initMacosUrlProtocol() {
        try {
            StartupNotification.registerStartupListener(argument -> {
                if (URLProtocolHandler.isDatasetUrl(argument)) {
                    if (!SingleInstanceManager.forwardToRunningInstance(argument)) {
                        URLProtocolHandler.setPendingUrl(argument);
                    }
                }
            });
        } catch (Throwable ignored) {
            // Not running under an install4j launcher (dev runs, etc.).
        }
    }

    /**
     * Checks for incompatibilities between the java version and the OS. Prints the necessary warnings for known issues.
     */
    private static void javaVersionCheck() {
        double jv = SysUtils.getJavaVersion();

        if (jv < MIN_JAVA_VERSION) {
            out.println("========================== ERROR ==============================");
            out.println("You are using Java " + jv + ", which is unsupported by Gaia Sky");
            out.println("             Please, use at least Java " + MIN_JAVA_VERSION);
            out.println("===============================================================");
        }
    }

    /**
     * Checks for experimental features and issues warnings
     */
    private static void experimentalCheck() {
        if (cliArgs.externalView) {
            out.println("============================ WARNING ================================");
            out.println("The -e/--externalview feature is experimental and may cause problems!");
            out.println("=====================================================================");
            out.println();
        }
    }

    private static boolean needsX11Workaround() {
        String sessionType = System.getenv("XDG_SESSION_TYPE");
        String waylandDisplay = System.getenv("WAYLAND_DISPLAY");
        boolean wayland = "wayland".equalsIgnoreCase(sessionType)
                || (waylandDisplay != null && !waylandDisplay.isEmpty());
        if (!wayland) {
            return false;
        }
        return "nvidia".equalsIgnoreCase(System.getenv("__GLX_VENDOR_LIBRARY_NAME"))
                || Files.exists(Path.of("/proc/driver/nvidia/version"));
    }

    private void init() {
        if (SysUtils.isLinux() && needsX11Workaround()) {
            org.lwjgl.glfw.GLFW.glfwInitHint(
                    org.lwjgl.glfw.GLFW.GLFW_PLATFORM,
                    org.lwjgl.glfw.GLFW.GLFW_PLATFORM_X11
            );
        }
        launchMainApp();
    }

    public void launchMainApp() {
        ConsoleLogger consoleLogger = new ConsoleLogger();
        Lwjgl3ApplicationConfiguration cfg = new Lwjgl3ApplicationConfiguration();
        cfg.setTitle(Settings.APPLICATION_NAME);
        cfg.setPauseWhenMinimized(false);
        cfg.disableAudio(true);
        if (!cliArgs.vr) {
            // We also default to full screen in small displays (around 720p, or a bit larger).
            // To that effect, we check the length of the diagonal:
            // 1280x720  -> 1468.6
            // 1280x800  -> 1509.5
            // 1600x900  -> 1835.7
            // 1920x1080 -> 2202.9
            // 2560x1440 -> 2937.2
            // 3840x2160 -> 4405.8
            int[] resolution = SysUtils.getDisplayResolution();
            if (resolution != null && resolution.length == 2 && resolution[0] > 0 && resolution[1] > 0) {
                double screenDiagonalPixels = FastMath.sqrt(Math.pow(resolution[0], 2) + FastMath.pow(resolution[1], 2));
                if (screenDiagonalPixels < 1600) {
                    // Set full screen.
                    settings.graphics.fullScreen.active = true;
                    settings.graphics.fullScreen.resolution[0] = resolution[0];
                    settings.graphics.fullScreen.resolution[1] = resolution[1];
                }
            }

            if (settings.graphics.fullScreen.active) {
                int[] fullScreenResolution = settings.graphics.fullScreen.resolution;
                // Full screen mode.
                DisplayMode[] modes = Lwjgl3ApplicationConfiguration.getDisplayModes();
                if (cliArgs.debug) {
                    logger.debug("Full screen resolution in config file: " + fullScreenResolution[0] + "x" + fullScreenResolution[1]);
                    logger.debug("Supported full screen modes:");
                    int modeIndex = 1;
                    for (DisplayMode displayMode : modes) {
                        logger.debug("  " + modeIndex++ + ". " + displayMode.toString());
                    }
                }
                DisplayMode myMode = null;

                // Find out modes with the same resolution.
                Array<DisplayMode> fittingModes = new Array<>();
                for (DisplayMode mode : modes) {
                    if (mode.height == fullScreenResolution[1] && mode.width == fullScreenResolution[0]) {
                        fittingModes.add(mode);
                    }
                }
                if (fittingModes.size == 1) {
                    // Only one available, use it.
                    myMode = fittingModes.get(0);
                } else if (fittingModes.size > 1) {
                    // Check if the bit depth and refresh rate are set.
                    for (DisplayMode fittingMode : fittingModes) {
                        if (myMode == null) {
                            myMode = fittingMode;
                        } else {
                            if (settings.graphics.fullScreen.bitDepth > 0
                                    && fittingMode.bitsPerPixel == settings.graphics.fullScreen.bitDepth
                                    && settings.graphics.fullScreen.refreshRate > 0
                                    && fittingMode.refreshRate == settings.graphics.fullScreen.refreshRate) {
                                myMode = fittingMode;
                                break;
                            } else {
                                if (fittingMode.refreshRate > myMode.refreshRate) {
                                    myMode = fittingMode;
                                }
                            }
                        }
                    }
                }

                logger.debug("Using full screen mode: " + myMode);

                if (myMode == null) {
                    // Fall back to windowed mode.
                    logger.warn(I18n.msg("error.fullscreen.notfound", fullScreenResolution[0], fullScreenResolution[1]));
                    cfg.setWindowedMode(settings.graphics.getApplicationWidth(), settings.graphics.getApplicationHeight());
                    cfg.setResizable(settings.graphics.resizable);
                } else {
                    cfg.setFullscreenMode(myMode);
                    settings.graphics.fullScreen.resolution[0] = myMode.width;
                    settings.graphics.fullScreen.resolution[1] = myMode.height;
                    settings.graphics.fullScreen.bitDepth = myMode.bitsPerPixel;
                    settings.graphics.fullScreen.refreshRate = myMode.refreshRate;
                }
            } else {
                // Windowed mode. Compute window size.
                configureWindowSize(cfg);
                cfg.setResizable(settings.graphics.resizable);
            }
            cfg.useVsync(settings.graphics.vsync);
        } else {
            // Note that we disable VSync! The VRContext manages vsync with respect to the HMD.
            cfg.useVsync(false);
            // Always windowed, actual render sent to headset.
            configureWindowSize(cfg);
            cfg.setResizable(true);
        }
        // Wayland does not support window icons.
        if (!SysUtils.isWayland()) {
            if (cliArgs.vr) {
                cfg.setWindowIcon(FileType.Internal, "icon/gsvr_round_256.png");
            } else {
                cfg.setWindowIcon(FileType.Internal, "icon/gs_round_256.png");
            }
        }
        // The OpenGL version is chosen in runGaiaSky(), which may try more than one.
        // Disable logical DPI modes (macOS, Windows).
        cfg.setHdpiMode(cliArgs.hdpiMode);
        // Headless mode.
        cfg.setInitialVisible(!cliArgs.headless);
        // OpenGL debug.
        if (cliArgs.debugGpu) {
            cfg.enableGLDebugOutput(true, System.out);
        }
        // Color, Depth, stencil buffers, MSAA.
        cfg.setBackBufferConfig(8, 8, 8, 8, 24, 8, 0);

        // Launch app.
        try {
            if (settings.program.safeMode) {
                setSafeMode();
            }
            consoleLogger.unsubscribe();

            runGaiaSky(cfg);
        } catch (Exception e) {
            checkLogger(consoleLogger);
            logger.error(e);
            if (gs != null) {
                gs.setCrashed(true);
                try {
                    gs.dispose();
                } catch (Exception e1) {
                    logger.error(I18n.msg("error.dispose"), e1);
                }
            }
            showDialogOGL(e, I18n.msg("error.crash.title"));
        }
    }

    private void configureWindowSize(Lwjgl3ApplicationConfiguration cfg) {
        configureWindowSize(cfg, 1f, 1f);
    }

    private void configureWindowSize(Lwjgl3ApplicationConfiguration cfg,
                                     float widthFactor,
                                     float heightFactor) {
        int w = settings.graphics.getApplicationWidth();
        int h = settings.graphics.getApplicationHeight();
        int[] displayResolution = SysUtils.getDisplayResolution();
        if (w <= 0 || h <= 0) {
            // Default values.
            w = Constants.DEFAULT_RESOLUTION_WIDTH;
            h = Constants.DEFAULT_RESOLUTION_HEIGHT;
            if (displayResolution != null && displayResolution.length == 2 && displayResolution[0] > 0 && displayResolution[1] > 0) {
                // Use retrieved resolution.
                w = (int) FastMath.max(w, displayResolution[0] * 0.85f);
                h = (int) FastMath.max(h, displayResolution[1] * 0.85f);
            } else {
                // Default.
                logger.warn(I18n.msg("error.screensize.default", w, h));
            }
            settings.graphics.resolution[0] = w;
            settings.graphics.resolution[1] = h;
        }

        // Apply factors.
        settings.graphics.resolution[0] = (int) (settings.graphics.resolution[0] * widthFactor);
        settings.graphics.resolution[1] = (int) (settings.graphics.resolution[1] * heightFactor);
        w = (int) (w * widthFactor);
        h = (int) (h * heightFactor);

        // Set to config.
        if (cfg != null) {
            cfg.setWindowedMode(w, h);
        }
    }

    private void runGaiaSky(Lwjgl3ApplicationConfiguration cfg) {
        // The window, and with it the OpenGL context, is created in the Lwjgl3Application constructor.
        // If the driver cannot provide the requested version, that constructor throws, so we try the
        // next candidate in the list.
        Array<int[]> candidates = getOpenGlCandidates();
        for (int i = 0; i < candidates.size; i++) {
            int[] version = candidates.get(i);
            String versionString = version[0] + "." + version[1];
            cfg.setOpenGLEmulation(GLEmulation.GL30, version[0], version[1]);
            logger.debug(I18n.msg("startup.opengl.request", versionString));
            try {
                gs = new GaiaSky(cliArgs, settings);
                new Lwjgl3Application(gs, cfg);
                // The application loop returns when the window is closed, so we are done.
                return;
            } catch (RuntimeException e) {
                if (!isContextCreationFailure(e) || i == candidates.size - 1) {
                    throw e;
                }
                int[] next = candidates.get(i + 1);
                logger.warn(I18n.msg("startup.opengl.fallback", versionString, next[0] + "." + next[1]));
            }
        }
    }

    /**
     * Builds the list of OpenGL versions to try, in order of preference. The actual capabilities of the
     * resulting context are queried later on (see {@link SysUtils#isComputeShaderSupported()}), so
     * features that need a higher version than the one requested are enabled only when they are really
     * available.
     *
     * @return The OpenGL versions to try, as <code>{major, minor}</code> pairs.
     */
    private Array<int[]> getOpenGlCandidates() {
        Array<int[]> candidates = new Array<>();

        // A version forced in the command line wins over everything else.
        int[] forced = parseOpenGlVersion(cliArgs.openglVersion);
        if (forced != null) {
            candidates.add(forced);
            return candidates;
        }
        if (cliArgs.vr) {
            addXrCandidates(candidates);
        } else if (settings.program.safeMode) {
            candidates.add(new int[]{SAFE_OPENGL_MAJOR, SAFE_OPENGL_MINOR});
        } else if (SysUtils.isMac()) {
            candidates.add(MACOS_OPENGL);
        } else {
            // Windows and Linux: walk the ladder down to the oldest version we support.
            addLadderCandidates(candidates, new int[]{SAFE_OPENGL_MAJOR, SAFE_OPENGL_MINOR}, MAX_OPENGL);
        }
        return candidates;
    }

    /**
     * Adds the entries of {@link #OPENGL_LADDER} that fall inside the given range, highest first.
     *
     * @param candidates The list to add the candidates to.
     * @param min        The lowest version to consider, inclusive.
     * @param max        The highest version to consider, inclusive.
     */
    private static void addLadderCandidates(Array<int[]> candidates,
                                            int[] min,
                                            int[] max) {
        for (int[] version : OPENGL_LADDER) {
            if (compareVersions(version, min) >= 0 && compareVersions(version, max) <= 0) {
                candidates.add(version);
            }
        }
    }

    /**
     * Builds the OpenGL versions to try in VR mode. The OpenXR runtime reports
     * the minimum and maximum OpenGL versions it supports. So the ladder is clipped to that range
     * instead of assuming a fixed version.
     *
     * @param candidates The list to add the candidates to.
     */
    private void addXrCandidates(Array<int[]> candidates) {
        int[] range;
        try {
            range = XrDriver.queryOpenGlVersionRange();
        } catch (Throwable t) {
            // The OpenXR loader itself may be missing or broken. createVR() reports that properly later,
            // so here we just fall back to a version every supported GPU can provide.
            range = null;
        }
        if (range == null) {
            // No runtime, no headset, or no OpenGL support: let the normal OpenXR startup fail later with
            // its own message, and request a version that any GPU we support can provide.
            logger.warn(I18n.msg("startup.opengl.xr.unavailable"));
            addLadderCandidates(candidates, new int[]{SAFE_OPENGL_MAJOR, SAFE_OPENGL_MINOR}, MAX_OPENGL);
            return;
        }

        int[] min = {range[0], range[1]};
        int[] max = {range[2], range[3]};
        // Be defensive, some runtimes report an empty or inverted range.
        if (compareVersions(max, min) < 0) {
            max = min;
        }
        logger.debug(I18n.msg("startup.opengl.xr.range", min[0] + "." + min[1], max[0] + "." + max[1]));

        addLadderCandidates(candidates, min, max);
        if (candidates.isEmpty()) {
            // Nothing we know of falls inside the range, so ask for its minimum. Anything below makes the
            // runtime reject the session, and anything above is not guaranteed to exist.
            candidates.add(min);
        }
    }

    /**
     * Compares two <code>{major, minor}</code> OpenGL versions.
     *
     * @param a The first version.
     * @param b The second version.
     *
     * @return A negative number if <code>a</code> is lower than <code>b</code>, a positive number if it is
     * higher, and 0 if they are equal.
     */
    private static int compareVersions(int[] a,
                                       int[] b) {
        if (a[0] != b[0]) {
            return Integer.compare(a[0], b[0]);
        }
        return Integer.compare(a[1], b[1]);
    }

    /**
     * Parses an OpenGL version in the <code>major.minor</code> form.
     *
     * @param version The version string, or null.
     *
     * @return The version as a <code>{major, minor}</code> pair, or null if the string is null or invalid.
     */
    private static int[] parseOpenGlVersion(String version) {
        if (version == null || version.isBlank()) {
            return null;
        }
        String[] parts = version.trim().split("\\.");
        if (parts.length != 2) {
            logger.warn(I18n.msg("startup.opengl.invalid", version));
            return null;
        }
        try {
            return new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
        } catch (NumberFormatException e) {
            logger.warn(I18n.msg("startup.opengl.invalid", version));
            return null;
        }
    }

    /**
     * Returns whether the given exception was caused by the creation of the GLFW window (and therefore
     * of the OpenGL context) failing, which is what happens when the driver does not provide the
     * requested OpenGL version.
     *
     * @param t The exception.
     *
     * @return True if the window creation failed.
     */
    private static boolean isContextCreationFailure(Throwable t) {
        for (Throwable cause = t; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message != null && message.contains("Couldn't create window")) {
                return true;
            }
        }
        return false;
    }

    private void setSafeMode() {
        logger.info(I18n.msg("startup.safe.enable", SAFE_OPENGL, SAFE_GLSL));
        settings.scene.renderer.elevation.type = ElevationType.NONE;
        settings.program.safeMode = true;
    }

    private void showDialogOGL(Exception ex,
                               String title) {
        Lwjgl3ApplicationConfiguration cfg = new Lwjgl3ApplicationConfiguration();
        cfg.setHdpiMode(HdpiMode.Pixels);
        cfg.useVsync(true);
        configureWindowSize(cfg, 0.8f, 0.9f);
        cfg.setResizable(true);
        cfg.setTitle(title);

        new Lwjgl3Application(new ErrorDialog(ex), cfg);
    }


    /**
     * Program CLI arguments.
     */
    public static class CLIArgs {
        @Parameter(description="dataset", help = true)
        public String parameter;

        @Parameter(names = {"-h", "--help"}, description = "Show program options and usage information.", help = true, order = 0)
        public boolean help;

        @Parameter(names = {"-v", "--version"}, description = "List Gaia Sky version and relevant information.", order = 1)
        public boolean version;

        @Parameter(names = {"-i", "--ascii-art"}, description = "Add nice ascii art to --version information.", order = 1)
        public boolean asciiArt;

        @Parameter(names = {"-s", "--skip-welcome"}, description = "Skip the welcome screen if possible (base-data package must be present).", order = 2)
        public boolean skipWelcome;

        @Parameter(names = {"-p", "--properties"}, description = "Specify the location of the properties file.", order = 4)
        public String propertiesFile;

        @Parameter(names = {"-a",
                "--assets"}, description = "Specify the location of the assets folder. If not present, the default assets location (in the installation folder) is used.", order = 5)
        public String assetsLocation;

        @Parameter(names = {"-vr",
                "--openxr"}, description = "Launch in Virtual Reality mode. Gaia Sky will attempt to create a VR context through OpenXR. Make sure your OpenXR runtime is running.", order = 6)
        public boolean vr;

        @Parameter(names = {"-e", "--externalview"}, description = "Create a window with a view of the scene and no UI.", order = 7)
        public boolean externalView;

        @Parameter(names = {"-n",
                "--no-script"}, description = "Do not start the scripting server. Useful to run more than one Gaia Sky instance at once in the same machine.", order = 8)
        public boolean noScriptingServer;

        @Parameter(names = {"-d", "--debug"}, description = "Launch in debug mode. Prints out debug information from Gaia Sky to the logs.", order = 9)
        public boolean debug;

        @Parameter(names = {"-g",
                "--debug-gpu"}, description = "Activate OpenGL debug mode. Prints out debug information from OpenGL to the standard output.", order = 10)
        public boolean debugGpu;

        @Parameter(names = {
                "--debug-input"}, description = "Activate input debug mode. Prints out debug information for all input events (keyboard/mouse/controllers).", order = 10)
        public boolean debugInput;

        @Parameter(names = {"-l", "--headless"}, description = "Use headless (windowless) mode, for servers.", order = 11)
        public boolean headless;

        @Parameter(names = {
                "--safe-mode"}, description = "Activate safe graphics mode. This forces the creation of an OpenGL 3.3 context, and disables float buffers and tessellation.", order = 12)
        public boolean safeMode;

        @Parameter(names = {
                "--no-safe-mode"}, description = "Force deactivation of safe graphics mode. Warning: this bypasses internal checks and may break things! Useful to get rid of safe graphics mode in the settings.", order = 13)
        public boolean noSafeMode;

        @Parameter(names = {
                "--opengl-version"}, description = "Force the OpenGL version to request, in the 'major.minor' form (e.g. '4.1'). By default, Gaia Sky prefers OpenGL 4.3 on Windows and Linux, falls back to 4.1 if it is not available, and requests 4.1 on macOS. Use this to pin a specific version when the driver misreports its capabilities.", order = 15)
        public String openglVersion;

        @Parameter(names = {"--hdpi-mode"}, description =
                "The HDPI mode to use. Defines how HiDPI monitors are handled. Operating systems may have a per-monitor HiDPI scale setting. The operating system " +
                        "may report window width/height and mouse coordinates in a logical coordinate system at a lower resolution than the actual " +
                        "physical resolution. This setting allows you to specify whether you want to work in logical or raw pixel units.", order = 14)
        public HdpiMode hdpiMode = HdpiMode.Pixels;
    }
}
