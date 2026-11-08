/* Darkroom - GPL-2.0-or-later. */
package org.darkroom.desktop;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Converts the approved PNG into the multi-resolution Windows icon. */
public final class CameraIcon {
    private static final int[] SIZES = {16, 24, 32, 48, 64, 128, 256};

    static BufferedImage scaled(BufferedImage source, int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(source, 0, 0, size, size, null);
        } finally { g.dispose(); }
        return image;
    }

    static java.util.List<java.awt.Image> windowIcons(BufferedImage source) {
        java.util.List<java.awt.Image> images = new java.util.ArrayList<>();
        for (int size : SIZES) images.add(scaled(source, size));
        return images;
    }

    private static void little16(DataOutputStream out, int value) throws IOException {
        out.writeByte(value); out.writeByte(value >>> 8);
    }
    private static void little32(DataOutputStream out, int value) throws IOException {
        little16(out, value); little16(out, value >>> 16);
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) throw new IllegalArgumentException("Expected source PNG and ICO output paths");
        BufferedImage source = ImageIO.read(Path.of(args[0]).toFile());
        if (source == null || source.getWidth() != source.getHeight()) throw new IOException("Invalid square icon PNG");
        byte[][] frames = new byte[SIZES.length][];
        for (int i = 0; i < SIZES.length; i++) {
            BufferedImage image = scaled(source, SIZES[i]);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (!ImageIO.write(image, "png", bytes)) throw new IOException("PNG encoder unavailable");
            frames[i] = bytes.toByteArray();
        }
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
