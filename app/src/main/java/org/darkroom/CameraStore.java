/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

/** One-byte access to the Sony settings store on supported cameras. */
final class CameraStore implements CameraLink.Store {
    private static native int nativeSize(int id);
    private static native int nativeAttribute(int id);
    private static native int nativeRead(int id);
    private static native int nativeWrite(int id, int value);
    private static native int nativeSync();

    static CameraStore open() throws CameraLink.Failure {
        try {
            Class<?> properties = Class.forName("com.sony.scalar.sysutil.ScalarProperties");
            Object model = properties.getMethod("getString", String.class).invoke(null, "model.name");
            Object version = properties.getMethod("getFirmwareVersion").invoke(null);
            if (!"ILCE-7".equals(model) || !"3.20".equals(String.valueOf(version))) {
                throw new CameraLink.Failure("Camera link supports only ILCE-7 firmware 3.20.");
            }
            System.loadLibrary("darkroom_camera");
            return new CameraStore();
        } catch (ClassNotFoundException e) {
            throw new CameraLink.Failure("Sony camera settings are unavailable.");
        } catch (Exception e) {
            throw new CameraLink.Failure("Could not identify the camera: " + e.toString());
        } catch (LinkageError e) {
            throw new CameraLink.Failure("Camera settings library is unavailable: " + e.toString());
        }
    }

    public int size(int id) { return nativeSize(id); }
    public int attribute(int id) { return nativeAttribute(id); }
    public int read(int id) { return nativeRead(id); }
    public int write(int id, int value) { return nativeWrite(id, value); }
    public int sync() { return nativeSync(); }
}
