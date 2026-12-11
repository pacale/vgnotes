package com.notebelle.core.model

/**
 * Stile di tracciato per i pennelli (Fase 2):
 * - SOLID: tratto continuo standard (Jetpack Ink API).
 * - FOUNTAIN: punta stilografica / calligrafica con variazione di spessore legata ad angolo e pressione.
 * - DASHED: linea tratteggiata uniforme.
 * - DOTTED: linea puntinata uniforme.
 */
enum class StrokePattern {
    SOLID,
    FOUNTAIN,
    DASHED,
    DOTTED;

    companion object {
        fun fromName(raw: String?): StrokePattern = when (raw?.trim()?.uppercase()) {
            "FOUNTAIN" -> FOUNTAIN
            "DASHED" -> DASHED
            "DOTTED" -> DOTTED
            else -> SOLID
        }
    }
}
