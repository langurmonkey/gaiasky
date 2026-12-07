/*
 * Copyright (c) 2023-2024 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.gui.window;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Net;
import com.badlogic.gdx.Net.HttpMethods;
import com.badlogic.gdx.Net.HttpResponseListener;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.net.HttpStatus;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import gaiasky.GaiaSky;
import gaiasky.data.util.GlobalResources;
import gaiasky.event.Event;
import gaiasky.event.EventManager;
import gaiasky.gui.api.LinkListener;
import gaiasky.render.ComponentTypes;
import gaiasky.scene.Mapper;
import gaiasky.scene.api.IFocus;
import gaiasky.scene.api.IParticleRecord;
import gaiasky.scene.component.ParticleSet;
import gaiasky.scene.view.FocusView;
import gaiasky.util.*;
import gaiasky.util.color.ColorUtils;
import gaiasky.util.coord.Coordinates;
import gaiasky.util.i18n.I18n;
import gaiasky.util.math.MathUtilsDouble;
import gaiasky.util.math.Vector2D;
import gaiasky.util.math.Vector3D;
import gaiasky.util.math.Vector3Q;
import gaiasky.util.parse.Parser;
import gaiasky.util.scene2d.*;
import gaiasky.util.ucd.UCD;
import org.apache.commons.io.FilenameUtils;
import uk.ac.starlink.table.ColumnInfo;

import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pulls object local and remote information from the Wikipedia API and presents it to the
 * user in this window.
 */
public class DataInfoWindow extends GenericDialog {
    private static final Logger.Log logger = Logger.getLogger(DataInfoWindow.class);

    private static final String URL_WIKIPEDIA = "https://$LANG.wikipedia.org/wiki/";
    private static final String URL_WIKI_API_SUMMARY = "https://$LANG.wikipedia.org/api/rest_v1/page/summary/";
    private static final String URL_WIKI_REDIRECT = "https://en.wikipedia.org/w/api.php?action=query&titles=$NAME&redirects&format=json";
    private static final String URL_WIKI_LANGLINKS = "https://en.wikipedia.org/w/api.php?action=query&prop=langlinks&titles=$NAME&lllimit=500&format=json";
    private static final String USER_AGENT = "GaiaSky/" + GaiaSky.settings().version.version + " (https://gaiasky.space)";
    /** Timeout for HTTP requests. **/
    private static final int REQUEST_TIMEOUT_MS = 15000;
    /** Minimum wait time between requests. **/
    private static final int REQUEST_WAIT_MS = 1000;

    static String getWikipediaBaseURL(String languageCode) {
        return URL_WIKIPEDIA.replace("$LANG", languageCode);
    }

    static String getWikipediaAPISummaryURL(String languageCode) {
        return URL_WIKI_API_SUMMARY.replace("$LANG", languageCode);
    }

    static String getWikipediaLanglinksURL(String name) {
        return URL_WIKI_LANGLINKS.replace("$NAME", name);
    }

    static String getWikipediaRedirectURL(String name) {
        return URL_WIKI_REDIRECT.replace("$NAME", name);
    }

    static String encodeWikipediaTitle(String title) {
        // URLEncoder.encode encodes spaces as '+', so we fix that
        return title.replace(" ", "_");
    }

    private final String[] prefixes = {"NGC", "IC"};
    private final String[] suffixes = {"_(planet)", "_(moon)", "_(star)", "_(asteroid)", "_(dwarf_planet)", "_(spacecraft)", "_(star_cluster)", ""};
    private final String[] suffixes_model = {"_(planet)", "_(moon)", "_(asteroid)", "_(dwarf_planet)", "_(spacecraft)", "_(galaxy)", "_Galaxy", "_Dwarf", ""};
    private final String[] suffixes_gal = {"_(dwarf_galaxy)", "_(galaxy)", "_Galaxy", "_Dwarf", "_Cluster", ""};
    private final String[] suffixes_cluster = {"_(planet)", "_(moon)", "_(asteroid)", "_(dwarf_planet)", "_(spacecraft)", ""};
    private final String[] suffixes_star = {"_(star)", ""};

    /** Use langlinks from Wikipedia API to try and resolve localized articles. **/
    private final boolean useLanglinks = true;

    private Table mainTable, wikiTable, dataTable;
    private OwnScrollPane scroll;
    private final JsonReader reader;
    private Cell<?> linkCell;
    /** Data currently displayed in the local data table, with English keys, used for the JSON export. **/
    private final Map<String, String> exportData = new LinkedHashMap<>();
    /** Name of the object currently displayed, used to build the export file name. **/
    private String currentObjectName;

    private final float pad;

    private final DecimalFormat nf;
    private final Vector3D pos;
    private final Vector3Q posQ;
    private final float padBottom = 10f;

    final String colNameStyle = "header-blue";
    final String contentStyle = "big";

    /**
     * Structure to keep track of current HTTP requests.
     */
    private static class TrackedRequest {
        Net.HttpRequest request;
        String tag;
        long incomeTime = -1L;
        long startTime = -1L;
        boolean isCompleted;
        boolean isCancelled;
    }

    /** Current requests. **/
    java.util.List<TrackedRequest> inFlightRequests = Collections.synchronizedList(new ArrayList<>());
    private long lastTrackedRequest = -1;

