package com.notebelle.core.model

// Pre-M4: due tipi di tela. Infinito (pan libero) e Pagine (fogli A4 con layout
// Verticale o Griglia, vedi PageLayoutMode). BOARD/MIXED/GRID_PAGES rimossi:
// i documenti legacy sono migrati in decodifica (fromName / codec). GRID_PAGES
// legacy → PAGED con layout Griglia. Il tipo è bloccato dopo la creazione.
enum class CanvasType {
    INFINITE,
    PAGED;

    companion object {
        // Parsing tollerante per DB/journal legacy: BOARD/MIXED/GRID_PAGES (e
        // valori sconosciuti) → PAGED o INFINITE. Il layout Griglia per i legacy
        // GRID_PAGES è impostato nel codec (SceneCodec/JournalCodec).
        fun fromName(name: String): CanvasType = when (name) {
            "PAGED", "GRID_PAGES" -> PAGED
            else -> INFINITE
        }
    }
}