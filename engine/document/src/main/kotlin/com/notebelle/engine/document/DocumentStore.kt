package com.notebelle.engine.document

import com.notebelle.core.model.Scene
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal class DocumentWriter(documentId: String) {
    private val executor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "nb-doc-writer-$documentId").apply { isDaemon = true }
    }.also { exec ->
        (exec as? ScheduledThreadPoolExecutor)?.executeExistingDelayedTasksAfterShutdownPolicy = false
    }
    private val syncScheduled = AtomicBoolean(false)

    fun enqueue(task: () -> Unit) {
        if (executor.isShutdown) return
        runCatching { executor.execute(task) }
    }

    fun scheduleSync(delayMs: Long, syncAction: () -> Unit) {
        if (executor.isShutdown) return
        if (syncScheduled.compareAndSet(false, true)) {
            runCatching {
                executor.schedule(
                    {
                        syncScheduled.set(false)
                        syncAction()
                    },
                    delayMs,
                    TimeUnit.MILLISECONDS,
                )
            }.onFailure {
                syncScheduled.set(false)
            }
        }
    }

    fun flush() {
        if (executor.isShutdown) return
        runCatching { executor.submit {}.get() }
    }

    fun runBlocking(action: () -> Unit) {
        if (executor.isShutdown) {
            action()
            return
        }
        executor.submit(action).get()
    }

    fun closeAndAwait(finalAction: () -> Unit) {
        if (executor.isShutdown) return
        try {
            executor.submit(finalAction).get()
        } finally {
            executor.shutdown()
        }
    }
}

class DocumentStore(private val rootDir: File) {

    val assets: AssetStore = AssetStore(rootDir)
    val audio: DocumentAudioStore = DocumentAudioStore(rootDir)

    private val docLocks = ConcurrentHashMap<String, Any>()
    private val activeWriters = ConcurrentHashMap<String, DocumentWriter>()
    private class SharedSessionEntry(val session: DocumentSession, var refs: Int)
    private val sharedSessions = ConcurrentHashMap<String, SharedSessionEntry>()

    private data class LoadedState(
        val baseScene: Scene,
        val journal: DocumentJournal,
        val history: List<HistoryEntry>,
        val scene: Scene,
    )

    /** Forza il flush di tutti i writer aperti su disco (es. prima di creare un backup). */
    fun flushAll() {
        activeWriters.values.forEach { writer ->
            runCatching { writer.flush() }
        }
    }

    /** Chiude e drena tutte le sessioni aperte (es. prima di un ripristino completo da backup). */
    fun closeAllSessions() {
        val ids = (sharedSessions.keys + activeWriters.keys).toSet()
        ids.forEach { docId ->
            val lock = docLocks.computeIfAbsent(docId) { Any() }
            synchronized(lock) {
                val shared = sharedSessions.remove(docId)
                if (shared != null) {
                    runCatching { shared.session.close() }
                }
                activeWriters.remove(docId)?.let { writer ->
                    runCatching { writer.flush() }
                    runCatching { writer.closeAndAwait {} }
                }
            }
        }
    }

    /** Salva atomicamente una scena iniziale (es. dopo import .note StarNote o .vgdoc). */
    fun saveInitialScene(scene: Scene) {
        val lock = docLocks.computeIfAbsent(scene.documentId) { Any() }
        synchronized(lock) {
            val dir = File(rootDir, "documents/${scene.documentId}").apply { mkdirs() }
            val tmp = File(dir, "scene.pb.tmp")
            val target = File(dir, "scene.pb")
            tmp.writeBytes(SceneCodec.encode(scene))
            if (!tmp.renameTo(target)) {
                target.writeBytes(tmp.readBytes())
                tmp.delete()
            }
        }
    }

    fun openShared(
        documentId: String,
        canvasType: com.notebelle.core.model.CanvasType = com.notebelle.core.model.CanvasType.INFINITE,
        pageSetup: com.notebelle.core.model.PageSetup? = null,
        paperColor: com.notebelle.core.model.PaperColor = com.notebelle.core.model.PaperColor.WHITE,
        pageLayoutMode: com.notebelle.core.model.PageLayoutMode = com.notebelle.core.model.PageLayoutMode.VERTICAL,
        gridColumns: Int = 0,
    ): DocumentSession {
        val lock = docLocks.computeIfAbsent(documentId) { Any() }
        synchronized(lock) {
            sharedSessions[documentId]?.let { existing ->
                existing.refs++
                return existing.session
            }
            val session = openLocked(documentId, lock, canvasType, pageSetup, paperColor, pageLayoutMode, gridColumns)
            sharedSessions[documentId] = SharedSessionEntry(session, 1)
            return session
        }
    }

    fun releaseShared(session: DocumentSession) {
        val lock = docLocks.computeIfAbsent(session.documentId) { Any() }
        synchronized(lock) {
            val existing = sharedSessions[session.documentId]
            if (existing != null && existing.session === session) {
                existing.refs--
                if (existing.refs > 0) return
                sharedSessions.remove(session.documentId)
            }
            session.close()
        }
    }

    fun open(
        documentId: String,
        canvasType: com.notebelle.core.model.CanvasType = com.notebelle.core.model.CanvasType.INFINITE,
        pageSetup: com.notebelle.core.model.PageSetup? = null,
        paperColor: com.notebelle.core.model.PaperColor = com.notebelle.core.model.PaperColor.WHITE,
        pageLayoutMode: com.notebelle.core.model.PageLayoutMode = com.notebelle.core.model.PageLayoutMode.VERTICAL,
        gridColumns: Int = 0,
    ): DocumentSession {
        val lock = docLocks.computeIfAbsent(documentId) { Any() }
        synchronized(lock) {
            sharedSessions.remove(documentId)
            return openLocked(documentId, lock, canvasType, pageSetup, paperColor, pageLayoutMode, gridColumns)
        }
    }

