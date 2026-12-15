/*
 * Copyright (c) 2023-2024 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.gui.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.EventListener;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent;
import gaiasky.GaiaSky;
import gaiasky.event.Event;
import gaiasky.event.EventManager;
import gaiasky.gui.api.LinkListener;
import gaiasky.scene.view.FocusView;
import gaiasky.util.Logger;
import gaiasky.util.Logger.Log;
import gaiasky.util.i18n.I18n;
import gaiasky.util.scene2d.Link;
import gaiasky.util.scene2d.OwnTextButton;
import gaiasky.util.scene2d.OwnTextIconButton;

/**
 * Updates information coming from external sources regarding particular objects.
 */
public class ExternalInformationUpdater {
    private static final Log logger = Logger.getLogger(ExternalInformationUpdater.class);

    private Skin skin;
    private LabelStyle linkStyle;
    private Cell<Link> dataCell, gaiaCell, simbadCell;
    private OwnTextIconButton simbadLink;
    private OwnTextButton infoButton, archiveButton;
    // The table to modify
    private Table table;
    private float pad;
    private final float buttonSize = 45f;

    public ExternalInformationUpdater() {
    }

    public void setParameters(Table table,
                              Skin skin,
                              float pad) {
        this.table = table;
        this.skin = skin;
        this.linkStyle = skin.get("link", LabelStyle.class);
        this.pad = pad;
    }

    public void update(FocusView focus) {
        GaiaSky.postRunnable(() -> {
            if (focus != null) {
                logger.debug("Looking up network resources for '" + focus.getName() + "'");

                table.row();
                dataCell = table.add().left().padTop(6f);
                gaiaCell = table.add().left().padTop(6f);
                simbadCell = table.add().left().padTop(6f);

                // Archive.
                if (focus.isStar()) {
                    EventManager.publish(Event.UPDATE_ARCHIVE_VIEW_CMD, this, focus);
                    if (archiveButton != null)
                        archiveButton.remove();
                    archiveButton = new OwnTextIconButton("", skin, "archive");
                    archiveButton.setSize(buttonSize, buttonSize);
                    archiveButton.setTooltip(I18n.msg("gui.tooltip.gaiaarchive"));
                    archiveButton.pad(pad);
                    archiveButton.addListener(new GaiaArchiveButtonListener(focus));
                    gaiaCell.setActor(archiveButton).padRight(pad * 0.5f);
                } else {
                    gaiaCell.padRight(0);
                }

                // Data button (+ Info).
                EventManager.publish(Event.UPDATE_DATA_INFO_CMD, this, focus);
                if (infoButton != null)
                    infoButton.remove();
                infoButton = new OwnTextIconButton("", skin, "properties");
                infoButton.setSize(buttonSize, buttonSize);
                infoButton.setTooltip(I18n.msg("gui.tooltip.wiki"));
                infoButton.setDisabled(GaiaSky.settings().program.offlineMode);
                infoButton.pad(pad);
                infoButton.addListener((event) -> {
                    if (event instanceof ChangeEvent) {
                        EventManager.publish(Event.SHOW_DATA_INFO_CMD, this, focus);
                        return true;
                    }
                    return false;
                });
                dataCell.setActor(infoButton).padRight(pad * 0.5f);

                // Simbad link.
                setSimbadLink(focus, new LinkListener() {
                    @Override
                    public void ok(String link,
                                   String languageCode) {
                        if (simbadCell != null) {
                            try {
                                if (simbadLink != null) {
                                    simbadLink.remove();
                                }
                                simbadLink = new OwnTextIconButton("↗", skin, "firefox");
                                simbadLink.setSize(buttonSize + 30f, buttonSize);
                                simbadLink.setTooltip(I18n.msg("gui.tooltip.simbad"));
                                simbadLink.addListener(
                                        (event) -> {
                                            if (event instanceof ChangeEvent) {
                                                Gdx.net.openURI(link);
                                                return true;
                                            }
                                            return false;
                                        }
                                );
                                simbadCell.setActor(simbadLink);
                            } catch (Exception ignored) {
                            }
                        }
                    }

                    @Override
                    public void ko(String link) {
                    }

                });
            }

        });
    }

    private void setSimbadLink(FocusView focus,
                               LinkListener listener) {
        if (focus.isStar()) {
            String url = GaiaSky.settings().program.url.getUrlSimbadId();
            if (focus.getHip() > 0) {
                listener.ok(url + "HIP+" + focus.getHip(), "en");
            } else {
                listener.ko(null);
            }
        } else {
            listener.ko(null);
        }
    }

    private record GaiaArchiveButtonListener(FocusView focus) implements EventListener {

        @Override
        public boolean handle(com.badlogic.gdx.scenes.scene2d.Event event) {
            if (event instanceof ChangeEvent) {
                EventManager.publish(Event.SHOW_ARCHIVE_VIEW_CMD, this, focus);
                return true;
            }
            return false;
        }
    }
}
