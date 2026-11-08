/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.content.Context;
import android.os.PowerManager;
import java.io.IOException;

final class ScreenWake {
    interface Lock {
        void acquire();
        void release();
    }

    interface Work {
        void run() throws IOException, InterruptedException;
    }

    static void run(boolean enabled, Lock lock, Work work) throws IOException, InterruptedException {
        if (!enabled) {
            work.run();
            return;
        }
        lock.acquire();
        try {
            work.run();
        } finally {
            lock.release();
        }
    }

    static Lock create(Context context) {
        PowerManager manager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        final PowerManager.WakeLock wake = manager.newWakeLock(
            PowerManager.SCREEN_DIM_WAKE_LOCK, "Darkroom:develop-screen");
        return new Lock() {
            public void acquire() { wake.acquire(); }
            public void release() { if (wake.isHeld()) wake.release(); }
        };
    }

    private ScreenWake() {}
}
