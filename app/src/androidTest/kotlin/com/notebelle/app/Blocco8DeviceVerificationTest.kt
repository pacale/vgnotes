package com.notebelle.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.engine.document.AssetStore
import com.notebelle.engine.document.ObjectGeometry
import com.notebelle.engine.document.ScribbleEraseDetector
import com.notebelle.engine.pdf.PdfDocumentHandle
import com.notebelle.engine.pdf.PdfManager
import com.notebelle.engine.pdf.PdfPageTextDiskCache
import com.notebelle.export.LatexFormulaRenderer
import com.notebelle.export.PdfExportMode
import com.notebelle.export.PdfVectorExporter
import com.notebelle.export.ScenePageRasterizer
import com.notebelle.imports.pptx.PptxToPdfConverter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifica end-to-end su Redmi Pad 2 Pro reale (Android 16 ARM64), 100% NON distruttiva:
 * usa esclusivamente una sottocartella temporanea in `cacheDir` (zero modifiche al DB o note utente).
 */
@RunWith(AndroidJUnit4::class)
class Blocco8DeviceVerificationTest {

    private lateinit var workDir: File
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        workDir = File(context.cacheDir, "blocco8_verify_${System.currentTimeMillis()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        runCatching { workDir.deleteRecursively() }
    }

    @Test
    fun latexFormulaRendersCrispBitmapsAndExportsPdf() {
        LatexFormulaRenderer.clearCache()
        LatexFormulaRenderer.init(context)

        val formulas = listOf(
            "\\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}",
            "\\int_{0}^{\\infty} e^{-x^2}\\,dx = \\frac{\\sqrt{\\pi}}{2}",
            "\\alpha + \\beta + \\Delta = \\Omega",
            "\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}",
            "\\begin{cases} x & x \\ge 0 \\\\ -x & x < 0 \\end{cases}",
        )

        val t0 = System.nanoTime()
        for (latex in formulas) {
            val res = LatexFormulaRenderer.render(context, latex, 28f, 0xFF1B5FAA.toInt())
            assertNull("LaTeX valido non deve dare errore: $latex -> ${res.errorMessage}", res.errorMessage)
            val bmp = res.bitmap
            assertNotNull("Bitmap nulla per $latex", bmp)
            assertTrue("Bitmap vuota per $latex", bmp!!.width > 20 && bmp.height > 15)
            assertTrue("Dimensioni mondo troppo piccole per $latex", res.worldWidth > 15f && res.worldHeight > 12f)
            assertTrue("Nessun pixel disegnato per $latex", countInkPixels(bmp) > 25)
        }
        val firstPassMs = (System.nanoTime() - t0) / 1_000_000L

        val t1 = System.nanoTime()
        val cachedRes = LatexFormulaRenderer.render(context, formulas[0], 28f, 0xFF1B5FAA.toInt())
        val cacheHitMs = (System.nanoTime() - t1) / 1_000_000L
        assertNotNull(cachedRes.bitmap)
        Log.i(TAG, "LaTeX 5 formule renderizzate in ${firstPassMs}ms (cache hit: ${cacheHitMs}ms)")

        // Verifica gestione sicura di LaTeX invalido (nessun crash)
        val bad = LatexFormulaRenderer.render(context, "\\begin{pmatrix} a & b", 28f, Color.BLACK)
        assertNotNull("Errore LaTeX atteso per ambiente non chiuso", bad.errorMessage)

        // Verifica rasterizzazione PNG + export PDF vettoriale con FormulaPayload
        val (w, h) = LatexFormulaRenderer.measureWorldSize(context, formulas[1], 32f, 0xFF1B5FAA.toInt())
        val formulaObj = SceneObject(
            id = "f-1",
            payload = ObjectPayload.FormulaPayload(formulas[1], 32f, 0xFF1B5FAA.toInt(), w, h),
            transform = AffineTransform.translation(80f, 100f),
        )
        val scene = Scene(
            documentId = "doc-latex-test",
            canvasType = CanvasType.PAGED,
            pageSetup = PageSetup(width = 595f, height = 842f, gap = 24f),
            pageCount = 1,
            objects = listOf(formulaObj),
        )
        val assets = AssetStore(File(workDir, "store"))
        val pdfMgr = PdfManager(context)
        try {
            val pages = ScenePageRasterizer.computeExportPages(scene)
            val pageBmp = ScenePageRasterizer.rasterizePage(scene, pages.first(), assets, pdfMgr, dpi = 144)
            try {
                assertTrue("Pagina rasterizzata deve contenere i pixel della formula", countNonWhitePixels(pageBmp) > 50)
            } finally {
                pageBmp.recycle()
            }

            val exportedPdf = File(workDir, "formula_export.pdf")
            FileOutputStream(exportedPdf).use { out ->
                PdfVectorExporter.exportPdf(
                    context = context,
                    scene = scene,
                    assets = assets,
                    pdfManager = pdfMgr,
                    output = out,
                    mode = PdfExportMode.ORIGINAL_VECTOR,
                )
            }
            assertTrue("PDF esportato deve esistere ed essere non vuoto", exportedPdf.exists() && exportedPdf.length() > 500)
            PdfDocumentHandle.open(exportedPdf).use { handle ->
                assertEquals(1, handle.pageCount)
                val rendered = handle.renderPage(0, 600)
                try {
                    assertTrue("PDF esportato deve renderizzare la formula", countNonWhitePixels(rendered) > 50)
                } finally {
                    rendered.recycle()
                }
            }
        } finally {
            pdfMgr.closeAll()
        }
    }

