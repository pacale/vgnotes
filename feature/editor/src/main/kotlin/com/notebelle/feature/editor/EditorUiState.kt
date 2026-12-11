package com.notebelle.feature.editor

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.Bounds
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.Layer
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.Template
import com.notebelle.core.model.TextAlignment
import com.notebelle.engine.ink.RenderStroke

data class EditorUiState(
    val documentId: String = "",
    val documentTitle: String = "",
    val sessionReady: Boolean = false,
    val canvasType: CanvasType = CanvasType.INFINITE,
    // Geometria pagine (A4) per tele PAGED/GRID_PAGES; null per INFINITE.
    val pageSetup: com.notebelle.core.model.PageSetup? = null,
    // Numero di pagine da renderizzare (dal contenuto + coda bianca).
    val pageCount: Int = 0,
    // Disposizione pagine PAGED: Verticale (centrato, scroll verticale) o Griglia
    // (colonne adattive, pan orizzontale+verticale).
    val pageLayoutMode: com.notebelle.core.model.PageLayoutMode = com.notebelle.core.model.PageLayoutMode.VERTICAL,
    // Colonne griglia scelte dall'utente (0 = adattive a viewport/zoom).
    val gridColumns: Int = 0,
    // Colore della carta (bianco/beige/scuro).
    val paperColor: com.notebelle.core.model.PaperColor = com.notebelle.core.model.PaperColor.WHITE,
    val strokeCount: Int = 0,
    // Sequenza della scena: invalida la cache raster a ogni modifica (tratto
    // nuovo, forma riconosciuta che sostituisce un tratto, gomma) → niente ghost.
    val sceneSeq: Long = 0,
    val renderStrokes: List<RenderStroke> = emptyList(),
    val renderObjects: List<SceneObject> = emptyList(),
    val tool: EditorTool = EditorTool.Ink(BrushType.PEN),
    // Preset del Pen Box (1 tap applica strumento+colore+spessore+opacità).
    // Sempre = preset dell'astuccio attivo (penBoxes/activePenBoxId).
    val penPresets: List<com.notebelle.core.model.PenPreset> = emptyList(),
    // Fase 2: astucci nominati + astuccio attivo. penPresets è derivato dall'attivo.
    val penBoxes: List<com.notebelle.core.model.PenBox> = emptyList(),
    val activePenBoxId: String = "",
    // UI Pen Box flottante: posizione (px, NaN = default), minimizzato, nascondi nomi.
    val penBoxX: Float = Float.NaN,
    val penBoxY: Float = Float.NaN,
    val penBoxMinimized: Boolean = false,
    val penBoxHideNames: Boolean = false,
    // Fase 1: visibilità master (riapertura garantita), orientamento AUTO/H/V, snap ai bordi.
    val penBoxVisible: Boolean = false,
    val penBoxOrientation: String = "AUTO",
    val penBoxSnap: Boolean = false,
    // Aggiunta automatica pagina a fine documento (OFF di default): se OFF, le
    // pagine non crescono scrivendo/scrollando, solo via pulsante manuale.
    val autoAddPage: Boolean = false,
    // WP4c: curva pressione (gamma 0.5–2.0, 1.0 = lineare), applicata al wet ink.
    val pressureGamma: Float = 1.0f,
    // WP4c fallback velocità→spessore (toggle manuale, OFF default).
    val velocityFallback: Boolean = false,
    // WP4e mapping pulsanti: StylusButtonAction.storedValue + keyCode custom multi-brand.
    val stylusPrimaryAction: String = "ERASER",
    val stylusSecondaryAction: String = "NONE",
    val stylusPrimaryKeyCode: Int = 0,
    val stylusSecondaryKeyCode: Int = 0,
    val stylusKeyEraserHeld: Boolean = false,
    // Slot colore personalizzabili nella sub-toolbar (long-press per cambiare slot).
    val toolbarColors: List<Int> = DEFAULT_TOOLBAR_COLORS,
    // Sheet "Penna avanzate" aperto dalla sub-toolbar (o dalle Settings globali).
    val penAdvancedOpen: Boolean = false,
    // WP4a capability rilevate dal pennino (aggiornate al primo evento stylus).
    val stylusHasPressure: Boolean = false,
    val stylusHasTilt: Boolean = false,
    val stylusHasButtons: Boolean = false,
    // Modalità gestione Pen Box (long-press su slot): jiggle + x elimina + drag
    // riordino. Condivisa col canvas così un tap sul foglio la chiude (conferma).
    val penBoxManageMode: Boolean = false,
    // Sub-toolbar DEDICATA alla Pen Box (gestione astucci + visibilità), indipendente
    // dallo strumento attivo. Mutuamente esclusiva con la sub-toolbar di strumento.
    val penBoxPanelOpen: Boolean = false,
    // Preset in modifica nella sub-toolbar (aperto col re-tap attiva / double-tap):
    // null = nessun preset in editing (la sub-toolbar mostra le azioni generiche).
    val editingPresetId: String? = null,
    val colorArgb: Int = 0xFF1B5FAA.toInt(),
    val brushSize: Float = 4f,
    val brushOpacity: Float = 1f,
    // Fase 2: stile tratto (Pieno, Stilografica, Tratteggiato, Puntinato) e stabilizzatore (0..1).
    val strokePattern: com.notebelle.core.model.StrokePattern = com.notebelle.core.model.StrokePattern.SOLID,
    val stabilizerStrength: Float = 0f,
    // Fase 2: Arc Menu radiale opzionale e personalizzabile.
    val arcMenuOpen: Boolean = false,
    val arcMenuActions: List<com.notebelle.core.model.ArcMenuAction> =
        com.notebelle.core.model.ArcMenuConfigCodec.defaults(),
    // Fase 3: stato export e OCR asincrono.
    val exportBusy: Boolean = false,
    val ocrBusy: Boolean = false,
    // Stile di default / selezionato per lo strumento Testo.
    val textFontSize: Float = 22f,
    val textColorArgb: Int = 0xFF1A1A1A.toInt(),
    val textBold: Boolean = false,
    val textItalic: Boolean = false,
    val textUnderline: Boolean = false,
    val textAlignment: TextAlignment = TextAlignment.LEFT,
    // ID della casella di testo attualmente in modifica inline (nascosta dal canvas).
    val editingTextId: String? = null,
    // Preview live per trasformazioni che ricalcolano il payload (es. reflow testo).
    val objectPreview: Map<String, SceneObject> = emptyMap(),
    // Pannello colori/spessore/opacità: toggle, si chiude su ri-tocco dello
    // strumento, selezione di un'opzione o tocco sul canvas.
    val subToolbarOpen: Boolean = false,
    // Evidenziatore: modalità "linea dritta automatica" (tratto retto dal punto
    // di tocco al punto di rilascio, senza riconoscimento).
    val highlighterStraightLine: Boolean = false,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val rulerEnabled: Boolean = false,
    // Righello: bordo definito da un punto di ancoraggio (mondo) e un angolo.
    // I tratti si allineano (snap) proiettandosi sul bordo.
    val rulerAnchorX: Float = 0f,
    val rulerAnchorY: Float = 0f,
    val rulerAngle: Float = 0f,
    val focusMode: Boolean = false,
    val template: Template = Template.BLANK,
    val selection: Set<String> = emptySet(),
    val selectionBounds: Bounds? = null,
    // Selezione testo nativo su pagina PDF (long-press col dito -> Copia / Evidenzia / Traduci).
    val pdfTextSelection: PdfTextSelection? = null,
    // Preview live delle trasformazioni durante la gesture (non nel journal
    // finché non viene confermata: coalescing in singola entry).
    val transformPreview: Map<String, AffineTransform> = emptyMap(),
    // Guide di allineamento smart (tratteggiate) durante move/resize.
    val guides: List<Guide> = emptyList(),
    val sceneBounds: Bounds? = null,
    val viewportWidthPx: Int = 0,
    val viewportHeightPx: Int = 0,
    // Gomma: modalità, dimensione e anteprima di ciò che verrà eliminato.
    val eraserMode: EraserMode = EraserMode.STROKE,
    val eraserSize: Float = 24f,
    val erasePreview: Set<String> = emptySet(),
    // Frammenti sopravvissuti alla gomma a frammenti: in anteprima la porzione
    // cancellata resta sbiadita, questi vengono ridisegnati normali sopra.
    val eraseFragments: List<RenderStroke> = emptyList(),
    val selectionPreview: Set<String> = emptySet(),
    // Barra strumenti spostabile, default in alto.
    val toolbarPlacement: ToolbarPlacement = ToolbarPlacement.TOP,
    // Strumenti della barra principale: ordine e visibilità configurabili.
    val toolbarItems: List<com.notebelle.core.model.ToolbarItemConfig> =
        com.notebelle.core.model.ToolbarConfigCodec.defaults(),
    // Livelli creati dall'utente.
    val layers: List<Layer> = emptyList(),
    val activeLayerId: String? = null,
    // Riconoscimento forme con penna ferma (hold-to-recognize).
    val shapeRecognitionEnabled: Boolean = true,
    // Fase 4A: Scribble-to-erase (scarabocchio avanti-indietro sopra tratti per cancellarli).
    val scribbleToEraseEnabled: Boolean = true,
    // Fase 4A: opzioni stile per lo strumento Forma (tipo pennello + riempimento Bucket Fill + tratteggio).
    val shapeBrushType: com.notebelle.core.model.BrushType = com.notebelle.core.model.BrushType.PEN,
    val shapeFillEnabled: Boolean = false,
    val shapeDashed: Boolean = false,
    // Durata della quiete della punta prima dello snap hold-to-shape,
    // configurabile nelle Impostazioni (0.2–1.5 s, default 0.5 s).
    val holdDelayMs: Int = 500,
    // Strumento di selezione: lazo a mano libera o freccia (tap su oggetto).
    val selectMode: SelectMode = SelectMode.ARROW,
    // Oggetti con un link in uscita (per il badge ipertestuale).
    val linkedObjectIds: Set<String> = emptySet(),
    // Fase 5B (Audio sync): tratti evidenziati nella finestra temporale corrente + pannello audio aperto.
    val audioHighlightStrokeIds: Set<String> = emptySet(),
    val audioStrokeHighlightEnabled: Boolean = true,
    val audioPanelOpen: Boolean = false,
    // Disegno con il dito (default OFF: solo stilo; se ON, 1 dito disegna e 2 dita scorrono/zoomano).
    val fingerDrawingEnabled: Boolean = false,
    // Fase 6C: Penna Laser (scia 1.8s, 4 colori) + Modalità Presentazione tablet + Penna Temporanea.
    val laserColorArgb: Int = LaserPalette.DEFAULT_COLOR,
    // Fase 7A: Study Tape (nastro copri-studio) + ritaglio Sticker + visibilità segnalibri visivi.
    val tapeColorArgb: Int = TapePalette.DEFAULT_COLOR,
    val tapeHeight: Float = 40f,
    val tapeRectMode: Boolean = false,
    val cropStickerMode: Boolean = false,
    val visualBookmarksVisible: Boolean = true,
    // Fase 7C: Evidenziazione e barra navigazione occorrenze da Ricerca Globale (su tutte le pagine).
    val searchHighlightBounds: Bounds? = null,
    val activeSearchQuery: String = "",
    val searchHits: List<SearchHitLocation> = emptyList(),
    val searchHitIndex: Int = 0,
    val searchScanning: Boolean = false,
    val presentationMode: Boolean = false,
    val presentationTool: PresentationTool = PresentationTool.LASER,
    val presentationTempPenColorArgb: Int = LaserPalette.DEFAULT_COLOR,
    val presentationTempPenWidth: Float = 4f,
    val presentationTempStrokes: List<TempAnnotationStroke> = emptyList(),
    // Colore ricordato per strumento di disegno: tinta delle icone in toolbar.
    val toolColorArgb: Map<com.notebelle.core.model.BrushType, Int> = mapOf(
        com.notebelle.core.model.BrushType.PEN to 0xFF1B5FAA.toInt(),
        com.notebelle.core.model.BrushType.PENCIL to 0xFF434343.toInt(),
        com.notebelle.core.model.BrushType.HIGHLIGHTER to 0xFFE8A33D.toInt(),
    ),
) {
    companion object {
        const val MIN_ZOOM = 0.05f
        const val MAX_ZOOM = 64f
        val DEFAULT_TOOLBAR_COLORS: List<Int> = listOf(
            0xFF000000.toInt(), 0xFFF5F5F7.toInt(), 0xFF434343.toInt(), 0xFF1B5FAA.toInt(), 0xFF0B8043.toInt(),
            0xFFD32F2F.toInt(), 0xFFE8A33D.toInt(), 0xFF7B1FA2.toInt(), 0xFF00ACC1.toInt(),
            0xFFFF7043.toInt(), 0xFF8D6E63.toInt(), 0xFFEC407A.toInt(), 0xFF9CCC65.toInt(),
        )
    }
}

// Guida di allineamento smart in coordinate mondo (linea tratteggiata).
sealed interface Guide {
    data class Vertical(val x: Float) : Guide
    data class Horizontal(val y: Float) : Guide
}

data class SearchHitLocation(
    val bounds: Bounds,
    val pageNumber: Int? = null,
    val label: String = "",
)