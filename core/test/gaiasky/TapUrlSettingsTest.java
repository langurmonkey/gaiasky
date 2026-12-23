/*
 * Copyright (c) 2023-2025 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import gaiasky.util.Settings.ProgramSettings.UrlSettings;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Tests the TAP query templates: defaults, normalization and ordering of the last endpoint that
 * answered.
 */
public class TapUrlSettingsTest {

    private static UrlSettings readYaml(String yaml) throws Exception {
        return new ObjectMapper(new YAMLFactory()).readValue(yaml, UrlSettings.class);
    }

    @Test
    public void defaultsAreUsedWhenNothingValidIsGiven() {
        var url = new UrlSettings();
        assertEquals(2, url.tapGaia.length);
        assertEquals(2, url.tapHip.length);

        url.setTapGaia(null);
        url.setTapHip(new String[]{});
        assertEquals(2, url.tapGaia.length);
        assertEquals(2, url.tapHip.length);
    }

    @Test
    public void oldConfigWithTapBaseUrlIsIgnored() throws Exception {
        // Configs without the tapGaia/tapHip keys get the defaults, and the old 'tap' key is ignored.
        var url = readYaml("tap: https://gaia.ari.uni-heidelberg.de/tap\n");
        assertEquals(2, url.tapGaia.length);
        assertEquals(2, url.tapHip.length);
        assertArrayEquals(UrlSettings.DEFAULT_TAP_GAIA, url.tapGaia);
        assertArrayEquals(UrlSettings.DEFAULT_TAP_HIP, url.tapHip);
    }

    @Test
    public void yamlListsAreNormalized() throws Exception {
        var url = readYaml("""
                tapGaia:
                  - " https://example.org/tap?QUERY=SELECT+*+WHERE+id=%%ID%% "
                  - https://example.org/tap?QUERY=SELECT+*
                  - https://example.org/tap?QUERY=SELECT+*+WHERE+id=%%ID%%
                """);
        assertArrayEquals(new String[]{"https://example.org/tap?QUERY=SELECT+*+WHERE+id=%%ID%%"}, url.tapGaia);
        // Untouched list keeps the defaults.
        assertArrayEquals(UrlSettings.DEFAULT_TAP_HIP, url.tapHip);
    }

    @Test
    public void templatesWithoutPlaceholderOrSchemeAreDropped() {
        var url = new UrlSettings();
        url.setTapGaia(new String[]{
                "  https://example.org/tap?QUERY=SELECT+*+WHERE+id=%%ID%%  ",
                // No placeholder.
                "https://example.org/tap?QUERY=SELECT+*",
                // Bad scheme.
                "ftp://example.org/tap?id=%%ID%%",
                "",
                null,
                // Duplicate.
                "https://example.org/tap?QUERY=SELECT+*+WHERE+id=%%ID%%"
        });
        assertArrayEquals(new String[]{"https://example.org/tap?QUERY=SELECT+*+WHERE+id=%%ID%%"}, url.tapGaia);
    }

    @Test
    public void serializationRoundTrip() throws Exception {
        var mapper = new ObjectMapper(new YAMLFactory());
        var url = new UrlSettings();
        url.versionCheck = "https://codeberg.org/api/v1/repos/gaiasky/gaiasky/tags";
        url.setLastTapGaia(url.tapGaia[1]);
        String yaml = mapper.writeValueAsString(url);
        // Runtime-only state does not leak into the file.
        assertFalse(yaml.contains("lastTapGaia"));
        assertFalse(yaml.contains("tapGaiaTemplates"));
        assertTrue(yaml.contains("tapGaia"));
        assertTrue(yaml.contains("tapHip"));
        // The templates survive a save and load.
        var back = mapper.readValue(yaml, UrlSettings.class);
        assertArrayEquals(UrlSettings.DEFAULT_TAP_GAIA, back.tapGaia);
        assertArrayEquals(UrlSettings.DEFAULT_TAP_HIP, back.tapHip);
        assertNull(back.lastTapGaia);
    }

    @Test
    public void lastGoodTemplateIsTriedFirst() {
        var url = new UrlSettings();
        var second = url.tapGaia[1];
        url.setLastTapGaia(second);
        var ordered = url.getTapGaiaTemplates();
        assertEquals(second, ordered[0]);
        assertEquals(url.tapGaia[0], ordered[1]);
        assertEquals(2, ordered.length);
    }

    @Test
    public void lastGoodTemplateNoLongerConfiguredIsIgnored() {
        var url = new UrlSettings();
        url.setLastTapHip("https://other.example.org/tap?id=%%ID%%");
        var ordered = url.getTapHipTemplates();
        assertEquals(url.tapHip[0], ordered[0]);
        assertEquals(url.tapHip[1], ordered[1]);
        assertEquals(2, ordered.length);
    }
}
