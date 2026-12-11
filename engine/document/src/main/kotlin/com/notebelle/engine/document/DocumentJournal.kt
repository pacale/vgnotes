package com.notebelle.engine.document

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class DocumentJournal(private val file: File) {

    fun append(entry: JournalEntry) {
        file.parentFile?.mkdirs()
        FileOutputStream(file, true).bufferedWriter().use { writer ->
            writer.write(encodeLine(entry))
            writer.newLine()
            writer.flush()
        }
    }

    fun encodeLine(entry: JournalEntry): String = JournalCodec.encode(entry)

    fun rewrite(lines: List<String>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        FileOutputStream(tmp).use { fos ->
            val writer = fos.bufferedWriter()
            for (line in lines) {
                writer.write(line)
                writer.newLine()
            }
            writer.flush()
            fos.fd.sync()
        }
        try {
            Files.move(
                tmp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    fun readHistory(baseLastSeq: Long): List<HistoryEntry> {
        if (!file.exists()) return emptyList()
        val entries = mutableListOf<HistoryEntry>()
        file.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.isBlank()) continue
                // Delimita l'header JSON prima di qualsiasi array/payload annidato:
                // evita che stringhe utente (es. TextPayload) falsino seq/op/ref.
                val headerEnd = PAYLOAD_KEYS
                    .mapNotNull { k -> line.indexOf(k).takeIf { it >= 0 } }
                    .minOrNull() ?: line.length
                val header = line.substring(0, headerEnd)
                // Una riga corrotta/troncata (crash durante la scrittura) termina il replay:
                // tutto ciò che segue è inaffidabile.
                val seq = extractLong(header, "\"seq\":") ?: break
                if (seq <= baseLastSeq) {
                    // Entry già compattate: scansione leggera senza decodifica JSON completa.
                    val kind = extractOp(header) ?: break
                    val ref = if (kind == "undo" || kind == "redo") {
                        extractLong(header, "\"ref\":")
                    } else {
                        null
                    }
                    entries.add(
                        HistoryEntry.Stub(
                            seq = seq,
                            ts = extractLong(header, "\"ts\":") ?: 0L,
                            kind = kind,
                            ref = ref,
                            raw = line,
                        ),
                    )
                    continue
                }
                entries.add(HistoryEntry.Full(JournalCodec.decode(line) ?: break))
            }
        }
        return entries
    }

    fun truncate() {
        if (file.exists()) file.writeText("")
    }

    fun sync() {
        if (file.exists()) {
            FileOutputStream(file, true).use { it.fd.sync() }
        }
    }

    private fun extractLong(line: String, key: String): Long? {
        val start = line.indexOf(key)
        if (start < 0) return null
        var i = start + key.length
        while (i < line.length && line[i] == ' ') i++
        val begin = i
        while (i < line.length && (line[i].isDigit() || line[i] == '-')) i++
        if (i == begin) return null
        return line.substring(begin, i).toLongOrNull()
    }

    private fun extractOp(line: String): String? {
        val key = "\"op\":\""
        val start = line.indexOf(key)
        if (start < 0) return null
        val begin = start + key.length
        val end = line.indexOf('"', begin)
        if (end < 0) return null
        val op = line.substring(begin, end)
        return if (op in KNOWN_OPS) op else null
    }

    companion object {
        private val KNOWN_OPS = setOf(
            "add", "delete", "replace", "transform", "modify", "layers", "swap", "settings", "undo", "redo",
        )
        private val PAYLOAD_KEYS = listOf(
            "\"objects\":", "\"before\":", "\"after\":", "\"changes\":", "\"layersBefore\":", "\"layersAfter\":",
        )
    }
}