    @Test
    fun pptxConvertsOfflineToSearchableVectorPdfAndRendersOnDevice() = runBlocking {
        val pptxFile = File(workDir, "lezione_test.pptx")
        buildRealisticSamplePptx(pptxFile)

        val outPdf = File(workDir, "lezione_test.pdf")
        val progressSteps = mutableListOf<Pair<Int, Int>>()
        val t0 = System.nanoTime()
        val result = PptxToPdfConverter.convertToPdf(pptxFile, outPdf) { cur, tot ->
            progressSteps += cur to tot
        }
        val convertMs = (System.nanoTime() - t0) / 1_000_000L
        Log.i(TAG, "PPTX (3 slide) -> PDF vettoriale offline in ${convertMs}ms, size=${outPdf.length()} bytes")

        assertEquals(3, result.slideCount)
        assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), progressSteps)
        assertTrue("PDF generato troppo piccolo", outPdf.exists() && outPdf.length() > 1000)

        // Verifica con PdfRenderer + PDFBox reali sul tablet
        val pdfMgr = PdfManager(context)
        try {
            val handle = pdfMgr.handle("pptx-asset", outPdf)!!
            assertEquals(3, handle.pageCount)
            val (pw, ph) = handle.pageSizePoints(0)
            assertEquals(960f, pw, 2f)
            assertEquals(540f, ph, 2f)

            // 1. Rendering visivo di tutte e 3 le slide (verifica che sfondo/testo/immagine/tabella siano presenti)
            for (pIdx in 0 until 3) {
                val bmp = handle.renderPage(pIdx, 960)
                try {
                    val nonWhite = countNonWhitePixels(bmp)
                    Log.i(TAG, "Slide ${pIdx + 1} renderizzata (${bmp.width}x${bmp.height}): $nonWhite pixel non bianchi")
                    assertTrue("Slide ${pIdx + 1} non deve essere bianca", nonWhite > 500)
                } finally {
                    bmp.recycle()
                }
            }

            // 2. Testo vettoriale ricercabile e selezionabile via PDFBox + coordinate parola esatte!
            val page0Text = handle.text(0)
            Log.i(TAG, "PDFBox testo Slide 1: ${page0Text.replace("\n", " | ")}")
            assertTrue("Il PDF generato deve contenere testo vettoriale ricercabile 'Thread'", page0Text.contains("Thread", ignoreCase = true))
            val page0Words = handle.words(0)
            val threadWord = page0Words.firstOrNull { it.text.contains("Thread", ignoreCase = true) }
            assertNotNull("PDFBox deve trovare le coordinate esatte della parola 'Thread'", threadWord)
            assertTrue("Bounding box parola valido", threadWord!!.w > 0f && threadWord.h > 0f)

            val page2Text = handle.text(2)
            assertTrue("Tabella Slide 3 ricercabile ('Ready')", page2Text.contains("Ready", ignoreCase = true))

            // 3. Verifica concorrenza lock separati (renderPage || text/words senza deadlock)
            val renderJob = async(Dispatchers.Default) {
                repeat(4) { i ->
                    val b = handle.renderPage(i % 3, 640)
                    b.recycle()
                }
            }
            val searchJob = async(Dispatchers.IO) {
                repeat(4) { i ->
                    handle.text(i % 3)
                    handle.words(i % 3)
                }
            }
            renderJob.await()
            searchJob.await()

            // 4. Verifica cache binaria su disco PdfPageTextDiskCache (< 20 ms)
            val cacheDirDoc = File(workDir, "doc_cache").apply { mkdirs() }
            PdfPageTextDiskCache.save(cacheDirDoc, "pptx-asset", outPdf, result.pageTexts)
            val tc0 = System.nanoTime()
            val reloaded = PdfPageTextDiskCache.load(cacheDirDoc, "pptx-asset", outPdf)
            val cacheLoadMs = (System.nanoTime() - tc0) / 1_000_000L
            Log.i(TAG, "PdfPageTextDiskCache reload in ${cacheLoadMs}ms")
            assertEquals(result.pageTexts, reloaded)
            assertTrue("Cache disco deve caricarsi in < 50ms (misurato ${cacheLoadMs}ms)", cacheLoadMs < 50L)
        } finally {
            pdfMgr.closeAll()
        }
    }

    @Test
    fun cursiveGuardAndTriangleArrowsWorkOnDevice() {
        // 1. Parola in corsivo lunga (movimento progressivo verso destra) -> NON deve essere cancellata
        val cursivePts = mutableListOf<StrokePoint>()
        var t = 0L
        for (i in 0..70) {
            val x = 20f + i * 3.2f + 4f * sin(i * 0.7).toFloat()
            val y = 100f + 16f * sin(i * 0.95).toFloat()
            cursivePts += StrokePoint(x, y, t)
            t += 12L
        }
        assertFalse("Il corsivo NON deve attivare scribble-to-erase", ScribbleEraseDetector.isScribble(cursivePts))

        // 2. Scarabocchio fitto avanti-indietro sul posto -> DEVE cancellare
        val scribblePts = mutableListOf<StrokePoint>()
        t = 0L
        for (pass in 0 until 7) {
            val leftToRight = pass % 2 == 0
            for (step in 0..8) {
                val frac = step / 8f
                val x = if (leftToRight) 40f + frac * 70f else 110f - frac * 70f
                val y = 80f + pass * 3.5f + (if (step % 2 == 0) -2f else 2f)
                scribblePts += StrokePoint(x, y, t)
                t += 10L
            }
        }
        assertTrue("Lo scarabocchio sul posto DEVE attivare scribble-to-erase", ScribbleEraseDetector.isScribble(scribblePts))

        // 3. Connettore su triangolo -> si ferma sul lato obliquo (x ≈ 102, NON x = 120)
        val tri = SceneObject("tri", ObjectPayload.ShapePayload(ShapeKind.TRIANGLE, 120f, 120f, Color.BLACK, 2f))
        val box = SceneObject(
            "box",
            ObjectPayload.ShapePayload(ShapeKind.RECT, 80f, 80f, Color.BLACK, 2f),
            transform = AffineTransform.translation(300f, 40f),
        )
        val conn = ObjectPayload.ConnectorPayload("tri", "box", Color.BLACK, 2f)
        val anchors = ObjectGeometry.connectorAnchors(conn, mapOf("tri" to tri, "box" to box))!!
        assertEquals(102f, anchors.first.first, 1.5f)
        assertEquals(298f, anchors.second.first, 1.5f)
    }

    private fun buildRealisticSamplePptx(target: File) {
        // Genera una vera PNG colorata 120x80 da incorporare nella slide 2
        val pngBytes = ByteArrayOutputStream().use { bos ->
            val bmp = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(Color.rgb(27, 95, 170))
            val p = android.graphics.Paint().apply { color = Color.rgb(230, 81, 0) }
            c.drawCircle(60f, 40f, 28f, p)
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
            bmp.recycle()
            bos.toByteArray()
        }

        ZipOutputStream(FileOutputStream(target)).use { zos ->
            fun putText(path: String, text: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(text.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            fun putBytes(path: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(bytes)
                zos.closeEntry()
            }

            putBytes("ppt/media/diagram1.png", pngBytes)
            putText(
                "ppt/theme/theme1.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                  <a:themeElements>
                    <a:clrScheme name="VG">
                      <a:dk1><a:srgbClr val="1F2328"/></a:dk1>
                      <a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>
                      <a:accent1><a:srgbClr val="1B5FAA"/></a:accent1>
                    </a:clrScheme>
                  </a:themeElements>
                </a:theme>""",
            )
            putText(
                "ppt/slideLayouts/slideLayout1.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:sldLayout xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                             xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                  <p:cSld><p:spTree>
                    <p:sp>
                      <p:nvSpPr><p:cNvPr id="2" name="Title"/><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                      <p:spPr><a:xfrm><a:off x="635000" y="381000"/><a:ext cx="10922000" cy="1143000"/></a:xfrm></p:spPr>
                    </p:sp>
                    <p:sp>
                      <p:nvSpPr><p:cNvPr id="3" name="Body"/><p:nvPr><p:ph type="body" idx="1"/></p:nvPr></p:nvSpPr>
                      <p:spPr><a:xfrm><a:off x="635000" y="1778000"/><a:ext cx="10922000" cy="4318000"/></a:xfrm></p:spPr>
                    </p:sp>
                  </p:spTree></p:cSld>
                </p:sldLayout>""",
            )
            putText(
                "ppt/presentation.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <p:sldIdLst>
                    <p:sldId id="256" r:id="rId1"/>
                    <p:sldId id="257" r:id="rId2"/>
                    <p:sldId id="258" r:id="rId3"/>
                  </p:sldIdLst>
                  <p:sldSz cx="12192000" cy="6858000"/>
                </p:presentation>""",
            )
            putText(
                "ppt/_rels/presentation.xml.rels",
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide1.xml"/>
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide2.xml"/>
                  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide3.xml"/>
                </Relationships>""",
            )
            putText(
                "ppt/slides/_rels/slide1.xml.rels",
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rLay1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
                </Relationships>""",
            )
            putText(
                "ppt/slides/slide1.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                       xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                  <p:cSld><p:spTree>
                    <p:sp>
                      <p:nvSpPr><p:cNvPr id="2" name="Title"/><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                      <p:spPr><a:solidFill><a:schemeClr val="accent1"/></a:solidFill></p:spPr>
                      <p:txBody><a:p><a:r><a:rPr sz="3400" b="1"/><a:t>Sistemi Operativi — Thread</a:t></a:r></a:p></p:txBody>
                    </p:sp>
                    <p:sp>
                      <p:nvSpPr><p:cNvPr id="3" name="Body"/><p:nvPr><p:ph type="body" idx="1"/></p:nvPr></p:nvSpPr>
                      <p:spPr/>
                      <p:txBody>
                        <a:p><a:pPr><a:buChar char="•"/></a:pPr><a:r><a:rPr sz="2000"/><a:t>Condivisione memoria heap e file descriptor</a:t></a:r></a:p>
                        <a:p><a:pPr><a:buChar char="•"/></a:pPr><a:r><a:rPr sz="2000" i="1"/><a:t>Stack indipendente per ogni thread</a:t></a:r></a:p>
                      </p:txBody>
                    </p:sp>
                  </p:spTree></p:cSld>
                </p:sld>""",
            )
            putText(
                "ppt/slides/_rels/slide2.xml.rels",
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rImg1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/diagram1.png"/>
                </Relationships>""",
            )
            putText(
                "ppt/slides/slide2.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                       xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                       xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <p:cSld><p:spTree>
                    <p:pic>
                      <p:blipFill><a:blip r:embed="rImg1"/></p:blipFill>
                      <p:spPr><a:xfrm><a:off x="1270000" y="1016000"/><a:ext cx="6350000" cy="4064000"/></a:xfrm></p:spPr>
                    </p:pic>
                  </p:spTree></p:cSld>
                </p:sld>""",
            )
            putText(
                "ppt/slides/slide3.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                       xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                  <p:cSld><p:spTree>
                    <p:graphicFrame>
                      <p:xfrm><a:off x="635000" y="762000"/><a:ext cx="10160000" cy="3048000"/></p:xfrm>
                      <a:graphic><a:graphicData>
                        <a:tbl>
                          <a:tblGrid><a:gridCol w="3810000"/><a:gridCol w="6350000"/></a:tblGrid>
                          <a:tr h="762000">
                            <a:tc><a:tcPr><a:solidFill><a:schemeClr val="accent1"/></a:solidFill></a:tcPr><a:txBody><a:p><a:r><a:rPr b="1"/><a:t>Stato</a:t></a:r></a:p></a:txBody></a:tc>
                            <a:tc><a:tcPr><a:solidFill><a:schemeClr val="accent1"/></a:solidFill></a:tcPr><a:txBody><a:p><a:r><a:rPr b="1"/><a:t>Descrizione</a:t></a:r></a:p></a:txBody></a:tc>
                          </a:tr>
                          <a:tr h="762000">
                            <a:tc><a:txBody><a:p><a:r><a:t>Ready</a:t></a:r></a:p></a:txBody></a:tc>
                            <a:tc><a:txBody><a:p><a:r><a:t>In coda CPU pronto allo scheduling</a:t></a:r></a:p></a:txBody></a:tc>
                          </a:tr>
                        </a:tbl>
                      </a:graphicData></a:graphic>
                    </p:graphicFrame>
                  </p:spTree></p:cSld>
                </p:sld>""",
            )
        }
    }

    private fun countInkPixels(bmp: Bitmap): Int {
        var count = 0
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        for (px in pixels) {
            if (((px ushr 24) and 0xFF) > 30) count++
        }
        return count
    }

    private fun countNonWhitePixels(bmp: Bitmap): Int {
        var count = 0
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        for (px in pixels) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            if (r < 245 || g < 245 || b < 245) count++
        }
        return count
    }

    private companion object {
        const val TAG = "Blocco8Verify"
    }
}
