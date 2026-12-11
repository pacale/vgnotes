package com.notebelle.recognition.ocr

import android.graphics.Bitmap
import android.graphics.RectF

data class OcrCapabilities(
    val onDevice: Boolean,
    val boundingBoxes: Boolean,
    val markdown: Boolean,
    val languages: List<String>,
)

data class OcrOptions(
    val language: String = "it",
)

data class OcrTextBlock(
    val text: String,
    val bounds: RectF,
)

/** Singola parola riconosciuta da OCR in coordinate normalizzate [0..1] rispetto alla bitmap sorgente. */
data class OcrWord(
    val text: String,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
)

data class OcrResult(
    val text: String,
    val blocks: List<OcrTextBlock>,
    val words: List<OcrWord> = emptyList(),
)

interface OcrProvider {
    val id: String
    val capabilities: OcrCapabilities
    suspend fun recognize(page: Bitmap, options: OcrOptions): OcrResult
    fun cancel(jobId: String)
}
