package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

// Riconoscimento forme "hold-to-recognize": dopo il tratto, se la penna resta
// ferma, il tratto viene analizzato e (se combacia) sostituito da una forma
// pulita. Riconosce linea, rettangolo (anche ruotato) ed ellisse.
object ShapeRecognizer {

    data class Recognition(
        val kind: ShapeKind,
        val width: Float,
        val height: Float,
        val transform: AffineTransform,
    )

    fun recognize(stroke: StrokeData): Recognition? {
        val pts = stroke.points
        if (pts.size < 6) return null
        val first = pts.first()
        val last = pts.last()

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in pts) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        val w = maxX - minX
        val h = maxY - minY
        val diag = hypot(w, h)
        if (diag < 24f) return null

        val closed = hypot(last.x - first.x, last.y - first.y) < 0.28f * diag

        if (!closed) {
            // Una linea con un uncino finale è una freccia; altrimenti linea.
            return recognizeArrow(pts, first, last, diag)
                ?: recognizeLine(pts, first, last, diag)
        }
        // Poligoni (3/4 angoli) prima dell'ellisse: quadrati/rettangoli non vanno
        // scambiati per cerchi.
        return recognizePolygon(pts, minX, minY, w, h, diag)
            ?: recognizeEllipse(pts, minX, minY, w, h)
    }

    // Freccia: asta dritta (primi ~70% dei punti) + testa che devia dal bordo.
    // Il vertice finale della freccia è l'apice (punto più lontano dall'origine),
    // non la coda finale dell'aletta disegnata tornando indietro.
    private fun recognizeArrow(
        pts: List<com.notebelle.core.model.StrokePoint>,
        first: com.notebelle.core.model.StrokePoint,
        last: com.notebelle.core.model.StrokePoint,
        diag: Float,
    ): Recognition? {
        if (pts.size < 10) return null
        val tipIdx = pts.indices.maxByOrNull { i -> hypot(pts[i].x - first.x, pts[i].y - first.y) } ?: pts.lastIndex
        val tip = pts[tipIdx]
        val len = hypot(tip.x - first.x, tip.y - first.y)
        if (len < 24f) return null
        val splitIdx = (pts.size * 0.7f).toInt().coerceIn(2, pts.size - 2)
        val shaft = pts.subList(0, splitIdx + 1)
        val sFirst = shaft.first()
        val sLast = shaft.last()
        val shaftLen = hypot(sLast.x - sFirst.x, sLast.y - sFirst.y)
        if (shaftLen < 12f) return null
        var maxDev = 0f
        for (p in shaft) {
            maxDev = maxOf(maxDev, pointSegmentDistance(p.x, p.y, sFirst.x, sFirst.y, sLast.x, sLast.y))
        }
        if (maxDev > maxOf(8f, 0.14f * shaftLen)) return null
        // Deviazione perpendicolare dalla retta dell'asta (non dal segmento:
        // i punti oltre la punta misurerebbero la distanza dall'endpoint).
        var headDev = 0f
        for (i in splitIdx + 1 until pts.size) {
            headDev = maxOf(headDev, pointLineDistance(pts[i].x, pts[i].y, sFirst.x, sFirst.y, sLast.x, sLast.y))
        }
        if (headDev < 0.08f * diag) return null
        return Recognition(
            kind = ShapeKind.ARROW,
            width = tip.x - first.x,
            height = tip.y - first.y,
            transform = AffineTransform.translation(first.x, first.y),
        )
    }

    private fun recognizeLine(
        pts: List<com.notebelle.core.model.StrokePoint>,
        first: com.notebelle.core.model.StrokePoint,
        last: com.notebelle.core.model.StrokePoint,
        diag: Float,
    ): Recognition? {
        val len = hypot(last.x - first.x, last.y - first.y)
        if (len < 24f) return null
        var maxDev = 0f
        for (p in pts) {
            val d = pointSegmentDistance(p.x, p.y, first.x, first.y, last.x, last.y)
            if (d > maxDev) maxDev = d
        }
        // Deviazione massima piccola rispetto alla lunghezza → linea dritta.
        if (maxDev > maxOf(8f, 0.12f * len)) return null
        return Recognition(
            kind = ShapeKind.LINE,
            width = last.x - first.x,
            height = last.y - first.y,
            transform = AffineTransform.translation(first.x, first.y),
        )
    }

    private fun recognizeEllipse(
        pts: List<com.notebelle.core.model.StrokePoint>,
        minX: Float,
        minY: Float,
        w: Float,
        h: Float,
    ): Recognition? {
        val rx = w / 2f
        val ry = h / 2f
        if (rx < 12f || ry < 12f) return null
        val centerX = minX + rx
        val centerY = minY + ry
        // Raggio NORMALIZZATO sugli semiassi della bounding box: sul raggio
        // grezzo il gate di varianza è un criterio da cerchio e scartava le
        // ellissi allungate (ratio > ~1.5) prima ancora del ramo ellisse.
        fun normalizedRadius(p: com.notebelle.core.model.StrokePoint): Float =
            hypot((p.x - centerX) / rx, (p.y - centerY) / ry)

        var mean = 0f
        for (p in pts) mean += normalizedRadius(p)
        mean /= pts.size
        var variance = 0f
        for (p in pts) {
            val dr = normalizedRadius(p) - mean
            variance += dr * dr
        }
        val std = sqrt(variance / pts.size)
        // Raggio normalizzato quasi costante → cerchio/ellisse. I poligoni sono
        // già stati provati prima, quindi la soglia può essere permissiva per le
        // forme disegnate a mano libera.
        if (std / mean > 0.14f) return null
        // Proporzioni vicine a un cerchio (0.80–1.25) → cerchio perfetto
        // (width === height) centrato sulla bounding box originale; altrimenti
        // ellisse con larghezza/altezza esatte del tratto.
        val ratio = if (h > 1e-3f) w / h else 1f
        return if (ratio in 0.80f..1.25f) {
            val d = (w + h) / 2f
            val centerX = minX + w / 2f
            val centerY = minY + h / 2f
            Recognition(
                kind = ShapeKind.ELLIPSE,
                width = d,
                height = d,
                transform = AffineTransform.translation(centerX - d / 2f, centerY - d / 2f),
            )
        } else {
            Recognition(
                kind = ShapeKind.ELLIPSE,
                width = w,
                height = h,
                transform = AffineTransform.translation(minX, minY),
            )
        }
    }

    private fun recognizePolygon(
        pts: List<com.notebelle.core.model.StrokePoint>,
        minX: Float,
        minY: Float,
        w: Float,
        h: Float,
        diag: Float,
    ): Recognition? {
        // Più passate RDP con epsilon crescente: gli angoli disegnati a mano
        // sono spesso arrotondati e una singola semplificazione può sbagliare
        // il numero di vertici (triangolo scambiato per quadrato o viceversa).
        for (eps in floatArrayOf(0.035f, 0.05f, 0.07f)) {
            val simplified = rdp(pts, eps * diag)
            val corners = if (simplified.size >= 2 &&
                hypot(simplified.first().x - simplified.last().x, simplified.first().y - simplified.last().y) < 0.12f * diag
            ) {
                simplified.dropLast(1)
            } else {
                simplified
            }
            when (corners.size) {
                3 -> recognizeTriangle(corners, minX, minY, w, h, diag)?.let { return it }
                4 -> recognizeRect(corners, minX, minY, w, h, diag)?.let { return it }
            }
        }
        return null
    }

    private fun recognizeTriangle(
        corners: List<com.notebelle.core.model.StrokePoint>,
        minX: Float,
        minY: Float,
        w: Float,
        h: Float,
        diag: Float,
    ): Recognition? {
        // Tre lati tutti abbastanza lunghi rispetto alla diagonale.
        for (i in 0..2) {
            val a = corners[i]
            val b = corners[(i + 1) % 3]
            if (hypot(b.x - a.x, b.y - a.y) < 0.12f * diag) return null
        }
        return Recognition(
            kind = ShapeKind.TRIANGLE,
            width = w,
            height = h,
            transform = AffineTransform.translation(minX, minY),
        )
    }

    private fun recognizeRect(
        corners: List<com.notebelle.core.model.StrokePoint>,
        minX: Float,
        minY: Float,
        w: Float,
        h: Float,
        diag: Float,
    ): Recognition? {
        val c0 = corners[0]
        val c1 = corners[1]
        val c2 = corners[2]
        val c3 = corners[3]
        val wvx = c1.x - c0.x
        val wvy = c1.y - c0.y
        val hvx = c3.x - c0.x
        val hvy = c3.y - c0.y
        val wlen = hypot(wvx, wvy)
        val hlen = hypot(hvx, hvy)
        if (wlen < 0.1f * diag || hlen < 0.1f * diag) return null
        // Angoli quasi retti (soglia rilassata per tratti a mano libera).
        val dot = abs(wvx * hvx + wvy * hvy) / (wlen * hlen)
        if (dot > 0.45f) return null
        val opp = hypot(c2.x - (c0.x + wvx + hvx), c2.y - (c0.y + wvy + hvy))
        if (opp > 0.25f * diag) return null
        // Mantieni la bounding box REALE del tratto (niente ridimensionamento
        // basato sui soli vertici, che poteva rimpicciolire il quadrato).
        return Recognition(
            kind = ShapeKind.RECT,
            width = w,
            height = h,
            transform = AffineTransform.translation(minX, minY),
        )
    }

    // Ramer–Douglas–Peucker: semplificazione della polilinea.
    private fun rdp(
        pts: List<com.notebelle.core.model.StrokePoint>,
        epsilon: Float,
    ): List<com.notebelle.core.model.StrokePoint> {
        if (pts.size < 3) return pts
        var maxDist = 0f
        var index = 0
        val a = pts.first()
        val b = pts.last()
        for (i in 1 until pts.size - 1) {
            val d = pointSegmentDistance(pts[i].x, pts[i].y, a.x, a.y, b.x, b.y)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }
        return if (maxDist > epsilon) {
            val left = rdp(pts.subList(0, index + 1), epsilon)
            val right = rdp(pts.subList(index, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(a, b)
        }
    }

    private fun pointSegmentDistance(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    // Distanza perpendicolare dalla retta infinita per a e b.
    private fun pointLineDistance(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len = hypot(dx, dy)
        if (len < 1e-6f) return hypot(px - ax, py - ay)
        return abs((px - ax) * dy - (py - ay) * dx) / len
    }
}