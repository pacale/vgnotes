package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.Layer
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.Template

sealed interface JournalOp {
    data class Add(val objects: List<SceneObject>) : JournalOp

    data class Delete(val objects: List<SceneObject>) : JournalOp

    // Conversione tela, ripristino versione o applicazione template:
    // sostituzione atomica di tipo, page setup, template e oggetti, undoabile
    // come singola entry.
    data class Replace(
        val oldType: CanvasType,
        val newType: CanvasType,
        val oldSetup: PageSetup?,
        val newSetup: PageSetup?,
        val before: List<SceneObject>,
        val after: List<SceneObject>,
        val oldTemplate: Template = Template.BLANK,
        val newTemplate: Template = Template.BLANK,
        val oldPageCount: Int = 0,
        val newPageCount: Int = 0,
        val oldPaperColor: com.notebelle.core.model.PaperColor = com.notebelle.core.model.PaperColor.WHITE,
        val newPaperColor: com.notebelle.core.model.PaperColor = com.notebelle.core.model.PaperColor.WHITE,
        val oldPageLayoutMode: com.notebelle.core.model.PageLayoutMode = com.notebelle.core.model.PageLayoutMode.VERTICAL,
        val newPageLayoutMode: com.notebelle.core.model.PageLayoutMode = com.notebelle.core.model.PageLayoutMode.VERTICAL,
        val oldGridColumns: Int = 0,
        val newGridColumns: Int = 0,
        val oldLayers: List<Layer>? = null,
        val newLayers: List<Layer>? = null,
    ) : JournalOp

    // Cambio impostazioni leggere (carta/sfondo/layout/colonne/numero pagine)
    // senza serializzare gli oggetti della scena, con eventuali traslazioni
    // pagina→pagina quando cambia il layout (VERTICAL ↔ GRID) o le colonne.
    data class Settings(
        val oldTemplate: Template,
        val newTemplate: Template,
        val oldPageCount: Int,
        val newPageCount: Int,
        val oldPaperColor: com.notebelle.core.model.PaperColor,
        val newPaperColor: com.notebelle.core.model.PaperColor,
        val oldPageLayoutMode: com.notebelle.core.model.PageLayoutMode,
        val newPageLayoutMode: com.notebelle.core.model.PageLayoutMode,
        val oldGridColumns: Int,
        val newGridColumns: Int,
        val changes: List<ObjectTransformChange> = emptyList(),
    ) : JournalOp

    // Trasformazioni (sposta/ridimensiona/ruota) coalesciate in una singola
    // entry undoabile: solo le matrici, non l'intero payload degli oggetti.
    data class Transform(val changes: List<ObjectTransformChange>) : JournalOp

    // Modifiche di proprietà (blocco/visibilità/gruppo/z-order/edit testo):
    // snapshot completi prima/dopo, undoabile come singola entry.
    data class Modify(
        val before: List<SceneObject>,
        val after: List<SceneObject>,
    ) : JournalOp

    // Livelli utente: creazione/rinomina/eliminazione/riordino/visibilità/blocco,
    // con eventuale riassegnazione atomica degli oggetti (es. deleteLayer).
    data class Layers(
        val before: List<Layer>,
        val after: List<Layer>,
        val objectsBefore: List<SceneObject> = emptyList(),
        val objectsAfter: List<SceneObject> = emptyList(),
    ) : JournalOp

    // Sostituzione atomica di oggetti (rimossi → aggiunti): gomma a frammenti
    // (tratto → spezzoni) e riconoscimento forme (tratto → forma), undoabile
    // come singola entry.
    data class Swap(
        val removed: List<SceneObject>,
        val added: List<SceneObject>,
    ) : JournalOp

    data class Undo(val ref: Long) : JournalOp

    data class Redo(val ref: Long) : JournalOp
}

data class ObjectTransformChange(
    val objectId: String,
    val before: AffineTransform,
    val after: AffineTransform,
)

data class JournalEntry(
    val seq: Long,
    val ts: Long,
    val op: JournalOp,
)

// Le entry già compattate in scene.pb vengono mantenute come Stub (solo seq/ts/op/ref)
// per ricostruire la cronologia undo senza decodificare tutti gli oggetti; il payload
// completo viene decodificato solo se serve davvero (undo di una entry vecchia).
sealed interface HistoryEntry {
    val seq: Long
    val ts: Long

    data class Full(val entry: JournalEntry) : HistoryEntry {
        override val seq: Long get() = entry.seq
        override val ts: Long get() = entry.ts
    }

    data class Stub(
        override val seq: Long,
        override val ts: Long,
        val kind: String,
        val ref: Long?,
        val raw: String,
    ) : HistoryEntry {
        fun resolve(): JournalEntry? = JournalCodec.decode(raw)
    }
}
