package org.darkroom;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class PipelineRowsTest {
    @Test public void stripProcessingMatchesWholeImageEncoding() throws Exception {
        int width = 17, height = 39;
        int[] pixels = new int[width * height];
        Random random = new Random(23);
        for (int i = 0; i < pixels.length; i++) pixels[i] = random.nextInt() | 0xff000000;
        FilmStock stock = new FilmStock("test", "Test", "");
        stock.grainColor = 0.6;
        DevelopSettings settings = new DevelopSettings();
        int[] rendered = new int[pixels.length];
        new FilmLook(stock, settings, 17, width, height)
            .process(pixels, width, height, 0, height, rendered, 0);

        ByteArrayOutputStream expected = new ByteArrayOutputStream();
        JpegWriter wholeWriter = new JpegWriter(expected, width, height, 92);
        wholeWriter.writeRows(rendered, 0, width, height);
        wholeWriter.finish();

        ByteArrayOutputStream actual = new ByteArrayOutputStream();
        JpegWriter stripWriter = new JpegWriter(actual, width, height, 92);
        RecordingProgress progress = new RecordingProgress();
        writeRows(source(width, height, pixels), new FilmLook(stock, settings, 17, width, height),
            stripWriter, progress);
        stripWriter.finish();
        assertArrayEquals(expected.toByteArray(), actual.toByteArray());
        assertTrue(progress.stages.contains("Processing pause"));
        assertEquals(Integer.valueOf(95), progress.percentages.get(progress.percentages.size() - 1));
    }

    @Test public void cancellationStopsBeforeReadingRows() throws Exception {
        int[] pixels = new int[16];
        RecordingProgress progress = new RecordingProgress();
        progress.cancelled = true;
        try {
            writeRows(source(4, 4, pixels),
                new FilmLook(new FilmStock("test", "Test", ""), new DevelopSettings(), 1, 4, 4),
                new JpegWriter(new ByteArrayOutputStream(), 4, 4, 92), progress);
            fail("Expected cancellation");
        } catch (InvocationTargetException e) {
            assertTrue(e.getCause() instanceof InterruptedException);
        }
    }

    @Test public void cancellationDuringProcessingPauseStopsBeforeNextStrip() throws Exception {
        int width = 17, height = 100;
        int[] pixels = new int[width * height];
        final List<String> stages = new ArrayList<String>();
        Pipeline.Progress progress = new Pipeline.Progress() {
            public void onStage(String stage, int percent) { stages.add(stage); }
            public boolean isCancelled() { return stages.contains("Processing pause"); }
        };
        try {
            writeRows(source(width, height, pixels),
                new FilmLook(new FilmStock("test", "Test", ""), new DevelopSettings(), 1, width, height),
                new JpegWriter(new ByteArrayOutputStream(), width, height, 92), progress);
            fail("Expected cancellation during processing pause");
        } catch (InvocationTargetException e) {
            assertTrue(e.getCause() instanceof InterruptedException);
            assertEquals("Processing pause", stages.get(stages.size() - 1));
        }
    }

    private static Object source(final int width, final int height, final int[] pixels) throws Exception {
        Class<?> type = Class.forName("org.darkroom.Pipeline$PixelSource");
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
            new InvocationHandler() {
                public Object invoke(Object proxy, Method method, Object[] args) {
                    if ("width".equals(method.getName())) return width;
                    if ("height".equals(method.getName())) return height;
                    if ("readRows".equals(method.getName())) {
                        int top = (Integer) args[0], rows = (Integer) args[1];
                        System.arraycopy(pixels, top * width, (int[]) args[2], 0, rows * width);
                        return null;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
            });
    }

    private static void writeRows(Object source, FilmLook look, JpegWriter writer, Pipeline.Progress progress)
            throws Exception {
        Method method = Pipeline.class.getDeclaredMethod("writeDevelopedRows",
            Class.forName("org.darkroom.Pipeline$PixelSource"), FilmLook.class, DateImprint.class,
            JpegWriter.class, Pipeline.Progress.class);
        method.setAccessible(true);
        method.invoke(null, source, look, null, writer, progress);
    }

    private static final class RecordingProgress implements Pipeline.Progress {
        final List<String> stages = new ArrayList<String>();
        final List<Integer> percentages = new ArrayList<Integer>();
        boolean cancelled;
        public void onStage(String stage, int percent) {
            stages.add(stage);
            percentages.add(percent);
        }
        public boolean isCancelled() { return cancelled; }
    }
}
