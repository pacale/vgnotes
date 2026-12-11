package com.notebelle.engine.ink

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StylusInputKeyCodeTest {

    @Test
    fun classifiesStandardAndCustomStylusKeyCodes() {
        // Android 14+ standard stylus keycodes.
        assertEquals(StylusButtonSlot.PRIMARY, StylusInput.classifyStylusKeyCode(StylusInput.KEYCODE_STYLUS_BUTTON_PRIMARY))
        assertEquals(StylusButtonSlot.PRIMARY, StylusInput.classifyStylusKeyCode(StylusInput.KEYCODE_STYLUS_BUTTON_TAIL))
        assertEquals(StylusButtonSlot.SECONDARY, StylusInput.classifyStylusKeyCode(StylusInput.KEYCODE_STYLUS_BUTTON_SECONDARY))
        assertEquals(StylusButtonSlot.SECONDARY, StylusInput.classifyStylusKeyCode(StylusInput.KEYCODE_STYLUS_BUTTON_TERTIARY))
        // Fallback BT generici.
        assertEquals(StylusButtonSlot.PRIMARY, StylusInput.classifyStylusKeyCode(KeyEvent.KEYCODE_BUTTON_1))
        assertEquals(StylusButtonSlot.SECONDARY, StylusInput.classifyStylusKeyCode(KeyEvent.KEYCODE_BUTTON_2))
        // Tasto non stylus sconosciuto -> null.
        assertNull(StylusInput.classifyStylusKeyCode(KeyEvent.KEYCODE_A))
        // Tasti appresi dall'utente (qualsiasi OEM/BT) hanno priorità.
        assertEquals(
            StylusButtonSlot.PRIMARY,
            StylusInput.classifyStylusKeyCode(KeyEvent.KEYCODE_F5, customPrimaryKeyCode = KeyEvent.KEYCODE_F5),
        )
        assertEquals(
            StylusButtonSlot.SECONDARY,
            StylusInput.classifyStylusKeyCode(KeyEvent.KEYCODE_F6, customSecondaryKeyCode = KeyEvent.KEYCODE_F6),
        )
    }
}