    private fun openLocked(
        documentId: String,
        lock: Any,
        canvasType: com.notebelle.core.model.CanvasType,
        pageSetup: com.notebelle.core.model.PageSetup?,
        paperColor: com.notebelle.core.model.PaperColor,
        pageLayoutMode: com.notebelle.core.model.PageLayoutMode,
        gridColumns: Int,
    ): DocumentSession {
        // Se esiste una sessione precedente non ancora chiusa (es. crash simulato
        // o onExit asincrono), drena tutte le scritture pendenti e arresta il suo
        // writer prima di rileggere da disco e aprirne uno nuovo.
        activeWriters.remove(documentId)?.let { previous ->
            previous.flush()
            previous.closeAndAwait {}
        }
        val dir = File(rootDir, "documents/$documentId").apply { mkdirs() }
        val loaded = loadSceneAndHistory(
            documentId, dir, canvasType, pageSetup, paperColor, pageLayoutMode, gridColumns,
        )
        val writer = DocumentWriter(documentId)
        activeWriters[documentId] = writer
        val session = DocumentSession(
            documentId = documentId,
            dir = dir,
            initialScene = loaded.scene,
            journal = loaded.journal,
            history = loaded.history,
            writer = writer,
            closeCoordinator = { w, closeBlock ->
                synchronized(lock) {
                    val isOwner = activeWriters[documentId] === w
                    w.closeAndAwait {
                        if (isOwner) closeBlock()
                    }
                    activeWriters.remove(documentId, w)
                }
            },
        )
        if (loaded.scene.lastSeq > loaded.baseScene.lastSeq) session.compact()
        return session
    }

    // Lettura pura della scena (es. per il picker dei link) senza aprire una sessione,
    // senza spawnare thread e senza scrivere/compattare su disco.
    fun readScene(documentId: String): Scene {
        val lock = docLocks.computeIfAbsent(documentId) { Any() }
        synchronized(lock) {
            activeWriters[documentId]?.flush()
            val dir = File(rootDir, "documents/$documentId")
            return loadSceneAndHistory(
                documentId = documentId,
                dir = dir,
                canvasType = com.notebelle.core.model.CanvasType.INFINITE,
                pageSetup = null,
                paperColor = com.notebelle.core.model.PaperColor.WHITE,
                pageLayoutMode = com.notebelle.core.model.PageLayoutMode.VERTICAL,
                gridColumns = 0,
            ).scene
        }
    }

    private fun loadSceneAndHistory(
        documentId: String,
        dir: File,
        canvasType: com.notebelle.core.model.CanvasType,
        pageSetup: com.notebelle.core.model.PageSetup?,
        paperColor: com.notebelle.core.model.PaperColor,
        pageLayoutMode: com.notebelle.core.model.PageLayoutMode,
        gridColumns: Int,
    ): LoadedState {
        val sceneFile = File(dir, "scene.pb")
        val decodedBase = if (sceneFile.exists() && sceneFile.length() > 0) {
            runCatching { SceneCodec.decode(sceneFile.readBytes()) }.getOrNull()
        } else {
            null
        }
        val baseScene = decodedBase ?: Scene(
            // Scena nuova (o snapshot corrotto): eredita tipo tela, pagine, colore e
            // disposizione dal meta del documento (le scelte di creazione non vanno perse).
            documentId = documentId,
            canvasType = canvasType,
            pageSetup = pageSetup,
            paperColor = paperColor,
            pageLayoutMode = pageLayoutMode,
            gridColumns = gridColumns,
        )
        val journal = DocumentJournal(File(dir, "journal.ndjson"))
        val history = journal.readHistory(baseScene.lastSeq)

        var scene = baseScene
        var lastSeq = baseScene.lastSeq
        var updatedAt = baseScene.updatedAtMs
        val bySeq = HashMap<Long, HistoryEntry>(history.size * 2)
        for (entry in history) {
            bySeq[entry.seq] = entry
            if (entry !is HistoryEntry.Full || entry.seq <= baseScene.lastSeq) continue
            val resolved = resolveOp(entry.entry.op, bySeq) ?: continue
            scene = DocumentSession.applyToScene(scene, resolved)
            lastSeq = entry.seq
            updatedAt = entry.ts
        }
        return LoadedState(
            baseScene = baseScene,
            journal = journal,
            history = history,
            scene = scene.copy(lastSeq = lastSeq, updatedAtMs = updatedAt),
        )
    }

    private fun resolveOp(op: JournalOp, bySeq: Map<Long, HistoryEntry>): JournalOp? = when (op) {
        is JournalOp.Undo -> resolveEntry(op.ref, bySeq)?.let { DocumentSession.invert(it.op) }
        is JournalOp.Redo -> resolveEntry(op.ref, bySeq)?.op
        else -> op
    }

    private fun resolveEntry(seq: Long, bySeq: Map<Long, HistoryEntry>): JournalEntry? =
        when (val entry = bySeq[seq]) {
            is HistoryEntry.Full -> entry.entry
            is HistoryEntry.Stub -> entry.resolve()
            null -> null
        }
}
