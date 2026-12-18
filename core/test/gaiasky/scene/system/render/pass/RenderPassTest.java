/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.scene.system.render.pass;

import gaiasky.scene.camera.ICamera;
import org.junit.Assert;
import org.junit.Test;

/**
 * A render pass gated by a condition that is false at startup (shadows deactivated, say) must
 * still initialize itself when it first becomes active, otherwise it renders with null state
 * and silently does nothing.
 */
public class RenderPassTest {

    /** Pass that counts its initializations and renders. */
    private static class CountingPass extends RenderPass {
        int inits = 0;
        int renders = 0;

        CountingPass(boolean enabled) {
            super(null, enabled, null);
        }

        @Override
        protected void initializeRenderPass() {
            inits++;
        }

        @Override
        protected void renderPass(ICamera camera, Object... params) {
            renders++;
        }

        @Override
        public void dispose() {
        }
    }

    @Test
    public void passSkippedAtStartupIsInitializedOnFirstRender() {
        boolean[] active = {false};
        CountingPass pass = new CountingPass(true);
        pass.setCondition(() -> active[0]);

        // Startup with the setting off: skipped, not initialized.
        pass.initialize();
        Assert.assertFalse("a pass with a false condition is not initialized", pass.isInitialized());
        Assert.assertEquals(0, pass.inits);

        // Still off: rendering does nothing at all.
        pass.render(null);
        Assert.assertFalse(pass.isInitialized());
        Assert.assertEquals(0, pass.inits);
        Assert.assertEquals(0, pass.renders);

        // Setting switched on: the first render initializes the pass, once.
        active[0] = true;
        pass.render(null);
        Assert.assertTrue("the pass initializes when its condition becomes true", pass.isInitialized());
        Assert.assertEquals(1, pass.inits);
        Assert.assertEquals(1, pass.renders);

        pass.render(null);
        pass.render(null);
        Assert.assertEquals("initialization happens exactly once", 1, pass.inits);
        Assert.assertEquals(3, pass.renders);

        // Off again and back on: no re-initialization.
        active[0] = false;
        pass.render(null);
        Assert.assertEquals(3, pass.renders);
        active[0] = true;
        pass.render(null);
        Assert.assertEquals(1, pass.inits);
        Assert.assertEquals(4, pass.renders);
    }

    @Test
    public void passActiveAtStartupIsInitializedOnce() {
        CountingPass pass = new CountingPass(true);
        pass.initialize();
        Assert.assertTrue(pass.isInitialized());
        Assert.assertEquals(1, pass.inits);

        pass.render(null);
        pass.render(null);
        Assert.assertEquals(1, pass.inits);
        Assert.assertEquals(2, pass.renders);
    }

    @Test
    public void disabledPassNeverInitializes() {
        CountingPass pass = new CountingPass(false);
        pass.setCondition(() -> true);
        pass.initialize();
        pass.render(null);
        pass.ensureInitialized();
        Assert.assertFalse(pass.isInitialized());
        Assert.assertEquals(0, pass.inits);
        Assert.assertEquals(0, pass.renders);
    }
}
