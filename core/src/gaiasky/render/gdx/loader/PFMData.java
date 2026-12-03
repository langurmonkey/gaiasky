/*
 * Copyright (c) 2023-2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.render.gdx.loader;

public class PFMData {
    public float[] data;
    public int width, height;
    /** Whether grid row 0 is the top of the source (MPCDI) instead of the bottom (legacy). **/
    public boolean flipY = false;

    public PFMData(float[] data, int width, int height) {
        this.data = data;
        this.width = width;
        this.height = height;
    }
}
