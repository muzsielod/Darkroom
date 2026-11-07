package org.darkroom;

import org.junit.Test;
import java.util.HashMap;
import java.util.Map;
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
        assertEquals(1, f.read(0x01070019));
    }

    @Test public void tungstenUsesBothVerifiedTemperatureSlots() throws Exception {
        Fake f = new Fake();
        CameraLink.apply(f, "cine800t", false);
        assertEquals(14, f.read(0x01070019));
        assertEquals(40, f.read(0x01070018));
        assertEquals(40, f.read(0x01070684));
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
