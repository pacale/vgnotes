package com.notebelle.export

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.notebelle.core.model.Scene
import com.notebelle.engine.document.AssetStore
import com.notebelle.engine.pdf.PdfManager
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * Stampa nativa tramite Android [PrintManager]: genera il PDF vettoriale in background
 * (mai sul Main Thread → zero ANR anche su note lunghe) e lo trasmette allo spooler di stampa.
 */
object DocumentPrintHelper {

    fun printScene(
        context: Context,
        jobName: String,
        scene: Scene,
        assets: AssetStore,
        pdfManager: PdfManager,
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val safeName = jobName.ifBlank { "VGnotes" }
        printManager.print(
            safeName,
            ScenePrintDocumentAdapter(context.applicationContext, safeName, scene, assets, pdfManager),
            PrintAttributes.Builder().build(),
        )
    }

    private class ScenePrintDocumentAdapter(
        private val appContext: Context,
        private val jobName: String,
        private val scene: Scene,
        private val assets: AssetStore,
        private val pdfManager: PdfManager,
    ) : PrintDocumentAdapter() {

        private val ioExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "VGnotes-Print").apply { isDaemon = true }
        }
        @Volatile private var tempPdf: File? = null
        @Volatile private var pageCount: Int = 1

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?,
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            ioExecutor.execute {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return@execute
                }
                val dir = File(appContext.cacheDir, "exports").apply { mkdirs() }
                val outFile = File(dir, "print_${System.currentTimeMillis()}.pdf")
                runCatching {
                    FileOutputStream(outFile).use { fos ->
                        val res = PdfVectorExporter.exportPdf(
                            context = appContext,
                            scene = scene,
                            assets = assets,
                            pdfManager = pdfManager,
                            output = fos,
                            mode = PdfExportMode.ORIGINAL_VECTOR,
                        )
                        pageCount = res.pageCount.coerceAtLeast(1)
                    }
                    if (cancellationSignal?.isCanceled == true) {
                        outFile.delete()
                        callback.onLayoutCancelled()
                        return@execute
                    }
                    tempPdf?.delete()
                    tempPdf = outFile
                }.onSuccess {
                    val info = PrintDocumentInfo.Builder("$jobName.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(pageCount)
                        .build()
                    callback.onLayoutFinished(info, true)
                }.onFailure { err ->
                    outFile.delete()
                    callback.onLayoutFailed(err.message ?: "Errore preparazione stampa")
                }
            }
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback,
        ) {
            val file = tempPdf
            if (file == null || !file.exists()) {
                callback.onWriteFailed(com.notebelle.core.model.l10nText("File PDF di stampa non disponibile", "Print PDF file unavailable"))
                return
            }
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }
            ioExecutor.execute {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    return@execute
                }
                runCatching {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    }
                }.onSuccess {
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                }.onFailure { err ->
                    callback.onWriteFailed(err.message ?: "Errore scrittura stampa")
                }
            }
        }

        override fun onFinish() {
            ioExecutor.shutdown()
            tempPdf?.delete()
            tempPdf = null
        }
    }
}
