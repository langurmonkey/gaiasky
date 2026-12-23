/*
 * Copyright (c) 2023-2025 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky;

import gaiasky.gui.window.ArchiveViewWindow;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

/**
 * Tests the parsing of TAP JSON responses: different member orderings and extra members across
 * services, missing rows, and error bodies.
 */
public class ArchiveTapParseTest {

    /** Shape returned by the GAVO data center: extra members before and between the columns. */
    private static final String GAVO = """
            {"contains": "table", "params": {"contains": "params"},
             "columns": [
               {"name": "hipno", "datatype": "int", "unit": "", "description": "Identifier (HIP number)"},
               {"name": "ra", "datatype": "double", "unit": "deg", "description": "Right ascension", "ucd": "pos.eq.ra"}
             ],
             "metadata": [{"name": "hipno", "datatype": "int"}, {"name": "ra", "datatype": "double"}],
             "data": [[20894, 67.1653]]}
            """;

    /** Shape returned by the ARI archive: columns first, then data. */
    private static final String ARI = """
            {"description": "Result table",
             "columns": [
               {"name": "source_id", "datatype": "long", "description": "Source identifier"},
               {"name": "ra", "datatype": "double", "unit": "deg", "description": "Right ascension"},
               {"name": "dec", "datatype": "double", "unit": null}
             ],
             "data": [[4657945638044289664, 1.0, -2.0]]}
            """;

    @Test
    public void gavoResponseWithExtraMembers() {
        var t = ArchiveViewWindow.parseTapJson(GAVO);
        assertArrayEquals(new String[]{"hipno", "ra"}, t[0]);
        assertArrayEquals(new String[]{"20894", "67.1653"}, t[1]);
        assertArrayEquals(new String[]{"Identifier (HIP number)", "Right ascension [deg]"}, t[2]);
    }

    @Test
    public void ariResponseWithDescriptionFirst() {
        var t = ArchiveViewWindow.parseTapJson(ARI);
        assertArrayEquals(new String[]{"source_id", "ra", "dec"}, t[0]);
        assertArrayEquals(new String[]{"4657945638044289664", "1.0", "-2.0"}, t[1]);
        // Null unit adds no bracket; null description becomes an empty string.
        assertArrayEquals(new String[]{"Source identifier", "Right ascension [deg]", ""}, t[2]);
    }

    @Test
    public void columnsUnderUnknownKeyAreStillFound() {
        // Layout where neither "columns" nor "metadata" is used.
        var t = ArchiveViewWindow.parseTapJson("""
                {"description": "Result table", "fields": [{"name": "a", "description": "A"}], "data": [["1"]]}
                """);
        assertArrayEquals(new String[]{"a"}, t[0]);
        assertArrayEquals(new String[]{"1"}, t[1]);
        assertArrayEquals(new String[]{"A"}, t[2]);
    }

    @Test
    public void emptyResultIsNotFound() {
        assertNull(ArchiveViewWindow.parseTapJson("""
                {"contains": "table", "columns": [{"name": "hipno", "description": "id"}], "data": []}
                """));
        // Missing data member is also no rows.
        assertNull(ArchiveViewWindow.parseTapJson("""
                {"columns": [{"name": "hipno", "description": "id"}]}
                """));
    }

    @Test(expected = IllegalArgumentException.class)
    public void errorMemberIsRejected() {
        ArchiveViewWindow.parseTapJson("{\"error\": \"Unknown table\"}");
    }

    @Test(expected = IllegalArgumentException.class)
    public void errorStatusIsRejected() {
        ArchiveViewWindow.parseTapJson("{\"QUERY_STATUS\": \"ERROR\", \"QUERY_STATUS_INFO\": \"Bad ADQL\"}");
    }

    @Test(expected = IllegalArgumentException.class)
    public void nonJsonBodyIsRejected() {
        ArchiveViewWindow.parseTapJson("<VOTABLE><INFO name=\"QUERY_STATUS\" value=\"ERROR\"/></VOTABLE>");
    }

    @Test(expected = IllegalArgumentException.class)
    public void missingColumnsIsRejected() {
        ArchiveViewWindow.parseTapJson("{\"data\": [[1]]}");
    }
}
