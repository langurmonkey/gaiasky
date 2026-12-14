/*
 * Copyright (c) 2023 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.vr.openxr;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.GLFrameBuffer;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import gaiasky.GaiaSky;
import gaiasky.util.Logger;
import gaiasky.util.Logger.Log;
import gaiasky.util.i18n.I18n;
import gaiasky.vr.openxr.input.XrControllerDevice;
import gaiasky.vr.openxr.input.XrInputListener;
import gaiasky.vr.openxr.input.actions.Action;
import gaiasky.vr.openxr.input.actionsets.GaiaSkyActionSet;
import org.lwjgl.PointerBuffer;
import org.lwjgl.opengl.GL31;
import org.lwjgl.openxr.*;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.Struct;
import oshi.util.tuples.Pair;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.openxr.EXTDebugUtils.*;
import static org.lwjgl.openxr.KHROpenGLEnable.*;
import static org.lwjgl.openxr.XR10.*;
import static org.lwjgl.system.MemoryStack.*;
import static org.lwjgl.system.MemoryUtil.*;

/**
 * Handles initialization and lifecycle of OpenXR. Only active when Gaia Sky is run in VR mode.
 */
public class XrDriver implements Disposable {
    private static final Log logger = Logger.getLogger(XrDriver.class);

    public long systemId;
    public boolean missingXrDebug;
    public String runtimeName, runtimeVersionString;
    public String hmdName, systemString;
    public long runtimeVersion;
    public XrInstance xrInstance;
    public XrSession xrSession;
    public XrDebugUtilsMessengerEXT xrDebugMessenger;
    // The real world space in which the program runs.
    public XrSpace xrAppSpace;
    private long glColorFormat;
    // Each view represents an eye in the headset with views[0] being left and views[1] being right.
    public XrView.Buffer views;

    // Contains the VR controllers, left (0) and right (1).
    private Array<XrControllerDevice> devices;
    private GaiaSkyActionSet actions;

    private final Array<XrInputListener> listeners;
    // One swap-chain per view.
    public SwapChain[] swapChains;
    private int leftEyeSwapchainIndex = -1;
    public XrViewConfigurationView.Buffer viewConfigs;
    public final int viewConfigType = XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;
    private FrameBuffer[] viewFrameBuffers;

    // The guy that renders to OpenXR currently.
    private final AtomicReference<XrRenderer> currentRenderer;

    //Runtime
    XrEventDataBuffer eventDataBuffer;
    int sessionState;
    boolean sessionRunning, disposing;
    public long currentFrameTime;

    public static class SwapChain {
        public XrSwapchain handle;
        public int width;
        public int height;
        public XrSwapchainImageOpenGLKHR.Buffer images;
    }

    public XrDriver() {
        listeners = new Array<>();
        currentRenderer = new AtomicReference<>();
    }

    /**
     * Creates the OpenXR instance object.
     * First method to call in the OpenXR initialization sequence.
     */
    public void createOpenXRInstance() {
        try (MemoryStack stack = stackPush()) {
            IntBuffer pi = stack.mallocInt(1);

            boolean hasCoreValidationLayer = false;
            check(xrEnumerateApiLayerProperties(pi, null));
            int numLayers = pi.get(0);

            XrApiLayerProperties.Buffer pLayers = XrHelper.prepareApiLayerProperties(stack, numLayers);
            check(xrEnumerateApiLayerProperties(pi, pLayers));
            for (int index = 0; index < numLayers; index++) {
                XrApiLayerProperties layer = pLayers.get(index);

                String layerName = layer.layerNameString();
                logger.info(I18n.msg("vr.init.layer", layerName));
                if (layerName.equals("XR_APILAYER_LUNARG_core_validation")) {
                    hasCoreValidationLayer = true;
                }
            }
            logger.info(I18n.msg("vr.init.layers", numLayers));

            check(xrEnumerateInstanceExtensionProperties((ByteBuffer) null, pi, null));
            int numExtensions = pi.get(0);

            XrExtensionProperties.Buffer properties = XrHelper.prepareExtensionProperties(stack, numExtensions);

            check(xrEnumerateInstanceExtensionProperties((ByteBuffer) null, pi, properties));

            PointerBuffer wantedExtensions = stack.mallocPointer(2);

            boolean missingOpenGL = true;
            missingXrDebug = true;
            for (int i = 0; i < numExtensions; i++) {
                XrExtensionProperties prop = properties.get(i);

                String extensionName = prop.extensionNameString();
                logger.info(I18n.msg("vr.init.extension", extensionName));
                if (extensionName.equals(XR_KHR_OPENGL_ENABLE_EXTENSION_NAME)) {
                    missingOpenGL = false;
                    wantedExtensions.put(prop.extensionName());
                }
                if (extensionName.equals(XR_EXT_DEBUG_UTILS_EXTENSION_NAME)) {
                    missingXrDebug = false;
                    wantedExtensions.put(prop.extensionName());
                }
            }
            wantedExtensions.flip();
            logger.info(I18n.msg("vr.init.extensions", numExtensions));

            if (missingOpenGL) {
                throw new IllegalStateException("OpenXR runtime does not provide required extension: " + XR_KHR_OPENGL_ENABLE_EXTENSION_NAME);
            }

            PointerBuffer wantedLayers;
            if (hasCoreValidationLayer) {
                wantedLayers = stack.callocPointer(1);
                wantedLayers.put(0, stack.UTF8("XR_APILAYER_LUNARG_core_validation"));
                logger.info(I18n.msg("vr.enable.validation"));
            } else {
                wantedLayers = null;
            }

            XrInstanceCreateInfo createInfo = XrInstanceCreateInfo.malloc(stack)
                    .type$Default()
                    .next(NULL)
                    .createFlags(0)
                    .applicationInfo(XrApplicationInfo.calloc(stack)
                                             .applicationName(stack.UTF8(GaiaSky.settings().getApplicationName(false)))
                                             .apiVersion(XR_API_VERSION_1_0))
                    .enabledApiLayerNames(wantedLayers)
                    .enabledExtensionNames(wantedExtensions);

            PointerBuffer pp = stack.mallocPointer(1);
            check(xrCreateInstance(createInfo, pp));
            xrInstance = new XrInstance(pp.get(0), createInfo);
        }
    }

