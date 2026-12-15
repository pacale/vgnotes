package com.notebelle.feature.library

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.Bounds
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.l10nText
import com.notebelle.engine.document.AssetStore
import com.notebelle.engine.document.ObjectGeometry
import com.notebelle.engine.document.SceneCodec
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class LibraryItem(
    val id: String,
    val name: String,
    val category: String,
    val createdAtMs: Long,
    val objects: List<SceneObject>,
    val builtIn: Boolean = false,
    val lastUsedAtMs: Long = 0L,
)

@Serializable
private data class LibraryIndexDto(
    val version: Int = 1,
    val items: List<LibraryItemMetaDto> = emptyList(),
)

@Serializable
private data class LibraryItemMetaDto(
    val id: String,
    val name: String,
    val category: String,
    val createdAtMs: Long,
    val builtIn: Boolean = false,
    val lastUsedAtMs: Long = 0L,
)

/**
 * Archivio locale delle librerie personali VGnotes (`.vglib`) + pacchetto STEM predefinito.
 * Gestisce salvataggio di selezioni, clonazione con rimappatura completa di UUID e asset,
 * ed export/import di pacchetti `.vglib` (e retrocompatibilità in lettura con `.nblibpkg`).
 */
class LibraryStore(private val rootDir: File) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val itemsDir = File(rootDir, "items")
    private val assetsDir = File(rootDir, "assets")
    private val indexFile = File(rootDir, "index.json")

    @Synchronized
    fun listItems(): List<LibraryItem> {
        ensureSeeded()
        val index = readIndex()
        return index.items.mapNotNull { meta ->
            val pbFile = File(itemsDir, "${meta.id}.pb")
            if (!pbFile.exists()) return@mapNotNull null
            val scene = runCatching { SceneCodec.decode(pbFile.readBytes()) }.getOrNull() ?: return@mapNotNull null
            LibraryItem(
                id = meta.id,
                name = meta.name,
                category = meta.category,
                createdAtMs = meta.createdAtMs,
                objects = scene.objects,
                builtIn = meta.builtIn,
                lastUsedAtMs = meta.lastUsedAtMs,
            )
        }
    }

    @Synchronized
    fun saveSelection(
        name: String,
        category: String,
        objects: List<SceneObject>,
        sourceDocumentId: String? = null,
        sourceAssets: AssetStore? = null,
        builtIn: Boolean = false,
    ): LibraryItem {
        rootDir.mkdirs()
        itemsDir.mkdirs()
        assetsDir.mkdirs()
        val normalized = normalizeToOrigin(objects)
        val itemId = UUID.randomUUID().toString()
        val remappedObjects = copyReferencedAssetsIntoLibrary(normalized, sourceDocumentId, sourceAssets)
        val scene = Scene(
            documentId = "lib-$itemId",
            canvasType = CanvasType.INFINITE,
            objects = remappedObjects,
        )
        File(itemsDir, "$itemId.pb").writeBytes(SceneCodec.encode(scene))
        val meta = LibraryItemMetaDto(
            id = itemId,
            name = name.trim().ifBlank { l10nText(it = "Elemento", en = "Item") },
            category = category.trim().ifBlank { l10nText(it = "Personali", en = "Personal") },
            createdAtMs = System.currentTimeMillis(),
            builtIn = builtIn,
        )
        val index = readIndex()
        writeIndex(index.copy(items = index.items + meta))
        return LibraryItem(meta.id, meta.name, meta.category, meta.createdAtMs, remappedObjects, builtIn)
    }

    @Synchronized
    fun deleteItem(itemId: String): Boolean {
        val index = readIndex()
        val next = index.items.filterNot { it.id == itemId }
        if (next.size == index.items.size) return false
        writeIndex(index.copy(items = next))
        File(itemsDir, "$itemId.pb").delete()
        return true
    }

    /** Elimina tutti gli elementi non predefiniti appartenenti al pacchetto/categoria [category]. */
    @Synchronized
    fun deleteCategory(category: String): Int {
        val index = readIndex()
        val toRemove = index.items.filter { it.category == category && !it.builtIn }
        if (toRemove.isEmpty()) return 0
        val removeIds = toRemove.mapTo(HashSet()) { it.id }
        writeIndex(index.copy(items = index.items.filterNot { it.id in removeIds }))
        removeIds.forEach { File(itemsDir, "$it.pb").delete() }
        return removeIds.size
    }

    /** Registra l'ultimo utilizzo di un elemento per mostrarlo nella sezione "Usati di recente". */
    @Synchronized
    fun markItemUsed(itemId: String, usedAtMs: Long = System.currentTimeMillis()) {
        val index = readIndex()
        var changed = false
        val updated = index.items.map { meta ->
            if (meta.id == itemId) {
                changed = true
                meta.copy(lastUsedAtMs = usedAtMs)
            } else {
                meta
            }
        }
        if (changed) writeIndex(index.copy(items = updated))
    }

    /**
     * Clona un [LibraryItem] sul canvas centrandolo su `(centerX, centerY)`:
     * rimappa TUTTI gli UUID (`id`, `groupId`, `ConnectorPayload.fromId/toId`)
     * e copia gli asset immagine auto-contenuti nel documento destinazione.
     */
    fun instantiateForCanvas(
        item: LibraryItem,
        centerX: Float,
        centerY: Float,
        baseZ: Int,
        layerId: String?,
        targetDocumentId: String,
        targetAssets: AssetStore,
    ): List<SceneObject> {
        if (item.objects.isEmpty()) return emptyList()
        val bounds = computeCombinedBounds(item.objects)
        val curCx = (bounds.minX + bounds.maxX) / 2f
        val curCy = (bounds.minY + bounds.maxY) / 2f
        val dx = centerX - curCx
        val dy = centerY - curCy

        val idMap = HashMap<String, String>(item.objects.size)
        val groupMap = HashMap<String, String>()
        val assetMap = HashMap<String, String>()
        val newGroupForAll = if (item.objects.size > 1) UUID.randomUUID().toString() else null

        item.objects.forEach { obj ->
            idMap[obj.id] = UUID.randomUUID().toString()
            obj.groupId?.let { g -> groupMap.getOrPut(g) { UUID.randomUUID().toString() } }
        }

        return item.objects.mapIndexed { idx, obj ->
            val newId = idMap.getValue(obj.id)
            val newGroup = obj.groupId?.let { groupMap[it] } ?: newGroupForAll
            val newPayload = when (val p = obj.payload) {
                is ObjectPayload.ImagePayload -> {
                    val newAsset = assetMap.getOrPut(p.assetId) {
                        val libAsset = File(assetsDir, p.assetId)
                        if (libAsset.exists()) {
                            val ext = p.assetId.substringAfterLast('.', "png")
                            targetAssets.save(targetDocumentId, libAsset.readBytes(), ext)
                        } else {
                            p.assetId
                        }
                    }
                    p.copy(assetId = newAsset)
                }
                is ObjectPayload.ConnectorPayload -> p.copy(
                    fromId = idMap[p.fromId] ?: p.fromId,
                    toId = idMap[p.toId] ?: p.toId,
                )
                is ObjectPayload.StrokePayload -> p.copy(
                    stroke = p.stroke.copy(id = newId),
                )
                else -> p
            }
            val t = obj.transform
            obj.copy(
                id = newId,
                payload = newPayload,
                transform = t.copy(tx = t.tx + dx, ty = t.ty + dy),
                z = baseZ + 1 + idx,
                locked = false,
                hidden = false,
                groupId = newGroup,
                layerId = layerId,
            )
        }
    }

    /** Esporta gli elementi scelti in formato portabile VGnotes `.vglib` (ZIP). */
    fun exportVgLib(items: List<LibraryItem>, output: OutputStream): Int {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val metas = items.map {
                LibraryItemMetaDto(it.id, it.name, it.category, it.createdAtMs, builtIn = false)
            }
            val manifestBytes = json.encodeToString(LibraryIndexDto(version = 1, items = metas)).toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifestBytes)
            zos.closeEntry()

            val exportedAssets = HashSet<String>()
            for (item in items) {
                val scene = Scene("lib-${item.id}", CanvasType.INFINITE, objects = item.objects)
                zos.putNextEntry(ZipEntry("items/${item.id}.pb"))
                zos.write(SceneCodec.encode(scene))
                zos.closeEntry()

                for (obj in item.objects) {
                    val assetId = (obj.payload as? ObjectPayload.ImagePayload)?.assetId ?: continue
                    if (exportedAssets.add(assetId)) {
                        val file = File(assetsDir, assetId)
                        if (file.exists()) {
                            zos.putNextEntry(ZipEntry("assets/$assetId"))
                            zos.write(file.readBytes())
                            zos.closeEntry()
                        }
                    }
                }
            }
        }
        val bytes = baos.toByteArray()
        output.write(bytes)
        output.flush()
        return items.size
    }

    /** Importa un pacchetto `.vglib` (o `.nblibpkg` legacy) dentro lo store locale. */
    @Synchronized
    fun importVgLib(input: InputStream): List<LibraryItem> {
        ensureSeeded()
        var manifestRaw: String? = null
        val pbById = LinkedHashMap<String, ByteArray>()
        val importedAssets = LinkedHashMap<String, ByteArray>()

        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                when {
                    name == "manifest.json" -> manifestRaw = zis.readBytes().toString(Charsets.UTF_8)
                    name.startsWith("items/") && name.endsWith(".pb") -> {
                        val id = name.removePrefix("items/").removeSuffix(".pb")
                        if (id.isNotEmpty() && !id.contains('/') && !id.contains("..")) {
                            pbById[id] = zis.readBytes()
                        }
                    }
                    name.startsWith("assets/") && !entry.isDirectory -> {
                        val aid = name.removePrefix("assets/")
                        if (aid.isNotEmpty() && !aid.contains('/') && !aid.contains("..")) {
                            importedAssets[aid] = zis.readBytes()
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        assetsDir.mkdirs()
        val assetRemap = HashMap<String, String>()
        for ((oldAid, bytes) in importedAssets) {
            val ext = oldAid.substringAfterLast('.', "png")
            val newAid = "${UUID.randomUUID()}.$ext"
            File(assetsDir, newAid).writeBytes(bytes)
            assetRemap[oldAid] = newAid
        }

        val metas = manifestRaw?.let {
            runCatching { json.decodeFromString<LibraryIndexDto>(it).items }.getOrNull()
        } ?: pbById.keys.map {
            LibraryItemMetaDto(
                it,
                l10nText(it = "Elemento", en = "Item"),
                l10nText(it = "Importati", en = "Imported"),
                System.currentTimeMillis(),
            )
        }

        val created = ArrayList<LibraryItem>()
        for (meta in metas) {
            val pb = pbById[meta.id] ?: continue
            val scene = runCatching { SceneCodec.decode(pb) }.getOrNull() ?: continue
            val remapped = scene.objects.map { obj ->
                val p = obj.payload
                if (p is ObjectPayload.ImagePayload) {
                    obj.copy(payload = p.copy(assetId = assetRemap[p.assetId] ?: p.assetId))
                } else obj
            }
            created += saveSelection(
                name = meta.name,
                category = meta.category.ifBlank { l10nText(it = "Importati", en = "Imported") },
                objects = remapped,
                builtIn = false,
            )
        }
        return created
    }

    /** Importa una libreria Excalidraw (`.excalidrawlib` v2 o v1) in JSON puro offline. */
    @Synchronized
    fun importExcalidrawLib(input: InputStream, defaultCategory: String = "Excalidraw"): List<LibraryItem> {
        ensureSeeded()
        val raw = input.readBytes().toString(Charsets.UTF_8)
        val parsed = ExcalidrawLibParser.parse(raw)
        return parsed.map { entry ->
            saveSelection(
                name = entry.name,
                category = defaultCategory,
                objects = entry.objects,
                builtIn = false,
            )
        }
    }

    private fun copyReferencedAssetsIntoLibrary(
        objects: List<SceneObject>,
        sourceDocumentId: String?,
        sourceAssets: AssetStore?,
    ): List<SceneObject> {
        if (sourceDocumentId == null || sourceAssets == null) return objects
        val map = HashMap<String, String>()
        return objects.map { obj ->
            val p = obj.payload
            if (p is ObjectPayload.ImagePayload) {
                val newAid = map.getOrPut(p.assetId) {
                    val bytes = runCatching { sourceAssets.read(sourceDocumentId, p.assetId) }.getOrNull()
                    if (bytes != null) {
                        val ext = p.assetId.substringAfterLast('.', "png")
                        val aid = "${UUID.randomUUID()}.$ext"
                        File(assetsDir, aid).writeBytes(bytes)
                        aid
                    } else {
                        p.assetId
                    }
                }
                obj.copy(payload = p.copy(assetId = newAid))
            } else {
                obj
            }
        }
    }

    private fun normalizeToOrigin(objects: List<SceneObject>): List<SceneObject> {
        if (objects.isEmpty()) return emptyList()
        val b = computeCombinedBounds(objects)
        return objects.map { obj ->
            val t = obj.transform
            obj.copy(transform = t.copy(tx = t.tx - b.minX, ty = t.ty - b.minY))
        }
    }

    private fun ensureSeeded() {
        rootDir.mkdirs()
        itemsDir.mkdirs()
        assetsDir.mkdirs()
        if (!indexFile.exists()) {
            writeIndex(LibraryIndexDto(version = 1, items = emptyList()))
            StemBuiltInPack.createItems().forEach { (name, objs) ->
                saveSelection(name = name, category = "STEM", objects = objs, builtIn = true)
            }
        }
        // Backfill idempotente: assicura che la categoria "Modelli & Planner" sia presente
        // anche su installazioni esistenti che avevano solo il pacchetto STEM.
        val current = readIndex()
        if (current.items.none { it.category == "Modelli & Planner" }) {
            val builtInTemplates = listOf(
                "Planner giornaliero" to com.notebelle.core.model.Template.PLANNER_DAILY,
                "Planner settimanale" to com.notebelle.core.model.Template.PLANNER_WEEKLY,
                "Planner mensile" to com.notebelle.core.model.Template.PLANNER_MONTHLY,
                "Appunti Cornell" to com.notebelle.core.model.Template.CORNELL,
                "Timeline" to com.notebelle.core.model.Template.TIMELINE,
                "Mappa mentale" to com.notebelle.core.model.Template.MINDMAP,
                "Tabella 5×4" to com.notebelle.core.model.Template.TABLE,
            )
            builtInTemplates.forEach { (name, tpl) ->
                val objs = com.notebelle.engine.document.TemplateGenerator.objectsFor(tpl, darkPaper = false)
                if (objs.isNotEmpty()) {
                    saveSelection(name = name, category = "Modelli & Planner", objects = objs, builtIn = true)
                }
            }
        }
    }

    private fun readIndex(): LibraryIndexDto {
        if (!indexFile.exists()) return LibraryIndexDto()
        return runCatching { json.decodeFromString<LibraryIndexDto>(indexFile.readText()) }
            .getOrDefault(LibraryIndexDto())
    }

    private fun writeIndex(index: LibraryIndexDto) {
        indexFile.writeText(json.encodeToString(index))
    }

    companion object {
        const val VGLIB_EXTENSION = "vglib"
        const val LEGACY_EXTENSION = "nblibpkg"

        fun computeCombinedBounds(objects: List<SceneObject>): Bounds {
            if (objects.isEmpty()) return Bounds(0f, 0f, 100f, 100f)
            val byId = objects.associateBy { it.id }
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (o in objects) {
                val b = ObjectGeometry.boundsOf(o, byId)
                if (b.minX < minX) minX = b.minX
                if (b.minY < minY) minY = b.minY
                if (b.maxX > maxX) maxX = b.maxX
                if (b.maxY > maxY) maxY = b.maxY
            }
            if (!minX.isFinite()) return Bounds(0f, 0f, 100f, 100f)
            return Bounds(minX, minY, maxX, maxY)
        }
    }
}

/** Pacchetto base STEM pronto all'uso al primo avvio di VGnotes. */
internal object StemBuiltInPack {
    private const val INK = 0xFF1B5FAA.toInt()
    private const val ACCENT = 0xFFD32F2F.toInt()
    private const val GREEN = 0xFF0B8043.toInt()
    private const val FILL_BLUE = 0x261B5FAA

    fun createItems(): List<Pair<String, List<SceneObject>>> = listOf(
        "Assi cartesiani" to cartesianAxes(),
        "Vettori risultante" to vectorParallelogram(),
        "Porta logica AND" to logicGate("AND"),
        "Porta logica OR" to logicGate("OR"),
        "Diagramma decisione" to flowDecision(),
        "Schema 3 nodi" to threeNodeDiagram(),
    )

    private fun shape(
        kind: ShapeKind,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        color: Int = INK,
        strokeWidth: Float = 2.5f,
        fill: Int? = null,
        dashed: Boolean = false,
        z: Int = 1,
    ): SceneObject = SceneObject(
        id = UUID.randomUUID().toString(),
        payload = ObjectPayload.ShapePayload(
            kind = kind, width = w, height = h,
            strokeColorArgb = color, strokeWidth = strokeWidth,
            fillColorArgb = fill, dashed = dashed,
        ),
        transform = AffineTransform.translation(x, y),
        z = z,
    )

    private fun text(value: String, x: Float, y: Float, size: Float = 16f, color: Int = INK, z: Int = 10): SceneObject =
        SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TextPayload(value, size, color, width = maxOf(30f, value.length * size * 0.7f), height = size * 1.4f),
            transform = AffineTransform.translation(x, y),
            z = z,
        )

    private fun cartesianAxes(): List<SceneObject> = listOf(
        shape(ShapeKind.ARROW, 0f, 120f, 240f, 0f, z = 1),
        shape(ShapeKind.ARROW, 120f, 240f, 0f, -240f, z = 2),
        shape(ShapeKind.LINE, 60f, 114f, 0f, 12f, strokeWidth = 1.8f, z = 3),
        shape(ShapeKind.LINE, 180f, 114f, 0f, 12f, strokeWidth = 1.8f, z = 4),
        shape(ShapeKind.LINE, 114f, 60f, 12f, 0f, strokeWidth = 1.8f, z = 5),
        shape(ShapeKind.LINE, 114f, 180f, 12f, 0f, strokeWidth = 1.8f, z = 6),
        text("x", 228f, 126f, 15f, z = 7),
        text("y", 128f, 4f, 15f, z = 8),
        text("O", 102f, 126f, 14f, z = 9),
    )

    private fun vectorParallelogram(): List<SceneObject> = listOf(
        shape(ShapeKind.ARROW, 0f, 140f, 160f, 0f, color = INK, strokeWidth = 3f, z = 1),
        shape(ShapeKind.ARROW, 0f, 140f, 60f, -120f, color = GREEN, strokeWidth = 3f, z = 2),
        shape(ShapeKind.LINE, 160f, 140f, 60f, -120f, color = GREEN, strokeWidth = 1.8f, dashed = true, z = 3),
        shape(ShapeKind.LINE, 60f, 20f, 160f, 0f, color = INK, strokeWidth = 1.8f, dashed = true, z = 4),
        shape(ShapeKind.ARROW, 0f, 140f, 220f, -120f, color = ACCENT, strokeWidth = 3.2f, z = 5),
        text("v₁", 75f, 146f, 14f, INK, z = 6),
        text("v₂", 10f, 68f, 14f, GREEN, z = 7),
        text("R", 112f, 54f, 16f, ACCENT, z = 8),
    )

    private fun logicGate(label: String): List<SceneObject> = listOf(
        shape(ShapeKind.LINE, 0f, 24f, 40f, 0f, z = 1),
        shape(ShapeKind.LINE, 0f, 56f, 40f, 0f, z = 2),
        shape(ShapeKind.RECT, 40f, 10f, 84f, 60f, fill = FILL_BLUE, z = 3),
        shape(ShapeKind.LINE, 124f, 40f, 44f, 0f, z = 4),
        text(label, 62f, 30f, 16f, INK, z = 5),
    )

    private fun flowDecision(): List<SceneObject> = listOf(
        shape(ShapeKind.DIAMOND, 60f, 0f, 120f, 84f, fill = FILL_BLUE, z = 1),
        shape(ShapeKind.ARROW, 60f, 42f, -50f, 0f, z = 2),
        shape(ShapeKind.ARROW, 180f, 42f, 50f, 0f, z = 3),
        shape(ShapeKind.ARROW, 120f, 84f, 0f, 52f, z = 4),
        text("Cond?", 96f, 32f, 14f, INK, z = 5),
        text(l10nText(it = "Sì", en = "Yes"), 190f, 20f, 13f, GREEN, z = 6),
        text("No", 24f, 20f, 13f, ACCENT, z = 7),
    )

    private fun threeNodeDiagram(): List<SceneObject> = listOf(
        shape(ShapeKind.ELLIPSE, 80f, 0f, 100f, 48f, fill = FILL_BLUE, z = 1),
        shape(ShapeKind.ELLIPSE, 0f, 110f, 100f, 48f, fill = FILL_BLUE, z = 2),
        shape(ShapeKind.ELLIPSE, 160f, 110f, 100f, 48f, fill = FILL_BLUE, z = 3),
        shape(ShapeKind.ARROW, 110f, 48f, -50f, 60f, z = 4),
        shape(ShapeKind.ARROW, 150f, 48f, 50f, 60f, z = 5),
        text("A", 124f, 14f, 16f, INK, z = 6),
        text("B", 44f, 124f, 16f, INK, z = 7),
        text("C", 204f, 124f, 16f, INK, z = 8),
    )
}
