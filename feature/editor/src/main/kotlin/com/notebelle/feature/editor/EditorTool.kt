package com.notebelle.feature.editor

import com.notebelle.core.model.BrushType
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokePoint

sealed interface EditorTool {
    data class Ink(val brush: BrushType) : EditorTool
    data object Eraser : EditorTool
    data object Select : EditorTool
    data object Text : EditorTool
    data object Image : EditorTool
    data class Shape(val kind: ShapeKind) : EditorTool
    data object Laser : EditorTool
    data object Tape : EditorTool
}

// Modalità gomma: tratto intero, frammenti (spezza il tratto), lazzo (area).
enum class EraserMode { STROKE, FRAGMENT, LASSO }

// Modalità selezione: LAZO a mano libera (circonda gruppi di tratti/oggetti)
// oppure FRECCIA (tap su un oggetto per selezionarlo, spostarlo, ridimensionarlo
// con le maniglie). Scelta esplicita nella sotto-barra dello strumento.
enum class SelectMode { LASSO, ARROW }

// Posizione della barra degli strumenti (default in alto, spostabile).
enum class ToolbarPlacement { TOP, BOTTOM, LEFT, RIGHT }

// Strumento attivo in Modalità Presentazione (Blocco 6C): lo stilo usa Laser o Penna Temporanea,
// mentre il dito scorre e fa pinch-zoom normalmente.
enum class PresentationTool { LASER, TEMP_PEN }

// 4 colori ad alto contrasto per Penna Laser e Penna Temporanea.
object LaserPalette {
    val COLORS: List<Pair<Int, String>> = listOf(
        0xFFFF1744.toInt() to "Rosso",
        0xFF00E5FF.toInt() to "Ciano",
        0xFF00E676.toInt() to "Verde",
        0xFFFFEA00.toInt() to "Giallo",
    )
    val DEFAULT_COLOR: Int = COLORS.first().first
}

// 5 colori pastello coprenti per Study Tape (nastro copri-studio, Blocco 7A).
object TapePalette {
    val COLORS: List<Pair<Int, String>> = listOf(
        0xFFF2C94C.toInt() to "Giallo",
        0xFF5C9CE6.toInt() to "Blu",
        0xFF52B788.toInt() to "Verde",
        0xFFE57373.toInt() to "Rosa",
        0xFF9575CD.toInt() to "Lavanda",
    )
    val DEFAULT_COLOR: Int = COLORS.first().first
}

// Tratto temporaneo disegnato durante la Modalità Presentazione (overlay separato:
// all'uscita l'utente sceglie se salvarlo nella nota o scartarlo).
data class TempAnnotationStroke(
    val id: String,
    val points: List<StrokePoint>,
    val colorArgb: Int,
    val width: Float,
)

// Impostazioni per strumento di disegno (stile OneNote): ogni strumento
// ricorda colore, spessore e opacità.
data class ToolSettings(
    val colorArgb: Int,
    val size: Float,
    val opacity: Float,
)