    /** Sends a tracked HTTP request. **/
    private void sendTrackedRequest(String url,
                                    String tag,
                                    Net.HttpResponseListener listener) {
        var request = new Net.HttpRequest(HttpMethods.GET);
        request.setUrl(url);
        request.setTimeOut(REQUEST_TIMEOUT_MS);
        request.setHeader("User-Agent", USER_AGENT);

        TrackedRequest tracked = new TrackedRequest();
        tracked.request = request;
        tracked.tag = tag;
        tracked.incomeTime = System.currentTimeMillis();
        // Response callbacks run on the libGDX net thread, so guard every access to the list.
        synchronized (inFlightRequests) {
            inFlightRequests.add(tracked);
        }

        // Avoid Wikipedia rate limit by spacing requests by at least 1 second.
        var now = System.currentTimeMillis();
        if (now - lastTrackedRequest < REQUEST_WAIT_MS) {
            try {
                Thread.sleep(REQUEST_WAIT_MS - (now - lastTrackedRequest));
            } catch (InterruptedException e) {
                logger.error("Error waiting to do next HTTP request", e);
                Thread.currentThread().interrupt();
            }
        }

        // Make sure the request has not been cancelled during the wait.
        if (!tracked.isCancelled) {
            tracked.startTime = System.currentTimeMillis();
            lastTrackedRequest = tracked.startTime;
            Gdx.net.sendHttpRequest(request, new Net.HttpResponseListener() {
                @Override
                public void handleHttpResponse(Net.HttpResponse httpResponse) {
                    listener.handleHttpResponse(httpResponse);
                    removeTracked(tracked);
                    tracked.isCompleted = true;
                }

                @Override
                public void failed(Throwable t) {
                    listener.failed(t);
                    removeTracked(tracked);
                    tracked.isCompleted = true;
                }

                @Override
                public void cancelled() {
                    listener.cancelled();
                    removeTracked(tracked);
                    tracked.isCancelled = true;
                }
            });
        }
    }

    /** Removes the given request from the list of in-flight requests. **/
    private void removeTracked(TrackedRequest tracked) {
        synchronized (inFlightRequests) {
            inFlightRequests.remove(tracked);
        }
    }

    /** Cancels all current HTTP requests that have not yet finished. **/
    private void cancelCurrentRequests() {
        // Iterate over a copy under the lock: callbacks may mutate the list from the net thread.
        TrackedRequest[] snapshot;
        synchronized (inFlightRequests) {
            snapshot = inFlightRequests.toArray(new TrackedRequest[0]);
        }
        for (var req : snapshot) {
            if (req.startTime <= 0) {
                // Not sent yet: nothing to cancel at the network level, just mark and drop it.
                req.isCancelled = true;
                removeTracked(req);
            } else if (!req.isCancelled) {
                // Request has been sent, cancel it. The callback removes it from the list.
                Gdx.net.cancelHttpRequest(req.request);
            }
        }
    }

    public DataInfoWindow(Stage stg,
                          Skin skin) {
        super(I18n.msg("gui.wiki.title", "?"), skin, stg);

        this.reader = new JsonReader();
        this.pad = 8f;
        this.nf = new DecimalFormat("##0.##");
        this.pos = new Vector3D();
        this.posQ = new Vector3Q();

        setCancelText(I18n.msg("gui.close"));
        setModal(false);

        // Build
        buildSuper();
    }


    public void update(FocusView object) {
        // Cancel current requests, if any.
        cancelCurrentRequests();

        // Update.
        String name = object.getLocalizedName();
        this.getTitleLabel().setText(I18n.msg("gui.wiki.title", name));

        updateWikiInfo(object);
        updateLocalData(object);

        recalculateWindowSize();

    }

    public void updateWikiInfo(FocusView object) {
        wikiTable.clear();
        linkCell.clearActor();
        fillWikipediaTable(object, new LinkListener() {
            @Override
            public void ok(String link,
                           String languageCode) {
                if (link == null || languageCode == null) {
                    return;
                }
                try {
                    String urlWiki = getWikipediaBaseURL(languageCode);
                    String actualWikiName = link.substring(urlWiki.length());
                    wikiTable.clear();
                    linkCell.clearActor();
                    if (!actualWikiName.isEmpty()) {
                        fetchWikipediaData(actualWikiName, languageCode, new WikiDataListener(actualWikiName));
                    }
                } catch (Exception ignored) {
                }
            }

            @Override
            public void ko(String link) {

            }
        });
    }

    public void updateLocalData(FocusView object) {
        dataTable.clear();
        if (object != null && object.isValid()) {
            fetchData(object);
        }
    }

