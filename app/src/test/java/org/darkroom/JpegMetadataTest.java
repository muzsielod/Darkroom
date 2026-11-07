package org.darkroom;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.junit.Test;
import static org.junit.Assert.*;

public class JpegMetadataTest {
    @Test public void writesJpegWithFilmComment() throws Exception {
        FilmStock stock = new FilmStock("gold200", "Gold", "");
        stock.profileRevision = 2;
        DevelopSettings settings = DevelopSettings.forStock(stock);
        settings.halation = 0;
        String comment = Pipeline.filmComment(stock, settings, 16, 16);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        JpegWriter writer = new JpegWriter(output, 16, 16, 92, comment);
        int[] pixels = new int[256];
        java.util.Arrays.fill(pixels, 0xffc08040);
        writer.writeRows(pixels, 0, 16, 16);
        writer.finish();
        byte[] jpeg = output.toByteArray();
        String bytes = new String(jpeg, "ISO-8859-1");
        assertTrue(bytes.contains("Darkroom film=gold200; revision=2;"));
        assertTrue(bytes.contains("halation=0;"));
        assertTrue(bytes.contains("size=16x16"));
        assertEquals(0xff, jpeg[0] & 255);
        assertEquals(0xd8, jpeg[1] & 255);
        assertEquals(0xff, jpeg[jpeg.length - 2] & 255);
        assertEquals(0xd9, jpeg[jpeg.length - 1] & 255);
    }

    @Test public void encodesOddDimensionsAcrossMultipleRowWrites() throws Exception {
        int width = 19, height = 21;
        int[] pixels = new int[width * height];
        java.util.Arrays.fill(pixels, 0xffc08040);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        JpegWriter writer = new JpegWriter(output, width, height, 92);
        writer.writeRows(pixels, 0, width, 7);
        writer.writeRows(pixels, 7 * width, width, height - 7);
        writer.finish();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(output.toByteArray()));
        assertNotNull(image);
        assertEquals(width, image.getWidth());
        assertEquals(height, image.getHeight());
        int color = image.getRGB(width - 1, height - 1);
        assertTrue(Math.abs(((color >> 16) & 255) - 0xc0) < 8);
        assertTrue(Math.abs(((color >> 8) & 255) - 0x80) < 8);
        assertTrue(Math.abs((color & 255) - 0x40) < 8);
    }
}
