package com.notebelle.engine.document

import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.Layer
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.Template
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class DocumentSession internal constructor(
    val documentId: String,
    private val dir: File,
    initialScene: Scene,
    private val journal: DocumentJournal,
    history: List<HistoryEntry>,
    private val writer: DocumentWriter,
    private val closeCoordinator: (DocumentWriter, () -> Unit) -> Unit = { w, block ->
        w.closeAndAwait(block)
    },
) {
    private data class RedoItem(
        val entry: HistoryEntry,
        val undoSeq: Long,
        val undoTs: Long,
    )

    private val stateLock = Any()
    private val _scene = MutableStateFlow(initialScene)
    val scene: StateFlow<Scene> = _scene.asStateFlow()

    private val undoStack = ArrayDeque<HistoryEntry>()
    private val redoStack = ArrayDeque<RedoItem>()
    private var journalLineCount = history.size

    init {
        for (entry in history) {
            val kind = when (entry) {
                is HistoryEntry.Full -> when (entry.entry.op) {
                    is JournalOp.Add, is JournalOp.Delete, is JournalOp.Replace,
                    is JournalOp.Transform, is JournalOp.Modify, is JournalOp.Layers,
                    is JournalOp.Swap, is JournalOp.Settings,
                    -> "new"
                    is JournalOp.Undo -> "undo"
                    is JournalOp.Redo -> "redo"
                }
                is HistoryEntry.Stub -> entry.kind
            }
            when (kind) {
                "add", "delete", "replace", "transform", "modify", "layers", "swap", "settings", "new" -> {
                    undoStack.addLast(entry)
                    redoStack.clear()
                }
                "undo" -> undoStack.removeLastOrNull()?.let {
                    redoStack.addLast(RedoItem(it, entry.seq, entry.ts))
                }
                "redo" -> redoStack.removeLastOrNull()?.let { undoStack.addLast(it.entry) }
            }
        }
    }

    val canUndo: Boolean get() = synchronized(stateLock) { undoStack.isNotEmpty() }
    val canRedo: Boolean get() = synchronized(stateLock) { redoStack.isNotEmpty() }

    fun add(objects: List<SceneObject>) {
        if (objects.isNotEmpty()) applyNew(JournalOp.Add(objects))
    }

    fun delete(objects: List<SceneObject>) {
        if (objects.isNotEmpty()) applyNew(JournalOp.Delete(objects))
    }

    fun replaceScene(
        newType: CanvasType,
        newSetup: PageSetup?,
        newObjects: List<SceneObject>,
        newTemplate: Template = _scene.value.template,
        newPageCount: Int = _scene.value.pageCount,
        newPaperColor: com.notebelle.core.model.PaperColor = _scene.value.paperColor,
        newPageLayoutMode: com.notebelle.core.model.PageLayoutMode = _scene.value.pageLayoutMode,
        newGridColumns: Int = _scene.value.gridColumns,
        newLayers: List<Layer>? = null,
    ) {
        synchronized(stateLock) {
            val current = _scene.value
            applyNewLocked(
                JournalOp.Replace(
                    oldType = current.canvasType,
                    newType = newType,
                    oldSetup = current.pageSetup,
                    newSetup = newSetup,
                    before = current.objects,
                    after = newObjects,
                    oldTemplate = current.template,
                    newTemplate = newTemplate,
                    oldPageCount = current.pageCount,
                    newPageCount = newPageCount,
                    oldPaperColor = current.paperColor,
                    newPaperColor = newPaperColor,
                    oldPageLayoutMode = current.pageLayoutMode,
                    newPageLayoutMode = newPageLayoutMode,
                    oldGridColumns = current.gridColumns,
                    newGridColumns = newGridColumns,
                    oldLayers = if (newLayers != null) current.layers else null,
                    newLayers = newLayers,
                ),
            )
        }
    }

    // Cambia il colore della carta (bianco/beige/scuro), undoabile con op leggera.
    fun setPaperColor(color: com.notebelle.core.model.PaperColor) {
        synchronized(stateLock) {
            if (_scene.value.paperColor == color) return
            applySettingsLocked(newPaperColor = color)
        }
    }

    // Cambia la disposizione delle pagine (Verticale/Griglia), undoabile con op leggera.
    // Se la nota è PAGED, trasla gli oggetti insieme alla propria pagina.
    fun setPageLayoutMode(
        mode: com.notebelle.core.model.PageLayoutMode,
        effectiveOldColumns: Int = 2,
        effectiveNewColumns: Int = 2,
    ) {
        synchronized(stateLock) {
            val current = _scene.value
            if (current.pageLayoutMode == mode) return
            val changes = if (current.canvasType == CanvasType.PAGED && current.objects.isNotEmpty()) {
                PageLayout.transformChangesForLayout(
                    objects = current.objects,
                    oldMode = current.pageLayoutMode,
                    oldColumns = effectiveOldColumns,
                    newMode = mode,
                    newColumns = effectiveNewColumns,
                    setup = current.pageSetup ?: PageSetup(),
                )
            } else {
                emptyList()
            }
            applySettingsLocked(newPageLayoutMode = mode, changes = changes)
        }
    }

    // Imposta il numero di colonne della griglia (0 = adattive), undoabile con op leggera.
    fun setGridColumns(
        columns: Int,
        effectiveOldColumns: Int = 2,
        effectiveNewColumns: Int = if (columns > 0) columns else 2,
    ) {
        synchronized(stateLock) {
            val current = _scene.value
            if (current.gridColumns == columns) return
            val changes = if (
                current.canvasType == CanvasType.PAGED &&
                current.pageLayoutMode == com.notebelle.core.model.PageLayoutMode.GRID &&
                current.objects.isNotEmpty()
            ) {
                PageLayout.transformChangesForLayout(
                    objects = current.objects,
                    oldMode = current.pageLayoutMode,
                    oldColumns = effectiveOldColumns,
                    newMode = current.pageLayoutMode,
                    newColumns = effectiveNewColumns,
                    setup = current.pageSetup ?: PageSetup(),
                )
            } else {
                emptyList()
            }
            applySettingsLocked(newGridColumns = columns, changes = changes)
        }
    }

    // Cambia lo sfondo procedurale (pattern carta), undoabile con op leggera.
    fun setTemplate(template: Template) {
        synchronized(stateLock) {
            if (_scene.value.template == template) return
            applySettingsLocked(newTemplate = template)
        }
    }

    // Aggiunge una pagina bianca in coda (tele PAGED): incrementa il conteggio
    // pagine esplicito, undoabile come singola entry leggera.
    // Quando autoAddPage è OFF, il chiamante passa minCurrentPages (le pagine
    // correntemente mostrate) per aggiungere esattamente 1 pagina senza salti.
    fun addPage(columns: Int = 2, minCurrentPages: Int? = null) {
        synchronized(stateLock) {
            val current = _scene.value
            if (current.canvasType == CanvasType.INFINITE) return
            val base = minCurrentPages ?: run {
                val setup = current.pageSetup ?: PageSetup()
                PageLayout.pageCountForContent(
                    current.objects,
                    current.pageLayoutMode,
                    setup,
                    columns.coerceAtLeast(1),
                )
            }
            val target = maxOf(current.pageCount, base) + 1
            applySettingsLocked(newPageCount = target)
        }
    }

    /** Garantisce almeno [minPages] pagine su tele PAGED (usato es. all'import di un PDF pagina-per-pagina). */
    fun ensurePageCount(minPages: Int) {
        synchronized(stateLock) {
            val current = _scene.value
            if (current.canvasType == CanvasType.INFINITE) return
            val target = maxOf(current.pageCount, minPages.coerceAtLeast(1))
            if (target != current.pageCount) {
                applySettingsLocked(newPageCount = target)
            }
        }
    }

    private fun applySettingsLocked(
        newTemplate: Template = _scene.value.template,
        newPageCount: Int = _scene.value.pageCount,
        newPaperColor: com.notebelle.core.model.PaperColor = _scene.value.paperColor,
        newPageLayoutMode: com.notebelle.core.model.PageLayoutMode = _scene.value.pageLayoutMode,
        newGridColumns: Int = _scene.value.gridColumns,
        changes: List<ObjectTransformChange> = emptyList(),
    ) {
        val current = _scene.value
        if (current.template == newTemplate &&
            current.pageCount == newPageCount &&
            current.paperColor == newPaperColor &&
            current.pageLayoutMode == newPageLayoutMode &&
            current.gridColumns == newGridColumns &&
            changes.isEmpty()
        ) return
        applyNewLocked(
            JournalOp.Settings(
                oldTemplate = current.template,
                newTemplate = newTemplate,
                oldPageCount = current.pageCount,
                newPageCount = newPageCount,
                oldPaperColor = current.paperColor,
                newPaperColor = newPaperColor,
                oldPageLayoutMode = current.pageLayoutMode,
                newPageLayoutMode = newPageLayoutMode,
                oldGridColumns = current.gridColumns,
                newGridColumns = newGridColumns,
                changes = changes,
            ),
        )
    }

    // Un'unica entry undoabile per l'intera gesture di trasformazione.
    fun transform(changes: List<ObjectTransformChange>) {
        if (changes.isNotEmpty()) applyNew(JournalOp.Transform(changes))
    }

    fun modify(before: List<SceneObject>, after: List<SceneObject>) {
        if (after.isNotEmpty()) applyNew(JournalOp.Modify(before, after))
    }

    fun layers(
        before: List<Layer>,
        after: List<Layer>,
        objectsBefore: List<SceneObject> = emptyList(),
        objectsAfter: List<SceneObject> = emptyList(),
    ) {
        applyNew(JournalOp.Layers(before, after, objectsBefore, objectsAfter))
    }

    fun swap(removed: List<SceneObject>, added: List<SceneObject>) {
        if (removed.isNotEmpty() || added.isNotEmpty()) applyNew(JournalOp.Swap(removed, added))
    }

    fun undo(): Boolean {
        val marker: JournalEntry
        synchronized(stateLock) {
            val entry = undoStack.removeLastOrNull() ?: return false
            val resolved = resolve(entry) ?: run {
                undoStack.addLast(entry)
                return false
            }
            val inverse = invert(resolved.op) ?: run {
                undoStack.addLast(entry)
                return false
            }
            marker = nextEntryLocked(JournalOp.Undo(resolved.seq))
            publishLocked(applyToScene(_scene.value, inverse), marker)
            redoStack.addLast(RedoItem(entry, marker.seq, marker.ts))
            journalLineCount++
        }
        writer.enqueue { journal.append(marker) }
        writer.scheduleSync(SYNC_DEBOUNCE_MS) { journal.sync() }
        return true
    }

    fun redo(): Boolean {
        val marker: JournalEntry
        synchronized(stateLock) {
            val item = redoStack.removeLastOrNull() ?: return false
            val resolved = resolve(item.entry) ?: run {
                redoStack.addLast(item)
                return false
            }
            marker = nextEntryLocked(JournalOp.Redo(resolved.seq))
            publishLocked(applyToScene(_scene.value, resolved.op), marker)
            undoStack.addLast(item.entry)
            journalLineCount++
        }
        writer.enqueue { journal.append(marker) }
        writer.scheduleSync(SYNC_DEBOUNCE_MS) { journal.sync() }
        return true
    }

    // Attende che tutte le scritture asincrone accodate sul journal siano completate.
    fun flush() {
        writer.flush()
    }

    fun compact() {
        writer.runBlocking {
            performCompactAndPrune()
        }
    }

    fun close() {
        closeCoordinator(writer) {
            performCompactAndPrune()
            journal.sync()
        }
    }

    private fun performCompactAndPrune() {
        val snapshot: Scene
        val prunedLines: List<String>?
        synchronized(stateLock) {
            snapshot = _scene.value
            val targetMinLines = minOf(undoStack.size, MAX_PERSISTED_UNDO) +
                minOf(redoStack.size, MAX_PERSISTED_UNDO) * 2
            val shouldPrune = undoStack.size > MAX_PERSISTED_UNDO ||
                redoStack.size > MAX_PERSISTED_UNDO ||
                (journalLineCount > MAX_PERSISTED_UNDO && journalLineCount > targetMinLines)
            if (shouldPrune) {
                while (undoStack.size > MAX_PERSISTED_UNDO) undoStack.removeFirst()
                while (redoStack.size > MAX_PERSISTED_UNDO) redoStack.removeFirst()
                val lines = ArrayList<String>(undoStack.size + redoStack.size * 2)
                for (e in undoStack) {
                    lines.add(entryLine(e))
                }
                for (item in redoStack.asReversed()) {
                    lines.add(entryLine(item.entry))
                }
                for (item in redoStack) {
                    lines.add(
                        journal.encodeLine(
                            JournalEntry(item.undoSeq, item.undoTs, JournalOp.Undo(item.entry.seq)),
                        ),
                    )
                }
                journalLineCount = lines.size
                prunedLines = lines
            } else {
                prunedLines = null
            }
        }
        val bytes = SceneCodec.encode(snapshot)
        val tmp = File(dir, "scene.pb.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(bytes)
            fos.fd.sync()
        }
        val target = File(dir, "scene.pb")
        try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        // Riscrive il journal SOLO dopo aver salvato atomicamente scene.pb.
        if (prunedLines != null) {
            journal.rewrite(prunedLines)
        }
    }

    private fun entryLine(entry: HistoryEntry): String = when (entry) {
        is HistoryEntry.Full -> journal.encodeLine(entry.entry)
        is HistoryEntry.Stub -> entry.raw
    }

    private fun resolve(entry: HistoryEntry): JournalEntry? = when (entry) {
        is HistoryEntry.Full -> entry.entry
        is HistoryEntry.Stub -> entry.resolve()
    }

    private fun applyNew(op: JournalOp) {
        synchronized(stateLock) {
            applyNewLocked(op)
        }
    }

    private fun applyNewLocked(op: JournalOp) {
        val entry = nextEntryLocked(op)
        publishLocked(applyToScene(_scene.value, op), entry)
        undoStack.addLast(HistoryEntry.Full(entry))
        redoStack.clear()
        journalLineCount++
        writer.enqueue { journal.append(entry) }
        writer.scheduleSync(SYNC_DEBOUNCE_MS) { journal.sync() }
    }

    private fun publishLocked(scene: Scene, entry: JournalEntry) {
        _scene.value = scene.copy(lastSeq = entry.seq, updatedAtMs = entry.ts)
    }

    private fun nextEntryLocked(op: JournalOp): JournalEntry =
        JournalEntry(_scene.value.lastSeq + 1, System.currentTimeMillis(), op)

    companion object {
        private const val SYNC_DEBOUNCE_MS = 250L
        const val MAX_PERSISTED_UNDO = 100

        internal fun effect(objects: List<SceneObject>, op: JournalOp): List<SceneObject> = when (op) {
            is JournalOp.Add -> {
                val existingIds = objects.mapTo(HashSet(objects.size * 2)) { it.id }
                val toAdd = op.objects.filter { it.id !in existingIds }
                if (toAdd.isEmpty()) objects else objects + toAdd
            }
            is JournalOp.Delete -> {
                val removedIds = op.objects.mapTo(HashSet(op.objects.size * 2)) { it.id }
                objects.filter { it.id !in removedIds }
            }
            else -> throw IllegalArgumentException("Undo/Redo must be resolved before applying")
        }

        internal fun applyToScene(scene: Scene, op: JournalOp): Scene = when (op) {
            is JournalOp.Add, is JournalOp.Delete -> scene.copy(objects = effect(scene.objects, op))
            is JournalOp.Replace -> scene.copy(
                canvasType = op.newType,
                pageSetup = op.newSetup,
                pageCount = op.newPageCount,
                objects = op.after,
                template = op.newTemplate,
                paperColor = op.newPaperColor,
                pageLayoutMode = op.newPageLayoutMode,
                gridColumns = op.newGridColumns,
                layers = op.newLayers ?: scene.layers,
            )
            is JournalOp.Settings -> {
                val nextObjects = if (op.changes.isEmpty()) {
                    scene.objects
                } else {
                    val byId = op.changes.associateBy { it.objectId }
                    scene.objects.map { obj -> byId[obj.id]?.let { obj.copy(transform = it.after) } ?: obj }
                }
                scene.copy(
                    template = op.newTemplate,
                    pageCount = op.newPageCount,
                    paperColor = op.newPaperColor,
                    pageLayoutMode = op.newPageLayoutMode,
                    gridColumns = op.newGridColumns,
                    objects = nextObjects,
                )
            }
            is JournalOp.Transform -> {
                val byId = op.changes.associateBy { it.objectId }
                scene.copy(
                    objects = scene.objects.map { obj ->
                        byId[obj.id]?.let { obj.copy(transform = it.after) } ?: obj
                    },
                )
            }
            is JournalOp.Modify -> {
                val byId = op.after.associateBy { it.id }
                scene.copy(objects = scene.objects.map { byId[it.id] ?: it })
            }
            is JournalOp.Layers -> {
                val nextObjects = if (op.objectsAfter.isEmpty()) {
                    scene.objects
                } else {
                    val byId = op.objectsAfter.associateBy { it.id }
                    scene.objects.map { byId[it.id] ?: it }
                }
                scene.copy(layers = op.after, objects = nextObjects)
            }
            is JournalOp.Swap -> {
                val removedIds = op.removed.mapTo(HashSet(op.removed.size * 2)) { it.id }
                val kept = scene.objects.filter { it.id !in removedIds }
                val keptIds = kept.mapTo(HashSet(kept.size * 2)) { it.id }
                val added = ArrayList<SceneObject>(op.added.size)
                for (obj in op.added) {
                    if (keptIds.add(obj.id)) added.add(obj)
                }
                scene.copy(objects = kept + added)
            }
            else -> throw IllegalArgumentException("Undo/Redo must be resolved before applying")
        }

        internal fun invert(op: JournalOp): JournalOp? = when (op) {
            is JournalOp.Add -> JournalOp.Delete(op.objects)
            is JournalOp.Delete -> JournalOp.Add(op.objects)
            is JournalOp.Replace -> JournalOp.Replace(
                oldType = op.newType,
                newType = op.oldType,
                oldSetup = op.newSetup,
                newSetup = op.oldSetup,
                before = op.after,
                after = op.before,
                oldTemplate = op.newTemplate,
                newTemplate = op.oldTemplate,
                oldPageCount = op.newPageCount,
                newPageCount = op.oldPageCount,
                oldPaperColor = op.newPaperColor,
                newPaperColor = op.oldPaperColor,
                oldPageLayoutMode = op.newPageLayoutMode,
                newPageLayoutMode = op.oldPageLayoutMode,
                oldGridColumns = op.newGridColumns,
                newGridColumns = op.oldGridColumns,
                oldLayers = op.newLayers,
                newLayers = op.oldLayers,
            )
            is JournalOp.Settings -> JournalOp.Settings(
                oldTemplate = op.newTemplate,
                newTemplate = op.oldTemplate,
                oldPageCount = op.newPageCount,
                newPageCount = op.oldPageCount,
                oldPaperColor = op.newPaperColor,
                newPaperColor = op.oldPaperColor,
                oldPageLayoutMode = op.newPageLayoutMode,
                newPageLayoutMode = op.oldPageLayoutMode,
                oldGridColumns = op.newGridColumns,
                newGridColumns = op.oldGridColumns,
                changes = op.changes.map { ObjectTransformChange(it.objectId, it.after, it.before) },
            )
            is JournalOp.Transform -> JournalOp.Transform(
                op.changes.map { ObjectTransformChange(it.objectId, it.after, it.before) },
            )
            is JournalOp.Modify -> JournalOp.Modify(before = op.after, after = op.before)
            is JournalOp.Layers -> JournalOp.Layers(
                before = op.after,
                after = op.before,
                objectsBefore = op.objectsAfter,
                objectsAfter = op.objectsBefore,
            )
            is JournalOp.Swap -> JournalOp.Swap(removed = op.added, added = op.removed)
            else -> null
        }
    }
}
