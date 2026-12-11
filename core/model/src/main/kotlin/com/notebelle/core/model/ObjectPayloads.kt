package com.notebelle.core.model

enum class ShapeKind { RECT, ELLIPSE, LINE, ARROW, TRIANGLE, DIAMOND, POLYLINE }

enum class TextAlignment { LEFT, CENTER, RIGHT }

sealed interface ObjectPayload {
    data class StrokePayload(val stroke: StrokeData) : ObjectPayload

    // width/height in unità mondo: l'editor misura il testo alla creazione/edit.
    data class TextPayload(
        val text: String,
        val fontSize: Float,
        val colorArgb: Int,
        val width: Float,
        val height: Float,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val alignment: TextAlignment = TextAlignment.LEFT,
    ) : ObjectPayload

    // assetId → file originale in documents/<id>/assets/<assetId>.
    data class ImagePayload(
        val assetId: String,
        val width: Float,
        val height: Float,
    ) : ObjectPayload

    // Pagina PDF: l'asset è il PDF originale (checksum invariato); la bitmap è
    // solo cache di rendering alla scala corrente (risoluzione adattiva allo zoom).
    // width/height in unità mondo = dimensione pagina a baseline DPI.
    data class PdfPagePayload(
        val assetId: String,
        val pageIndex: Int,
        val width: Float,
        val height: Float,
    ) : ObjectPayload

    // RECT/ELLIPSE: box (0,0)-(width,height). LINE/ARROW: segmento (0,0)-(width,height),
    // width/height possono essere negativi.
    // brushType/opacity: la forma riconosciuta con l'evidenziatore deve conservare
    // traslucidenza e fusione multiply dello strumento, non diventare opaca.
    data class ShapePayload(
        val kind: ShapeKind,
        val width: Float,
        val height: Float,
        val strokeColorArgb: Int,
        val strokeWidth: Float,
        val fillColorArgb: Int? = null,
        val brushType: BrushType = BrushType.PEN,
        val opacity: Float = 1f,
        val dashed: Boolean = false,
        /** Vertici opzionali in coordinate locali per POLYLINE/poligoni custom (es. da .excalidrawlib). */
        val points: List<Pair<Float, Float>> = emptyList(),
    ) : ObjectPayload

    // cells row-major; celle mancanti = vuote.
    data class TablePayload(
        val rows: Int,
        val cols: Int,
        val cellWidth: Float,
        val cellHeight: Float,
        val cells: List<String> = emptyList(),
    ) : ObjectPayload

    // Contenitore visivo: gli oggetti membri hanno groupId = id della cornice.
    data class FramePayload(
        val title: String,
        val width: Float,
        val height: Float,
        val colorArgb: Int,
    ) : ObjectPayload

    // I bounds reali dipendono dagli oggetti connessi: si risolvono nel contesto
    // della scena (ObjectGeometry), qui placeholder degenerato.
    data class ConnectorPayload(
        val fromId: String,
        val toId: String,
        val colorArgb: Int,
        val strokeWidth: Float,
        val dashed: Boolean = false,
        val bidirectional: Boolean = false,
        val showArrowHead: Boolean = true,
    ) : ObjectPayload

    // Fase 7A: Study Tape (nastro copri-studio). 1 tap inietta revealed=true/false
    // per sbirciare definizioni, formule o parole sottostanti durante il ripasso.
    data class TapePayload(
        val width: Float,
        val height: Float,
        val colorArgb: Int,
        val revealed: Boolean = false,
    ) : ObjectPayload

    // Fase 8A: Formula LaTeX renderizzata offline ad alta risoluzione su Canvas.
    data class FormulaPayload(
        val latex: String,
        val fontSize: Float,
        val colorArgb: Int,
        val width: Float,
        val height: Float,
    ) : ObjectPayload
}