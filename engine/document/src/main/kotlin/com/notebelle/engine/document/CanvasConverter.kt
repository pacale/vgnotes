package com.notebelle.engine.document

import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import kotlin.math.floor
import kotlin.math.max

// Regole di conversione in docs/03-modello-dati.md §7: nessuna annotazione viene
// mai persa; gli oggetti a cavallo pagina restano interi (solo traslazione).
object CanvasConverter {

    fun convert(scene: Scene, target: CanvasType, pageSetup: PageSetup = PageSetup()): Scene {
        if (target == scene.canvasType) return scene
        val from = scene.canvasType
        return when {
            from == CanvasType.INFINITE && target == CanvasType.PAGED -> {
                val objects = scene.objects.map { obj ->
                    val page = pageOf(obj, pageSetup.height)
                    obj.copy(transform = obj.transform.copy(ty = obj.transform.ty + page * pageSetup.gap))
                }
                scene.copy(canvasType = target, pageSetup = pageSetup, objects = objects)
            }
            from == CanvasType.PAGED && target == CanvasType.INFINITE -> {
                val setup = scene.pageSetup ?: pageSetup
                val objects = scene.objects.map { obj ->
                    val page = pageOf(obj, setup.height + setup.gap)
                    obj.copy(transform = obj.transform.copy(ty = obj.transform.ty - page * setup.gap))
                }
                scene.copy(canvasType = target, pageSetup = null, objects = objects)
            }
            else -> scene.copy(
                canvasType = target,
                pageSetup = if (target == CanvasType.PAGED) {
                    pageSetup
                } else {
                    null
                },
            )
        }
    }

    private fun pageOf(obj: SceneObject, pageHeight: Float): Int {
        val bounds = obj.bounds()
        val centerY = obj.transform.applyY(
            (bounds.minX + bounds.maxX) / 2f,
            (bounds.minY + bounds.maxY) / 2f,
        )
        return max(0, floor(centerY / pageHeight).toInt())
    }
}
