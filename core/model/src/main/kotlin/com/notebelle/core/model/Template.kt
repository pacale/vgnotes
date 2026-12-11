package com.notebelle.core.model

// Due concetti distinti (richiesta utente):
// - SFONDI: pattern procedurali (righe/griglia/punti/foglio largo), nessun oggetto.
// - ELEMENTI: contenuto inseribile sul canvas (Cornell/timeline/mind map/tabella),
//   oggetti reali spostabili/eliminabili, da un menu separato.
enum class Template {
    BLANK,
    RULED,
    GRID,
    DOTS,
    CORNELL,
    TIMELINE,
    MINDMAP,
    TABLE,
    WIDE_SHEET,
    ISOMETRIC,
    STAFF,
    PLANNER_DAILY,
    PLANNER_WEEKLY,
    PLANNER_MONTHLY,
    ;

    val isBackground: Boolean
        get() = this in BACKGROUNDS

    val isPreset: Boolean
        get() = this in PRESETS

    companion object {
        val BACKGROUNDS = listOf(BLANK, RULED, GRID, DOTS, WIDE_SHEET, ISOMETRIC, STAFF)
        val PRESETS = listOf(CORNELL, TIMELINE, MINDMAP, TABLE, PLANNER_DAILY, PLANNER_WEEKLY, PLANNER_MONTHLY)
    }
}