    @Override
    protected void build() {
        /* TABLE and SCROLL */
        mainTable = new Table(skin);
        mainTable.pad(pad);

        // Create wiki and data tables.
        wikiTable = new Table(skin);
        dataTable = new Table(skin);

        // Add to main.
        mainTable.add(wikiTable).expandX().left().row();
        linkCell = mainTable.add().expandX().padBottom(pad34);
        mainTable.row();
        mainTable.add(dataTable).expandX().left();
        mainTable.align(Align.topLeft);

        scroll = new OwnScrollPane(mainTable, skin, "minimalist-nobg");
        scroll.setFadeScrollBars(false);
        scroll.setScrollingDisabled(true, false);
        scroll.setOverscroll(false, false);
        scroll.setSmoothScrolling(true);

        content.add(scroll).left().expandX().expandY().row();
        getTitleTable().align(Align.left);

        // Export buttons.
        HorizontalGroup buttons = new HorizontalGroup();
        buttons.pad(pad);
        buttons.space(pad);
        var bw = 320;
        var bh = 50;

        var copy = new OwnTextIconButton(I18n.msg("gui.clipboard.copy"), skin, "clipboard");
        copy.setName("copy to clipboard");
        copy.setSize(bw, bh);
        copy.pad(pad10);
        copy.setTooltip(I18n.msg("gui.clipboard.copy"));
        copy.addListener(event -> {
            if (event instanceof ChangeEvent) {
                copyToClipboard();
                return true;
            }
            return false;
        });
        buttons.addActor(copy);

        var export = new OwnTextIconButton(I18n.msg("gui.log.export"), skin, "export");
        export.setName("export data");
        export.setSize(bw, bh);
        export.pad(pad10);
        export.setTooltip(I18n.msg("gui.log.export"));
        export.addListener((event) -> {
            if (event instanceof ChangeEvent) {
                exportToFile();
            }
            return false;
        });
        buttons.addActor(export);

        content.add(buttons).center().align(Align.center);

        pack();
    }

    @Override
    protected boolean accept() {
        return true;
    }

    @Override
    protected void cancel() {
    }

    @Override
    public void dispose() {

    }

