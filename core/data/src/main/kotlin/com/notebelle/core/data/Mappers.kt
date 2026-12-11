package com.notebelle.core.data

import com.notebelle.core.data.db.DocumentEntity
import com.notebelle.core.data.db.LinkEntity
import com.notebelle.core.data.db.NotebookEntity
import com.notebelle.core.data.db.SectionEntity
import com.notebelle.core.data.db.TagEntity
import com.notebelle.core.data.db.VersionEntity
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.DocumentMeta
import com.notebelle.core.model.LinkInfo
import com.notebelle.core.model.Notebook
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.Section
import com.notebelle.core.model.Tag
import com.notebelle.core.model.Template
import com.notebelle.core.model.VersionInfo

internal fun NotebookEntity.toDomain(): Notebook =
    Notebook(id, title, color, icon, sortOrder, createdAt, updatedAt, deletedAt, isLocked)

internal fun SectionEntity.toDomain(): Section =
    Section(id, notebookId, title, color, sortOrder, createdAt, updatedAt, deletedAt)

internal fun DocumentEntity.toDomain(): DocumentMeta = DocumentMeta(
    id = id,
    sectionId = sectionId,
    title = title,
    canvasType = CanvasType.fromName(canvasType),
    pageSetup = if (pageWidth != null && pageHeight != null && pageGap != null) {
        PageSetup(pageWidth, pageHeight, pageGap)
    } else {
        null
    },
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
    template = runCatching { Template.valueOf(template) }.getOrDefault(Template.BLANK),
    paperColor = runCatching { com.notebelle.core.model.PaperColor.valueOf(paperColor) }.getOrDefault(com.notebelle.core.model.PaperColor.WHITE),
    pageLayoutMode = if (canvasType == "GRID_PAGES") {
        com.notebelle.core.model.PageLayoutMode.GRID
    } else {
        runCatching { com.notebelle.core.model.PageLayoutMode.valueOf(pageLayoutMode) }
            .getOrDefault(com.notebelle.core.model.PageLayoutMode.VERTICAL)
    },
    gridColumns = gridColumns,
    coverStyle = coverStyle,
    isLocked = isLocked,
)

internal fun DocumentMeta.toEntity(): DocumentEntity = DocumentEntity(
    id = id,
    sectionId = sectionId,
    title = title,
    canvasType = canvasType.name,
    pageWidth = pageSetup?.width,
    pageHeight = pageSetup?.height,
    pageGap = pageSetup?.gap,
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
    template = template.name,
    paperColor = paperColor.name,
    pageLayoutMode = pageLayoutMode.name,
    gridColumns = gridColumns,
    coverStyle = coverStyle,
    isLocked = isLocked,
)

internal fun LinkEntity.toDomain(): LinkInfo =
    LinkInfo(id, sourceDocId, sourceObjectId, targetDocId, targetObjectId, targetX, targetY, label, createdAt)

internal fun LinkInfo.toEntity(): LinkEntity =
    LinkEntity(id, sourceDocId, sourceObjectId, targetDocId, targetObjectId, targetX, targetY, label, createdAt)

internal fun TagEntity.toDomain(): Tag = Tag(id, name, color)

internal fun VersionEntity.toDomain(): VersionInfo =
    VersionInfo(id, documentId, label, isManual, sizeBytes, seq, objectCount, createdAt)
