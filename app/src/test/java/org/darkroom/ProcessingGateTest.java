package org.darkroom;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProcessingGateTest {
    @Test public void backgroundInvalidatesAttemptEvenAfterImmediateReturn() throws Exception {
        ProcessingGate.setForeground(true);
        long start = ProcessingGate.awaitForeground(new ProcessingGate.Cancellation() {
            public boolean isCancelled() { return false; }
        });
        assertFalse(ProcessingGate.interrupted(start));
        ProcessingGate.setForeground(false);
        ProcessingGate.setForeground(true);
        assertTrue(ProcessingGate.interrupted(start));
        assertFalse(ProcessingGate.interrupted(ProcessingGate.awaitForeground(new ProcessingGate.Cancellation() {
            public boolean isCancelled() { return false; }
        })));
        ProcessingGate.setForeground(false);
    }

    @Test public void waitsForForeground() throws Exception {
        ProcessingGate.setForeground(false);
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch finished = new CountDownLatch(1);
        final AtomicLong generation = new AtomicLong(-1);
        Thread worker = new Thread(new Runnable() {
            public void run() {
                started.countDown();
                try {
                    generation.set(ProcessingGate.awaitForeground(new ProcessingGate.Cancellation() {
                        public boolean isCancelled() { return false; }
                    }));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    finished.countDown();
                }
            }
        });
        worker.start();
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS));
            assertFalse(finished.await(100, TimeUnit.MILLISECONDS));
            ProcessingGate.setForeground(true);
            assertTrue(finished.await(2, TimeUnit.SECONDS));
            assertFalse(ProcessingGate.interrupted(generation.get()));
        } finally {
            ProcessingGate.setForeground(false);
            worker.interrupt();
            worker.join(2000);
        }
    }
}