    private void fillWikipediaTable(IFocus focus,
                                    LinkListener listener) {
        try {
            String url = getWikipediaBaseURL("en");
            String wikiName = focus.getName().replace(' ', '_');
            var view = (FocusView) focus;
            if (Mapper.hip.has(view.getEntity())) {
                urlCheckRedirectLocalization(url, wikiName, suffixes_star, listener);
            } else if (view.isParticle()) {
                urlCheckRedirectLocalization(url, wikiName, suffixes_gal, listener);
            } else if (Mapper.tagBillboardGalaxy.has(view.getEntity())) {
                urlCheckRedirectLocalization(url, wikiName, suffixes_gal, listener);
            } else if (Mapper.celestial.has(view.getEntity())) {
                var celestial = Mapper.celestial.get(view.getEntity());
                if (celestial.wikiName != null) {
                    urlCheckRedirectLocalization(url, celestial.wikiName.replace(' ', '_'), new String[]{""}, listener);
                } else {
                    urlCheckRedirectLocalization(url, wikiName, suffixes_model, listener);
                }
            } else if (view.isCluster()) {
                urlCheckRedirectLocalization(url, wikiName, suffixes_cluster, listener);
            } else if (Mapper.starSet.has(view.getEntity())) {
                urlCheckRedirectLocalization(url, wikiName, suffixes_star, listener);
            } else if (wikiName.startsWith("NGC") || wikiName.startsWith("ngc")) {
                var third = wikiName.charAt(3);
                if (third != '_') {
                    var numStr = wikiName.substring(3);
                    try {
                        var num = Parser.parseIntException(numStr);
                        wikiName = "NGC_" + num;
                        urlCheckRedirectLocalization(url, wikiName, suffixes, listener);
                    } catch (Exception e) {
                        urlCheckRedirectLocalization(url, wikiName, suffixes, listener);
                    }
                } else {
                    urlCheckRedirectLocalization(url, wikiName, suffixes, listener);
                }
            } else {
                // Check prefixes
                var hit = false;
                for (var prefix : prefixes) {
                    if (wikiName.startsWith(prefix)
                            || wikiName.startsWith(prefix.toLowerCase(Locale.ROOT))
                            || wikiName.startsWith(prefix.toUpperCase(Locale.ROOT))) {
                        var locNum = prefix.length();
                        var location = wikiName.charAt(locNum);
                        if (location != '_') {
                            var numStr = wikiName.substring(locNum);
                            try {
                                var num = Parser.parseIntException(numStr);
                                wikiName = prefix.toUpperCase() + "_" + num;
                                urlCheckRedirectLocalization(url, wikiName, suffixes, listener);
                                hit = true;
                                break;
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }
                if (!hit) {
                    urlCheckRedirectLocalization(url, wikiName, suffixes, listener);
                }
            }

        } catch (Exception e) {
            logger.error(e);
            listener.ok(null, null);
        }
    }

    private void urlCheckRedirectLocalization(String base,
                                              String name,
                                              String[] suffixes,
                                              LinkListener listener) {
        AtomicInteger index = new AtomicInteger(0);
        urlCheckRedirectLocalization(base, name, suffixes, index, listener);
    }

    private void urlCheckRedirectLocalization(String base,
                                              String name,
                                              String[] suffixes,
                                              AtomicInteger index,
                                              LinkListener listener) {
        if (index.get() < suffixes.length) {
            var fullName = name + suffixes[index.get()];
            var url = base + encodeWikipediaTitle(fullName);

            sendTrackedRequest(url, "base", new HttpResponseListener() {
                @Override
                public void handleHttpResponse(Net.HttpResponse httpResponse) {
                    if (httpResponse.getStatus().getStatusCode() == HttpStatus.SC_OK) {
                        // Hit existing endpoint!
                        var languageCode = I18n.locale.getLanguage();
                        if (languageCode.equals("en")) {
                            redirectStep(name, goodName -> {
                                // We're using English, proceed.
                                listener.ok(base + goodName, languageCode);
                            });
                        } else {
                            // Check for available languages, or try next.
                            redirectStep(name, goodName -> {
                                var urlEnglish = base + goodName;
                                if (useLanglinks) {
                                    var langlinksUrl = getWikipediaLanglinksURL(goodName);
                                    langlinksStep(langlinksUrl, urlEnglish, listener);
                                } else {
                                    listener.ok(urlEnglish, "en");
                                }
                            });
                        }
                    } else {
                        // Next
                        index.incrementAndGet();
                        urlCheckRedirectLocalization(base, name, suffixes, index, listener);
                    }
                }

                @Override
                public void failed(Throwable t) {
                    // Next
                    index.incrementAndGet();
                    urlCheckRedirectLocalization(base, name, suffixes, index, listener);
                }

                @Override
                public void cancelled() {
                    // Next
                    index.incrementAndGet();
                    urlCheckRedirectLocalization(base, name, suffixes, index, listener);
                }
            });
        } else {
            // Ran out of suffixes!
            listener.ok(null, null);
        }
    }

    private void redirectStep(String name,
                              RedirectListener listener) {
        var url = getWikipediaRedirectURL(name);
        sendTrackedRequest(url, "redirect", new HttpResponseListener() {
            @Override
            public void handleHttpResponse(Net.HttpResponse httpResponse) {
                if (httpResponse.getStatus().getStatusCode() == HttpStatus.SC_OK) {
                    var jsonString = httpResponse.getResultAsString();
                    var parser = new JsonReader();
                    var json = parser.parse(jsonString);
                    var redirects = json.get("query").get("redirects");
                    if (redirects == null) {
                        // No redirects, use current name.
                        listener.ok(name);
                    } else {
                        // Fetch redirect name.
                        var newName = redirects.getString("to");
                        if (newName != null && !newName.isEmpty()) {
                            listener.ok(encodeWikipediaTitle(newName));
                        } else {
                            logger.warn("We found a redirect, but could not get target: " + redirects);
                            logger.warn("We proceed with the default name: " + name);
                            listener.ok(name);
                        }
                    }
                } else {
                    // Default.
                    logger.warn("Redirect step returned HTTP error code: " + httpResponse.getStatus().getStatusCode());
                    logger.warn("We proceed with the default name without resolving redirects: " + name);
                    listener.ok(name);
                }
            }

            @Override
            public void failed(Throwable t) {
                // Use incoming name.
                logger.warn("Redirect step failed.");
                logger.warn("We proceed with the default name without resolving redirects: " + name);
                listener.ok(name);
            }

            @Override
            public void cancelled() {
                // Use incoming name.
                logger.warn("Redirect step cancelled.");
            }
        });
    }

    private void langlinksStep(String langlinksUrl,
                               String urlEnglish,
                               LinkListener listener) {
        sendTrackedRequest(langlinksUrl, "langlinks", new HttpResponseListener() {
            @Override
            public void handleHttpResponse(Net.HttpResponse httpResponse) {
                if (httpResponse.getStatus().getStatusCode() == HttpStatus.SC_OK) {
                    var lang = I18n.locale.getLanguage();
                    var jsonString = httpResponse.getResultAsString();
                    JsonReader reader = new JsonReader();
                    var root = reader.parse(jsonString);
                    var langlinks = root.get("query").get("pages").get(0).get("langlinks");
                    var current = langlinks.child;
                    while (current != null) {
                        var l = current.getString("lang");
                        if (l != null && l.equals(lang)) {
                            // Current language found!
                            var name = current.getString("*");
                            if (name != null && !name.isEmpty()) {
                                // Build URL and send ok.
                                var link = getWikipediaBaseURL(l) + encodeWikipediaTitle(name);
                                listener.ok(link, l);
                                return;
                            } else {
                                // Use English.
                                listener.ok(urlEnglish, "en");
                            }
                        }
                        current = current.next();
                    }

                } else {
                    // Use English.
                    logger.warn("Langlinks step returned HTTP error code: " + httpResponse.getStatus().getStatusCode());
                    logger.warn("We proceed with the English version.");
                    listener.ok(urlEnglish, "en");
                }

            }

            @Override
            public void failed(Throwable t) {
                // Use English.
                logger.warn("Langlinks step failed.");
                logger.warn("We proceed with the English version.");
                listener.ok(urlEnglish, "en");
            }

            @Override
            public void cancelled() {
                // Use English.
                logger.warn("Langlinks step cancelled.");
            }
        });
    }


    /**
     * Fills up the {@link #dataTable} with the local information of the given object.
     *
     * @param object The object to use.
     */
    private void fetchData(FocusView object) {

        exportData.clear();
        currentObjectName = object.getLocalizedName();

        OwnLabel title = new OwnLabel(I18n.msg("gui.focusinfo.data.local"), skin, "header");
        dataTable.add(title).colspan(2).left().padBottom(pad34).row();

        // Add appearance note.
        addAppearanceNote(object);

        // Name(s).
        addNames(object);

        // Type.
        addType(object);

        // Id.
        addId(object);

        // Coordinates.
        addCoordinates(object);

        // Proper motions.
        addProperMotions(object);

        if (object.isSet()) {
            // Star or particle set.
            var set = object.getSet();
            var bean = set.get(set.focusIndex);
            // Extra set attributes.
            addExtraSet(set, bean);


        } else if (object.isCluster()) {
            // Star cluster.
            addRadius(object);

        } else {
            // Regular object.
            addRadius(object);

        }

        // Extra object attributes.
        addExtra(object);

    }

    /**
     * Adds a row warning the user that the appearance of the object (surface, clouds, atmosphere) is
     * procedurally generated, and is therefore an artistic representation, not observational data.
     *
     * @param object The object.
     */
    private void addAppearanceNote(FocusView object) {
        var entity = object.getEntity();
        if (entity == null) {
            return;
        }
        if (object.isProcedurallyGenerated()) {
            // Icon.
            OwnImage img = new OwnImage(skin.getDrawable("icon-process"));
            img.setSize(40f, 40f);
            img.setColor(ColorUtils.aOrangeC);

            // Text.
            var txt = TextUtils.breakCharacters(I18n.msg("gui.focusinfo.procedural"), 80);
            var note = new OwnLabel(txt, skin, "big");
            note.setColor(ColorUtils.aOrangeC);

            // Table.
            var t = new Table(skin);
            t.add(img).left().padRight(pad20);
            t.add(note).left();

            // Add to table.
            dataTable.add(t).left().colspan(2).padBottom(padBottom).row();
            exportData.put("procedurally_generated", "true");
        }
    }

    private void addType(FocusView object) {
        OwnLabel objectType = new OwnLabel("", skin, "object-name-large");
        try {
            objectType.setText(TextUtils.capitalise(
                    I18n.msg("element." +
                                     ComponentTypes.ComponentType.values()[object.getCt().getFirstOrdinal()].toString()
                                             .toLowerCase(Locale.ROOT) + ".singular")));
        } catch (Exception e) {
            objectType.setText("");
        }
        addDataRow("gui.focusinfo.type", "type", objectType, objectType.getText().toString());
    }

    private void addId(FocusView object) {
        boolean cappedId = false;
        String id = null;
        if (object.getExtra() != null || object.getStarSet() != null) {
            if (object.getId() > 0) {
                id = String.valueOf(object.getId());
            } else if (object.getHip() > 0) {
                id = "HIP " + object.getHip();
            } else {
                id = String.valueOf(object.getCandidateId());
            }
        } else {
            id = I18n.msg("gui.focusinfo.na");
        }
        String idString = id;
        if (id.length() > 35) {
            idString = TextUtils.capString(id, 35);
            cappedId = true;
        }
        OwnLabel focusId = new OwnLabel(idString, skin, contentStyle);
        OwnLabel focusIdExpand = new OwnLabel("(?)", skin, "question");
        if (cappedId) {
            focusId.addListener(new OwnTextTooltip(id, skin));
            focusIdExpand.addListener(new OwnTextTooltip(id, skin));
            focusIdExpand.setVisible(true);
        } else {
            focusIdExpand.clearListeners();
            focusIdExpand.setVisible(false);
        }
        dataTable.add(getLabel(I18n.msg("gui.focusinfo.id"))).left().padRight(pad20).padBottom(padBottom);
        dataTable.add(hg(focusId, focusIdExpand)).left().padBottom(padBottom).row();
        exportData.put("id", id);
    }

    private void addNames(FocusView object) {
        Table focusNames = new Table(skin);
        String localizedName = object.getLocalizedName();
        String[] names = object.getNames();
        if (!TextUtils.contains(names, localizedName, true)) {
            names = TextUtils.addToBeginningOfArray(names, localizedName);
        }
        if (names != null && names.length > 0) {
            int chars = 0;
            HorizontalGroup currGroup = new HorizontalGroup();
            currGroup.space(2f);
            for (int i = 0; i < names.length; i++) {
                String name = names[i];
                String nameCapped = TextUtils.capString(name, 35);
                OwnLabel nl = new OwnLabel(nameCapped, skin, "object-name-large");
                if (nameCapped.length() != name.length())
                    nl.addListener(new OwnTextTooltip(name, skin));
                currGroup.addActor(nl);
                chars += nameCapped.length() + 1;
                if (i < names.length - 1) {
                    currGroup.addActor(new OwnLabel(", ", skin));
                    chars++;
                }
                if (i < names.length - 1 && chars > 35) {
                    focusNames.add(currGroup).left().row();
                    currGroup = new HorizontalGroup();
                    chars = 0;
                }
            }
            if (chars > 0)
                focusNames.add(currGroup).left();
        } else {
            focusNames.add(new OwnLabel(I18n.msg("gui.focusinfo.na"), skin));
        }
        dataTable.add(getLabel(I18n.msg("gui.focusinfo.names"))).left().padRight(pad20).padBottom(padBottom);
        dataTable.add(focusNames).left().padBottom(padBottom).row();
        if (names != null && names.length > 0) {
            exportData.put("names", String.join(", ", names));
        }
    }

    private void addCoordinates(FocusView object) {
        String deg = I18n.msg("gui.unit.deg");
        var focusRA = new OwnLabel("", skin, contentStyle);
        var focusDEC = new OwnLabel("", skin, contentStyle);
        Vector2D posSph = object.getPosSph();
        if (posSph != null && posSph.len() > 0f) {
            focusRA.setText(nf.format(posSph.x) + deg);
            focusDEC.setText(nf.format(posSph.y) + deg);
        } else {
            Coordinates.cartesianToSpherical(object.getAbsolutePosition(posQ), pos);

            focusRA.setText(nf.format(MathUtilsDouble.radDeg * pos.x % 360) + deg);
            focusDEC.setText(nf.format(MathUtilsDouble.radDeg * pos.y % 360) + deg);
        }
        addDataRow("gui.focusinfo.alpha", "alpha", focusRA, focusRA.getText().toString());
        addDataRow("gui.focusinfo.delta", "delta", focusDEC, focusDEC.getText().toString());
    }

    private void addProperMotions(FocusView object) {
        var focusMuAlpha = new OwnLabel(nf.format(object.getMuAlpha()) + " " + I18n.msg("gui.unit.masyr"), skin, contentStyle);
        var focusMuDelta = new OwnLabel(nf.format(object.getMuDelta()) + " " + I18n.msg("gui.unit.masyr"), skin, contentStyle);
        var focusRadVel = new OwnLabel("", skin, contentStyle);
        double rv = object.getRadialVelocity();
        if (Double.isFinite(rv)) {
            focusRadVel.setText(nf.format(object.getRadialVelocity()) + " " + I18n.msg("gui.unit.kms"));
        } else {
            focusRadVel.setText(I18n.msg("gui.focusinfo.na"));
        }
        addDataRow("gui.focusinfo.mualpha", "mu_alpha", focusMuAlpha, focusMuAlpha.getText().toString());
        addDataRow("gui.focusinfo.mudelta", "mu_delta", focusMuDelta, focusMuDelta.getText().toString());
        addDataRow("gui.focusinfo.radvel", "radial_velocity", focusRadVel, focusRadVel.getText().toString());
    }

    private void addRadius(FocusView object) {
        // Radius.
        var focusRadius = new OwnLabel("", skin, contentStyle);
        focusRadius.setText(GlobalResources.formatNumber(object.getRadius() * Constants.U_TO_KM) + " " + I18n.msg("gui.unit.km"));
        addDataRow("gui.focusinfo.radius", "radius", focusRadius, focusRadius.getText().toString());
    }

    private void addExtraSet(ParticleSet set,
                             IParticleRecord bean) {
        if (!bean.hasExtra()) {
            return;
        }
        var columnInfoList = set.columnInfoList;
        var map = bean.getExtra();
        var keys = map.keys();
        Array<UCD> arr = new Array<>();
        for (var ucd : keys) {
            arr.add(ucd);
        }
        arr.sort();
        for (var ucd : arr) {
            Object value = map.get(ucd);
            var columnGroup = new HorizontalGroup();
            columnGroup.space(7f);
            var columnLabel = new OwnLabel(TextUtils.capitalise(ucd.colName), skin, colNameStyle);
            var valueLabel = new OwnLabel(value != null ? value.toString() : I18n.msg("gui.focusinfo.na"), skin, contentStyle);

            ColumnInfo colInfo = null;
            if (columnInfoList != null) {
                for (var ci : columnInfoList) {
                    if (ci.getName().equalsIgnoreCase(ucd.colName)) {
                        colInfo = ci;
                        break;
                    }
                }
            }

            columnGroup.addActor(columnLabel);
            if (colInfo != null) {
                if (colInfo.getDescription() != null) {
                    // Desc.
                    var desc = new OwnLabel("[d]", skin, "default-pink");
                    desc.addListener(new OwnTextTooltip(colInfo.getDescription(), skin, 20));
                    columnGroup.addActor(desc);
                }
                if (colInfo.getUnitString() != null) {
                    // Units.
                    var units = new OwnLabel("[u]", skin, "default-pink");
                    units.addListener(new OwnTextTooltip(I18n.msg("gui.unit", colInfo.getUnitString()), skin, 20));
                    columnGroup.addActor(units);
                }
            }

            dataTable.add(columnGroup).left().padRight(pad20).padBottom(padBottom);
            dataTable.add(valueLabel).left().padBottom(padBottom).row();
            exportData.put(ucd.colName, valueLabel.getText().toString());
        }
    }

    private void addExtra(FocusView object) {
        if (object.getBase() != null && object.getBase().hasExtraAttributes()) {
            var map = object.getBase().getExtraAttributes();
            for (var entry : map.entries()) {
                dataTable.add(getLabel(TextUtils.capitalise(entry.key))).padBottom(padBottom).left();
                dataTable.add(entry.value.toString()).left().padBottom(padBottom).row();
                exportData.put(entry.key, entry.value.toString());
            }
        }
    }

    private OwnLabel getLabel(String text) {
        var label = new OwnLabel(text, skin, colNameStyle);
        label.setWidth(Math.max(label.getWidth(), 300f));
        return label;
    }

    /**
     * Adds a row to the local data table and records its value for the JSON export.
     *
     * @param labelKey    The i18n key of the row label.
     * @param exportKey   The English key to use in the export, or {@code null} to skip the export.
     * @param value       The actor to display as value.
     * @param exportValue The plain text to use in the export, or {@code null} to skip the export.
     */
    private void addDataRow(String labelKey,
                            String exportKey,
                            Actor value,
                            String exportValue) {
        dataTable.add(getLabel(I18n.msg(labelKey))).left().padRight(pad20).padBottom(padBottom);
        dataTable.add(value).left().padBottom(padBottom).row();
        if (exportKey != null && exportValue != null) {
            exportData.put(exportKey, exportValue);
        }
    }

    /**
     * Builds the JSON representation of the data currently shown in the window. Keys are always in
     * English, regardless of the current UI language.
     *
     * @return A JSON object as a string.
     */
    private String toJson() {
        var sb = new StringBuilder("{\n");
        int i = 0;
        for (var entry : exportData.entrySet()) {
            sb.append("  \"").append(TextUtils.escape(entry.getKey()))
              .append("\": \"").append(TextUtils.escape(entry.getValue())).append("\"");
            if (++i < exportData.size()) {
                sb.append(",");
            }
            sb.append("\n");
        }
        sb.append("}");
        return sb.toString();
    }

    /**
     * Copies the data currently shown in the window to the clipboard as a JSON object.
     */
    private void copyToClipboard() {
        Gdx.app.getClipboard().setContents(toJson());
        EventManager.publish(Event.POST_POPUP_NOTIFICATION, this, I18n.msg("gui.focusinfo.export.done"));
    }

    /**
     * Exports the data currently shown in the window to a JSON file in the data directory.
     */
    private void exportToFile() {
        var safeName = (currentObjectName == null ? "object" : currentObjectName)
                .replaceAll("[^a-zA-Z0-9._-]", "_");
        var filename = Instant.now().toString().replace(":", "-") + "_" + safeName + "_data.json";
        Path file = SysUtils.getExportDir().resolve(filename);

        try {
            // The export directory lives under the data directory, which the user can change at runtime.
            Files.createDirectories(file.getParent());
            try (var writer = new BufferedWriter(new OutputStreamWriter(
                    new FileOutputStream(file.toFile()), StandardCharsets.UTF_8))) {
                writer.write(toJson());
            }
        } catch (Exception e) {
            logger.error("Error exporting object data to file: " + file, e);
            EventManager.publish(Event.POST_POPUP_NOTIFICATION, this, I18n.msg("gui.focusinfo.export.error"), -1f);
            return;
        }
        EventManager.publish(Event.POST_POPUP_NOTIFICATION, this, I18n.msg("gui.focusinfo.export.ok", file.toAbsolutePath()), -1f);
    }

    /**
     * Launches a request to the Wikipedia API to get the information on the object with the given name.
     *
     * @param wikiName The Wikipedia name of the object.
     * @param listener The listener, for callbacks.
     */
    private void fetchWikipediaData(String wikiName,
                                    String languageCode,
                                    WikiDataListener listener) {
        getJSONData(getWikipediaAPISummaryURL(languageCode) + encodeWikipediaTitle(wikiName), listener);
    }

    /**
     * Creates an HTTP request and updates the Wikipedia info table accordingly with the result.
     *
     * @param url      The URL to use.
     * @param listener The callback listener.
     */
    private void getJSONData(String url,
                             WikiDataListener listener) {

        if (GaiaSky.settings().program.offlineMode) {
            listener.ko(I18n.msg("gui.system.offlinemode.tooltip"));
        } else {
            sendTrackedRequest(url, "json", new HttpResponseListener() {
                @Override
                public void handleHttpResponse(Net.HttpResponse httpResponse) {
                    if (httpResponse.getStatus().getStatusCode() == HttpStatus.SC_OK) {
                        // Ok
                        JsonValue root = reader.parse(httpResponse.getResultAsString());
                        GaiaSky.postRunnable(() -> listener.ok(root));
                    } else {
                        // Ko with code
                        var err = I18n.msg("gui.download.error.httpstatus", httpResponse.getStatus().getStatusCode());
                        GaiaSky.postRunnable(() -> listener.ko(err));
                        listener.ko(err);
                    }

                }

                @Override
                public void failed(Throwable t) {
                    // Failed
                    listener.ko();
                }

                @Override
                public void cancelled() {
                    // Cancelled
                    listener.ko();
                }
            });
        }
    }

    private class WikiDataListener {

        private final String wikiName;
        private Cell<?> imgCell;
        //private Cell moreInfoCell;
        private Texture currentImageTexture;

        public WikiDataListener(String wikiName) {
            this.wikiName = wikiName;
        }

        private void buildImage(Path imageFile) {
            GaiaSky.postRunnable(() -> {
                // Load image into texture
                try {
                    if (currentImageTexture != null) {
                        currentImageTexture.dispose();
                    }
                    currentImageTexture = new Texture(imageFile.toString());
                    Image thumbnailImage = new Image(currentImageTexture);
                    if (imgCell != null) {
                        imgCell.setActor(thumbnailImage);
                        recalculateWindowSize();
                    }
                } catch (Exception e) {
                    logger.error(e);
                }
            });
        }

        public void ok(JsonValue root) {
            if (!root.has("displaytitle")) {
                ko(I18n.msg("gui.wiki.attributemissing", "displaytitle"));
                return;
            }

            if (!me.hasParent() || !me.isVisible()) {
                return;
            }

            String title = TextUtils.html2text(root.getString("displaytitle"));
            getTitleLabel().setText(I18n.msg("gui.wiki.title", title));

            // Thumbnail
            if (root.has("thumbnail")) {
                JsonValue thumb = root.get("thumbnail");
                if (thumb.has("source")) {
                    // Get image
                    String thumbUrl = thumb.getString("source");
                    Path imageFile;
                    try {
                        URL turl = (new URI(thumbUrl)).toURL();
                        String filename = FilenameUtils.getName(turl.getPath());
                        Path cacheDir = SysUtils.getCacheDir();

                        imageFile = cacheDir.resolve(filename);

                        if (!Files.exists(imageFile) || !Files.isRegularFile(imageFile) || !Files.isReadable(imageFile)) {
                            // Download image file!
                            logger.info(I18n.msg("gui.download.starting", thumbUrl));
                            sendTrackedRequest(thumbUrl, "thumbnail", new HttpResponseListener() {
                                @Override
                                public void handleHttpResponse(Net.HttpResponse httpResponse) {
                                    if (httpResponse.getStatus().getStatusCode() == HttpStatus.SC_OK) {
                                        // Ok
                                        InputStream is = httpResponse.getResultAsStream();
                                        // Write to cache
                                        try (FileOutputStream outputStream = new FileOutputStream(imageFile.toString())) {
                                            int read;
                                            byte[] bytes = new byte[1024];

                                            while ((read = is.read(bytes)) != -1) {
                                                outputStream.write(bytes, 0, read);
                                            }
                                        } catch (IOException e) {
                                            logger.error(e);
                                        }
                                        // Convert to RGB if necessary
                                        try {
                                            if (ImageUtils.monochromeToRGB(imageFile.toFile())) {
                                                logger.info(I18n.msg("gui.wiki.imageconverted", imageFile.toString()));
                                            }
                                            // And send to UI
                                            buildImage(imageFile);
                                        } catch (Exception e) {
                                            logger.error(I18n.msg("error.wiki.rgbconversion", imageFile.toString()));
                                        }
                                    } else {
                                        // Ko with code
                                        logger.error(I18n.msg("error.wiki.thumbnail", thumbUrl));
                                    }
                                }

                                @Override
                                public void failed(Throwable t) {
                                    // Failed
                                    logger.error(I18n.msg("error.wiki.thumbnail", thumbUrl));
                                }

                                @Override
                                public void cancelled() {
                                    // Cancelled
                                    logger.error(I18n.msg("error.wiki.thumbnail", thumbUrl));
                                }
                            });
                        } else {
                            // Image already in local cache
                            buildImage(imageFile);
                        }
                    } catch (MalformedURLException | URISyntaxException e) {
                        logger.error("Error parsing thumbnail URL!");
                        logger.error(e);
                        return;
                    }
                }
            }

            // Title
            OwnLabel titleLabel = new OwnLabel(title, skin, "header-large");
            // Text
            if (!root.has("extract")) {
                ko(I18n.msg("gui.wiki.attributemissing", "extract"));
                return;
            }
            String text = TextUtils.html2text(root.getString("extract"));
            OwnLabel textLabel = new OwnLabel(text, skin, "big", 60);

            // Link
            Link wikiLink = null;
            if (root.has("content_urls")) {
                String link = root.get("content_urls").get("desktop").getString("page");
                wikiLink = new Link(TextUtils.capString(link, 50), skin, link);
            }
            if (linkCell != null && wikiLink != null) {
                linkCell.clearActor();
                linkCell.setActor(wikiLink).padTop(pad * 5f);
            }

            // Populate table
            wikiTable.add(titleLabel).left().colspan(2).padTop(pad * 3f).padBottom(pad * 3f).row();
            imgCell = wikiTable.add().left().padBottom(pad * 5f);
            wikiTable.add(textLabel).left().padBottom(pad * 5f).padLeft(pad * 3f).row();
            wikiTable.pack();
            recalculateWindowSize();
        }

        public void ko() {
            // Error getting data
            GaiaSky.postRunnable(() -> {
                String msg = I18n.msg("error.wiki.data", wikiName);
                wikiTable.add(new OwnLabel(msg, skin, "big"));
                wikiTable.pack();
                if (linkCell != null) {
                    linkCell.clearActor();
                }
                recalculateWindowSize();
            });
        }

        public void ko(String error) {
            // Error
            GaiaSky.postRunnable(() -> {
                wikiTable.add(new OwnLabel(error, skin, "big"));
                wikiTable.pack();
                recalculateWindowSize();
            });
        }

    }

    private void recalculateWindowSize() {
        mainTable.pack();
        scroll.setWidth(MathUtilsDouble.clamp(mainTable.getWidth() + scroll.getStyle().vScroll.getMinWidth(), 1200f, 3000f));
        scroll.setHeight(Math.min(mainTable.getHeight(), Gdx.graphics.getHeight() * 0.7f) + pad);
        scroll.setPosition(0, 0);
        pack();
    }


}

interface RedirectListener {
    void ok(String goodName);
}