    /**
     * Creates the system with which to later create a session.
     * Second method to call in the OpenXR initialization sequence.
     */
    public void initializeXRSystem() {
        try (MemoryStack stack = stackPush()) {
            //Get headset
            LongBuffer pl = stack.longs(0);

            var properties = XrInstanceProperties.calloc(stack).type$Default();
            check(XR10.xrGetInstanceProperties(xrInstance, properties));
            runtimeName = properties.runtimeNameString();
            runtimeVersion = properties.runtimeVersion();
            runtimeVersionString = XR10.XR_VERSION_MAJOR(runtimeVersion) + "." + XR10.XR_VERSION_MINOR(runtimeVersion) + "." + XR10.XR_VERSION_PATCH(
                    runtimeVersion);

            logger.info(I18n.msg("vr.runtime.name", runtimeName));
            logger.info(I18n.msg("vr.runtime.version", runtimeVersionString));

            check(xrGetSystem(xrInstance, XrSystemGetInfo.malloc(stack)
                    .type$Default()
                    .next(NULL)
                    .formFactor(XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY), pl));

            systemId = pl.get(0);
            if (systemId == 0) {
                throw new IllegalStateException("No compatible headset detected");
            }
            logger.info(I18n.msg("vr.system", systemId));
        }
    }

    public XrGraphicsRequirementsOpenGLKHR getXrGraphicsRequirements(MemoryStack stack) {
        XrGraphicsRequirementsOpenGLKHR graphicsRequirements = XrGraphicsRequirementsOpenGLKHR.malloc(stack)
                .type$Default()
                .next(NULL)
                .minApiVersionSupported(0)
                .maxApiVersionSupported(0);

        check(xrGetOpenGLGraphicsRequirementsKHR(xrInstance, systemId, graphicsRequirements));
        return graphicsRequirements;
    }

