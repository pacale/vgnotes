package com.notebelle.feature.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.notebelle.core.model.Bounds

// Singola parola digitale di una pagina PDF proiettata in coordinate mondo.
data class PdfWordWorld(
    val text: String,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
) {
    val centerX: Float get() = (minX + maxX) / 2f
    val centerY: Float get() = (minY + maxY) / 2f
    val height: Float get() = (maxY - minY).coerceAtLeast(1f)
}

// Stato selezione testo nativo su pagina PDF (long-press col dito + maniglie drag).
data class PdfTextSelection(
    val objectId: String,
    val assetId: String,
    val pageIndex: Int,
    val words: List<PdfWordWorld>,
    val startIndex: Int,
    val endIndex: Int,
) {
    val firstIndex: Int get() = minOf(startIndex, endIndex).coerceIn(0, (words.size - 1).coerceAtLeast(0))
    val lastIndex: Int get() = maxOf(startIndex, endIndex).coerceIn(0, (words.size - 1).coerceAtLeast(0))

    val selectedWords: List<PdfWordWorld>
        get() = if (words.isEmpty()) emptyList() else words.subList(firstIndex, lastIndex + 1)

    val selectedText: String
        get() = selectedWords.joinToString(" ") { it.text }

    val startWord: PdfWordWorld? get() = words.getOrNull(firstIndex)
    val endWord: PdfWordWorld? get() = words.getOrNull(lastIndex)

    val bounds: Bounds?
        get() {
            val sel = selectedWords
            if (sel.isEmpty()) return null
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (w in sel) {
                if (w.minX < minX) minX = w.minX
                if (w.minY < minY) minY = w.minY
                if (w.maxX > maxX) maxX = w.maxX
                if (w.maxY > maxY) maxY = w.maxY
            }
            return Bounds(minX, minY, maxX, maxY)
        }
}

private const val GOOGLE_TRANSLATE_PACKAGE = "com.google.android.apps.translate"

// Costruisce l'Intent per tradurre il testo selezionato stile StarNote:
// 1) Google Traduttore popup nativo via ACTION_PROCESS_TEXT (overlay diretto sopra la nota);
// 2) eventuale altro traduttore di sistema che espone ACTION_PROCESS_TEXT;
// 3) fallback browser su translate.google.com così funziona sempre.
fun buildGoogleTranslateIntent(context: Context, text: String): Intent {
    val cleaned = text.trim()
    val pm = context.packageManager
    val googleProcessText = Intent(Intent.ACTION_PROCESS_TEXT).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_PROCESS_TEXT, cleaned)
        putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        setPackage(GOOGLE_TRANSLATE_PACKAGE)
    }
    if (pm.resolveActivity(googleProcessText, 0) != null) {
        return googleProcessText
    }
    val anyProcessText = Intent(Intent.ACTION_PROCESS_TEXT).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_PROCESS_TEXT, cleaned)
        putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
    }
    val matches = pm.queryIntentActivities(anyProcessText, 0)
    val translatorMatch = matches.firstOrNull {
        it.activityInfo.packageName.contains("translate", ignoreCase = true)
    }
    if (translatorMatch != null) {
        anyProcessText.setClassName(translatorMatch.activityInfo.packageName, translatorMatch.activityInfo.name)
        return anyProcessText
    }
    val encoded = Uri.encode(cleaned)
    return Intent(Intent.ACTION_VIEW, Uri.parse("https://translate.google.com/?sl=auto&tl=it&text=$encoded"))
}
