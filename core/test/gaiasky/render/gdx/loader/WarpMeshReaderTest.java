/*
 * Copyright (c) 2026 Gaia Sky - All rights reserved.
 *  This file is part of Gaia Sky, which is released under the Mozilla Public License 2.0.
 *  You may use, distribute and modify this code under the terms of MPL2.
 *  See the file LICENSE.md in the project root for full license details.
 */

package gaiasky.render.gdx.loader;

import com.badlogic.gdx.files.FileHandle;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * The ASCII warp mesh reader used to split on raw lines, so any leading whitespace produced an empty
 * first token, a blank line aborted the load, and a file with the wrong number of nodes produced a
 * mesh that silently misindexed. These tests pin the tolerant parsing and the validation.
 */
public class WarpMeshReaderTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private FileHandle write(String content) throws IOException {
        File file = folder.newFile();
        Files.writeString(file.toPath(), content);
        return new FileHandle(file);
    }

    private static String nodes(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append("0.5 0.5 0.5 0.5 1.0\n");
        }
        return sb.toString();
    }

    @Test
    public void readsWellFormedMesh() throws IOException {
        var mesh = WarpMeshReader.readWarpMeshAscii(write("1\n2 2\n" + nodes(4)));
        Assert.assertNotNull(mesh);
        Assert.assertEquals(2, mesh.nx);
        Assert.assertEquals(2, mesh.ny);
        Assert.assertEquals(4, mesh.nodes.size());
    }

    @Test
    public void toleratesLeadingWhitespaceAndBlankLines() throws IOException {
        String content = "1\n  2   2\n\n" + "  0.5 0.5 0.5 0.5 1.0\n" + nodes(3) + "\n";
        var mesh = WarpMeshReader.readWarpMeshAscii(write(content));
        Assert.assertEquals(4, mesh.nodes.size());
    }

    @Test
    public void rejectsWrongNodeCount() throws IOException {
        try {
            WarpMeshReader.readWarpMeshAscii(write("1\n2 2\n" + nodes(3)));
            Assert.fail("Expected an exception for a 2x2 grid with 3 nodes");
        } catch (RuntimeException e) {
            Assert.assertTrue(e.getMessage().contains("nodes"));
        }
    }

    @Test
    public void rejectsShortNodeLine() throws IOException {
        try {
            WarpMeshReader.readWarpMeshAscii(write("1\n2 2\n" + nodes(3) + "0.5 0.5\n"));
            Assert.fail("Expected an exception for a node with fewer than 5 values");
        } catch (RuntimeException e) {
            Assert.assertTrue(e.getMessage().contains("5 values"));
        }
    }

    @Test
    public void rejectsDegenerateGrid() throws IOException {
        try {
            WarpMeshReader.readWarpMeshAscii(write("1\n1 1\n0.5 0.5 0.5 0.5 1.0\n"));
            Assert.fail("Expected an exception for a 1x1 grid");
        } catch (RuntimeException e) {
            Assert.assertTrue(e.getMessage().contains("2x2"));
        }
    }
}