    /**
     * Queries the OpenGL version range supported by the active OpenXR runtime, without creating a session
     * or needing an OpenGL context. The OpenXR loader does not require a graphics context to create an
     * instance, so this can be called before the window (and with it the OpenGL context) is created, and
     * the result used to request a context the runtime will actually accept.
     *
     * @return <code>{minMajor, minMinor, maxMajor, maxMinor}</code>, or null if the runtime is not
     * available, does not support OpenGL, or no headset is present.
     */
    public static int[] queryOpenGlVersionRange() {
        try (MemoryStack stack = stackPush()) {
            // XR_KHR_opengl_enable must be enabled at instance creation to be able to ask for the
            // OpenGL requirements, so check that the runtime exposes it first.
            IntBuffer pi = stack.mallocInt(1);
            if (xrEnumerateInstanceExtensionProperties((ByteBuffer) null, pi, null) != XR_SUCCESS) {
                logger.warn(I18n.msg("vr.init.fail"));
                return null;
            }
            int numExtensions = pi.get(0);
            XrExtensionProperties.Buffer properties = XrHelper.prepareExtensionProperties(stack, numExtensions);
            if (xrEnumerateInstanceExtensionProperties((ByteBuffer) null, pi, properties) != XR_SUCCESS) {
                return null;
            }
            boolean hasOpenGl = false;
            for (int i = 0; i < numExtensions; i++) {
                if (XR_KHR_OPENGL_ENABLE_EXTENSION_NAME.equals(properties.get(i).extensionNameString())) {
                    hasOpenGl = true;
                    break;
                }
            }
            if (!hasOpenGl) {
                logger.warn(I18n.msg("vr.init.fail"));
                return null;
            }

            XrInstanceCreateInfo createInfo = XrInstanceCreateInfo.malloc(stack)
                    .type$Default()
                    .next(NULL)
                    .createFlags(0)
                    .applicationInfo(XrApplicationInfo.calloc(stack)
                                             .applicationName(stack.UTF8("Gaia Sky"))
                                             .applicationVersion(0)
                                             .engineName(stack.UTF8("Gaia Sky"))
                                             .engineVersion(0)
                                             .apiVersion(XR_API_VERSION_1_0))
                    .enabledApiLayerNames(null)
                    .enabledExtensionNames(stack.pointers(stack.UTF8(XR_KHR_OPENGL_ENABLE_EXTENSION_NAME)));

            PointerBuffer pp = stack.mallocPointer(1);
            if (xrCreateInstance(createInfo, pp) != XR_SUCCESS) {
                logger.warn(I18n.msg("vr.init.fail"));
                return null;
            }

            XrInstance instance = new XrInstance(pp.get(0), createInfo);
            try {
                LongBuffer pl = stack.longs(0);
                if (xrGetSystem(instance, XrSystemGetInfo.malloc(stack)
                                                 .type$Default()
                                                 .next(NULL)
                                                 .formFactor(XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY), pl) != XR_SUCCESS) {
                    // Typically XR_ERROR_FORM_FACTOR_UNAVAILABLE, no headset connected.
                    logger.debug("OpenXR: no HMD system available while querying the OpenGL version range.");
                    return null;
                }
                long system = pl.get(0);
                if (system == 0) {
                    return null;
                }

                XrGraphicsRequirementsOpenGLKHR requirements = XrGraphicsRequirementsOpenGLKHR.malloc(stack)
                        .type$Default()
                        .next(NULL)
                        .minApiVersionSupported(0)
                        .maxApiVersionSupported(0);
                if (xrGetOpenGLGraphicsRequirementsKHR(instance, system, requirements) != XR_SUCCESS) {
                    logger.debug("OpenXR: the runtime did not report its OpenGL graphics requirements.");
                    return null;
                }

                return new int[]{
                        XR_VERSION_MAJOR(requirements.minApiVersionSupported()),
                        XR_VERSION_MINOR(requirements.minApiVersionSupported()),
                        XR_VERSION_MAJOR(requirements.maxApiVersionSupported()),
                        XR_VERSION_MINOR(requirements.maxApiVersionSupported())
                };
            } finally {
                // The real instance is created later, when Gaia Sky boots. Keep this one short-lived.
                xrDestroyInstance(instance);
            }
        }
    }

    public void checkOpenGL() {
        try (MemoryStack stack = stackPush()) {
            var graphicsRequirements = getXrGraphicsRequirements(stack);
            // Make sure GLFW is initialized.
            if (!glfwInit()) {
                throw new IllegalStateException("GLFW is not initialized!");
            }

            // Check if OpenGL version is supported by OpenXR runtime
            int actualMajorVersion = glGetInteger(GL_MAJOR_VERSION);
            int actualMinorVersion = glGetInteger(GL_MINOR_VERSION);

            int minMajorVersion = XR_VERSION_MAJOR(graphicsRequirements.minApiVersionSupported());
            int minMinorVersion = XR_VERSION_MINOR(graphicsRequirements.minApiVersionSupported());

            int maxMajorVersion = XR_VERSION_MAJOR(graphicsRequirements.maxApiVersionSupported());
            int maxMinorVersion = XR_VERSION_MINOR(graphicsRequirements.maxApiVersionSupported());

            if (minMajorVersion > actualMajorVersion || (minMajorVersion == actualMajorVersion && minMinorVersion > actualMinorVersion)) {
                throw new IllegalStateException("The OpenXR runtime supports only OpenGL " + minMajorVersion + "." + minMinorVersion
                                                        + " and later, but we got OpenGL "
                                                        + actualMajorVersion + "." + actualMinorVersion);
            }

            if (actualMajorVersion > maxMajorVersion || (actualMajorVersion == maxMajorVersion && actualMinorVersion > maxMinorVersion)) {
                throw new IllegalStateException("The OpenXR runtime supports only OpenGL " + maxMajorVersion + "." + maxMinorVersion
                                                        + " and earlier, but we got OpenGL "
                                                        + actualMajorVersion + "." + actualMinorVersion);
            }
        }
    }

