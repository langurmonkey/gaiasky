/*
 * Copyright (c) 2024 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.scene.system.render.pass;

import com.badlogic.gdx.assets.AssetManager;
import com.badlogic.gdx.utils.Disposable;
import gaiasky.scene.camera.ICamera;
import gaiasky.scene.system.render.SceneRenderer;

import java.util.function.Supplier;

/**
 * Abstract render pass.
 */
public abstract class RenderPass implements Disposable {
    protected final SceneRenderer sceneRenderer;
    protected boolean enabled;
    protected Supplier<Boolean> condition;
    /** Whether {@link #initializeRenderPass()} has already run. */
    private boolean initialized;

    public RenderPass(SceneRenderer renderer, boolean enabled, Supplier<Boolean> condition) {
        this.sceneRenderer = renderer;
        this.enabled = enabled;
        this.condition = condition;
    }

    public RenderPass(SceneRenderer renderer, Supplier<Boolean> condition) {
        this(renderer, true, condition);
    }

    public RenderPass(SceneRenderer renderer) {
        this(renderer, true, null);
    }

    public void setCondition(Supplier<Boolean> condition) {
        this.condition = condition;
    }

    public void removeCondition() {
        this.condition = null;
    }

    public void enable() {
        setEnabled(true);
    }

    public void disable() {
        setEnabled(false);
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    protected abstract void initializeRenderPass();

    public void initialize() {
        ensureInitialized();
    }

    /**
     * Initializes the pass now if it is active and has not been initialized yet. A pass whose
     * condition was false at startup (shadows deactivated, for instance) was skipped by
     * {@link #initialize()}, so it has to be initialized when it first becomes active.
     */
    public void ensureInitialized() {
        if (!initialized && isActive()) {
            initializeRenderPass();
            initialized = true;
        }
    }

    /** Whether the pass has been initialized (its condition may have been false at startup). */
    public boolean isInitialized() {
        return initialized;
    }

    /** Whether the pass is enabled and its condition, if any, holds. */
    protected boolean isActive() {
        return enabled && (condition == null || condition.get());
    }

    /**
     * Override if needed. Fetches resources from the asset manager after loading.
     *
     * @param manager The asset manager.
     */
    public void doneLoading(AssetManager manager) {
    }

    protected abstract void renderPass(ICamera camera, Object... params);

    public final void render(ICamera camera, Object... params) {
        if (isActive()) {
            // Lazy init: the pass may have been skipped at startup and activated later.
            ensureInitialized();
            renderPass(camera, params);
        }
    }

    public abstract void dispose();

}
