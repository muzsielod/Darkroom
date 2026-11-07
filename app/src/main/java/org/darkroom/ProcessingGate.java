/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

/** Interrupts an attempt whenever the main activity leaves the foreground. */
final class ProcessingGate {
    interface Cancellation { boolean isCancelled(); }
    private static boolean foreground;
    private static long generation;

    static synchronized void setForeground(boolean value) {
        if (foreground && !value) generation++;
        foreground = value;
        ProcessingGate.class.notifyAll();
    }

    static synchronized long awaitForeground(Cancellation cancellation) throws InterruptedException {
        while (!foreground && !cancellation.isCancelled()) ProcessingGate.class.wait(250);
        if (cancellation.isCancelled()) throw new InterruptedException("Processing cancelled");
        return generation;
    }

    static synchronized boolean interrupted(long started) {
        return !foreground || generation != started;
    }
}