    /**
     * Creates the XrSession object.
     * Third method to call in the OpenXR initialization sequence.
     */
    public void initializeOpenXRSession(long windowHandle) {
        try (MemoryStack stack = stackPush()) {
            //Bind the OpenGL context to the OpenXR instance and create the session
            Struct graphicsBinding = XrHelper.createOpenGLBinding(stack, windowHandle);

            XrSessionCreateInfo sessionCreateInfo = XrSessionCreateInfo.calloc(stack)
                    .set(XR10.XR_TYPE_SESSION_CREATE_INFO,
                         graphicsBinding.address(),
                         0,
                         systemId);

            PointerBuffer pp = stack.mallocPointer(1);
            check(xrCreateSession(xrInstance, sessionCreateInfo, pp));

            xrSession = new XrSession(pp.get(0), xrInstance);

            if (!missingXrDebug) {
                XrDebugUtilsMessengerCreateInfoEXT ciDebugUtils = XrDebugUtilsMessengerCreateInfoEXT.calloc(stack)
                        .type$Default()
                        .messageSeverities(XR_DEBUG_UTILS_MESSAGE_SEVERITY_INFO_BIT_EXT
                                                   | XR_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT
                                                   | XR_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT)
                        .messageTypes(
                                XR_DEBUG_UTILS_MESSAGE_TYPE_GENERAL_BIT_EXT
                                        | XR_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT
                                        | XR_DEBUG_UTILS_MESSAGE_TYPE_PERFORMANCE_BIT_EXT
                                        | XR_DEBUG_UTILS_MESSAGE_TYPE_CONFORMANCE_BIT_EXT)
                        .userCallback((messageSeverity, messageTypes, pCallbackData, userData) -> {
                            XrDebugUtilsMessengerCallbackDataEXT callbackData = XrDebugUtilsMessengerCallbackDataEXT.create(pCallbackData);
                            logger.info(I18n.msg("vr.debug.utils", callbackData.messageString()));
                            callbackData.close();
                            return 0;
                        });

                logger.info(I18n.msg("vr.enable.debug"));
                check(xrCreateDebugUtilsMessengerEXT(xrInstance, ciDebugUtils, pp));
                xrDebugMessenger = new XrDebugUtilsMessengerEXT(pp.get(0), xrInstance);
            }
        }
    }

    /**
     * Creates an XrSpace from the previously created session.
     * Fourth method to call in the OpenXR initialization sequence.
     */
    public void createOpenXRReferenceSpace() {
        try (MemoryStack stack = stackPush()) {
            PointerBuffer pp = stack.mallocPointer(1);

            check(xrCreateReferenceSpace(xrSession, XrReferenceSpaceCreateInfo.malloc(stack)
                    .type$Default()
                    .next(NULL)
                    .referenceSpaceType(XR_REFERENCE_SPACE_TYPE_LOCAL)
                    .poseInReferenceSpace(XrPosef.malloc(stack)
                                                  .orientation(XrQuaternionf.malloc(stack)
                                                                       .x(0)
                                                                       .y(0)
                                                                       .z(0)
                                                                       .w(1))
                                                  .position$(XrVector3f.calloc(stack))), pp));

            xrAppSpace = new XrSpace(pp.get(0), xrSession);
        }
    }

    /**
     * Initializes the XR swapchains.
     * Fifth method to call in the OpenXR initialization sequence.
     */
    public void createOpenXRSwapchains() {
        try (MemoryStack stack = stackPush()) {
            XrSystemProperties systemProperties = XrSystemProperties.calloc(stack);
            memPutInt(systemProperties.address(), XR_TYPE_SYSTEM_PROPERTIES);
            check(xrGetSystemProperties(xrInstance, systemId, systemProperties));

            hmdName = memUTF8(memAddress(systemProperties.systemName()));
            systemString = systemProperties.systemNameString();
            logger.info(I18n.msg("vr.name", hmdName));
            logger.info(I18n.msg("vr.vendor", systemProperties.vendorId()));
            logger.info(I18n.msg("vr.system.string", systemString));

            XrSystemTrackingProperties trackingProperties = systemProperties.trackingProperties();
            logger.info(I18n.msg("vr.orientation", trackingProperties.orientationTracking()));
            logger.info(I18n.msg("vr.position", trackingProperties.positionTracking()));

            XrSystemGraphicsProperties graphicsProperties = systemProperties.graphicsProperties();
            logger.info(I18n.msg("vr.width", graphicsProperties.maxSwapchainImageWidth()));
            logger.info(I18n.msg("vr.height", graphicsProperties.maxSwapchainImageHeight()));
            logger.info(I18n.msg("vr.layer", graphicsProperties.maxLayerCount()));

            IntBuffer pi = stack.mallocInt(1);

            check(xrEnumerateViewConfigurationViews(xrInstance, systemId, viewConfigType, pi, null));
            viewConfigs = XrHelper.fill(XrViewConfigurationView.calloc(pi.get(0)), // Don't use malloc() because that would mess up the `next` field
                                        XrViewConfigurationView.TYPE, XR_TYPE_VIEW_CONFIGURATION_VIEW);

            check(xrEnumerateViewConfigurationViews(xrInstance, systemId, viewConfigType, pi, viewConfigs));
            int viewCountNumber = pi.get(0);

            views = XrHelper.fill(XrView.calloc(viewCountNumber), XrView.TYPE, XR_TYPE_VIEW);

            if (viewCountNumber > 0) {
                check(xrEnumerateSwapchainFormats(xrSession, pi, null));
                LongBuffer swapChainFormats = stack.mallocLong(pi.get(0));
                check(xrEnumerateSwapchainFormats(xrSession, pi, swapChainFormats));

                long[] desiredSwapChainFormats = {
                        GL_SRGB8_ALPHA8,
                        GL_RGBA8,
                        GL_RGB10_A2,
                        GL_RGBA16F,
                        GL31.GL_RGBA8_SNORM};

                out:
                for (long glFormatIter : desiredSwapChainFormats) {
                    for (int i = 0; i < swapChainFormats.limit(); i++) {
                        if (glFormatIter == swapChainFormats.get(i)) {
                            glColorFormat = glFormatIter;
                            break out;
                        }
                    }
                }

                if (glColorFormat == 0) {
                    throw new IllegalStateException("No compatible swapchain / framebuffer format available");
                }

                swapChains = new SwapChain[viewCountNumber];
                for (int i = 0; i < viewCountNumber; i++) {
                    XrViewConfigurationView viewConfig = viewConfigs.get(i);

                    SwapChain swapchainWrapper = new SwapChain();

                    XrSwapchainCreateInfo swapchainCreateInfo = XrSwapchainCreateInfo.malloc(stack)
                            .type$Default()
                            .next(NULL)
                            .createFlags(0)
                            .usageFlags(XR_SWAPCHAIN_USAGE_SAMPLED_BIT | XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT)
                            .format(glColorFormat).sampleCount(viewConfig.recommendedSwapchainSampleCount())
                            .width(viewConfig.recommendedImageRectWidth())
                            .height(viewConfig.recommendedImageRectHeight())
                            .faceCount(1)
                            .arraySize(1)
                            .mipCount(1);

                    PointerBuffer pp = stack.mallocPointer(1);
                    check(xrCreateSwapchain(xrSession, swapchainCreateInfo, pp));

                    swapchainWrapper.handle = new XrSwapchain(pp.get(0), xrSession);
                    swapchainWrapper.width = swapchainCreateInfo.width();
                    swapchainWrapper.height = swapchainCreateInfo.height();

                    check(xrEnumerateSwapchainImages(swapchainWrapper.handle, pi, null));
                    int imageCount = pi.get(0);

                    XrSwapchainImageOpenGLKHR.Buffer swapchainImageBuffer = XrHelper.fill(XrSwapchainImageOpenGLKHR.create(imageCount),
                                                                                          XrSwapchainImageOpenGLKHR.TYPE,
                                                                                          XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_KHR);

                    check(xrEnumerateSwapchainImages(swapchainWrapper.handle, pi,
                                                     XrSwapchainImageBaseHeader.create(swapchainImageBuffer.address(),
                                                                                       swapchainImageBuffer.capacity())));
                    swapchainWrapper.images = swapchainImageBuffer;
                    swapChains[i] = swapchainWrapper;
                }
            }
        }
    }

