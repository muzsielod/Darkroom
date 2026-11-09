package org.darkroom;

import org.junit.Test;
import java.io.File;
import java.io.FileInputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import static org.junit.Assert.*;

public class CameraLinkTest {
    static class Fake implements CameraLink.Store {
        Map<Integer, Integer> data = new HashMap<Integer, Integer>();
        int writes, failAt = -1, blocked = -1;
        public int size(int id) { return 1; }
        public int attribute(int id) { return id == blocked ? 1 : 0; }
        public int read(int id) { return data.containsKey(id) ? data.get(id) : 0; }
        public int write(int id, int value) {
            writes++;
            data.put(id, value);
            return writes == failAt ? -3 : 0;
        }
        public int sync() { return 0; }
    }

    @Test public void colorAndMonoAreMappedSeparately() throws Exception {
        Fake f = new Fake();
        CameraLink.apply(f, "tmax400", true);
        assertEquals(6, f.read(0x01070175));
        CameraLink.apply(f, "gold200", false);
        assertEquals(1, f.read(0x01070175));
        assertEquals(14, f.read(0x01070019));
    }

    @Test public void tungstenUsesBothVerifiedTemperatureSlots() throws Exception {
        Fake f = new Fake();
        CameraLink.apply(f, "cine800t", false);
        assertEquals(14, f.read(0x01070019));
        assertEquals(40, f.read(0x01070018));
        assertEquals(40, f.read(0x01070684));
    }

    @Test public void newFilmsUsePortraitOrMonochromeCameraSettings() throws Exception {
        for (String id : new String[] { "portra160", "portra800" }) {
            Fake f = new Fake();
            CameraLink.apply(f, id, false);
            assertEquals(id, 4, f.read(0x01070175));
            assertEquals(id, 55, f.read(0x01070018));
            assertEquals(id, 55, f.read(0x01070684));
        }
        for (String id : new String[] { "delta3200", "acros100ii" }) {
            Fake f = new Fake();
            CameraLink.apply(f, id, true);
            assertEquals(id, 6, f.read(0x01070175));
            assertEquals(id, 1, f.read(0x01070019));
            assertFalse(id, f.data.containsKey(0x01070018));
        }
    }

    @Test public void allBuiltInFilmsUseTheirOwnCameraMappings() throws Exception {
        String[] ids = { "gold200", "colorplus200", "portra400", "vista100", "cine800t", "tmax400", "hp5plus400", "ultramax400" };
        int[] styles = { 1, 1, 4, 3, 3, 6, 6, 1 };
        int[] temperatures = { 56, 55, 55, 56, 40, 0, 0, 55 };
        for (int i = 0; i < ids.length; i++) {
            Fake f = new Fake();
            CameraLink.apply(f, ids[i], styles[i] == 6);
            assertEquals(ids[i], styles[i], f.read(0x01070175));
            assertEquals(ids[i], 0, f.read(0x010706f1));
            assertEquals(ids[i], 0, f.read(0x01070178));
            assertEquals(ids[i], 0, f.read(0x01070187));
            assertEquals(ids[i], 0, f.read(0x0107018a));
            assertEquals(ids[i], temperatures[i] == 0 ? 1 : 14, f.read(0x01070019));
            if (temperatures[i] != 0) {
                assertEquals(ids[i], temperatures[i], f.read(0x01070018));
                assertEquals(ids[i], temperatures[i], f.read(0x01070684));
            } else {
                assertFalse(f.data.containsKey(0x01070018));
                assertFalse(f.data.containsKey(0x01070684));
            }
        }
    }

    @Test public void mismatchedMonochromeFlagIsRejectedBeforeWrites() throws Exception {
        for (String id : new String[] { "tmax400", "hp5plus400", "portra400", "ultramax400" }) {
            Fake f = new Fake();
            try { CameraLink.apply(f, id, "portra400".equals(id) || "ultramax400".equals(id)); fail(); }
            catch (CameraLink.Failure expected) { assertEquals(0, f.writes); }
        }
    }

    @Test public void everyBuiltInFilmHasAnExplicitCompatibleMapping() throws Exception {
        File directory = new File("src/main/assets/films");
        if (!directory.isDirectory()) directory = new File("app/src/main/assets/films");
        File[] films = directory.listFiles();
        assertNotNull("Built-in film assets not found", films);
        int count = 0;
        for (File file : films) {
            if (!file.getName().endsWith(".film")) continue;
            count++;
            Properties properties = new Properties();
            FileInputStream in = new FileInputStream(file);
            try { properties.load(in); } finally { in.close(); }
            String id = file.getName().substring(0, file.getName().length() - 5);
            assertTrue("Missing camera mapping for " + id, CameraLink.supported(id));
            CameraLink.apply(new Fake(), id, "true".equalsIgnoreCase(properties.getProperty("bw", "false").trim()));
        }
        assertTrue("No built-in films found", count > 0);
    }

    @Test public void readOnlyPreventsAnyWrite() throws Exception {
        Fake f = new Fake(); f.blocked = 0x01070175;
        try { CameraLink.apply(f, "gold200", false); fail(); }
        catch (CameraLink.Failure e) { assertTrue(e.getMessage().contains("nothing changed")); }
        assertEquals(0, f.writes);
    }

    @Test public void failedWriteRestoresEvenTheFailingSlot() throws Exception {
        Fake f = new Fake();
        f.data.put(0x01070175, 6);
        f.failAt = 2;
        try { CameraLink.apply(f, "gold200", false); fail(); }
        catch (CameraLink.Failure e) { assertTrue(e.getMessage().contains("restored")); }
        assertEquals(6, f.read(0x01070175));
    }

    @Test public void unsupportedFilmIsRejectedBeforeWrites() throws Exception {
        Fake f = new Fake();
        try { CameraLink.apply(f, "custom", false); fail(); }
        catch (CameraLink.Failure expected) { assertEquals(0, f.writes); }
    }
}
