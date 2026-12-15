package com.notebelle.engine.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// Accesso a un PDF: PdfRenderer (display, NON thread-safe → serializzato per
// istanza) + PdfBox (testo/TOC/link). L'asset originale non viene mai modificato.
class PdfDocumentHandle private constructor(
    private val renderer: PdfRenderer,
    private val fd: ParcelFileDescriptor,
    private val file: File,
) : AutoCloseable {

    // Lock separati: PdfRenderer (display) e PDFBox (testo/parole/TOC/link) sono indipendenti,
    // quindi rendering e ricerca testo non si bloccano mai a vicenda.
    private val renderLock = Any()
    private val boxLock = Any()
    private val wordCache = android.util.LruCache<Int, List<PdfWord>>(64)

    // PdfBox (testo/TOC/link) caricato LAZY: il parsing di un PDF 300 pagine non
    // deve pagare la latency di import/display (solo PdfRenderer serve subito).
    private var box: PDDocument? = null

    private fun box(): PDDocument? = synchronized(boxLock) {
        box ?: runCatching { PDDocument.load(file) }.getOrNull().also { box = it }
    }

    val pageCount: Int get() = synchronized(renderLock) { renderer.pageCount }

    // Dimensioni pagina in punti PDF (1/72"): base per le unità mondo.
    fun pageSizePoints(index: Int): Pair<Float, Float> = synchronized(renderLock) {
        renderer.openPage(index).use { it.width.toFloat() to it.height.toFloat() }
    }

    fun renderPage(index: Int, targetWidthPx: Int): Bitmap = synchronized(renderLock) {
        renderer.openPage(index).use { page ->
            val srcW = max(1, page.width)
            val srcH = max(1, page.height)
            var w = targetWidthPx.coerceIn(1, MAX_RENDER_EDGE_PX)
            var h = max(1, (srcH.toFloat() * w / srcW).toInt())
            if (h > MAX_RENDER_EDGE_PX) {
                h = MAX_RENDER_EDGE_PX
                w = max(1, (srcW.toFloat() * h / srcH).toInt())
            }
            val pixels = w.toLong() * h.toLong()
            if (pixels > MAX_RENDER_PIXELS) {
                val scale = kotlin.math.sqrt(MAX_RENDER_PIXELS.toDouble() / pixels.toDouble())
                w = max(1, (w * scale).toInt())
                h = max(1, (h * scale).toInt())
            }
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }
    }

    private val textCache = android.util.LruCache<Int, String>(512)

    fun seedTextCache(pages: Map<Int, String>) {
        pages.forEach { (idx, txt) -> textCache.put(idx, txt) }
    }

    fun cachedText(index: Int): String? = textCache.get(index)

    fun text(index: Int): String {
        textCache.get(index)?.let { return it }
        val doc = box() ?: return ""
        val extracted = synchronized(boxLock) {
            textCache.get(index)?.let { return@synchronized it }
            runCatching {
                PDFTextStripper().apply {
                    startPage = index + 1
                    endPage = index + 1
                }.getText(doc)
            }.getOrDefault("")
        }
        textCache.put(index, extracted)
        return extracted
    }

    // Singola parola digitale con bounding box normalizzato [0..1] (origine alto-sinistra).
    data class PdfWord(
        val text: String,
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
    )

    fun words(index: Int): List<PdfWord> {
        wordCache.get(index)?.let { return it }
        val doc = box() ?: return emptyList()
        val extracted = synchronized(boxLock) {
            wordCache.get(index)?.let { return@synchronized it }
            runCatching {
                val page = doc.getPage(index)
                val crop = page.cropBox ?: page.mediaBox
                val pw = crop.width.coerceAtLeast(1f)
                val ph = crop.height.coerceAtLeast(1f)
                val result = mutableListOf<PdfWord>()
                val stripper = object : PDFTextStripper() {
                    override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                        if (textPositions.isEmpty()) return
                        val sb = StringBuilder()
                        var minX = Float.POSITIVE_INFINITY
                        var minY = Float.POSITIVE_INFINITY
                        var maxX = Float.NEGATIVE_INFINITY
                        var maxY = Float.NEGATIVE_INFINITY
                        var prevRight = Float.NaN
                        var prevBaseY = Float.NaN
                        var prevH = 0f

                        fun flush() {
                            val token = sb.toString().trim()
                            if (token.isNotEmpty() && minX < maxX && minY < maxY) {
                                val nx = (minX / pw).coerceIn(0f, 1f)
                                val ny = (minY / ph).coerceIn(0f, 1f)
                                val nw = ((maxX - minX) / pw).coerceIn(0.001f, 1f - nx)
                                val nh = ((maxY - minY) / ph).coerceIn(0.002f, 1f - ny)
                                result.add(PdfWord(token, nx, ny, nw, nh))
                            }
                            sb.setLength(0)
                            minX = Float.POSITIVE_INFINITY
                            minY = Float.POSITIVE_INFINITY
                            maxX = Float.NEGATIVE_INFINITY
                            maxY = Float.NEGATIVE_INFINITY
                        }

                        for (tp in textPositions) {
                            val u = tp.unicode ?: continue
                            if (u.isBlank()) {
                                flush()
                                prevRight = Float.NaN
                                continue
                            }
                            val tx = tp.xDirAdj
                            val tw = tp.widthDirAdj.coerceAtLeast(1f)
                            val th = tp.heightDir.coerceAtLeast(4f)
                            val baseY = tp.yDirAdj
                            val topY = baseY - th
                            val botY = baseY + th * 0.2f
                            if (!prevRight.isNaN()) {
                                val spaceThresh = tp.widthOfSpace.takeIf { it > 0.5f } ?: (th * 0.25f)
                                val gapX = tx - prevRight
                                val jumpY = abs(baseY - prevBaseY)
                                if (gapX > spaceThresh * 0.45f || gapX < -tw || jumpY > max(th, prevH) * 0.65f) {
                                    flush()
                                }
                            }
                            sb.append(u)
                            minX = min(minX, tx)
                            minY = min(minY, topY)
                            maxX = max(maxX, tx + tw)
                            maxY = max(maxY, botY)
                            prevRight = tx + tw
                            prevBaseY = baseY
                            prevH = th
                        }
                        flush()
                    }
                }
                stripper.sortByPosition = true
                stripper.startPage = index + 1
                stripper.endPage = index + 1
                stripper.getText(doc)
                result
            }.getOrDefault(emptyList())
        }
        wordCache.put(index, extracted)
        return extracted
    }

    data class TocEntry(val title: String, val pageIndex: Int, val level: Int)

    fun toc(): List<TocEntry> {
        val doc = box() ?: return emptyList()
        return synchronized(boxLock) {
            runCatching {
                val out = mutableListOf<TocEntry>()
                fun walk(item: PDOutlineItem?, level: Int) {
                    var cur = item
                    while (cur != null) {
                        val page = runCatching {
                            (cur.destination as? PDPageDestination)?.retrievePageNumber()
                        }.getOrNull() ?: -1
                        out.add(TocEntry(cur.title ?: "", page, level))
                        walk(cur.firstChild, level + 1)
                        cur = cur.nextSibling
                    }
                }
                walk(doc.documentCatalog?.documentOutline?.firstChild, 0)
                out
            }.getOrDefault(emptyList())
        }
    }

    // Rect normalizzati (origine alto-sinistra) + destinazione pagina o URL.
    data class PdfLink(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val targetPage: Int?,
        val url: String?,
    )

    fun links(index: Int): List<PdfLink> {
        val doc = box() ?: return emptyList()
        return synchronized(boxLock) {
            runCatching {
                val page = doc.getPage(index)
                val pw = page.mediaBox.width
                val ph = page.mediaBox.height
                if (pw <= 0f || ph <= 0f) return@runCatching emptyList()
                page.annotations.filterIsInstance<PDAnnotationLink>().mapNotNull { link ->
                    val r = link.rectangle ?: return@mapNotNull null
                    val action = link.action
                    val target = (action as? PDActionGoTo)?.let {
                        runCatching { (it.destination as? PDPageDestination)?.retrievePageNumber() }.getOrNull()
                    }
                    val url = (action as? PDActionURI)?.uri
                    PdfLink(
                        x = r.lowerLeftX / pw,
                        y = (ph - r.upperRightY) / ph,
                        w = r.width / pw,
                        h = r.height / ph,
                        targetPage = target,
                        url = url,
                    )
                }
            }.getOrDefault(emptyList())
        }
    }

    // Annotazioni esistenti (highlight/ink/note/forme) in coord normalizzate
    // (origine alto-sinistra), per importarle come oggetti editabili (M4b).
    data class PdfAnnotation(
        val kind: String,
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val colorArgb: Int,
        val contents: String,
        val quads: List<FloatArray>,
        val inkPaths: List<List<Pair<Float, Float>>>,
    )

    fun annotations(index: Int): List<PdfAnnotation> {
        val doc = box() ?: return emptyList()
        return synchronized(boxLock) {
            runCatching {
                val page = doc.getPage(index)
                val pw = page.mediaBox.width
                val ph = page.mediaBox.height
                if (pw <= 0f || ph <= 0f) return@runCatching emptyList()
                fun nx(v: Float) = v / pw
                fun ny(v: Float) = (ph - v) / ph
                // pdfbox-android espone un set ridotto di classi annotazione: si
                // discrimina per subtype e si leggono i dati dal COS dove serve.
                page.annotations.mapNotNull { ann ->
                    val r = ann.rectangle ?: return@mapNotNull null
                    val color = runCatching { ann.color?.toRGB() ?: 0xFFE8A33D.toInt() }.getOrDefault(0xFFE8A33D.toInt())
                    val x = nx(r.lowerLeftX); val y = ny(r.upperRightY)
                    val w = nx(r.width); val h = ny(r.height)
                    when (ann.subtype) {
                        "Highlight", "Underline", "StrikeOut", "Squiggly" -> {
                            val quads = (ann as? PDAnnotationTextMarkup)?.quadPoints
                            PdfAnnotation(
                                "highlight", x, y, w, h, color, "",
                                quads?.toList()?.chunked(8)?.map { q ->
                                    floatArrayOf(nx(q[0]), ny(q[1]), nx(q[2]), ny(q[3]), nx(q[4]), ny(q[5]), nx(q[6]), ny(q[7]))
                                } ?: emptyList(),
                                emptyList(),
                            )
                        }
                        "Ink" -> {
                            val ink = ann.cosObject.getDictionaryObject(COSName.getPDFName("InkList")) as? COSArray
                            PdfAnnotation(
                                "ink", x, y, w, h, color, "", emptyList(),
                                ink?.mapNotNull { pathArr ->
                                    (pathArr as? COSArray)?.mapNotNull { it as? COSNumber }
                                        ?.chunked(2)?.map { Pair(nx(it[0].floatValue()), ny(it[1].floatValue())) }
                                } ?: emptyList(),
                            )
                        }
                        "Square" -> PdfAnnotation("square", x, y, w, h, color, "", emptyList(), emptyList())
                        "Circle" -> PdfAnnotation("circle", x, y, w, h, color, "", emptyList(), emptyList())
                        "FreeText", "Text" -> PdfAnnotation("text", x, y, w, h, color, ann.contents ?: "", emptyList(), emptyList())
                        else -> null
                    }
                }
            }.getOrDefault(emptyList())
        }
    }

    override fun close() {
        synchronized(renderLock) {
            runCatching { renderer.close() }
            // PdfRenderer.close() NON chiude il descriptor: va chiuso qui.
            runCatching { fd.close() }
        }
        synchronized(boxLock) {
            wordCache.evictAll()
            textCache.evictAll()
            runCatching { box?.close() }
            box = null
        }
    }

    companion object {
        private const val MAX_RENDER_EDGE_PX = 2560
        // ~12 MB per pagina (ARGB_8888 = 4 byte/px): nitido su tablet (~1450x2060)
        // e permette alla cache LRU di tenere 6-10 pagine contemporaneamente senza eviction/flicker.
        private const val MAX_RENDER_PIXELS = 3_000_000L

        fun open(file: File): PdfDocumentHandle {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = try {
                PdfRenderer(fd)
            } catch (t: Throwable) {
                runCatching { fd.close() }
                throw t
            }
            return PdfDocumentHandle(renderer, fd, file)
        }
    }
}