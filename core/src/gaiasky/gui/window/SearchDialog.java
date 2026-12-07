/*
 * Copyright (c) 2023-2024 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.gui.window;

import com.badlogic.ashley.core.Entity;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Action;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputEvent.Type;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Timer;
import com.badlogic.gdx.utils.Timer.Task;
import gaiasky.GaiaSky;
import gaiasky.event.Event;
import gaiasky.event.EventManager;
import gaiasky.render.ComponentTypes;
import gaiasky.scene.Mapper;
import gaiasky.scene.Scene;
import gaiasky.scene.camera.CameraManager.CameraMode;
import gaiasky.scene.view.FilterView;
import gaiasky.scene.view.FocusView;
import gaiasky.util.DatasetCard;
import gaiasky.util.Logger;
import gaiasky.util.Logger.Log;
import gaiasky.util.SesameResolver;
import gaiasky.util.TextUtils;
import gaiasky.util.color.ColorUtils;
import gaiasky.util.coord.SkyCoordinateParser;
import gaiasky.util.i18n.I18n;
import gaiasky.util.scene2d.OwnLabel;
import gaiasky.util.scene2d.OwnTextField;

import java.util.Locale;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;

public class SearchDialog extends GenericDialog {
    private static final Log logger = Logger.getLogger(SearchDialog.class);
    private final Scene scene;
    // Matching nodes
    private final SortedSet<String> matching;
    private final Array<OwnLabel> matchingLabels;
    private final FocusView view;
    private final FilterView filterView;
    private final Vector2 aux;
    private final boolean suggestions;
    private final Array<Task> tasks;
    private OwnTextField searchInput;
    private String currentInputText = "";
    private Cell<?> infoCell;
    private OwnLabel infoMessage;
    private Table candidates;
    private int cIdx = -1;
    /** Label of the "search on Sesame" pseudo-candidate, always the last row of the list. **/
    private OwnLabel sesameLabel;
    /** Whether the Sesame pseudo-candidate is currently available. **/
    private boolean sesameAvailable;
    /** Last sky coordinates the camera has been pointed at, NaN if the input is not coordinates. **/
    private double lastPointedRa = Double.NaN, lastPointedDec = Double.NaN;

    public SearchDialog(Skin skin, Stage ui, Scene scene, boolean suggestions) {
        super(I18n.msg("gui.objects.search"), skin, ui);
        this.scene = scene;
        this.aux = new Vector2();
        this.matching = new TreeSet<>();
        this.matchingLabels = new Array<>(10);
        this.tasks = new Array<>(20);
        this.view = new FocusView();
        this.filterView = new FilterView();

        setModal(false);
        setAcceptText(I18n.msg("gui.close"));

        this.addListener(new InputListener() {

            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                removeCandidates();
                return super.touchDown(event, x, y, pointer, button);
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer) {
                removeCandidates();
                super.touchDragged(event, x, y, pointer);
            }
        });

        // Build
        buildSuper();

        // Pack
        pack();

        this.suggestions = suggestions;
    }

    public void build() {
        candidates = new Table(skin);
        candidates.setBackground("dark-grey");
        candidates.setFillParent(false);

        // Info message
        searchInput = new OwnTextField("", skin);
        searchInput.setWidth(480f);
        searchInput.setMessageText(I18n.msg("gui.objects.search"));
        searchInput.addListener(event -> {
            if (event instanceof InputEvent ie) {
                int code = ie.getKeyCode();
                if (ie.getType() == Type.keyUp) {
                    if (code == Keys.ESCAPE || code == Keys.ENTER) {
                        if (cIdx >= 0 && isSesameIndex(cIdx)) {
                            // External name resolution: close the dialog like with any other candidate
                            String term = searchInput.getText();
                            removeCandidates();
                            me.remove();
                            resolveOnSesame(term);
                            return true;
                        } else if (cIdx >= 0) {
                            checkString(searchInput.getText(), scene);
                        }
                        removeCandidates();
                        me.remove();
                        return true;
                    } else if (code == Keys.TAB && Gdx.input.isKeyPressed(Keys.SHIFT_LEFT) && candidateCount() > 0) {
                        cIdx = cIdx - 1 < 0 ? candidateCount() - 1 : cIdx - 1;
                        selectMatch();
                        // TAB belongs to the candidate list here, not to the dialog's focus cycle
                        ie.stop();
                        return true;
                    } else if (code == Keys.TAB && !Gdx.input.isKeyPressed(Keys.SHIFT_LEFT) && candidateCount() > 0) {
                        cIdx = (cIdx + 1) % candidateCount();
                        selectMatch();
                        // TAB belongs to the candidate list here, not to the dialog's focus cycle
                        ie.stop();
                        return true;
                    } else if (!searchInput.getText().equals(currentInputText) && !searchInput.getText().isBlank()) {
                        // Sky coordinates take precedence over object name lookups.
                        if (checkSkyCoordinates(searchInput.getText())) {
                            currentInputText = searchInput.getText();
                            removeCandidates();
                            return true;
                        }
                        // Process only if text changed
                        if (suggestions) {
                            currentInputText = searchInput.getText();
                            String name = currentInputText.toLowerCase(Locale.ROOT).trim();

                            // New task
                            Task task = new Task() {
                                public void run() {
                                    synchronized (matching) {
                                        matchingNodes(name, scene);

                                        boolean any = !matching.isEmpty() || sesameEnabled();
                                        if (any) {
                                            cIdx = -1;
                                            candidates.clear();
                                            matchingLabels.clear();
                                            matching.forEach(match -> {
                                                OwnLabel m = new OwnLabel(match, skin);
                                                m.addListener((evt) -> {
                                                    if (evt instanceof InputEvent iEvt) {
                                                        if (iEvt.getType() == Type.touchDown) {
                                                            checkString(match, scene);
                                                            searchInput.setText(match);
                                                            accept();
                                                            return true;
                                                        }
                                                    }
                                                    return false;
                                                });
                                                matchingLabels.add(m);
                                                m.setWidth(searchInput.getWidth());
                                                Cell<?> c = candidates.add(m).left().padBottom(pad10);
                                                c.row();
                                            });

                                            // The Sesame entry always goes last, in blue, so that it can be told
                                            // apart from the local catalog matches.
                                            sesameAvailable = false;
                                            if (sesameEnabled()) {
                                                sesameAvailable = true;
                                                sesameLabel = new OwnLabel(I18n.msg("gui.search.sesame.candidate", name), skin);
                                                sesameLabel.addListener((evt) -> {
                                                    if (evt instanceof InputEvent iEvt
                                                            && iEvt.getType() == Type.touchDown) {
                                                        resolveOnSesame(name);
                                                        accept();
                                                        return true;
                                                    }
                                                    return false;
                                                });
                                                sesameLabel.setWidth(searchInput.getWidth());
                                                sesameLabel.setColor(ColorUtils.gBlueC);
                                                candidates.add(sesameLabel).left().padBottom(pad10).row();
                                            }

                                            candidates.pack();
                                            searchInput.localToStageCoordinates(aux.set(0, 0));
                                            candidates.setPosition(aux.x, aux.y, Align.topLeft);
                                            stage.addActor(candidates);
                                        } else {
                                            removeCandidates();
                                        }
                                    }
                                }
                            };
                            // Cancel others
                            cancelTasks();
                            tasks.add(task);
                            // Schedule with delay
                            Timer.schedule(task, 0.5f);

                            // Actually check and select
                            if (!checkString(name, scene)) {
                                if (name.matches("[0-9]+")) {
                                    // Check with 'HIP '
                                    if (checkString("hip " + name, scene)) {
                                        cancelTasks();
                                        removeCandidates();
                                    }
                                } else if (name.matches("hip [0-9]+") || name.matches("HIP [0-9]+")) {
                                    // Check without 'HIP '
                                    if (checkString(name.substring(4), scene)) {
                                        cancelTasks();
                                        removeCandidates();
                                    }
                                }
                            } else {
                                cancelTasks();
                                removeCandidates();
                            }
                            return true;
                        }
                    } else {
                        removeCandidates();
                        return true;
                    }
                }
            }
            return false;
        });

        // Info message
        infoMessage = new OwnLabel("", skin, "default-blue");

        content.add(searchInput).top().left().expand().row();
        infoCell = content.add();
        infoCell.top().left().padTop(pad10).expand().row();
    }

    @Override
    public boolean accept() {
        cancelTasks();
        removeCandidates();
        info(null);
        return true;
    }

    @Override
    public void cancel() {
        // Unused
    }

    private void cancelTasks() {
        // Cancel tasks
        if (!tasks.isEmpty()) {
            for (Task t : tasks) {
                t.cancel();
            }
        }
        tasks.clear();
    }

    private void removeCandidates() {
        if (candidates != null) {
            candidates.clear();
            candidates.remove();
        }
        cIdx = -1;
        sesameAvailable = false;
        sesameLabel = null;
    }

    /**
     * Whether the Sesame name discovery is enabled and usable.
     */
    private boolean sesameEnabled() {
        return GaiaSky.settings().program.search.sesameNameDiscovery && !GaiaSky.settings().program.offlineMode;
    }

    /**
     * Number of selectable candidates, i.e. the local matches plus the Sesame entry.
     */
    private int candidateCount() {
        return matching.size() + (sesameAvailable ? 1 : 0);
    }

    private boolean isSesameIndex(int idx) {
        return sesameAvailable && idx == matching.size();
    }

    /**
     * Runs a Sesame name resolution for the given term and notifies the user with the result.
     *
     * @param term The search term.
     */
    private void resolveOnSesame(String term) {
        logger.info(I18n.msg("gui.search.sesame.running", term));

        // The window is created right away, and shows a "running" message until the result arrives.
        final SesameResultWindow window = new SesameResultWindow(stage, skin, term, null);
        window.setRunning();
        window.show(stage);

        SesameResolver.resolve(term, (result, error) -> {
            if (error != null) {
                logger.info(I18n.msg("gui.search.sesame.error", term, error));
                window.setResult(null, error);
            } else if (result == null) {
                logger.info(I18n.msg("gui.search.sesame.miss", term));
                window.setResult(null, null);
            } else {
                // The alias list can be very long, so only log the first few.
                String aliases = result.aliases().isEmpty() ? "-" : String.join(", ",
                                                                                 result.aliases()
                                                                                         .stream()
                                                                                         .limit(5)
                                                                                         .toList());
                logger.info(I18n.msg("gui.search.sesame.hit", result.oname(), result.otype(), aliases));
                window.setResult(result, null);
            }
        });
    }

    private void selectMatch() {
        for (int i = 0; i < matchingLabels.size; i++) {
            OwnLabel l = matchingLabels.get(i);
            if (i == cIdx) {
                l.setColor(ColorUtils.gYellowC);
                searchInput.setText(l.getText().toString());
            } else {
                l.setColor(ColorUtils.gWhiteC);
            }
        }
        // The Sesame entry is highlighted in yellow like any other candidate, but it goes back to
        // blue when the selection moves away from it, so that it remains distinguishable.
        if (sesameLabel != null) {
            sesameLabel.setColor(isSesameIndex(cIdx) ? ColorUtils.gYellowC : ColorUtils.gBlueC);
        }
    }

    private void matchingNodes(String text, Scene scene) {
        matching.clear();
        matchingLabels.clear();
        scene.matchingFocusableNodes(text, matching, 10, null);
    }

    private Array<ComponentTypes.ComponentType> getInvisible(ComponentTypes ct) {
        Array<ComponentTypes.ComponentType> invisible = new Array<>();
        var values = ComponentTypes.ComponentType.values();
        for (int i = ct.nextSetBit(0); i >= 0; i = ct.nextSetBit(i + 1)) {
            if (!GaiaSky.instance.isOn(i)) {
                invisible.add(values[i]);
            }
        }
        return invisible;
    }

    private String toString(Array<ComponentTypes.ComponentType> cts) {
        var sb = new StringBuilder();
        int n = cts.size;
        int i = 0;
        for (var ct : cts) {
            sb.append(TextUtils.capitalise(ct.toLocalizedString()));
            if (i < n - 1) {
                sb.append(" ");
            }
            i++;
        }
        return sb.toString();
    }

    /**
     * Consults the scene index with the given search string and selects the object and returns true if the
     * object exists and is focusable, and returns false otherwise.
     *
     * @param text  The text to look up.
     * @param scene The scene object.
     * @return True if the object exists and is focusable, false otherwise.
     */
    private boolean checkString(String text, Scene scene) {
        try {
            if (scene.index().containsEntity(text)) {
                Entity entity = scene.getEntity(text);
                if (Mapper.focus.has(entity)) {
                    view.setEntity(entity);
                    view.getFocus(text);
                    filterView.setEntity(entity);

                    boolean timeOverflow = view.isCoordinatesTimeOverflow();
                    boolean canSelect = view.getSet() == null || view.getSet().canSelect(filterView);
                    boolean ctOn = GaiaSky.instance.isOn(view.getCt());
                    Optional<DatasetCard> ci = GaiaSky.instance.getCatalogInfoFromEntity(entity);
                    boolean datasetVisible = ci.isEmpty() || ci.get().isVisible(true);
                    if (!timeOverflow && canSelect && ctOn && datasetVisible) {
                        GaiaSky.postRunnable(() -> {
                            EventManager.publish(Event.CAMERA_MODE_CMD, this, CameraMode.FOCUS_MODE, true);
                            EventManager.publish(Event.FOCUS_CHANGE_CMD, this, entity, true);
                        });
                        info(null);
                    } else if (timeOverflow) {
                        info(I18n.msg("gui.objects.search.timerange", text));
                    } else if (!canSelect) {
                        info(I18n.msg("gui.objects.search.filter", text));
                    } else if (!datasetVisible) {
                        info(I18n.msg("gui.objects.search.dataset.invisible", text, ci.get().name));
                    } else {
                        var l = getInvisible(Mapper.base.get(entity).ct);
                        info(I18n.msg("gui.objects.search.invisible", text, toString(l)));
                    }
                    return true;
                }
            } else {
                info(null);
            }
        } catch (Exception e) {
            logger.error(e);
        }
        return false;
    }

    /**
     * Checks the given text for sky coordinates. If complete coordinates are found, the camera is put
     * in free mode and pointed at them, and the coordinates are not searched as an object name.
     *
     * @param text The text typed in the search field.
     * @return True if the text has been consumed as sky coordinates, false otherwise.
     */
    private boolean checkSkyCoordinates(String text) {
        var coords = SkyCoordinateParser.parse(text);
        if (coords != null) {
            // Only re-point when the coordinates actually change, not on every keystroke.
            if (coords.ra() != lastPointedRa || coords.dec() != lastPointedDec) {
                lastPointedRa = coords.ra();
                lastPointedDec = coords.dec();
                logger.info("Pointing to sky coordinates (ra, dec): (" + coords.ra() + ", " + coords.dec() + ")");
                EventManager.publish(Event.CAMERA_MODE_CMD, this, CameraMode.FREE_MODE);
                EventManager.publish(Event.FREE_MODE_COORD_CMD, this, coords.ra(), coords.dec());
            }
            infoIfChanged(I18n.msg("gui.search.coord.pointing",
                                   SkyCoordinateParser.formatRa(coords.ra()),
                                   SkyCoordinateParser.formatDec(coords.dec())));
            return true;
        }

        if (SkyCoordinateParser.looksLikeCoordinates(text)) {
            // Still typing coordinates: no name lookup and no point-at until they are complete.
            lastPointedRa = lastPointedDec = Double.NaN;
            infoIfChanged(I18n.msg("gui.search.coord.incomplete"));
            return true;
        }

        if (!Double.isNaN(lastPointedRa)) {
            // The input was coordinates and is not anymore.
            lastPointedRa = lastPointedDec = Double.NaN;
            info(null);
        }
        return false;
    }

    /** Shows the given info message only if it differs from the one currently shown. **/
    private void infoIfChanged(String message) {
        if (!message.contentEquals(infoMessage.getText())) {
            info(message);
        }
    }

    private void info(String info) {
        if (info == null) {
            infoMessage.setText("");
            info(false);
        } else {
            infoMessage.setText(info);
            info(true);
        }
    }

    private void info(boolean visible) {
        if (visible) {
            infoCell.setActor(infoMessage);
        } else {
            infoCell.setActor(null);
        }
        pack();
    }

    public void clearText() {
        removeCandidates();
        lastPointedRa = lastPointedDec = Double.NaN;
        searchInput.setText("");
    }

    @Override
    public GenericDialog show(Stage stage, Action action) {
        GenericDialog gd = super.show(stage, action);
        // FOCUS_MODE to input
        stage.setKeyboardFocus(searchInput);
        return gd;
    }

    @Override
    public void dispose() {
    }

}
