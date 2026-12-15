/*
 * Copyright (c) 2023 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.util.scene2d;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;

public class OwnTextArea extends TextArea {
    private float ownWidth = 0f, ownHeight = 0f;

    public OwnTextArea(String text, Skin skin) {
        super(text, skin);
        consumeEditingKeys();
    }

    public OwnTextArea(String text, Skin skin, String styleName) {
        super(text, skin, styleName);
        consumeEditingKeys();
    }

    public OwnTextArea(String text, TextFieldStyle style) {
        super(text, style);
        consumeEditingKeys();
    }

    /**
     * A text area owns its editing keys: ENTER, the cursors and Home/End/Page keys must not reach
     * the dialog, where ENTER would accept it and the cursors would move the focus elsewhere.
     */
    private void consumeEditingKeys() {
        addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                return consume(event, keycode);
            }

            @Override
            public boolean keyUp(InputEvent event, int keycode) {
                return consume(event, keycode);
            }

            private boolean consume(InputEvent event, int keycode) {
                // Read-only areas (disabled) do not edit, so they let the dialog keep its keys.
                if (isDisabled()) {
                    return false;
                }
                switch (keycode) {
                    case Keys.ENTER, Keys.NUMPAD_ENTER, Keys.UP, Keys.DOWN, Keys.LEFT, Keys.RIGHT,
                         Keys.HOME, Keys.END, Keys.PAGE_UP, Keys.PAGE_DOWN -> {
                        // Stop here so the dialog does not take ENTER as accept.
                        event.stop();
                        return true;
                    }
                    default -> {
                        return false;
                    }
                }
            }
        });
    }

    @Override
    public void setWidth(float width) {
        ownWidth = width;
        super.setWidth(width);
    }

    @Override
    public void setHeight(float height) {
        ownHeight = height;
        super.setHeight(height);
    }

    @Override
    public void setSize(float width, float height) {
        ownWidth = width;
        ownHeight = height;
        super.setSize(width, height);
    }

    @Override
    public float getPrefWidth() {
        if (ownWidth != 0) {
            return ownWidth;
        } else {
            return super.getPrefWidth();
        }
    }

    @Override
    public float getPrefHeight() {
        if (ownHeight != 0) {
            return ownHeight;
        } else {
            return super.getPrefHeight();
        }
    }

    public void offsets() {
        super.calculateOffsets();
    }
}
