package com.notebelle.core.model

data class PageSetup(
    val width: Float = 800f,
    val height: Float = 1130f,
    val gap: Float = 40f,
)

data class Notebook(
    val id: String,
    val title: String,
    val color: Int = 0xFF1B5FAA.toInt(),
    val icon: String? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val deletedAt: Long? = null,
    val isLocked: Boolean = false,
)

data class Section(
    val id: String,
    val notebookId: String,
    val title: String,
    val color: Int = 0xFF1B5FAA.toInt(),
    val sortOrder: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val deletedAt: Long? = null,
)

data class DocumentMeta(
    val id: String,
    val sectionId: String,
    val title: String,
    val canvasType: CanvasType = CanvasType.INFINITE,
    val pageSetup: PageSetup? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val deletedAt: Long? = null,
    val template: Template = Template.BLANK,
    val paperColor: PaperColor = PaperColor.WHITE,
    val pageLayoutMode: PageLayoutMode = PageLayoutMode.VERTICAL,
    val gridColumns: Int = 0,
    val coverStyle: String = NoteCoverStyle.PREVIEW.key,
    val isLocked: Boolean = false,
)

data class TrashItem(
    val targetType: TargetType,
    val id: String,
    val title: String,
    val deletedAt: Long,
)

// Link tra documenti/punti. targetObjectId o targetX/Y identificano il punto
// esatto nella destinazione; null = apertura del documento in alto a sinistra.
data class LinkInfo(
    val id: String,
    val sourceDocId: String,
    val sourceObjectId: String?,
    val targetDocId: String,
    val targetObjectId: String?,
    val targetX: Float?,
    val targetY: Float?,
    val label: String?,
    val createdAt: Long,
)
