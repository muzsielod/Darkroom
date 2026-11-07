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

    static boolean supported(String id) {
        return "gold200".equals(id) || "colorplus200".equals(id)
            || "portra400".equals(id) || "vista100".equals(id)
            || "cine800t".equals(id) || "tmax400".equals(id);
    }

    static void apply(Store store, String id, boolean bw) throws Failure {
        if (!supported(id) || bw != "tmax400".equals(id)) {
            throw new Failure("Camera link is available only for unmodified built-in films.");
        }
        boolean tungsten = "cine800t".equals(id);
        int[] ids = tungsten
            ? new int[] { EFFECT, STYLE, CONTRAST, SATURATION, SHARPNESS, WB_TEMP, WB_TEMP_COPY, WB_MODE }
            : new int[] { EFFECT, STYLE, CONTRAST, SATURATION, SHARPNESS, WB_MODE };
        int[] values = tungsten
            ? new int[] { 0, 1, 0, 0, 0, 40, 40, 14 }
            : new int[] { 0, bw ? 6 : 1, 0, 0, 0, 1 };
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
