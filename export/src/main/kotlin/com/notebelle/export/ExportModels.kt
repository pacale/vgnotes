package com.notebelle.export

import com.notebelle.core.model.Bounds

enum class PdfExportMode {
    /**
     * Mantiene le pagine PDF originali intatte e disegna tratti, forme, testo e
     * immagini come operatori PDF vettoriali sovrapposti.
     */
    ORIGINAL_VECTOR,

    /**
     * Appiattisce ogni pagina in un'immagine raster ad alta definizione per massima
     * compatibilità visiva con qualsiasi lettore PDF.
     */
    FLATTENED,
}

enum class PdfExportQuality(val mode: PdfExportMode, val dpi: Int) {
    VECTOR(PdfExportMode.ORIGINAL_VECTOR, 150),
    IMAGE_STANDARD(PdfExportMode.FLATTENED, 150),
    IMAGE_HIGH(PdfExportMode.FLATTENED, 250),
}

data class PdfExportOptions(
    val quality: PdfExportQuality = PdfExportQuality.VECTOR,
    val includeBackground: Boolean = true,
    /** Indici 0-based da esportare; null o vuoto = tutte le pagine. */
    val selectedPageIndices: Set<Int>? = null,
)

data class ExportResult(
    val bytesWritten: Long,
    val pageCount: Int,
    val mimeType: String,
)

data class ExportPageSpec(
    val bounds: Bounds,
    val sourcePdfAssetId: String? = null,
    val sourcePdfPageIndex: Int? = null,
)
