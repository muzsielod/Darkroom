package org.darkroom;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class FilmStockParserTest {
    @Test public void allBuiltInProfilesParse() throws Exception {
        File directory = new File("src/main/assets/films");
        if (!directory.isDirectory()) directory = new File("app/src/main/assets/films");
        File[] files = directory.listFiles();
        assertNotNull(files);
        int count = 0;
        for (File file : files) {
            if (!file.getName().endsWith(".film")) continue;
            FileInputStream in = new FileInputStream(file);
            try {
                FilmStock stock = FilmStock.read(file.getName(), in, true);
                assertTrue(stock.builtIn);
                assertEquals(file.getName().substring(0, file.getName().length() - 5), stock.id);
                assertFalse(stock.name.isEmpty());
                count++;
            } finally {
                in.close();
            }
        }
        assertEquals(6, count);
    }

    @Test public void customProfileUsesSameParserAndLegacyDefaults() throws Exception {
        FilmStock stock = read("name=Custom\ncontrast=1.2\ngrain=0.6\nbw=true\n");
        assertEquals("custom", stock.id);
        assertEquals("Custom", stock.name);
        assertFalse(stock.builtIn);
        assertTrue(stock.bw);
        assertEquals(1.2, stock.contrast, 0.0001);
        assertEquals(0.6, stock.grain, 0.0001);
        assertEquals(0, stock.highlightRolloff);
        assertEquals(1, stock.profileRevision);
    }

    @Test public void invalidProfileValuesAreRejected() throws Exception {
        for (String value : new String[] {
                "profileRevision=0", "profileRevision=NaN", "highlightRolloff=101", "grain=invalid" }) {
            try {
                read(value);
                fail("Expected invalid profile to fail: " + value);
            } catch (IllegalArgumentException expected) {
                assertNotNull(expected.getMessage());
            }
        }
    }

    private static FilmStock read(String text) throws Exception {
        ByteArrayInputStream in = new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII));
        return FilmStock.read("custom.film", in, false);
    }
}
