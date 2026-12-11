package com.notebelle.core.model

// Colore della carta (Pre-M4 WP2), distinto dal pattern (Template: righe/quadretti/
// punti). Il colore delle righe/punti si adatta al fondo: chiaro su carta scura,
// scuro su carta chiara, così il pattern resta leggibile su ogni carta.
enum class PaperColor(val paperArgb: Int, val lineArgb: Int) {
    WHITE(0xFFFFFFFF.toInt(), 0xFFD8D8D8.toInt()),
    BEIGE(0xFFF5EFE0.toInt(), 0xFFD9CBB0.toInt()),
    DARK(0xFF2A2A2E.toInt(), 0xFF4A4A52.toInt()),
}