package com.notebelle.engine.pdf

import android.graphics.Bitmap
import android.util.LruCache
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

// Cache bitmap delle pagine PDF a risoluzione ADATTIVA: bucket geometrici (fatt.
// 1.5) così il re-render scatta solo oltre soglia di zoom, non a ogni tick.
// LRU bounded in byte (32MB): tiene poche pagine full-page; le bitmap evicted
// vengono riciclate dopo una grace (un draw in corso deve finire). I pixel Bitmap
// stanno nell'heap nativo: senza recycle esplicito il GC java (heap piccolo) non
// li libera e il PSS cresce a ogni pagina renderizzata.
class PdfPageCache(
    private val manager: PdfManager,
    maxBytes: Long = adaptiveMaxBytes(),
) {

    private val recycleHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val pendingRecycle =
        java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<Bitmap, Boolean>())

    // Ultima bitmap per pagina (qualunque bucket): consente di disegnare una scala
    // stale durante zoom/pan invece di un placeholder (niente flicker).
    // ConcurrentHashMap: scritta da IO (load) e letta da Main (peekAny); un HashMap
    // plain andarebbe in race di resize → loop infinito/thread hang.
    private val latest = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()

    private val cache = object : LruCache<String, Bitmap>(max(1, (maxBytes / 1024).toInt())) {
        override fun sizeOf(key: String, value: Bitmap): Int = max(1, value.byteCount / 1024)

        override fun entryRemoved(evicted: Boolean, key: String, oldValue: Bitmap, newValue: Bitmap?) {
            if (oldValue !== newValue) {
                val pageKey = key.substringBeforeLast(":")
                if (!evicted && latest[pageKey] === oldValue) latest.remove(pageKey)
                scheduleRecycle(
                    bitmap = oldValue,
                    delayMs = if (evicted) 2000L else 200L,
                    pageKeyToRemove = if (evicted) pageKey else null,
                )
            }
        }
    }

    private fun scheduleRecycle(bitmap: Bitmap, delayMs: Long = 200L, pageKeyToRemove: String? = null) {
        if (bitmap.isRecycled) return
        if (delayMs <= 0L) {
            pendingRecycle.remove(bitmap)
            if (!bitmap.isRecycled) bitmap.recycle()
            if (pageKeyToRemove != null && latest[pageKeyToRemove] === bitmap) latest.remove(pageKeyToRemove)
            return
        }
        pendingRecycle.add(bitmap)
        recycleHandler.postDelayed({
            pendingRecycle.remove(bitmap)
            if (!bitmap.isRecycled) bitmap.recycle()
            if (pageKeyToRemove != null && latest[pageKeyToRemove] === bitmap) latest.remove(pageKeyToRemove)
        }, delayMs)
    }

    private fun bucket(scalePxPerWorld: Float): Int =
        max(0, (ln(max(1e-3f, scalePxPerWorld) / BASE_SCALE) / ln(FACTOR)).roundToInt())

    private fun key(assetId: String, pageIndex: Int, b: Int): String = "$assetId:$pageIndex:$b"

    fun peek(assetId: String, pageIndex: Int, scalePxPerWorld: Float): Bitmap? =
        cache.get(key(assetId, pageIndex, bucket(scalePxPerWorld)))

    fun peekAny(assetId: String, pageIndex: Int): Bitmap? =
        latest["$assetId:$pageIndex"]?.takeIf { !it.isRecycled }

    // Render sincrono (chiamare off-main) della pagina intera alla scala bucket.
    fun load(assetId: String, file: java.io.File, pageIndex: Int, worldWidth: Float, scalePxPerWorld: Float): Bitmap? {
        val b = bucket(scalePxPerWorld)
        val k = key(assetId, pageIndex, b)
        cache.get(k)?.takeIf { !it.isRecycled }?.let { return it }
        val handle = manager.handle(assetId, file) ?: return null
        val targetPx = (worldWidth * BASE_SCALE * FACTOR.pow(b))
            .roundToInt()
            .coerceIn(64, MAX_RENDER_EDGE_PX)
        val bitmap = runCatching { handle.renderPage(pageIndex, targetPx) }.getOrNull() ?: return null
        cache.put(k, bitmap)
        // Evita il crash "Cannot draw a recycled bitmap": registra in `latest` SOLO se la bitmap
        // è rimasta effettivamente in cache (non evicted istantaneamente perché troppo grande).
        if (cache.get(k) === bitmap && !bitmap.isRecycled) {
            latest["$assetId:$pageIndex"] = bitmap
        }
        return bitmap
    }

    // Prefetch ±1 pagina alla scala corrente (best-effort, off-main).
    fun prefetch(assetId: String, file: java.io.File, centerPage: Int, pageCount: Int, worldWidth: Float, scalePxPerWorld: Float) {
        for (p in (centerPage - 1)..(centerPage + 1)) {
            if (p < 0 || p >= pageCount || p == centerPage) continue
            if (peek(assetId, p, scalePxPerWorld) != null) continue
            runCatching { load(assetId, file, p, worldWidth, scalePxPerWorld) }
        }
    }

    fun evictAsset(assetId: String) {
        cache.snapshot().keys.filter { it.startsWith("$assetId:") }.forEach { cache.remove(it) }
        latest.entries.filter { it.key.startsWith("$assetId:") }.forEach { (k, bmp) ->
            if (latest.remove(k, bmp)) scheduleRecycle(bmp, delayMs = 200L)
        }
    }

    fun clear(graceMs: Long = 200L) {
        val remaining = LinkedHashSet<Bitmap>()
        remaining.addAll(latest.values)
        latest.clear()
        remaining.addAll(cache.snapshot().values)
        cache.evictAll()
        if (graceMs <= 0L) {
            recycleHandler.removeCallbacksAndMessages(null)
            remaining.addAll(pendingRecycle)
            pendingRecycle.clear()
            remaining.forEach { if (!it.isRecycled) it.recycle() }
        } else {
            remaining.forEach { scheduleRecycle(it, delayMs = graceMs) }
        }
    }

    companion object {
        const val BASE_SCALE = 2f
        const val FACTOR = 1.5f
        const val MAX_RENDER_EDGE_PX = 2560

        fun adaptiveMaxBytes(): Long {
            val maxHeap = Runtime.getRuntime().maxMemory()
            // Tablet 4 GB (heap tipico 256 MB) → 20 MB; tablet 6–12 GB (heap >= 512 MB) → 32 MB
            return if (maxHeap in 1L..320L * 1024 * 1024) 20L * 1024 * 1024 else 32L * 1024 * 1024
        }
    }
}