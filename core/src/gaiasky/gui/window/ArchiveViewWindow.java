/*
 * Copyright (c) 2023-2024 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.gui.window;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Net.HttpMethods;
import com.badlogic.gdx.Net.HttpRequest;
import com.badlogic.gdx.Net.HttpResponse;
import com.badlogic.gdx.Net.HttpResponseListener;
import com.badlogic.gdx.net.HttpStatus;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.HorizontalGroup;
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import gaiasky.GaiaSky;
import gaiasky.scene.view.FocusView;
import gaiasky.util.Logger;
import gaiasky.util.Logger.Log;
import gaiasky.util.Settings.ProgramSettings.UrlSettings;
import gaiasky.util.TextUtils;
import gaiasky.util.i18n.I18n;
import gaiasky.util.scene2d.Link;
import gaiasky.util.scene2d.OwnLabel;
import gaiasky.util.scene2d.OwnScrollPane;
import gaiasky.util.scene2d.OwnTextTooltip;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class ArchiveViewWindow extends GenericDialog {
    private static final Log logger = Logger.getLogger(ArchiveViewWindow.class);

    private static final String separator = "\n";

    private Table table;
    private OwnScrollPane scroll;

    private float pad;

    private FocusView st;
    private boolean updating;

    public ArchiveViewWindow(Stage stage, Skin skin) {
        super(I18n.msg("gui.data.catalog", "Gaia", "?"), skin, stage);

        setAcceptText(I18n.msg("gui.close"));
        setModal(false);

        // Build
        buildSuper();

    }

    public boolean isUpdating() {
        return updating;
    }

    public void update(FocusView st) {
        updating = true;
        this.st = st;

        this.getTitleLabel().setText(I18n.msg("gui.data.catalog", "Gaia", st.getName()));

        showLoading();
        requestData(new GaiaDataListener(st));
    }

    /** Resets the table to a single "getting data" message while the servers are queried. */
    private void showLoading() {
        table.clear();
        table.add(new OwnLabel(I18n.msg("gui.data.loading"), skin, "big")).pad(pad);
        table.row();
        layoutTable();
    }

    /** Sizes the scroll pane and the dialog around the current table contents. */
    private void layoutTable() {
        table.pack();
        scroll.setWidth(table.getWidth() + scroll.getStyle().vScroll.getMinWidth());
        scroll.setHeight(Math.min(table.getHeight(), Gdx.graphics.getHeight() * 0.95f) + pad);
        pack();
    }

    @Override
    protected void build() {
        this.pad = 8f;

        /* TABLE and SCROLL */
        table = new Table(skin);
        table.pad(pad);
        scroll = new OwnScrollPane(table, skin, "minimalist-nobg");
        scroll.setFadeScrollBars(false);
        scroll.setScrollingDisabled(true, false);
        scroll.setOverscroll(false, false);
        scroll.setSmoothScrolling(true);

        content.add(scroll);
        getTitleTable().align(Align.left);

        pack();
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

    }

    private void requestData(GaiaDataListener listener) {
        if (st.getId() > 5000000) {
            this.getTitleLabel().setText(I18n.msg("gui.data.catalog", "Gaia", st.getName()));
            // Gaia source ID
            getDataBySourceId(st.getId(), listener);
            return;
        } else if (st.getHip() > 0) {
            this.getTitleLabel().setText(I18n.msg("gui.data.catalog", "Hipparcos", st.getName()));
            // HIP
            getDataByHipId(st.getHip(), listener);
            return;
        }
        listener.notFound();
    }

    private void getDataBySourceId(long sourceid, GaiaDataListener listener) {
        getTAPData(GaiaSky.settings().program.url.getTapGaiaTemplates(), Long.toString(sourceid), false, listener);
    }

    private void getDataByHipId(int hip, GaiaDataListener listener) {
        getTAPData(GaiaSky.settings().program.url.getTapHipTemplates(), Integer.toString(hip), true, listener);
    }

    /**
     * Queries the given TAP query templates in order until one answers with a valid result. A
     * template that fails, times out, answers with an HTTP error or with something that does
     * not parse as a result is skipped. A valid result with no rows means that the object is
     * not in that catalogue, so no more templates are tried in that case.
     */
    private void getTAPData(String[] templates, String id, boolean hip, GaiaDataListener listener) {
        var failures = new ArrayList<String>();
        tryNextTAPQuery(templates, 0, id, hip, listener, failures);
    }

    private void tryNextTAPQuery(String[] templates, int index, String id, boolean hip, GaiaDataListener listener, List<String> failures) {
        if (index >= templates.length) {
            logger.error("All TAP endpoints failed for id " + id + ":");
            for (var failure : failures) {
                logger.error("  " + failure);
            }
            listener.ko();
            return;
        }
        if (index > 0) {
            logger.warn("TAP query failed (" + failures.get(failures.size() - 1) + "), trying next endpoint");
        }
        var template = templates[index];
        var url = template.replace(UrlSettings.TAP_ID, id);
        HttpRequest request = new HttpRequest(HttpMethods.GET);
        request.setUrl(url);
        request.setTimeOut(5000);

        Gdx.net.sendHttpRequest(request, new HttpResponseListener() {
            @Override
            public void handleHttpResponse(HttpResponse httpResponse) {
                int status = httpResponse.getStatus().getStatusCode();
                if (status != HttpStatus.SC_OK) {
                    // Try the next one with the HTTP status.
                    failures.add(url + ": HTTP " + status);
                    tryNextTAPQuery(templates, index + 1, id, hip, listener, failures);
                    return;
                }
                String[][] data;
                try {
                    data = isToArray(httpResponse.getResultAsStream(), "json");
                } catch (Exception e) {
                    // Not a valid result: TAP error, XML error page or malformed JSON.
                    failures.add(url + ": " + e.getMessage());
                    tryNextTAPQuery(templates, index + 1, id, hip, listener, failures);
                    return;
                }
                if (data == null) {
                    // Valid response with no rows: the object is not in this catalogue.
                    listener.notFound();
                    return;
                }
                // Remember the template that answered, so it is tried first from now on.
                if (hip) {
                    GaiaSky.settings().program.url.setLastTapHip(template);
                } else {
                    GaiaSky.settings().program.url.setLastTapGaia(template);
                }
                listener.ok(data, hip, url);
            }

            @Override
            public void failed(Throwable t) {
                failures.add(url + ": " + t);
                tryNextTAPQuery(templates, index + 1, id, hip, listener, failures);
            }

            @Override
            public void cancelled() {
                failures.add(url + ": cancelled");
                tryNextTAPQuery(templates, index + 1, id, hip, listener, failures);
            }
        });
    }

    public String trim(String stringToTrim, String stringToRemove) {
        String answer = stringToTrim;

        while (answer.startsWith(stringToRemove)) {
            answer = answer.substring(stringToRemove.length());
        }

        while (answer.endsWith(stringToRemove)) {
            answer = answer.substring(0, answer.length() - stringToRemove.length());
        }

        return answer;
    }

    private String slurp(InputStream is, int bufferSize) {
        char[] buffer = new char[bufferSize];
        StringBuilder out = new StringBuilder();
        try (Reader in = new InputStreamReader(is, StandardCharsets.UTF_8)) {
            for (; ; ) {
                int rsz = in.read(buffer, 0, buffer.length);
                if (rsz < 0)
                    break;
                out.append(buffer, 0, rsz);
            }
        } catch (IOException ex) {
            logger.error(ex);
        }
        return out.toString();
    }

    private String[][] isToArray(InputStream is, String format) {
        String data = slurp(is, 2064);

        if (format.equalsIgnoreCase("csv")) {
            // Parse CSV.
            String[] rows = data.split(separator);
            if (rows.length <= 1) {
                return null;
            }

            String[][] matrix = new String[rows.length][];

            int r = 0;
            for (String row : rows) {
                String[] tokens = row.split(",");
                int i = 0;
                for (String token : tokens) {
                    String trim = token.trim();
                    tokens[i] = trim(trim, "\"");
                    i++;
                }

                matrix[r] = tokens;
                r++;
            }

            return matrix;
        } else if (format.equalsIgnoreCase("json")) {
            return parseTapJson(data);
        }
        return null;
    }

    /**
     * Parses a TAP JSON response into three rows: column names, the first data row and the column
     * descriptions. Services lay the response out differently (key order, extra members such as
     * {@code contains} and {@code params}), so the values are looked up by key.
     *
     * @param data The raw response body.
     *
     * @return The three rows, or null if the result has no rows.
     */
    public static String[][] parseTapJson(String data) {
        JsonValue root = new JsonReader().parse(data);
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("Not a JSON object");
        }
        // TAP services report errors inside a valid JSON response.
        if (root.has("error")) {
            throw new IllegalArgumentException("TAP error: " + str(root, "error"));
        }
        if ("ERROR".equalsIgnoreCase(str(root, "QUERY_STATUS"))) {
            throw new IllegalArgumentException("TAP error: " + str(root, "QUERY_STATUS_INFO"));
        }

        JsonValue columns = root.get("columns");
        if (columns == null) {
            columns = root.get("metadata");
        }
        if (columns == null) {
            // Unknown key: use the first array of column objects (a member with objects that have a name).
            for (var child = root.child; child != null; child = child.next) {
                if (child.isArray() && child.child != null && child.child.isObject() && child.child.has("name")) {
                    columns = child;
                    break;
                }
            }
        }
        if (columns == null || !columns.isArray()) {
            throw new IllegalArgumentException("No columns in TAP response");
        }

        // A valid result with no rows means the object is not in this catalogue.
        JsonValue rows = root.get("data");
        JsonValue firstRow = rows != null && rows.isArray() ? rows.child : null;
        if (firstRow == null) {
            return null;
        }

        int size = columns.size;
        String[] colnames = new String[size];
        String[] descriptions = new String[size];
        String[] values = new String[size];

        int i = 0;
        for (var column : columns) {
            colnames[i] = str(column, "name");
            var unit = str(column, "unit");
            descriptions[i] = str(column, "description") + (unit.isEmpty() ? "" : " [" + unit + "]");
            i++;
        }
        i = 0;
        for (var cell : firstRow) {
            if (i >= size) {
                break;
            }
            values[i] = str(cell);
            i++;
        }
        while (i < size) {
            values[i] = "";
            i++;
        }

        String[][] matrix = new String[3][];
        matrix[0] = colnames;
        matrix[1] = values;
        matrix[2] = descriptions;
        return matrix;
    }

    /** String value of a named member, or "" if the member is missing or null. */
    private static String str(JsonValue object, String name) {
        return str(object.get(name));
    }

    /** String value of a JSON value, or "" for JSON null. */
    private static String str(JsonValue value) {
        return value == null || value.isNull() ? "" : value.asString();
    }

    private class GaiaDataListener {
        private final FocusView st;

        public GaiaDataListener(FocusView st) {
            this.st = st;
        }

        public void ok(String[][] data, boolean hip, String url) {
            GaiaSky.postRunnable(() -> {
                table.clear();

                HorizontalGroup links = new HorizontalGroup();
                links.align(Align.center);
                links.pad(pad / 2f, pad / 2f, pad / 2f, pad / 2f);
                links.space(pad);

                // The JSON link points to the endpoint that answered.
                links.addActor(new Link(I18n.msg("gui.data.json") + " ↗", skin, url));
                if (!hip) {
                    links.addActor(new OwnLabel("|", skin));
                    links.addActor(new Link(I18n.msg("gui.data.archive") + " ↗", skin, GaiaSky.settings().program.url.getUrlGaiaWebSource() + st.getId()));
                }

                table.add(links).colspan(2).padTop(pad * 2).padBottom(pad * 2);
                table.row();

                table.add(new OwnLabel(I18n.msg("gui.data.name"), skin, "big")).padLeft(pad * 2).left();
                table.add(new OwnLabel(st.getName(), skin, "big")).padLeft(pad * 2).padRight(pad * 2).left();
                table.row().padTop(pad * 2);
                for (int col = 0; col < data[0].length; col++) {
                    Actor first;

                    if (data.length <= 2) {
                        first = new OwnLabel(data[0][col], skin, "big");
                    } else {
                        HorizontalGroup hg = new HorizontalGroup();
                        hg.space(8);
                        ImageButton tooltip = new ImageButton(skin, "tooltip");
                        tooltip.addListener(new OwnTextTooltip(data[0][col], skin));
                        // Label.
                        var text = TextUtils.capString(data[2][col], 70);
                        var label = new OwnLabel(text, skin, "header-blue");
                        label.addListener(new OwnTextTooltip(data[2][col], skin));
                        label.setWidth(Math.max(label.getWidth(), 880f));

                        hg.addActor(label);
                        hg.addActor(tooltip);

                        first = hg;

                    }

                    table.add(first).padLeft(pad * 2).left();
                    table.add(new OwnLabel(data[1][col], skin, "big")).padLeft(pad * 2f).padRight(pad * 2f).left();
                    left();
                    table.row();
                }
                finish();
            });
        }

        public void ko() {
            // Error getting data
            GaiaSky.postRunnable(() -> {
                table.clear();
                String msg = I18n.msg("error.gaiacatalog.data", st.getName());
                table.add(new OwnLabel(msg, skin, "big"));
                finish();
            });
        }

        public void notFound() {
            // Not found
            GaiaSky.postRunnable(() -> {
                table.clear();
                String msg = I18n.msg("error.gaiacatalog.notfound", st.getName());
                table.add(new OwnLabel(msg, skin, "big"));
                finish();
            });
        }

        private void finish() {
            layoutTable();
            updating = false;
        }

    }

}