    public void initializeOpenGLFrameBuffers() {
        GLFrameBuffer.FrameBufferBuilder frameBufferBuilder = new GLFrameBuffer.FrameBufferBuilder(getWidth(), getHeight());
        int internalFormat = org.lwjgl.opengl.GL30.GL_RGBA8;
        if (GaiaSky.settings().graphics.useSRGB) {
            internalFormat = org.lwjgl.opengl.GL30.GL_SRGB8_ALPHA8;
        }
        frameBufferBuilder.addColorTextureAttachment(internalFormat, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE);
        frameBufferBuilder.addBasicDepthRenderBuffer();

        // Create actual frame buffers.
        int count = swapChains.length;
        viewFrameBuffers = new FrameBuffer[count];
        for (int view = 0; view < count; view++) {
            viewFrameBuffers[view] = frameBufferBuilder.build();
        }
    }

    public void initializeInput() {
        // Devices.
        XrControllerDevice deviceLeft = new XrControllerDevice(XrControllerDevice.DeviceType.Left);
        XrControllerDevice deviceRight = new XrControllerDevice(XrControllerDevice.DeviceType.Right);
        devices = new Array<>();
        devices.add(deviceLeft, deviceRight);

        // Event buffer.
        eventDataBuffer = XrEventDataBuffer.calloc().type$Default();

        actions = new GaiaSkyActionSet(deviceLeft, deviceRight);
        actions.createHandle(this);

        HashMap<String, List<Pair<Action, String>>> bindingsMap = new HashMap<>();
        actions.getDefaultBindings(bindingsMap);

        try (MemoryStack stack = stackPush()) {
            var devices = bindingsMap.keySet();
            for (var device : devices) {
                var bindings = bindingsMap.get(device);
                XrActionSuggestedBinding.Buffer bindingsBuffer = XrActionSuggestedBinding.calloc(bindings.size(), stack);
                int l = 0;
                for (var binding : bindings) {
                    bindingsBuffer.get(l++).set(
                            binding.getA().getHandle(),
                            getPath(binding.getB()));
                }

                XrInteractionProfileSuggestedBinding suggestedBinding = XrInteractionProfileSuggestedBinding.malloc(stack)
                        .type$Default()
                        .next(NULL)
                        .interactionProfile(getPath(device))
                        .suggestedBindings(bindingsBuffer);
                check(xrSuggestInteractionProfileBindings(xrInstance, suggestedBinding));
            }

            // Attach action set to session.
            XrSessionActionSetsAttachInfo attachInfo = XrSessionActionSetsAttachInfo.calloc(stack).set(
                    XR_TYPE_SESSION_ACTION_SETS_ATTACH_INFO,
                    NULL,
                    stackPointers(actions.getHandle()));
            check(xrAttachSessionActionSets(xrSession, attachInfo));
        }
    }

