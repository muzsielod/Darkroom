package org.darkroom;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.Test;
import static org.junit.Assert.*;

public class JpegMetadataTest {
    @Test public void writesReadableJpegWithFilmComment() throws Exception {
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
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(jpeg));
        assertNotNull(decoded);
        assertEquals(16, decoded.getWidth());
        assertEquals(16, decoded.getHeight());
    }
}
