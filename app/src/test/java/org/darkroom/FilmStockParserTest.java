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
        assertEquals(22, count);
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

    @Test public void newProfilesProduceDistinctColorAndMonochromeLooks() throws Exception {
        FilmStock hp5 = readBuiltIn("hp5plus400");
        FilmStock ultramax = readBuiltIn("ultramax400");
        FilmStock tmax = readBuiltIn("tmax400");
        FilmStock gold = readBuiltIn("gold200");
        assertTrue(hp5.bw);
        assertFalse(ultramax.bw);
        assertTrue(DevelopSettings.forStock(hp5).grain > DevelopSettings.forStock(tmax).grain);
        assertTrue(DevelopSettings.forStock(ultramax).saturation > DevelopSettings.forStock(gold).saturation);

        int[] source = new int[256];
        java.util.Arrays.fill(source, 0xffc08040);
        int[] mono = develop(hp5, source);
        int[] color = develop(ultramax, source);
        int[] oldMono = develop(tmax, source);
        int[] oldColor = develop(gold, source);
        for (int pixel : mono) {
            assertEquals((pixel >> 16) & 255, (pixel >> 8) & 255);
            assertEquals((pixel >> 8) & 255, pixel & 255);
        }
        assertFalse(java.util.Arrays.equals(mono, oldMono));
        assertFalse(java.util.Arrays.equals(color, oldColor));
        assertNotEquals((color[0] >> 16) & 255, color[0] & 255);
    }

    @Test public void additionalProfilesDevelopWithExpectedColorMode() throws Exception {
        String[] ids = { "apx100", "vista200", "cine400d", "pro400h", "provia100f",
            "superia400", "velvia50", "fp4plus125", "kodachrome64", "ektar100",
            "plusx125", "trix400", "vision250d", "lomo800" };
        java.util.Set<String> monochrome = new java.util.HashSet<String>(
            java.util.Arrays.asList("apx100", "fp4plus125", "plusx125", "trix400"));
        int[] source = new int[256];
        java.util.Arrays.fill(source, 0xffc08040);
        for (String id : ids) {
            FilmStock stock = readBuiltIn(id);
            assertEquals(id, monochrome.contains(id), stock.bw);
            int[] output = develop(stock, source);
            assertEquals(256, output.length);
            for (int pixel : output) {
                if (stock.bw) {
                    assertEquals(id, (pixel >> 16) & 255, (pixel >> 8) & 255);
                    assertEquals(id, (pixel >> 8) & 255, pixel & 255);
                }
            }
            if (!stock.bw) assertNotEquals(id, (output[0] >> 16) & 255, output[0] & 255);
        }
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

    @Test public void catalogSortsAllFilmsByNameRatherThanProfileOrder() {
        FilmStock zebra = new FilmStock("z", "zebra", "");
        FilmStock apple = new FilmStock("a", "Apple", "");
        FilmStock appleLower = new FilmStock("b", "apple", "");
        zebra.order = 1;
        apple.order = 100;
        java.util.List<FilmStock> films = new java.util.ArrayList<FilmStock>();
        films.add(zebra);
        films.add(appleLower);
        films.add(apple);
        FilmCatalog.sortByName(films);
        assertEquals("a", films.get(0).id);
        assertEquals("b", films.get(1).id);
        assertEquals("z", films.get(2).id);
    }

    private static FilmStock read(String text) throws Exception {
        ByteArrayInputStream in = new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII));
        return FilmStock.read("custom.film", in, false);
    }

    private static FilmStock readBuiltIn(String id) throws Exception {
        File directory = new File("src/main/assets/films");
        if (!directory.isDirectory()) directory = new File("app/src/main/assets/films");
        FileInputStream in = new FileInputStream(new File(directory, id + ".film"));
        try {
            return FilmStock.read(id + ".film", in, true);
        } finally {
            in.close();
        }
    }

    private static int[] develop(FilmStock stock, int[] source) {
        int[] output = new int[source.length];
        new FilmLook(stock, DevelopSettings.forStock(stock), 9, 16, 16)
            .process(source, 16, 16, 0, 16, output, 0);
        return output;
    }
}
