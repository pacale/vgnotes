package com.notebelle.engine.pdf

import android.content.Context
import android.util.LruCache
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

// Handle aperti bounded (LRU): un PDF 300 pagine non deve tenere memoria per
// ogni documento visitato. PdfBox inizializzato una tantum (font/risorse).
class PdfManager(context: Context, maxOpen: Int = 3) {

    private val initialized = AtomicBoolean(false)
    private val appContext = context.applicationContext

    private val handles = object : LruCache<String, PdfDocumentHandle>(maxOpen) {
        override fun entryRemoved(evicted: Boolean, key: String, oldValue: PdfDocumentHandle, newValue: PdfDocumentHandle?) {
            if (evicted || oldValue !== newValue) oldValue.close()
        }
    }

    // Init PdfBox (font/risorse, pesante) SOLO off-main al primo handle: nel
    // constructor del VM rallenterebbe il main thread e i test pixel andrebbero
    // in race (flaky). Chiamare handle() da Dispatchers.IO/Default.
    private fun ensureInit() {
        if (initialized.compareAndSet(false, true)) {
            runCatching { PDFBoxResourceLoader.init(appContext) }
        }
    }

    fun handle(assetId: String, file: File): PdfDocumentHandle? = synchronized(handles) {
        handles.get(assetId) ?: runCatching {
            ensureInit()
            PdfDocumentHandle.open(file).also { handles.put(assetId, it) }
        }.getOrNull()
    }

    fun close(assetId: String) {
        synchronized(handles) { handles.remove(assetId) }
    }

    fun closeAll() {
        synchronized(handles) { handles.evictAll() }
    }
}