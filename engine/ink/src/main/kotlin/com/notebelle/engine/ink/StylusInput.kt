package com.notebelle.engine.ink

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.pow

enum class StylusButtonSlot { PRIMARY, SECONDARY }

data class StylusCapabilities(
    val hasPressure: Boolean = false,
    val hasTilt: Boolean = false,
    val hasButtons: Boolean = false,
) {
    val allDetected: Boolean get() = hasPressure && hasTilt && hasButtons

    fun merge(pressure: Boolean, tilt: Boolean, buttons: Boolean): StylusCapabilities =
        StylusCapabilities(
            hasPressure = hasPressure || pressure,
            hasTilt = hasTilt || tilt,
            hasButtons = hasButtons || buttons,
        )
}

// WP4 — layer input stylus: helper puri su MotionEvent, senza dipendenze Compose.
// Il loop di dispatch resta in InkCanvas (front-buffer/palm rejection invariati);
// qui vivono le decisioni tool-independenti (coda-gomma, capability, curva pressione).
object StylusInput {

    // Coda-gomma: TOOL_TYPE_ERASER (retro della penna) oppure BUTTON_STYLUS_PRIMARY
    // quando il mapping primary = gomma temporanea (default). Vale anche in hover.
    fun isEraserTail(e: MotionEvent, primaryIsEraser: Boolean): Boolean {
        if (e.getToolType(e.actionIndex) == MotionEvent.TOOL_TYPE_ERASER) return true
        return primaryIsEraser && (e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
    }

    fun isStylusHover(e: MotionEvent): Boolean {
        val toolType = e.getToolType(e.actionIndex)
        val isStylusOrEraser = toolType == MotionEvent.TOOL_TYPE_STYLUS ||
            toolType == MotionEvent.TOOL_TYPE_ERASER
        return isStylusOrEraser &&
            (e.actionMasked == MotionEvent.ACTION_HOVER_MOVE ||
                e.actionMasked == MotionEvent.ACTION_HOVER_ENTER)
    }

    // Raggio in px schermo del cursore hover:
    //  - gomma (strumento Gomma, retro penna o tasto laterale gomma): costante a schermo
    //    come drawEraserCursor / onErasePoint, indipendente dallo zoom;
    //  - inchiostro: dimensione reale del tratto scalata con zoom e densità;
    //  - altri strumenti: null (nessun cursore hover).
    fun hoverCursorRadiusPx(
        isEraserActive: Boolean,
        isInkActive: Boolean,
        eraserSizeDp: Float,
        brushSizeWorld: Float,
        zoom: Float,
        density: Float,
    ): Float? = when {
        isEraserActive -> (eraserSizeDp / 2f) * density
        isInkActive -> (brushSizeWorld / 2f) * zoom * density
        else -> null
    }

    // Capability detection: cosa espone realmente il pennino (per fallback e UI).
    fun hasRealPressure(e: MotionEvent): Boolean =
        (e.source and InputDevice.SOURCE_STYLUS) != 0 && e.getPressure(e.actionIndex) > 0f

    fun hasTilt(e: MotionEvent): Boolean =
        e.getAxisValue(MotionEvent.AXIS_TILT, e.actionIndex) != 0f

    fun hasButtons(e: MotionEvent): Boolean =
        (e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY or MotionEvent.BUTTON_TERTIARY)) != 0

    // Classificazione KeyEvent dei tasti penna multi-brand:
    //  1) keyCode personalizzati appresi dall'utente (funziona con qualsiasi brand/BT);
    //  2) standard Android 14+ KEYCODE_STYLUS_BUTTON_PRIMARY/SECONDARY/TERTIARY/TAIL;
    //  3) mappature comuni OEM/BT (Xiaomi/Redmi, Samsung S Pen, Lenovo, Wacom, penne generiche).
    fun classifyStylusKeyCode(
        keyCode: Int,
        customPrimaryKeyCode: Int = 0,
        customSecondaryKeyCode: Int = 0,
    ): StylusButtonSlot? {
        if (customPrimaryKeyCode != 0 && keyCode == customPrimaryKeyCode) return StylusButtonSlot.PRIMARY
        if (customSecondaryKeyCode != 0 && keyCode == customSecondaryKeyCode) return StylusButtonSlot.SECONDARY
        return when (keyCode) {
            KEYCODE_STYLUS_BUTTON_PRIMARY,
            KEYCODE_STYLUS_BUTTON_TAIL,
            KeyEvent.KEYCODE_BUTTON_1,
            -> StylusButtonSlot.PRIMARY
            KEYCODE_STYLUS_BUTTON_SECONDARY,
            KEYCODE_STYLUS_BUTTON_TERTIARY,
            KeyEvent.KEYCODE_BUTTON_2,
            -> StylusButtonSlot.SECONDARY
            else -> null
        }
    }

    // Costanti KeyEvent API 34+ (valori ufficiali AOSP per compatibilità minSdk 33).
    const val KEYCODE_STYLUS_BUTTON_PRIMARY = 308
    const val KEYCODE_STYLUS_BUTTON_SECONDARY = 309
    const val KEYCODE_STYLUS_BUTTON_TERTIARY = 310
    const val KEYCODE_STYLUS_BUTTON_TAIL = 311

    // Curva pressione: gamma 0.5–2.0 (1.0 = lineare). Applicata alla pressione grezza.
    fun applyGamma(pressure: Float, gamma: Float): Float =
        pressure.coerceIn(0f, 1f).pow(gamma.coerceIn(0.5f, 2.0f))

    // Fallback velocità→spessore (px/s): tratto lento = pressione alta (più spesso).
    fun velocityToPressure(distancePx: Float, dtMs: Long): Float? {
        if (dtMs <= 0L) return null
        val speed = distancePx / (dtMs / 1000f)
        return (1.1f - speed / 2500f).coerceIn(0.15f, 1f)
    }
}
