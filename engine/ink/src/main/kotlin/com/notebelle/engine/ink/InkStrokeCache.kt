package com.notebelle.engine.ink

import androidx.ink.strokes.Stroke
import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.Bounds
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePattern
import com.notebelle.core.model.StrokePoint
import java.util.LinkedHashMap

data class RenderStroke(
    val stroke: Stroke,
    val bounds: Bounds,
    val objectId: String = "",
    val isHighlighter: Boolean = false,
    // La matita ha granella (texture) campionata alla risoluzione della camera:
    // un raster in scala stale ne cambia la densità → va renderizzata sempre alla
    // risoluzione corrente (vettoriale durante zoom/pan, raster a riposo).
    val isPencil: Boolean = false,
    val highlighterOpacity: Float = 1f,
    // Versione opaca del tratto evidenziatore: disegnata dentro un saveLayer la
    // cui paint applica l'opacità, così la mesh non si auto-fonde (tratto doppio).
    val opaqueStroke: Stroke? = null,
    // Fase 2: pattern speciali (FOUNTAIN / DASHED / DOTTED) renderizzati dai punti mondo.
    val pattern: StrokePattern = StrokePattern.SOLID,
    val sourcePoints: List<StrokePoint> = emptyList(),
    val brushColorArgb: Int = 0xFF000000.toInt(),
    val brushSize: Float = 4f,
    val brushOpacity: Float = 1f,
)

class InkStrokeCache {

    // LRU bounded (access-order): preserva le istanze RenderStroke anche quando i
    // tratti escono temporaneamente dal margine durante pan/zoom rapidi, evitando
    // thrashing di ricostruzione e garantendo che `===` resti stabile per `DryLayerCache`.
    private val cache = object : LinkedHashMap<String, Pair<SceneObject, RenderStroke>>(256, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, Pair<SceneObject, RenderStroke>>?,
        ): Boolean = size > MAX_ENTRIES
    }

    fun getOrBuild(obj: SceneObject): RenderStroke? {
        val payload = obj.payload as? ObjectPayload.StrokePayload
        if (payload == null) {
            synchronized(cache) { cache.remove(obj.id) }
            return null
        }
        synchronized(cache) {
            val existing = cache[obj.id]
            if (existing != null && existing.first == obj) {
                return existing.second
            }
            // Bounds in spazio MONDO coerenti con i punti trasformati:
            // SceneObject.bounds() per i tratti non applica la transform e
            // causerebbe un culling errato dopo move/resize/rotate.
            val worldBounds = obj.transform.applyToBounds(payload.stroke.bounds())
            val built = build(obj.id, payload.stroke, worldBounds, obj.transform)
            cache[obj.id] = obj to built
            return built
        }
    }

    fun prime(obj: SceneObject): RenderStroke? = getOrBuild(obj)

    fun pruneDeleted(existingIds: Set<String>) {
        synchronized(cache) {
            cache.keys.retainAll(existingIds)
        }
    }

    fun clear() {
        synchronized(cache) {
            cache.clear()
        }
    }

    fun sync(objects: List<SceneObject>): List<RenderStroke> {
        if (objects.isEmpty()) return emptyList()
        return objects.sortedBy { it.z }.mapNotNull { getOrBuild(it) }
    }

    // Anteprima live di un tratto non ancora committato: usa la STESSA costruzione
    // del layer dry (stesso pennello, opacità, versione opaca per il multiply).
    // Anteprima e commit così coincidono in spessore, punta e fusione.
    fun preview(data: StrokeData): RenderStroke =
        build(data.id, data, data.bounds(), AffineTransform.IDENTITY)

    // RenderStroke con transform arbitraria (anteprima di move/resize/rotate):
    // non tocca la cache, che resta keyed sull'oggetto committato.
    fun transformed(data: StrokeData, transform: AffineTransform, id: String): RenderStroke =
        build(id, data, transform.applyToBounds(data.bounds()), transform)

    private fun build(
        id: String,
        data: StrokeData,
        bounds: Bounds,
        transform: AffineTransform,
    ): RenderStroke {
        // La transform dell'oggetto è applicata ai PUNTI (geometria esatta):
        // bbox, maniglie e inchiostro restano agganciati durante move/resize/rotate.
        val world = if (transform == AffineTransform.IDENTITY) {
            data
        } else {
            data.copy(
                points = data.points.map { p ->
                    p.copy(x = transform.applyX(p.x, p.y), y = transform.applyY(p.x, p.y))
                },
            )
        }
        val inkStroke = InkStrokeBridge.toInkStroke(world)
        val isHighlighter = data.brush.type == BrushType.HIGHLIGHTER
        val isPencil = data.brush.type == BrushType.PENCIL
        // Niente seconda stroke "opaca": il dry usa lo stesso identico pennello
        // del wet ink (alpha nel colore + SelfOverlap.DISCARD), così al rilascio
        // non c'è alcun cambio di compositing/anti-aliasing. Costruire due stroke
        // per evidenziatore raddoppiava anche il costo per frame durante il drag.
        return RenderStroke(
            stroke = inkStroke,
            bounds = bounds,
            objectId = id,
            isHighlighter = isHighlighter,
            isPencil = isPencil,
            highlighterOpacity = data.brush.opacity,
            opaqueStroke = null,
            pattern = data.brush.pattern,
            sourcePoints = if (data.brush.pattern != StrokePattern.SOLID) world.points else emptyList(),
            brushColorArgb = data.brush.colorArgb,
            brushSize = data.brush.size,
            brushOpacity = data.brush.opacity,
        )
    }

    companion object {
        private const val MAX_ENTRIES = 4096
    }
}
