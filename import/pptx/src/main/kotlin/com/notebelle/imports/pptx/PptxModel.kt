package com.notebelle.imports.pptx

enum class PptxTextAlign { LEFT, CENTER, RIGHT, JUSTIFY }

enum class PptxShapeKind { RECT, ROUND_RECT, ELLIPSE, TRIANGLE, LINE }

data class PptxTextRun(
    val text: String,
    val fontSizePt: Float,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val colorArgb: Int = 0xFF1F2328.toInt(),
)

data class PptxParagraph(
    val alignment: PptxTextAlign = PptxTextAlign.LEFT,
    val bulletPrefix: String? = null,
    val indentLevel: Int = 0,
    val spaceAfterPt: Float = 4f,
    val runs: List<PptxTextRun> = emptyList(),
)

data class PptxTableCell(
    val paragraphs: List<PptxParagraph> = emptyList(),
    val fillColorArgb: Int? = null,
    val borderColorArgb: Int = 0xFFCBD2D9.toInt(),
    val gridSpan: Int = 1,
)

data class PptxTableRow(
    val heightPt: Float,
    val cells: List<PptxTableCell>,
)

sealed interface PptxElement {
    val x: Float
    val y: Float
    val w: Float
    val h: Float

    data class Shape(
        override val x: Float,
        override val y: Float,
        override val w: Float,
        override val h: Float,
        val rotationDeg: Float = 0f,
        val kind: PptxShapeKind = PptxShapeKind.RECT,
        val fillColorArgb: Int? = null,
        val strokeColorArgb: Int? = null,
        val strokeWidthPt: Float = 1f,
        val paragraphs: List<PptxParagraph> = emptyList(),
    ) : PptxElement

    data class Image(
        override val x: Float,
        override val y: Float,
        override val w: Float,
        override val h: Float,
        val rotationDeg: Float = 0f,
        val mediaZipPath: String,
        val cropLeft: Float = 0f,
        val cropTop: Float = 0f,
        val cropRight: Float = 0f,
        val cropBottom: Float = 0f,
    ) : PptxElement

    data class Table(
        override val x: Float,
        override val y: Float,
        override val w: Float,
        override val h: Float,
        val colWidthsPt: List<Float>,
        val rows: List<PptxTableRow>,
    ) : PptxElement
}

data class PptxSlide(
    val index: Int,
    val backgroundColorArgb: Int? = null,
    val backgroundImageZipPath: String? = null,
    val elements: List<PptxElement> = emptyList(),
    val plainText: String = "",
)

data class PptxPresentation(
    val widthPt: Float,
    val heightPt: Float,
    val slides: List<PptxSlide>,
)
