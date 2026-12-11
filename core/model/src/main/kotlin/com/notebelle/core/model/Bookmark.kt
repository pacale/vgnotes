package com.notebelle.core.model

/**
 * Segnalibro visivo di una zona esatta (worldX, worldY, zoom) in una nota.
 * Supporta navigazione sia intra-pagina sia cross-nota (stile CollaNote potenziato).
 */
data class Bookmark(
    val id: String,
    val documentId: String,
    val title: String,
    val colorArgb: Int = DEFAULT_COLOR,
    val worldX: Float,
    val worldY: Float,
    val zoom: Float = 1f,
    val pageIndex: Int? = null,
    val createdAt: Long = 0L,
) {
    companion object {
        const val DEFAULT_COLOR: Int = 0xFF1B5FAA.toInt()
        val PALETTE: List<Int> = listOf(
            0xFF1B5FAA.toInt(),
            0xFFE8A33D.toInt(),
            0xFF2E7D6F.toInt(),
            0xFFC64B4B.toInt(),
            0xFF7A4DA8.toInt(),
        )
    }
}

/**
 * Bandierina segnalibro visiva posizionata direttamente sul foglio (worldX, worldY)
 * e collegata a un [Bookmark] (nella stessa nota o in un'altra nota): 1 tap salta al punto salvato.
 */
data class BookmarkPin(
    val id: String,
    val sourceDocId: String,
    val targetBookmarkId: String,
    val targetDocId: String,
    val title: String,
    val colorArgb: Int = Bookmark.DEFAULT_COLOR,
    val worldX: Float,
    val worldY: Float,
    val targetWorldX: Float,
    val targetWorldY: Float,
    val targetZoom: Float = 1f,
    val createdAt: Long = 0L,
)
