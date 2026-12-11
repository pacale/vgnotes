package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.Bounds
import com.notebelle.core.model.PageLayoutMode
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.SceneObject
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.round

// Geometria delle pagine per le tele PAGED (Pre-M4). Due disposizioni:
// - VERTICAL: fogli A4 impilati in verticale (colonna unica).
// - GRID: fogli a colonne (panoramica), colonne adattive alla larghezza viewport
//   e allo zoom; pan orizzontale + verticale per vedere le altre pagine.
// Pure geometry (nessuna dipendenza dal rendering), testabile su JVM. Coordinate
// in world units. Le colonne della griglia sono passate dal chiamante (che le
// calcola da viewport/zoom) così la geometria resta deterministica.
object PageLayout {

    fun pitchX(setup: PageSetup): Float = setup.width + setup.gap
    fun pitchY(setup: PageSetup): Float = setup.height + setup.gap

    // Colonne della griglia adattive: quante pagine entrano nella larghezza del
    // viewport allo zoom corrente (minimo 2, così la griglia è sempre tale).
    fun gridColumns(viewportWidthPx: Int, zoom: Float, density: Float, setup: PageSetup): Int {
        val pageScreenW = setup.width * zoom * density
        if (viewportWidthPx <= 0 || pageScreenW <= 0f) return 2
        return max(2, round(viewportWidthPx / pageScreenW).toInt())
    }

    // Rect world della pagina `index`. columns è usato solo per GRID.
    fun pageRect(mode: PageLayoutMode, setup: PageSetup, index: Int, columns: Int = 2): Bounds {
        val px = pitchX(setup)
        val py = pitchY(setup)
        return when (mode) {
            PageLayoutMode.VERTICAL -> Bounds(0f, index * py, setup.width, index * py + setup.height)
            PageLayoutMode.GRID -> {
                val col = index % columns
                val row = index / columns
                Bounds(col * px, row * py, col * px + setup.width, row * py + setup.height)
            }
        }
    }

    // Indice della pagina che contiene il punto world (x,y).
    fun pageIndexAt(mode: PageLayoutMode, setup: PageSetup, x: Float, y: Float, columns: Int = 2): Int {
        val col = max(0, floor(x / pitchX(setup)).toInt())
        val row = max(0, floor(y / pitchY(setup)).toInt())
        return when (mode) {
            PageLayoutMode.VERTICAL -> row
            PageLayoutMode.GRID -> row * columns + minOf(col, columns - 1)
        }
    }

    // Numero di pagine necessarie a contenere gli oggetti + una pagina bianca in
    // coda. minimo 2 (contenuto + coda). Il '+' aggiunge pagine oltre a questo.
    fun pageCountForContent(
        objects: List<SceneObject>,
        mode: PageLayoutMode,
        setup: PageSetup,
        columns: Int = 2,
    ): Int {
        var maxIndex = 0
        for (obj in objects) {
            val b = obj.transformedBounds()
            val idx = pageIndexAt(mode, setup, b.maxX, b.maxY, columns)
            if (idx > maxIndex) maxIndex = idx
        }
        return maxIndex + 2
    }

    // Rect dell'intera area pagine (per clamping pan / fit-to-content / mini-mappa).
    // Ingombro REALE della riga/griglia: la larghezza è quella della riga più piena
    // (non la colonna dell'ultima pagina, che con una pagina bianca in coda può
    // trovarsi in una colonna iniziale e sottostimare l'area → pan orizzontale bloccato).
    fun contentBounds(mode: PageLayoutMode, setup: PageSetup, pageCount: Int, columns: Int = 2): Bounds {
        if (pageCount <= 0) return Bounds(0f, 0f, 0f, 0f)
        val px = pitchX(setup)
        val py = pitchY(setup)
        return when (mode) {
            PageLayoutMode.VERTICAL -> Bounds(0f, 0f, setup.width, pageCount * py - setup.gap)
            PageLayoutMode.GRID -> {
                val cols = minOf(pageCount, columns)
                val rows = (pageCount + columns - 1) / columns
                Bounds(0f, 0f, cols * px - setup.gap, rows * py - setup.gap)
            }
        }
    }

    // Il punto world (x,y) è dentro un foglio (non nel gap/bordo esterno)? Usato
    // per bloccare la scrittura fuori pagina nelle tele PAGED.
    fun isInsidePage(
        mode: PageLayoutMode,
        setup: PageSetup,
        x: Float,
        y: Float,
        columns: Int,
        pageCount: Int,
        inset: Float = 0f,
    ): Boolean {
        if (pageCount <= 0 || x < 0f || y < 0f) return false
        val px = pitchX(setup)
        val py = pitchY(setup)
        val col = floor(x / px).toInt()
        val row = floor(y / py).toInt()
        val lx = x - col * px
        val ly = y - row * py
        // inset > 0: il punto deve stare almeno `inset` dentro il bordo foglio
        // (usato per tenere il tratto wet, spessore incluso, dentro la pagina).
        if (lx < inset || lx > setup.width - inset || ly < inset || ly > setup.height - inset) return false
        return when (mode) {
            PageLayoutMode.VERTICAL -> col == 0 && row < pageCount
            PageLayoutMode.GRID -> col < columns && row * columns + col < pageCount
        }
    }

    // Calcola le variazioni di trasformazione necessarie per mantenere ogni oggetto
    // ancorato alla SUA pagina quando cambia la disposizione (VERTICAL ↔ GRID) o
    // il numero di colonne della griglia.
    fun transformChangesForLayout(
        objects: List<SceneObject>,
        oldMode: PageLayoutMode,
        oldColumns: Int,
        newMode: PageLayoutMode,
        newColumns: Int,
        setup: PageSetup,
    ): List<ObjectTransformChange> {
        val oldCols = oldColumns.coerceAtLeast(1)
        val newCols = newColumns.coerceAtLeast(1)
        if (oldMode == newMode && (oldMode == PageLayoutMode.VERTICAL || oldCols == newCols)) {
            return emptyList()
        }
        val changes = ArrayList<ObjectTransformChange>()
        for (obj in objects) {
            val b = obj.transformedBounds()
            val cx = ((b.minX + b.maxX) / 2f).coerceAtLeast(0f)
            val cy = ((b.minY + b.maxY) / 2f).coerceAtLeast(0f)
            val pageIdx = pageIndexAt(oldMode, setup, cx, cy, oldCols)
            val oldRect = pageRect(oldMode, setup, pageIdx, oldCols)
            val newRect = pageRect(newMode, setup, pageIdx, newCols)
            val dx = newRect.minX - oldRect.minX
            val dy = newRect.minY - oldRect.minY
            if (kotlin.math.abs(dx) > 1e-3f || kotlin.math.abs(dy) > 1e-3f) {
                val after = AffineTransform.translation(dx, dy) * obj.transform
                changes.add(ObjectTransformChange(obj.id, obj.transform, after))
            }
        }
        return changes
    }

    fun relocateObjectsForLayout(
        objects: List<SceneObject>,
        oldMode: PageLayoutMode,
        oldColumns: Int,
        newMode: PageLayoutMode,
        newColumns: Int,
        setup: PageSetup,
    ): List<SceneObject> {
        val changes = transformChangesForLayout(objects, oldMode, oldColumns, newMode, newColumns, setup)
        if (changes.isEmpty()) return objects
        val byId = changes.associateBy { it.objectId }
        return objects.map { obj -> byId[obj.id]?.let { obj.copy(transform = it.after) } ?: obj }
    }
}