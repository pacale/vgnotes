package com.notebelle.core.model

// Disposizioni delle pagine per le tele PAGED (Pre-M4). Non è un tipo di tela
// separato: è un'impostazione della tela Pagine, scelta in creazione e modificabile
// dal menu "Impostazioni pagina" nell'editor.
// - VERTICAL: fogli impilati in verticale, scroll verticale, vista centrata e
//   bloccata orizzontalmente.
// - GRID: fogli a colonne (panoramica), pan orizzontale + verticale per vedere
//   le altre pagine; colonne adattive alla larghezza viewport/zoom.
enum class PageLayoutMode {
    VERTICAL,
    GRID,
}