    private XrFrameState getFrameState(MemoryStack stack) {
        XrFrameState frameState = XrFrameState.calloc(stack)
                .type$Default();

        check(xrWaitFrame(xrSession, XrFrameWaitInfo.calloc(stack)
                .type$Default(), frameState));
        return frameState;
    }

    /**
     * Renders the next frame with the current renderer.
     */
    public void renderFrameOpenXR() {
        try (MemoryStack stack = stackPush()) {
            XrFrameState frameState = getFrameState(stack);

            check(xrBeginFrame(xrSession, XrFrameBeginInfo.calloc(stack).type$Default()));

            XrCompositionLayerProjection layerProjection = XrCompositionLayerProjection.calloc(stack).type$Default();

            PointerBuffer layers = stack.callocPointer(1);
            boolean didRender = false;

            // Fetch time.
            currentFrameTime = frameState.predictedDisplayTime();

            if (frameState.shouldRender()) {
                if (renderLayerOpenXR(stack, currentFrameTime, layerProjection)) {
                    // Desktop mirroring.
                    if (GaiaSky.settings().runtime.vrDesktopMirror
                            && currentRenderer.get() != null
                            && leftEyeSwapchainIndex != -1) {
                        // Get the actual GL texture ID from the swapchain buffer.
                        int textureHandle = swapChains[0].images.get(leftEyeSwapchainIndex).image();
                        // Call the new blit method we created.
                        currentRenderer.get().renderMirrorToDesktop(textureHandle);
                    }
                    layers.put(0, layerProjection.address());
                    didRender = true;
                }
            }

            check(xrEndFrame(xrSession, XrFrameEndInfo.malloc(stack)
                    .type$Default()
                    .next(NULL)
                    .displayTime(currentFrameTime)
                    .environmentBlendMode(XR_ENVIRONMENT_BLEND_MODE_OPAQUE)
                    .layers(layers)
                    .layerCount(didRender ? layers.remaining() : 0)));
        }
    }

    private boolean renderLayerOpenXR(MemoryStack stack,
                                      long predictedDisplayTime,
                                      XrCompositionLayerProjection layer) {
        XrViewState viewState = XrViewState.calloc(stack).type$Default();
        IntBuffer pi = stack.mallocInt(1);

        // Locate views once for both eyes.
        check(xrLocateViews(xrSession,
                            XrViewLocateInfo.malloc(stack).type$Default().next(NULL)
                                    .viewConfigurationType(viewConfigType)
                                    .displayTime(predictedDisplayTime)
                                    .space(xrAppSpace), viewState, pi, views));

        // Check tracking validity.
        if ((viewState.viewStateFlags() & XR_VIEW_STATE_POSITION_VALID_BIT) == 0 ||
                (viewState.viewStateFlags() & XR_VIEW_STATE_ORIENTATION_VALID_BIT) == 0) {
            return false;
        }

        int viewCount = pi.get(0);
        XrCompositionLayerProjectionView.Buffer projectionLayerViews = XrHelper.fill(
                XrCompositionLayerProjectionView.calloc(viewCount, stack),
                XrCompositionLayerProjectionView.TYPE,
                XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW);

        // Pre-compute and Acquire loop.
        // We acquire all swapchain images before we start waiting or rendering.
        // This gives the OpenXR runtime a 'heads up' on the work queue.
        int[] imageIndices = new int[viewCount];
        for (int i = 0; i < viewCount; i++) {
            check(xrAcquireSwapchainImage(swapChains[i].handle,
                                          XrSwapchainImageAcquireInfo.calloc(stack).type$Default(), pi));
            imageIndices[i] = pi.get(0);
        }

        // Capture left eye index for desktop rendering.
        this.leftEyeSwapchainIndex = imageIndices[0];

        // Render Loop.
        for (int viewIndex = 0; viewIndex < viewCount; viewIndex++) {
            SwapChain viewSwapchain = swapChains[viewIndex];

            // Only wait for the image right before we are about to draw to it.
            // On Pascal/Linux, this minimizes the "bubble" where both CPU and GPU are idle.
            check(xrWaitSwapchainImage(viewSwapchain.handle,
                                       XrSwapchainImageWaitInfo.malloc(stack).type$Default().next(NULL)
                                               .timeout(XR_INFINITE_DURATION)));

            // Setup projection view for this eye.
            projectionLayerViews.get(viewIndex)
                    .pose(views.get(viewIndex).pose())
                    .fov(views.get(viewIndex).fov())
                    .subImage(si -> si
                            .swapchain(viewSwapchain.handle)
                            .imageRect(rect -> rect
                                    .offset(off -> off.x(0).y(0))
                                    .extent(ext -> ext.width(viewSwapchain.width).height(viewSwapchain.height))));

            // Dispatch to the optimized RenderModeOpenXR.
            if (currentRenderer.get() != null) {
                currentRenderer.get().renderOpenXRView(
                        projectionLayerViews.get(viewIndex),
                        viewSwapchain.images.get(imageIndices[viewIndex]),
                        viewFrameBuffers == null ? null : viewFrameBuffers[viewIndex],
                        viewIndex);
            }

            // Release the image as soon as the GL commands for this eye are recorded.
            check(xrReleaseSwapchainImage(viewSwapchain.handle,
                                          XrSwapchainImageReleaseInfo.calloc(stack).type$Default()));
        }

        layer.space(xrAppSpace);
        layer.views(projectionLayerViews);
        return true;
    }

