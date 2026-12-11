package com.notebelle.core.designsystem.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect

enum class EditorTourTarget {
    AUDIO,
    PRESENTATION,
    SPLIT_VIEW,
    BOOKMARKS,
    PEN_BOX_WIDGET,
}

/**
 * Registro leggero delle coordinate finestra dei pulsanti reali dell'editor,
 * attivo solo durante il mini-tour interattivo dell'onboarding (zero overhead a regime).
 */
object EditorTourAnchors {
    var tourActive by mutableStateOf(false)
    var forceShowPenBoxPreview by mutableStateOf(false)
    val bounds = mutableStateMapOf<EditorTourTarget, Rect>()

    fun update(target: EditorTourTarget, rect: Rect) {
        if (!tourActive) return
        if (rect.width > 0f && rect.height > 0f) {
            bounds[target] = rect
        }
    }

    fun reset() {
        tourActive = false
        forceShowPenBoxPreview = false
        bounds.clear()
    }
}
