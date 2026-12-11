package com.notebelle.engine.pdf

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Cache binaria persistente del testo estratto per pagina di un asset PDF.
 * Evita di rieseguire PDFBox su decine/centinaia di pagine a ogni apertura da Ricerca Globale:
 * il caricamento di un PDF da 200 pagine richiede ~2-5 ms invece di diversi secondi.
 */
object PdfPageTextDiskCache {

    private const val MAGIC = 0x56475054 // "VGPT"
    private const val VERSION = 1

    private fun cacheFile(docDir: File, assetId: String): File {
        val safe = assetId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(docDir, "pdf_text_$safe.bin")
    }

    fun load(docDir: File, assetId: String, pdfFile: File): Map<Int, String>? {
        if (!pdfFile.exists()) return null
        val file = cacheFile(docDir, assetId)
        if (!file.exists()) return null
        return runCatching {
            DataInputStream(BufferedInputStream(FileInputStream(file), 16 * 1024)).use { dis ->
                if (dis.readInt() != MAGIC) return null
                if (dis.readInt() != VERSION) return null
                val savedMod = dis.readLong()
                val savedLen = dis.readLong()
                if (savedMod != pdfFile.lastModified() || savedLen != pdfFile.length()) return null
                val count = dis.readInt()
                if (count < 0 || count > 20_000) return null
                val out = HashMap<Int, String>(count)
                repeat(count) {
                    val pageIdx = dis.readInt()
                    val byteLen = dis.readInt()
                    if (byteLen < 0 || byteLen > 4 * 1024 * 1024) return null
                    val bytes = ByteArray(byteLen)
                    dis.readFully(bytes)
                    out[pageIdx] = String(bytes, Charsets.UTF_8)
                }
                out
            }
        }.getOrNull()
    }

    fun save(docDir: File, assetId: String, pdfFile: File, pages: Map<Int, String>) {
        if (!pdfFile.exists() || pages.isEmpty()) return
        runCatching {
            if (!docDir.exists()) docDir.mkdirs()
            val target = cacheFile(docDir, assetId)
            val tmp = File(docDir, "${target.name}.tmp")
            DataOutputStream(BufferedOutputStream(FileOutputStream(tmp), 16 * 1024)).use { dos ->
                dos.writeInt(MAGIC)
                dos.writeInt(VERSION)
                dos.writeLong(pdfFile.lastModified())
                dos.writeLong(pdfFile.length())
                dos.writeInt(pages.size)
                for ((pageIdx, txt) in pages) {
                    val bytes = txt.toByteArray(Charsets.UTF_8)
                    dos.writeInt(pageIdx)
                    dos.writeInt(bytes.size)
                    dos.write(bytes)
                }
                dos.flush()
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }
}
