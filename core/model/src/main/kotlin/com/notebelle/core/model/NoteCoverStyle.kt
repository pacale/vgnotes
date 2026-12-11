package com.notebelle.core.model

/**
 * Stile copertina per le card nota in Home:
 * - PREVIEW (default): anteprima reale del contenuto del foglio (fallback al pattern se vuota).
 * - Copertine grafiche personalizzabili VGnotes.
 */
enum class NoteCoverStyle(
    val key: String,
    val baseColorArgb: Int,
    val spineColorArgb: Int,
    val accentColorArgb: Int,
    val darkText: Boolean = false,
) {
    PREVIEW("PREVIEW", 0xFFFFFFFF.toInt(), 0xFF1B5FAA.toInt(), 0xFF1B5FAA.toInt(), darkText = true),
    COBALT("COBALT", 0xFF1E3A5F.toInt(), 0xFF142842.toInt(), 0xFF93C5FD.toInt(), darkText = false),
    SAGE("SAGE", 0xFF2D5446.toInt(), 0xFF1E3B31.toInt(), 0xFFA7F3D0.toInt(), darkText = false),
    TERRACOTTA("TERRACOTTA", 0xFF8C3B2B.toInt(), 0xFF66281C.toInt(), 0xFFFED7AA.toInt(), darkText = false),
    LAVENDER("LAVENDER", 0xFF4C3575.toInt(), 0xFF352354.toInt(), 0xFFDDD6FE.toInt(), darkText = false),
    GRAPHITE("GRAPHITE", 0xFF262A33.toInt(), 0xFF171A21.toInt(), 0xFFCBD5E1.toInt(), darkText = false),
    CREAM("CREAM", 0xFFF3E9D2.toInt(), 0xFFD9C7A3.toInt(), 0xFF92400E.toInt(), darkText = true),
    ;

    companion object {
        const val CUSTOM_PHOTO_PREFIX = "PHOTO:"

        fun isCustomPhoto(raw: String?): Boolean = raw?.startsWith(CUSTOM_PHOTO_PREFIX) == true

        fun customPhotoFileName(raw: String?): String? =
            raw?.takeIf { it.startsWith(CUSTOM_PHOTO_PREFIX) }?.removePrefix(CUSTOM_PHOTO_PREFIX)?.takeIf { it.isNotBlank() }

        fun customPhotoKey(fileName: String): String = "$CUSTOM_PHOTO_PREFIX$fileName"

        fun fromKey(raw: String?): NoteCoverStyle =
            entries.firstOrNull { it.key == raw } ?: PREVIEW
    }
}
