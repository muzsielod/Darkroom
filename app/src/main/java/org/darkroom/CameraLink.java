/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

/** Conservative camera settings for built-in films; independent of JPEG development. */
final class CameraLink {
    interface Store {
        int size(int id);
        int attribute(int id);
        int read(int id);
        int write(int id, int value);
        int sync();
    }
    static final class Failure extends Exception {
        Failure(String message) { super(message); }
    }
    private static final int STYLE = 0x01070175, CONTRAST = 0x01070178,
        SATURATION = 0x01070187, SHARPNESS = 0x0107018a, EFFECT = 0x010706f1,
        WB_MODE = 0x01070019, WB_TEMP = 0x01070018, WB_TEMP_COPY = 0x01070684;
    private static final int STANDARD = 1, NEUTRAL = 3, PORTRAIT = 4, MONO = 6;
    private static final int AUTO_WB = 1, KELVIN_WB = 14;

    private static final class Mapping {
        final String id;
        final int style, kelvin;
        Mapping(String id, int style, int kelvin) {
            this.id = id;
            this.style = style;
            this.kelvin = kelvin;
        }
    }

    private static final Mapping[] MAPPINGS = {
        new Mapping("gold200", STANDARD, 5600),
        new Mapping("colorplus200", STANDARD, 5500),
        new Mapping("portra400", PORTRAIT, 5500),
        new Mapping("portra160", PORTRAIT, 5500),
        new Mapping("portra800", PORTRAIT, 5500),
        new Mapping("vista100", NEUTRAL, 5600),
        new Mapping("cine800t", NEUTRAL, 4000),
        new Mapping("tmax400", MONO, 0),
        new Mapping("hp5plus400", MONO, 0),
        new Mapping("delta3200", MONO, 0),
        new Mapping("acros100ii", MONO, 0),
        new Mapping("ultramax400", STANDARD, 5500),
        new Mapping("apx100", MONO, 0),
        new Mapping("vista200", NEUTRAL, 5600),
        new Mapping("cine400d", NEUTRAL, 5600),
        new Mapping("pro400h", PORTRAIT, 5500),
        new Mapping("provia100f", STANDARD, 5500),
        new Mapping("superia400", STANDARD, 5500),
        new Mapping("velvia50", STANDARD, 5500),
        new Mapping("fp4plus125", MONO, 0),
        new Mapping("kodachrome64", STANDARD, 5500),
        new Mapping("ektar100", STANDARD, 5500),
        new Mapping("plusx125", MONO, 0),
        new Mapping("trix400", MONO, 0),
        new Mapping("vision250d", NEUTRAL, 5600),
        new Mapping("lomo800", STANDARD, 5500)
    };

    private static Mapping mapping(String id) {
        for (Mapping m : MAPPINGS) if (m.id.equals(id)) return m;
        return null;
    }

    static boolean supported(String id) {
        return mapping(id) != null;
    }

    static void apply(Store store, String id, boolean bw) throws Failure {
        Mapping m = mapping(id);
        if (m == null || bw != (m.style == MONO)) {
            throw new Failure("Camera link is available only for unmodified built-in films.");
        }
        boolean fixedWb = m.kelvin != 0;
        int[] ids = fixedWb
            ? new int[] { EFFECT, STYLE, CONTRAST, SATURATION, SHARPNESS, WB_TEMP, WB_TEMP_COPY, WB_MODE }
            : new int[] { EFFECT, STYLE, CONTRAST, SATURATION, SHARPNESS, WB_MODE };
        int[] values = fixedWb
            ? new int[] { 0, m.style, 0, 0, 0, m.kelvin / 100, m.kelvin / 100, KELVIN_WB }
            : new int[] { 0, m.style, 0, 0, 0, AUTO_WB };
        int[] old = new int[ids.length];
        for (int i = 0; i < ids.length; i++) {
            int size = store.size(ids[i]), attr = store.attribute(ids[i]);
            if (size != 1 || attr < 0 || (attr & 1) != 0) {
                throw new Failure("Camera setting " + Integer.toHexString(ids[i])
                    + " is unavailable or read-only; nothing changed.");
            }
            old[i] = store.read(ids[i]);
            if (old[i] < 0) throw new Failure("Could not read camera setting "
                + Integer.toHexString(ids[i]) + "; nothing changed.");
        }
        int written = 0;
        for (int i = 0; i < ids.length; i++) {
            int rc = store.write(ids[i], values[i]);
            written = i + 1;
            if (rc != 0) {
                boolean restored = rollback(store, ids, old, written);
                throw new Failure("Camera setting " + Integer.toHexString(ids[i])
                    + " failed (" + rc + "). "
                    + (restored ? "Earlier changes restored." : "Restore camera settings manually."));
            }
        }
        if (store.sync() < 0) {
            boolean restored = rollback(store, ids, old, written);
            throw new Failure("Could not save camera settings. "
                + (restored ? "Earlier changes restored." : "Restore camera settings manually."));
        }
        for (int i = 0; i < ids.length; i++) {
            if (store.read(ids[i]) != values[i]) {
                boolean restored = rollback(store, ids, old, written);
                throw new Failure("Camera did not retain setting " + Integer.toHexString(ids[i]) + ". "
                    + (restored ? "Earlier changes restored." : "Restore camera settings manually."));
            }
        }
    }

    private static boolean rollback(Store store, int[] ids, int[] old, int written) {
        boolean ok = true;
        for (int i = written - 1; i >= 0; i--) {
            if (store.write(ids[i], old[i]) != 0) ok = false;
        }
        if (store.sync() < 0) ok = false;
        for (int i = 0; i < written; i++) if (store.read(ids[i]) != old[i]) ok = false;
        return ok;
    }
}