    public long getPath(String name) {
        try (MemoryStack stack = stackPush()) {
            LongBuffer path = stack.longs(0);
            check(xrStringToPath(xrInstance, stack.UTF8(name), path));
            return path.get();
        }
    }

    private boolean lastPollResult;

    public boolean getLastPollEventsResult() {
        return lastPollResult;
    }

    /**
     * Polls pending events in the OpenXR system.
     *
     * @return True if we must stop, false otherwise.
     */
    public boolean pollEvents() {
        return (lastPollResult = pollEventsInternal());
    }

    private boolean pollEventsInternal() {
        if (!disposing) {
            XrEventDataBaseHeader event = readNextOpenXREvent();
            while (event != null) {
                switch (event.type()) {
                    case XR_TYPE_EVENT_DATA_INSTANCE_LOSS_PENDING: {
                        XrEventDataInstanceLossPending instanceLossPending = XrEventDataInstanceLossPending.create(event.address());
                        logger.error("XrEventDataInstanceLossPending by " + instanceLossPending.lossTime());
                        instanceLossPending.close();
                        return true;
                    }
                    case XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED: {
                        XrEventDataSessionStateChanged sessionStateChangedEvent = XrEventDataSessionStateChanged.create(event.address());
                        return OpenXRHandleSessionStateChangedEvent(sessionStateChangedEvent/*, requestRestart*/);
                    }
                    case XR_TYPE_EVENT_DATA_INTERACTION_PROFILE_CHANGED:
                        break;
                    case XR_TYPE_EVENT_DATA_REFERENCE_SPACE_CHANGE_PENDING:
                    default: {
                        logger.info("Ignoring event type " + event.type());
                        break;
                    }
                }
                event.close();
                event = readNextOpenXREvent();
            }

            // Poll input.
            pollInput();
        }

        return false;
    }

    private void pollInput() {
        // Ensure frame time is valid.
        try (MemoryStack stack = MemoryStack.stackPush()) {
            // Sync action set.
            XrActiveActionSet.Buffer sets = XrActiveActionSet.calloc(1, stack);
            sets.actionSet(actions.getHandle());

            XrActionsSyncInfo syncInfo = XrActionsSyncInfo.calloc(stack)
                    .type(XR_TYPE_ACTIONS_SYNC_INFO).activeActionSets(sets);

            check(xrSyncActions(xrSession, syncInfo));
            if (actions != null) {
                actions.sync(this);

                // Check input.
                var gsActions = actions;
                for (var listener : listeners) {
                    gsActions.processListener(listener);
                }
            }
        }
    }

