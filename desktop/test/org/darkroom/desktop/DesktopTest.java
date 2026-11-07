/* Darkroom - GPL-2.0-or-later. */
package org.darkroom.desktop;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import org.darkroom.DevelopSettings;
import org.darkroom.FilmStock;

public class DesktopTest {
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) throws Exception {
        List<FilmStock> films = Profiles.load(null);
        check(films.size() == 6, "six built-in profiles");
        Path temp = Files.createTempDirectory("darkroom-test-");
        try {
            Path custom = Files.createDirectory(temp.resolve("custom"));
            Files.write(custom.resolve("gold200.film"), "name=Custom Gold\ncontrast=1.5\n".getBytes(StandardCharsets.US_ASCII));
            List<FilmStock> overridden = Profiles.load(custom);
            check(overridden.size() == 6, "override keeps film count");
            check(overridden.stream().anyMatch(f -> f.id.equals("gold200") && f.name.equals("Custom Gold") && f.contrast == 1.5),
                "camera-format custom film overrides built-in");
            Files.write(custom.resolve("bad.film"), "highlightRolloff=101\n".getBytes(StandardCharsets.US_ASCII));
            try { Profiles.load(custom); throw new AssertionError("invalid film accepted"); }
            catch (IOException expected) { check(expected.getMessage().contains("bad.film"), "invalid film error"); }
            byte[] ppm = new byte[] { 'P','6','\n','2',' ','1','\n','2','5','5','\n', 1,2,3, 4,5,6 };
            BufferedImage decoded = RawDecoder.readPpm(new ByteArrayInputStream(ppm));
            check(decoded.getWidth() == 2 && (decoded.getRGB(1, 0) & 0xffffff) == 0x040506, "PPM decode");
            try { RawDecoder.readPpm(new ByteArrayInputStream(Arrays.copyOf(ppm, 12))); throw new AssertionError("truncated raw accepted"); }
            catch (IOException expected) { }
            BufferedImage photo = new BufferedImage(80, 60, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < 60; y++) for (int x = 0; x < 80; x++) photo.setRGB(x, y, (x * 3 << 16) | (y * 4 << 8) | 50);
            Path input = temp.resolve("sample.jpg");
            ImageIO.write(photo, "jpeg", input.toFile());
            byte[] original = Files.readAllBytes(input);
            for (FilmStock film : films) {
                Path result = Processor.develop(input, film, DevelopSettings.forStock(film), temp, temp.resolve("missing.exe"));
                BufferedImage img = ImageIO.read(result.toFile());
                check(img != null && img.getWidth() == 80 && img.getHeight() == 60, "full-resolution JPEG output");
            }
            FilmStock film = films.get(0);
            DevelopSettings altered = DevelopSettings.forStock(film);
            altered.grain = 100;
            altered.contrast = 0;
            check(Arrays.equals(FilmSettings.values(altered), FilmSettings.values(FilmSettings.copy(altered))), "settings copied");
            try { FilmSettings.from(new int[] {0, 0, 0, 0, 0, 0, 0, 101}); throw new AssertionError("invalid setting accepted"); }
            catch (IllegalArgumentException expected) { }
            Path result = Processor.develop(input, film, altered, temp, temp.resolve("missing.exe"));
            check(result.getFileName().toString().contains("-1.jpg"), "existing output preserved");
            check(!Arrays.equals(Files.readAllBytes(temp.resolve("sample-" + film.id + ".jpg")), Files.readAllBytes(result)),
                "custom settings change developed image");
            check(Arrays.equals(original, Files.readAllBytes(input)), "input unchanged");
            byte[] exif = {
                (byte) 0xff, (byte) 0xe1, 0, 34, 'E', 'x', 'i', 'f', 0, 0,
                'I', 'I', 42, 0, 8, 0, 0, 0, 1, 0,
                0x12, 0x01, 3, 0, 1, 0, 0, 0, 6, 0, 0, 0, 0, 0, 0, 0
            };
            ByteArrayOutputStream rotated = new ByteArrayOutputStream();
            rotated.write(original, 0, 2);
            rotated.write(exif);
            rotated.write(original, 2, original.length - 2);
            Path portrait = temp.resolve("portrait.jpg");
            Files.write(portrait, rotated.toByteArray());
            BufferedImage upright = ImageIO.read(Processor.develop(portrait, film, DevelopSettings.forStock(film), temp, temp.resolve("missing.exe")).toFile());
            check(upright.getWidth() == 60 && upright.getHeight() == 80, "JPEG EXIF rotation");
            Path invalid = temp.resolve("invalid.arw");
            Files.write(invalid, new byte[] {1, 2, 3});
            try { Processor.develop(invalid, film, DevelopSettings.forStock(film), temp, temp.resolve("missing.exe")); throw new AssertionError("missing decoder accepted"); }
            catch (IOException expected) { check(expected.getMessage().contains("decoder"), "missing decoder error"); }
            if (args.length == 2) {
                Path raw = temp.resolve("T\u00e9st Sony.ARW"), decoder = Path.of(args[1]);
                Files.copy(Path.of(args[0]), raw);
                byte[] before = java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(raw));
                BufferedImage rawImage = RawDecoder.decode(decoder, raw);
                check(rawImage.getWidth() == 6024 && rawImage.getHeight() == 4024, "Sony A7 full sensor resolution");
                rawImage = null;
                Path developed = Processor.develop(raw, film, DevelopSettings.forStock(film), temp, decoder);
                BufferedImage resultImage = ImageIO.read(developed.toFile());
                check(resultImage.getWidth() == 6024 && resultImage.getHeight() == 4024, "Sony RAW developed resolution");
                check(Arrays.equals(before, java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(raw))),
                    "RAW input unchanged");
                try { RawDecoder.decode(decoder, invalid); throw new AssertionError("invalid RAW accepted"); }
                catch (IOException expected) { check(expected.getMessage().contains("RAW decoding failed"), "decoder failure surfaced"); }
            }
            System.out.println("Desktop tests passed.");
        } finally {
            try (java.util.stream.Stream<Path> paths = Files.walk(temp)) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.delete(p); } catch (IOException e) { throw new RuntimeException(e); }
                });
            }
        }
    }
}
