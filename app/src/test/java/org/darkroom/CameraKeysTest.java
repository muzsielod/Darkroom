package org.darkroom;

import android.view.KeyEvent;
import org.junit.Test;
import static org.junit.Assert.*;

public class CameraKeysTest {
    @Test public void sonyScanCodesMapOnlyUnknownKeys() {
        assertEquals(KeyEvent.KEYCODE_DEL, CameraKeys.effective(KeyEvent.KEYCODE_UNKNOWN, 595));
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, CameraKeys.effective(KeyEvent.KEYCODE_UNKNOWN, 634));
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, CameraKeys.effective(KeyEvent.KEYCODE_UNKNOWN, 635));
        assertEquals(KeyEvent.KEYCODE_UNKNOWN, CameraKeys.effective(KeyEvent.KEYCODE_UNKNOWN, 123));
        assertEquals(KeyEvent.KEYCODE_ENTER, CameraKeys.effective(KeyEvent.KEYCODE_ENTER, 595));
    }

    @Test public void shutterIsSeparateFromNavigationAndUnknownKeys() {
        assertTrue(CameraKeys.isShutter(KeyEvent.KEYCODE_UNKNOWN, 516));
        assertTrue(CameraKeys.isShutter(KeyEvent.KEYCODE_UNKNOWN, 517));
        assertFalse(CameraKeys.isShutter(KeyEvent.KEYCODE_UNKNOWN, 595));
        assertFalse(CameraKeys.isShutter(KeyEvent.KEYCODE_ENTER, 516));
        assertTrue(CameraKeys.isBack(KeyEvent.KEYCODE_DEL));
        assertTrue(CameraKeys.isSelect(KeyEvent.KEYCODE_ENTER));
        assertFalse(CameraKeys.isBack(KeyEvent.KEYCODE_UNKNOWN));
    }
}
