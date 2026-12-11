package com.notebelle.core.model

// Azioni assegnabili ai pulsanti fisici della penna stylus (primario e secondario).
// Compatibile con tutte le marche (Xiaomi/Redmi, Samsung S Pen, Lenovo, Wacom, USI/BT).
// Nota: i valori legacy "ERASER" / "NONE" / "UNDO" restano supportati in lettura.
enum class StylusButtonAction(val storedValue: String) {
    NONE("NONE"),
    ERASER_HOLD("ERASER"),
    TOGGLE_ERASER("TOGGLE_ERASER"),
    LASSO("LASSO"),
    UNDO("UNDO"),
    REDO("REDO"),
    NEXT_TOOL("NEXT_TOOL"),
    ARC_MENU("ARC_MENU");

    companion object {
        fun fromStored(raw: String?): StylusButtonAction = when (raw?.trim()?.uppercase()) {
            "ERASER", "ERASER_HOLD" -> ERASER_HOLD
            "TOGGLE_ERASER" -> TOGGLE_ERASER
            "LASSO" -> LASSO
            "UNDO" -> UNDO
            "REDO" -> REDO
            "NEXT_TOOL" -> NEXT_TOOL
            "ARC_MENU" -> ARC_MENU
            else -> NONE
        }
    }
}
