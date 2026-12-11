package com.notebelle.recognition.ocr

import android.graphics.Bitmap
import android.graphics.RectF
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Implementazione on-device di [OcrProvider] basata su Google ML Kit Text Recognition v2
 * (modello Latin bundled offline — zero chiamate di rete, funziona senza Play Services download).
 */
class MlKitOcrProvider : OcrProvider, AutoCloseable {

    override val id: String = "mlkit-latin-v2"

    override val capabilities: OcrCapabilities = OcrCapabilities(
        onDevice = true,
        boundingBoxes = true,
        markdown = false,
        languages = listOf("it", "en", "fr", "de", "es", "pt"),
    )

    private val recognizerLock = Any()
    @Volatile private var recognizerInstance: TextRecognizer? = null
    private val cancelledJobs = ConcurrentHashMap<String, Boolean>()
    private val closed = AtomicBoolean(false)

    private fun getOrCreateRecognizer(): TextRecognizer? {
        if (closed.get()) return null
        return recognizerInstance ?: synchronized(recognizerLock) {
            if (closed.get()) null
            else recognizerInstance ?: runCatching {
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            }.getOrNull().also { recognizerInstance = it }
        }
    }

    override suspend fun recognize(page: Bitmap, options: OcrOptions): OcrResult {
        if (closed.get() || page.isRecycled) return OcrResult("", emptyList(), emptyList())
        val activeRecognizer = getOrCreateRecognizer() ?: return OcrResult("", emptyList(), emptyList())
        val pw = page.width.coerceAtLeast(1).toFloat()
        val ph = page.height.coerceAtLeast(1).toFloat()
        val image = InputImage.fromBitmap(page, 0)
        return suspendCancellableCoroutine { cont ->
            activeRecognizer.process(image)
                .addOnSuccessListener { visionText ->
                    if (!cont.isActive) return@addOnSuccessListener
                    val words = ArrayList<OcrWord>()
                    val blocks = visionText.textBlocks.mapNotNull { block ->
                        val t = block.text.trim()
                        if (t.isEmpty()) return@mapNotNull null
                        for (line in block.lines) {
                            for (el in line.elements) {
                                val wt = el.text.trim()
                                val eb = el.boundingBox
                                if (wt.isNotEmpty() && eb != null) {
                                    val x0 = (eb.left / pw).coerceIn(0f, 1f)
                                    val y0 = (eb.top / ph).coerceIn(0f, 1f)
                                    val x1 = (eb.right / pw).coerceIn(x0, 1f)
                                    val y1 = (eb.bottom / ph).coerceIn(y0, 1f)
                                    words.add(
                                        OcrWord(
                                            text = wt,
                                            x = x0,
                                            y = y0,
                                            w = (x1 - x0).coerceAtLeast(0.002f),
                                            h = (y1 - y0).coerceAtLeast(0.002f),
                                        ),
                                    )
                                }
                            }
                        }
                        val box = block.boundingBox
                        val rect = if (box != null) {
                            RectF(
                                box.left.toFloat(),
                                box.top.toFloat(),
                                box.right.toFloat(),
                                box.bottom.toFloat(),
                            )
                        } else {
                            RectF()
                        }
                        OcrTextBlock(text = t, bounds = rect)
                    }
                    cont.resume(OcrResult(text = visionText.text.trim(), blocks = blocks, words = words))
                }
                .addOnFailureListener { err ->
                    if (cont.isActive) cont.resumeWithException(err)
                }
                .addOnCanceledListener {
                    if (cont.isActive) cont.resume(OcrResult("", emptyList(), emptyList()))
                }
        }
    }

    override fun cancel(jobId: String) {
        cancelledJobs[jobId] = true
    }

    fun isCancelled(jobId: String): Boolean = cancelledJobs.remove(jobId) == true

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            // Non inizializza mai ML Kit durante close() se l'OCR non è mai stato usato nella nota!
            val toClose = synchronized(recognizerLock) {
                val cur = recognizerInstance
                recognizerInstance = null
                cur
            }
            runCatching { toClose?.close() }
        }
    }
}