    boolean OpenXRHandleSessionStateChangedEvent(XrEventDataSessionStateChanged stateChangedEvent) {
        int oldState = sessionState;
        sessionState = stateChangedEvent.state();

        logger.debug("XrEventDataSessionStateChanged: state " + oldState + "->" + sessionState + " session=" + stateChangedEvent.session() + " time="
                             + stateChangedEvent.time());

        if ((stateChangedEvent.session() != NULL) && (stateChangedEvent.session() != xrSession.address())) {
            logger.error("XrEventDataSessionStateChanged for unknown session");
            return false;
        }

        switch (sessionState) {
            case XR_SESSION_STATE_READY -> {
                assert (xrSession != null);
                try (MemoryStack stack = stackPush()) {
                    check(xrBeginSession(xrSession,
                                         XrSessionBeginInfo.malloc(stack).type$Default().next(NULL).primaryViewConfigurationType(viewConfigType)));
                    sessionRunning = true;
                    return false;
                }
            }
            case XR_SESSION_STATE_STOPPING -> {
                assert (xrSession != null);
                sessionRunning = false;
                check(xrEndSession(xrSession));
                return false;
            }
            case XR_SESSION_STATE_EXITING, XR_SESSION_STATE_LOSS_PENDING -> {
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private XrEventDataBaseHeader readNextOpenXREvent() {
        // It is sufficient to just clear the XrEventDataBuffer header to
        // XR_TYPE_EVENT_DATA_BUFFER rather than recreate it every time
        eventDataBuffer.clear();
        eventDataBuffer.type$Default();
        int result = xrPollEvent(xrInstance, eventDataBuffer);
        if (result == XR_SUCCESS) {
            if (eventDataBuffer.type() == XR_TYPE_EVENT_DATA_EVENTS_LOST) {
                try (XrEventDataEventsLost dataEventsLost = XrEventDataEventsLost.create(eventDataBuffer.address())) {
                    logger.debug(dataEventsLost.lostEventCount() + " events lost");
                }
            }
            return XrEventDataBaseHeader.create(eventDataBuffer.address());
        }
        if (result == XR_EVENT_UNAVAILABLE) {
            return null;
        }
        throw new IllegalStateException(String.format("[XrResult failure %d in xrPollEvent]", result));
    }

    public void disposeOld() {
        logger.info("Disposing OpenXR context.");
        disposing = true;
        sessionRunning = false;

        // Input stack.
        disposeInput();

        // OpenXR.
        if (eventDataBuffer != null)
            eventDataBuffer.free();
        if (views != null)
            views.free();
        if (viewConfigs != null)
            viewConfigs.free();

        if (swapChains != null)
            for (SwapChain swapchain : swapChains) {
                if (swapchain != null) {
                    xrDestroySwapchain(swapchain.handle);
                    swapchain.images.free();
                }
            }

        if (xrAppSpace != null)
            xrDestroySpace(xrAppSpace);
        if (xrDebugMessenger != null)
            xrDestroyDebugUtilsMessengerEXT(xrDebugMessenger);

        if (xrSession != null)
            xrDestroySession(xrSession);

        if (xrInstance != null)
            xrDestroyInstance(xrInstance);

        // Frame buffers.
        if (viewFrameBuffers != null) {
            for (var frameBuffer : viewFrameBuffers) {
                frameBuffer.dispose();
            }
        }
    }

    public void dispose() {
        logger.info("Disposing OpenXR context.");
        disposing = true;

        // End session.
        if (xrSession != null && sessionRunning) {
            xrEndSession(xrSession);
        }
        sessionRunning = false;

        disposeInput();

        // Destroy handles.
        if (swapChains != null) {
            for (SwapChain swapchain : swapChains) {
                if (swapchain != null && swapchain.handle != null) {
                    xrDestroySwapchain(swapchain.handle);
                }
            }
        }

        if (viewFrameBuffers != null) {
            for (var frameBuffer : viewFrameBuffers) {
                if (frameBuffer != null) frameBuffer.dispose();
            }
        }

        if (xrAppSpace != null) xrDestroySpace(xrAppSpace);
        if (xrSession != null) xrDestroySession(xrSession);
        if (xrDebugMessenger != null) xrDestroyDebugUtilsMessengerEXT(xrDebugMessenger);
        if (xrInstance != null) xrDestroyInstance(xrInstance);

        // Nullify.
        xrAppSpace = null;
        xrSession = null;
        xrInstance = null;

        logger.info("OpenXR context destroyed safely.");
    }

    public void disposeInput() {
        if (actions != null)
            actions.close();
    }

    public void check(int result) throws IllegalStateException {
        check(result, null);
    }

    public void check(int result,
                      String method) {
        if (XR_SUCCEEDED(result))
            return;

        if (xrInstance != null) {
            ByteBuffer str = stackCalloc(XR10.XR_MAX_RESULT_STRING_SIZE);
            if (xrResultToString(xrInstance, result, str) >= 0) {
                if (method == null) {
                    throw new XrResultException(memUTF8(str, memLengthNT1(str)));
                } else {
                    throw new XrResultException(method + " : " + memUTF8(str, memLengthNT1(str)));
                }
            }
        }

        throw new XrResultException("XR method returned " + result);
    }

    public void checkNoException(int result) {
        checkNoException(result, null);
    }

    public void checkNoException(int result,
                                 String method) {
        if (XR_SUCCEEDED(result))
            return;

        if (xrInstance != null) {
            ByteBuffer str = stackCalloc(XR10.XR_MAX_RESULT_STRING_SIZE);
            if (xrResultToString(xrInstance, result, str) >= 0) {
                if (method == null) {
                    logger.error(memUTF8(str, memLengthNT1(str)));
                } else {
                    logger.error(method + " : " + memUTF8(str, memLengthNT1(str)));
                }
                return;
            }
        }
        logger.error("XR method returned " + result);
    }

    public static class XrResultException extends RuntimeException {
        public XrResultException(String s) {
            super(s);
        }

    }

    public int getWidth() {
        return swapChains[0].width;
    }

    public int getHeight() {
        return swapChains[0].height;
    }

    public Array<XrControllerDevice> getControllerDevices() {
        return devices;
    }

    /**
     * Adds a {@link XrInputListener} to receive events
     */
    public void addListener(XrInputListener listener) {
        if (!this.listeners.contains(listener, true)) {
            this.listeners.add(listener);
        }
    }

    /**
     * Removes a {@link XrInputListener}
     */
    public void removeListener(XrInputListener listener) {
        this.listeners.removeValue(listener, true);
    }

    public void setRenderer(XrRenderer renderer) {
        this.currentRenderer.set(renderer);
    }

    public boolean hasRenderer() {
        return this.currentRenderer.get() != null;
    }

    public boolean isRunning() {
        return sessionRunning;
    }
}
