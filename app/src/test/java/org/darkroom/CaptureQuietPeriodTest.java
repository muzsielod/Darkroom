package org.darkroom;

import org.junit.Test;
import static org.junit.Assert.*;

public class CaptureQuietPeriodTest {
    @Test public void stableThenOneMinuteAndActivityInvalidatesAttempts() {
        CaptureQuietPeriod gate = new CaptureQuietPeriod(60000, 0);
        assertEquals(-1, gate.readyGeneration(100000));
        gate.activity(1000);
        gate.scanFinished(true, 1000);
        gate.scanFinished(false, 4000);
        assertEquals(1, gate.remaining(63999));
        long first = gate.readyGeneration(64000);
        assertTrue(first >= 0);
        assertFalse(gate.interrupted(first));
        gate.activity(65000);
        gate.scanFinished(true, 65000);
        assertTrue(gate.interrupted(first));
        assertEquals(-1, gate.readyGeneration(200000));
        gate.scanFinished(false, 200000);
        assertEquals(-1, gate.readyGeneration(259999));
        assertTrue(gate.readyGeneration(260000) > first);
    }

    @Test public void unreadableOrWritingCancelsEvenWithoutFileChange() {
        CaptureQuietPeriod gate = new CaptureQuietPeriod(60000, 0);
        gate.scanFinished(false, 0);
        long first = gate.readyGeneration(60000);
        gate.scanFinished(true, 60001);
        assertTrue(gate.interrupted(first));
        gate.scanFinished(false, 61000);
        assertEquals(-1, gate.readyGeneration(120999));
        assertTrue(gate.readyGeneration(121000) > first);
    }
}
