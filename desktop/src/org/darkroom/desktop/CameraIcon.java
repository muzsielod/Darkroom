/* Darkroom - GPL-2.0-or-later. */
package org.darkroom.desktop;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Original vintage SLR artwork, also used to generate the Windows executable icon. */
public final class CameraIcon {
    private static final int[] SIZES = {16, 24, 32, 48, 64, 128, 256};

    private static BufferedImage draw(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.scale(size / 256.0, size / 256.0);
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, 256, 256);

            Path2D camera = new Path2D.Double();
            camera.moveTo(32, 91);
            camera.lineTo(72, 91);
            camera.lineTo(89, 67);
            camera.lineTo(117, 67);
            camera.lineTo(126, 54);
            camera.lineTo(150, 54);
            camera.lineTo(162, 67);
            camera.lineTo(173, 91);
            camera.lineTo(220, 91);
            camera.quadTo(231, 91, 231, 102);
            camera.lineTo(231, 184);
            camera.quadTo(231, 196, 220, 196);
            camera.lineTo(35, 196);
            camera.quadTo(25, 196, 25, 184);
            camera.lineTo(25, 102);
            camera.quadTo(25, 91, 32, 91);
            camera.closePath();
            g.setColor(new Color(179, 24, 31));
            g.fill(camera);
            g.setColor(new Color(255, 235, 201));
            g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D line = new Path2D.Double();
            line.moveTo(32, 196);
            line.quadTo(25, 193, 25, 184);
            line.lineTo(25, 102);
            line.quadTo(25, 91, 32, 91);
            line.lineTo(72, 91);
            line.lineTo(89, 67);
            line.lineTo(117, 67);
            line.lineTo(126, 54);
            line.lineTo(150, 54);
            line.lineTo(162, 67);
            line.lineTo(173, 91);
            line.lineTo(220, 91);
            line.quadTo(231, 91, 231, 102);
            line.lineTo(231, 184);
            line.quadTo(231, 196, 220, 196);
            line.lineTo(128, 196);
            line.lineTo(128, 187);
            for (int i = 1; i <= 360; i++) {
                double angle = Math.PI / 2 + i * Math.PI * 4 / 360;
                double radius = 47 - i * 36.0 / 360;
                line.lineTo(128 + radius * Math.cos(angle), 140 + radius * Math.sin(angle));
            }
            g.draw(line);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static void little16(DataOutputStream out, int value) throws IOException {
        out.writeByte(value); out.writeByte(value >>> 8);
    }
    private static void little32(DataOutputStream out, int value) throws IOException {
        little16(out, value); little16(out, value >>> 16);
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) throw new IllegalArgumentException("Expected PNG and ICO output paths");
        byte[][] frames = new byte[SIZES.length][];
        for (int i = 0; i < SIZES.length; i++) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (!ImageIO.write(draw(SIZES[i]), "png", bytes)) throw new IOException("PNG encoder unavailable");
            frames[i] = bytes.toByteArray();
        }
        Files.write(Path.of(args[0]), frames[frames.length - 1]);
        try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(Path.of(args[1])))) {
            little16(out, 0); little16(out, 1); little16(out, frames.length);
            int offset = 6 + frames.length * 16;
            for (int i = 0; i < frames.length; i++) {
                int dimension = SIZES[i] == 256 ? 0 : SIZES[i];
                out.writeByte(dimension); out.writeByte(dimension);
                out.writeByte(0); out.writeByte(0);
                little16(out, 1); little16(out, 32);
                little32(out, frames[i].length); little32(out, offset);
                offset += frames[i].length;
            }
            for (byte[] frame : frames) out.write(frame);
        }
    }
}
