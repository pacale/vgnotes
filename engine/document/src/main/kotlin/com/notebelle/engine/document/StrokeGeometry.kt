package com.notebelle.engine.document

import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import java.util.UUID

object StrokeGeometry {

    fun hitTest(stroke: StrokeData, x: Float, y: Float, radius: Float): Boolean {
        val r = radius + stroke.brush.size / 2f
        // Il broad-phase deve usare il raggio EFFETTIVO r (include lo spessore
        // del tratto), non il solo radius: altrimenti i colpi nel margine dello
        // spessore vengono scartati (miss della gomma, specie allo zoom-out).
        if (!stroke.bounds().expand(r).contains(x, y)) return false
        val points = stroke.points
        if (points.size == 1) {
            return dist2(points[0].x, points[0].y, x, y) <= r * r
        }
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            if (segmentDist2(a.x, a.y, b.x, b.y, x, y) <= r * r) return true
        }
        return false
    }

    // Gomma a frammenti: rimuove le porzioni di tratto entro `radius` da uno dei
    // centri di cancellazione e spezza il tratto nei segmenti sopravvissuti.
    // Ritorna i frammenti (nuovi id); lista vuota = tratto interamente cancellato;
    // [stroke] invariato = nulla da cancellare.
    //
    // Il taglio è ANALITICO (intersezione cerchio–segmento esatta): gli estremi
    // dei frammenti cadono sul bordo reale della gomma a qualsiasi zoom. La
    // densificazione precedente campionava con passo r/2 e allo zoom-out (raggio
    // mondo grande) quantizzava il taglio di decine di pixel schermo.
    fun split(stroke: StrokeData, eraseCenters: List<Pair<Float, Float>>, radius: Float): List<StrokeData> {
        if (eraseCenters.isEmpty()) return listOf(stroke)
        val r = radius + stroke.brush.size / 2f
        val r2 = r * r
        val bounds = stroke.bounds().expand(r)
        val centers = eraseCenters.filter { bounds.contains(it.first, it.second) }
        if (centers.isEmpty()) return listOf(stroke)

        val points = stroke.points
        if (points.size == 1) {
            val p = points[0]
            return if (centers.any { dist2(p.x, p.y, it.first, it.second) <= r2 }) emptyList() else listOf(stroke)
        }

        val fragments = mutableListOf<StrokeData>()
        var run = mutableListOf<StrokePoint>()
        var anyErased = false

        fun flush() {
            if (run.size >= 2) {
                fragments.add(stroke.copy(id = UUID.randomUUID().toString(), points = run.toList()))
            }
            run = mutableListOf()
        }

        fun pointAt(a: StrokePoint, b: StrokePoint, t: Float): StrokePoint =
            if (t <= 0f) a else if (t >= 1f) b else b.copy(
                x = a.x + (b.x - a.x) * t,
                y = a.y + (b.y - a.y) * t,
                tMs = a.tMs + ((b.tMs - a.tMs) * t).toLong(),
                pressure = a.pressure + (b.pressure - a.pressure) * t,
            )

        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val covered = coveredIntervals(a, b, centers, r, r2)
            if (covered.isEmpty()) {
                if (run.isEmpty()) run.add(a)
                run.add(b)
                continue
            }
            anyErased = true
            var cursor = 0f
            for ((t0, t1) in covered) {
                if (t0 > cursor) {
                    // intervallo sopravvissuto prima della copertura
                    if (run.isEmpty()) run.add(pointAt(a, b, cursor))
                    run.add(pointAt(a, b, t0))
                }
                flush()
                cursor = maxOf(cursor, t1)
            }
            if (cursor < 1f) {
                if (run.isEmpty()) run.add(pointAt(a, b, cursor))
                run.add(b)
            }
        }
        flush()
        if (!anyErased) return listOf(stroke)
        return fragments
    }

    // Intervalli di parametro [0,1] del segmento a→b coperti da almeno una
    // circonferenza di raggio r, fusi e ordinati.
    private fun coveredIntervals(
        a: StrokePoint,
        b: StrokePoint,
        centers: List<Pair<Float, Float>>,
        r: Float,
        r2: Float,
    ): List<Pair<Float, Float>> {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        val raw = ArrayList<Pair<Float, Float>>(2)
        for ((cx, cy) in centers) {
            if (len2 == 0f) {
                if (dist2(a.x, a.y, cx, cy) <= r2) raw.add(0f to 1f)
                continue
            }
            // Reiezione rapida: centro oltre il raggio dal bbox del segmento.
            if (cx < minOf(a.x, b.x) - r || cx > maxOf(a.x, b.x) + r ||
                cy < minOf(a.y, b.y) - r || cy > maxOf(a.y, b.y) + r
            ) continue
            val fx = a.x - cx
            val fy = a.y - cy
            val bb = 2f * (fx * dx + fy * dy)
            val cc = fx * fx + fy * fy - r2
            val disc = bb * bb - 4f * len2 * cc
            if (disc < 0f) continue
            val sq = kotlin.math.sqrt(disc)
            val t0 = ((-bb - sq) / (2f * len2)).coerceIn(0f, 1f)
            val t1 = ((-bb + sq) / (2f * len2)).coerceIn(0f, 1f)
            if (t1 > t0) raw.add(t0 to t1)
        }
        if (raw.isEmpty()) return emptyList()
        raw.sortBy { it.first }
        val merged = ArrayList<Pair<Float, Float>>(raw.size)
        var start = raw[0].first
        var end = raw[0].second
        for (k in 1 until raw.size) {
            val (s, e) = raw[k]
            if (s <= end) {
                end = maxOf(end, e)
            } else {
                merged.add(start to end)
                start = s
                end = e
            }
        }
        merged.add(start to end)
        return merged
    }

    // Linea dritta ricampionata: un tratto di 2 soli punti non viene renderizzato
    // dal motore Ink. Condiviso tra commit (addStraightHighlighter) e anteprima
    // live, così i due stati hanno identica geometria e identico pennello.
    fun straightStroke(
        id: String,
        brush: BrushSpec,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        toolType: InkToolType = InkToolType.STYLUS,
    ): StrokeData {
        val len = kotlin.math.hypot(endX - startX, endY - startY)
        val n = (len / 2f).toInt().coerceIn(2, 512)
        val pts = (0..n).map { i ->
            val t = i.toFloat() / n
            StrokePoint(startX + (endX - startX) * t, startY + (endY - startY) * t, i * 8L, 0.5f)
        }
        return StrokeData(id, brush, pts, toolType)
    }

    private fun dist2(ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = ax - bx
        val dy = ay - by
        return dx * dx + dy * dy
    }

    private fun segmentDist2(ax: Float, ay: Float, bx: Float, by: Float, px: Float, py: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
        return dist2(ax + t * dx, ay + t * dy, px, py)
    }
}
