package org.darkroom;

import android.content.SharedPreferences;
import java.io.IOException;
import java.lang.reflect.Proxy;
import org.junit.Test;
import static org.junit.Assert.*;

public class ScreenWakeTest {
    private static class FakeLock implements ScreenWake.Lock {
        int acquired, released;
        public void acquire() { acquired++; }
        public void release() { released++; }
    }

    @Test public void disabledRunsWithoutAcquiring() throws Exception {
        final boolean[] ran = { false };
        FakeLock lock = new FakeLock();
        ScreenWake.run(false, lock, new ScreenWake.Work() {
            public void run() { ran[0] = true; }
        });
        assertTrue(ran[0]);
        assertEquals(0, lock.acquired);
        assertEquals(0, lock.released);
    }

    @Test public void enabledHoldsLockDuringWorkAndReleasesIt() throws Exception {
        final FakeLock lock = new FakeLock();
        ScreenWake.run(true, lock, new ScreenWake.Work() {
            public void run() {
                assertEquals(1, lock.acquired);
                assertEquals(0, lock.released);
            }
        });
        assertEquals(1, lock.released);
    }

    @Test public void releasesOnFailureAndCancellation() throws Exception {
        for (final boolean cancelled : new boolean[] { false, true }) {
            FakeLock lock = new FakeLock();
            try {
                ScreenWake.run(true, lock, new ScreenWake.Work() {
                    public void run() throws IOException, InterruptedException {
                        if (cancelled) throw new InterruptedException("cancelled");
                        throw new IOException("worker failed");
                    }
                });
                fail("Expected worker failure");
            } catch (IOException e) {
                assertFalse(cancelled);
            } catch (InterruptedException e) {
                assertTrue(cancelled);
            }
            assertEquals(1, lock.acquired);
            assertEquals(1, lock.released);
        }
    }

    @Test public void settingDefaultsOff() {
        SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] { SharedPreferences.class },
            (proxy, method, args) -> {
                if ("getBoolean".equals(method.getName())) {
                    assertEquals("keepScreenOn", args[0]);
                    return args[1];
                }
                throw new UnsupportedOperationException(method.getName());
            });
        assertFalse(Prefs.keepScreenOn(prefs));
    }
}
