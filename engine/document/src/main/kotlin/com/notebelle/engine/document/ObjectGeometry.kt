package com.notebelle.engine.document

import com.notebelle.core.model.Bounds
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import kotlin.math.abs
import kotlin.math.sqrt

// Geometria degli oggetti nel contesto della scena: i connettori dipendono
// dagli oggetti connessi, quindi bounds/anchor/hit-test richiedono la mappa
// degli oggetti della scena.
object ObjectGeometry {

    fun boundsOf(obj: SceneObject, byId: Map<String, SceneObject>): Bounds {
        val payload = obj.payload
        if (payload !is ObjectPayload.ConnectorPayload) return obj.transformedBounds()
        val from = byId[payload.fromId]?.transformedBounds()
        val to = byId[payload.toId]?.transformedBounds()
        if (from == null || to == null) return obj.transformedBounds()
        return Bounds(
            minX = minOf(from.minX, to.minX),
            minY = minOf(from.minY, to.minY),
            maxX = maxOf(from.maxX, to.maxX),
            maxY = maxOf(from.maxY, to.maxY),
        )
    }

    // Ancore sui bordi esterni degli endpoint lungo la congiungente dei centri reali; null se un endpoint manca.
    fun connectorAnchors(
        payload: ObjectPayload.ConnectorPayload,
        byId: Map<String, SceneObject>,
    ): Pair<Pair<Float, Float>, Pair<Float, Float>>? {
        val fromObj = byId[payload.fromId] ?: return null
        val toObj = byId[payload.toId] ?: return null
        val fromBounds = fromObj.transformedBounds()
        val toBounds = toObj.transformedBounds()
        val (fcx, fcy) = anchorCenter(fromObj)
        val (tcx, tcy) = anchorCenter(toObj)
        val dx = tcx - fcx
        val dy = tcy - fcy
        val centerDist = kotlin.math.hypot(dx, dy)
        if (centerDist < 1e-3f) return Pair(Pair(fcx, fcy), Pair(tcx, tcy))

        val pad = (payload.strokeWidth * 0.6f).coerceAtLeast(2f)
        val pFrom = edgePointToward(fromObj, fromBounds, tcx, tcy, pad)
        val pTo = edgePointToward(toObj, toBounds, fcx, fcy, pad)
        // Se i due box si sovrappongono al punto da invertire l'ordine dei punti,
        // accorcia sul punto medio senza invertire la punta della freccia.
        val vx = pTo.first - pFrom.first
        val vy = pTo.second - pFrom.second
        if (vx * dx + vy * dy <= 0f) {
            val mx = (fcx + tcx) / 2f
            val my = (fcy + tcy) / 2f
            return Pair(Pair(mx, my), Pair(mx, my))
        }
        return Pair(pFrom, pTo)
    }

    /** Centro geometrico reale dell'oggetto in coordinate mondo (es. baricentro per triangoli/poligoni). */
    fun anchorCenter(obj: SceneObject): Pair<Float, Float> {
        val t = obj.transform
        val payload = obj.payload
        if (payload is ObjectPayload.ShapePayload) {
            val w = payload.width
            val h = payload.height
            return when (payload.kind) {
                ShapeKind.TRIANGLE -> {
                    val lx = w / 2f
                    val ly = h * (2f / 3f)
                    Pair(t.applyX(lx, ly), t.applyY(lx, ly))
                }
                ShapeKind.POLYLINE -> {
                    val verts = polylineVertices(payload)
                    if (verts.isNotEmpty()) {
                        var sx = 0f
                        var sy = 0f
                        for ((vx, vy) in verts) {
                            sx += vx
                            sy += vy
                        }
                        val lx = sx / verts.size
                        val ly = sy / verts.size
                        Pair(t.applyX(lx, ly), t.applyY(lx, ly))
                    } else {
                        Pair(t.applyX(w / 2f, h / 2f), t.applyY(w / 2f, h / 2f))
                    }
                }
                else -> Pair(t.applyX(w / 2f, h / 2f), t.applyY(w / 2f, h / 2f))
            }
        }
        val lb = obj.bounds()
        val lx = (lb.minX + lb.maxX) / 2f
        val ly = (lb.minY + lb.maxY) / 2f
        return Pair(t.applyX(lx, ly), t.applyY(lx, ly))
    }

    private fun polylineVertices(payload: ObjectPayload.ShapePayload): List<Pair<Float, Float>> {
        val w = payload.width
        val h = payload.height
        return if (payload.points.size >= 2) {
            payload.points
        } else {
            listOf(
                Pair(w * 0.25f, 0f), Pair(w * 0.75f, 0f), Pair(w, h * 0.5f),
                Pair(w * 0.75f, h), Pair(w * 0.25f, h), Pair(0f, h * 0.5f),
            )
        }
    }

    /**
     * Calcola il punto di intersezione sul bordo esterno reale di [obj] lungo il raggio che parte
     * dal centro geometrico verso ([targetX], [targetY]), rispettando la geometria trasformata
     * (inclusa la rotazione) di triangoli, ellissi, rombi, esagoni/poligoni e rettangoli/riquadri/tabelle.
     */
    fun edgePointToward(
        obj: SceneObject,
        bounds: Bounds,
        targetX: Float,
        targetY: Float,
        pad: Float = 2f,
    ): Pair<Float, Float> {
        val (ox, oy) = anchorCenter(obj)
        val dx = targetX - ox
        val dy = targetY - oy
        val len = kotlin.math.hypot(dx, dy)
        if (len < 1e-4f) return Pair(ox, oy)
        val ux = dx / len
        val uy = dy / len

        val payload = obj.payload
        if (payload is ObjectPayload.ShapePayload && payload.kind == ShapeKind.ELLIPSE) {
            val inv = obj.transform.inverse()
            val rx = abs(payload.width) / 2f
            val ry = abs(payload.height) / 2f
            if (inv != null && rx > 1e-3f && ry > 1e-3f) {
                val lcx = payload.width / 2f
                val lcy = payload.height / 2f
                val ltx = inv.applyX(targetX, targetY)
                val lty = inv.applyY(targetX, targetY)
                val ldx = ltx - lcx
                val ldy = lty - lcy
                val denom = kotlin.math.hypot(ldx / rx, ldy / ry)
                if (denom > 1e-6f) {
                    val tLocal = 1f / denom
                    val hx = lcx + ldx * tLocal
                    val hy = lcy + ldy * tLocal
                    val wx = obj.transform.applyX(hx, hy)
                    val wy = obj.transform.applyY(hx, hy)
                    return Pair(wx + ux * pad, wy + uy * pad)
                }
            }
        }

        val localPolygon: List<Pair<Float, Float>>? = when (payload) {
            is ObjectPayload.ShapePayload -> {
                val w = payload.width
                val h = payload.height
                when (payload.kind) {
                    ShapeKind.TRIANGLE -> listOf(Pair(w / 2f, 0f), Pair(w, h), Pair(0f, h))
                    ShapeKind.DIAMOND -> listOf(Pair(w / 2f, 0f), Pair(w, h / 2f), Pair(w / 2f, h), Pair(0f, h / 2f))
                    ShapeKind.RECT -> listOf(Pair(0f, 0f), Pair(w, 0f), Pair(w, h), Pair(0f, h))
                    ShapeKind.POLYLINE -> polylineVertices(payload).takeIf { it.size >= 3 }
                    else -> null
                }
            }
            is ObjectPayload.TextPayload,
            is ObjectPayload.ImagePayload,
            is ObjectPayload.FramePayload,
            is ObjectPayload.TablePayload,
            is ObjectPayload.TapePayload,
            is ObjectPayload.FormulaPayload,
            is ObjectPayload.PdfPagePayload,
            -> {
                val lb = obj.bounds()
                listOf(
                    Pair(lb.minX, lb.minY),
                    Pair(lb.maxX, lb.minY),
                    Pair(lb.maxX, lb.maxY),
                    Pair(lb.minX, lb.maxY),
                )
            }
            else -> null
        }

        if (localPolygon != null && localPolygon.size >= 3) {
            val t = obj.transform
            val worldPoly = localPolygon.map { (lx, ly) -> Pair(t.applyX(lx, ly), t.applyY(lx, ly)) }
            var bestT = -1f
            for (i in worldPoly.indices) {
                val (ax, ay) = worldPoly[i]
                val (bx, by) = worldPoly[(i + 1) % worldPoly.size]
                val ex = bx - ax
                val ey = by - ay
                val det = ux * ey - uy * ex
                if (abs(det) < 1e-6f) continue
                val wx = ax - ox
                val wy = ay - oy
                val rayT = (wx * ey - wy * ex) / det
                val segS = (wx * uy - wy * ux) / det
                if (rayT >= 0f && segS >= -1e-4f && segS <= 1.0001f && rayT > bestT) {
                    bestT = rayT
                }
            }
            if (bestT >= 0f) {
                val dist = bestT + pad
                return Pair(ox + ux * dist, oy + uy * dist)
            }
        }

        // Fallback AABB (es. linee, frecce o tratti liberi).
        val cx = (bounds.minX + bounds.maxX) / 2f
        val cy = (bounds.minY + bounds.maxY) / 2f
        val fdx = targetX - cx
        val fdy = targetY - cy
        val rx = ((bounds.maxX - bounds.minX) / 2f).coerceAtLeast(1f) + pad
        val ry = ((bounds.maxY - bounds.minY) / 2f).coerceAtLeast(1f) + pad
        val tx = if (abs(fdx) > 1e-6f) rx / abs(fdx) else Float.POSITIVE_INFINITY
        val ty = if (abs(fdy) > 1e-6f) ry / abs(fdy) else Float.POSITIVE_INFINITY
        val tBox = minOf(tx, ty)
        return Pair(cx + fdx * tBox, cy + fdy * tBox)
    }

    fun hitTest(
        obj: SceneObject,
        x: Float,
        y: Float,
        radius: Float,
        byId: Map<String, SceneObject>,
        filledInterior: Boolean = true,
    ): Boolean {
        val payload = obj.payload
        if (payload is ObjectPayload.ConnectorPayload) {
            val anchors = connectorAnchors(payload, byId) ?: return false
            val r = radius + payload.strokeWidth / 2f
            return segmentDist2(
                anchors.first.first, anchors.first.second,
                anchors.second.first, anchors.second.second,
                x, y,
            ) <= r * r
        }
        val inverse = obj.transform.inverse() ?: return false
        val lx = inverse.applyX(x, y)
        val ly = inverse.applyY(x, y)
        // Usa il fattore di scala minimo lungo gli assi locali (robusto anche su
        // scale non uniformi), ripiegando su sqrt(|det|) se necessario.
        val sx = kotlin.math.hypot(obj.transform.a, obj.transform.b)
        val sy = kotlin.math.hypot(obj.transform.c, obj.transform.d)
        val minScale = minOf(sx, sy)
        val det = abs(obj.transform.determinant())
        val localRadius = when {
            minScale > 1e-6f -> radius / minScale
            det > 1e-12f -> radius / sqrt(det)
            else -> radius
        }
        return when (payload) {
            is ObjectPayload.StrokePayload ->
                StrokeGeometry.hitTest(payload.stroke, lx, ly, localRadius)
            is ObjectPayload.ShapePayload -> hitTestShape(payload, obj, lx, ly, localRadius, filledInterior)
            else -> obj.bounds().expand(localRadius).contains(lx, ly)
        }
    }

    private fun hitTestShape(
        payload: ObjectPayload.ShapePayload,
        obj: SceneObject,
        lx: Float,
        ly: Float,
        localRadius: Float,
        filledInterior: Boolean,
    ): Boolean {
        val r = localRadius + payload.strokeWidth / 2f
        val r2 = r * r
        val w = payload.width
        val h = payload.height
        return when (payload.kind) {
            ShapeKind.LINE -> segmentDist2(0f, 0f, w, h, lx, ly) <= r2
            ShapeKind.ARROW -> {
                if (segmentDist2(0f, 0f, w, h, lx, ly) <= r2) return true
                val len = kotlin.math.hypot(w, h)
                if (len < 1e-3f) return false
                val angle = kotlin.math.atan2(h, w)
                val head = minOf(maxOf(12f, payload.strokeWidth * 4.5f), len * 0.65f).coerceAtLeast(1f)
                val half = 0.42f
                val a1 = angle + Math.PI.toFloat() - half
                val a2 = angle - Math.PI.toFloat() + half
                val w1x = w + head * kotlin.math.cos(a1)
                val w1y = h + head * kotlin.math.sin(a1)
                val w2x = w + head * kotlin.math.cos(a2)
                val w2y = h + head * kotlin.math.sin(a2)
                segmentDist2(w, h, w1x, w1y, lx, ly) <= r2 ||
                    segmentDist2(w, h, w2x, w2y, lx, ly) <= r2
            }
            ShapeKind.RECT -> {
                if (filledInterior || payload.fillColorArgb != null) {
                    obj.bounds().expand(r).contains(lx, ly)
                } else {
                    if (!obj.bounds().expand(r).contains(lx, ly)) return false
                    segmentDist2(0f, 0f, w, 0f, lx, ly) <= r2 ||
                        segmentDist2(w, 0f, w, h, lx, ly) <= r2 ||
                        segmentDist2(w, h, 0f, h, lx, ly) <= r2 ||
                        segmentDist2(0f, h, 0f, 0f, lx, ly) <= r2
                }
            }
            ShapeKind.TRIANGLE -> {
                if (!obj.bounds().expand(r).contains(lx, ly)) return false
                val onEdge = segmentDist2(w / 2f, 0f, w, h, lx, ly) <= r2 ||
                    segmentDist2(w, h, 0f, h, lx, ly) <= r2 ||
                    segmentDist2(0f, h, w / 2f, 0f, lx, ly) <= r2
                if (onEdge) return true
                if (filledInterior || payload.fillColorArgb != null) {
                    pointInPolygon(lx, ly, listOf(Pair(w / 2f, 0f), Pair(w, h), Pair(0f, h)))
                } else {
                    false
                }
            }
            ShapeKind.ELLIPSE -> {
                if (!obj.bounds().expand(r).contains(lx, ly)) return false
                val rx = abs(w) / 2f
                val ry = abs(h) / 2f
                if (rx < 1e-3f || ry < 1e-3f) {
                    return segmentDist2(0f, 0f, w, h, lx, ly) <= r2
                }
                if (filledInterior || payload.fillColorArgb != null) {
                    val cx = w / 2f
                    val cy = h / 2f
                    val nx = (lx - cx) / (rx + r)
                    val ny = (ly - cy) / (ry + r)
                    nx * nx + ny * ny <= 1f
                } else {
                    val cx = w / 2f
                    val cy = h / 2f
                    val n = 48
                    var prevX = cx + rx
                    var prevY = cy
                    for (i in 1..n) {
                        val a = i.toFloat() / n * 2f * Math.PI.toFloat()
                        val curX = cx + rx * kotlin.math.cos(a)
                        val curY = cy + ry * kotlin.math.sin(a)
                        if (segmentDist2(prevX, prevY, curX, curY, lx, ly) <= r2) return true
                        prevX = curX
                        prevY = curY
                    }
                    false
                }
            }
            ShapeKind.DIAMOND -> {
                if (!obj.bounds().expand(r).contains(lx, ly)) return false
                val verts = listOf(Pair(w / 2f, 0f), Pair(w, h / 2f), Pair(w / 2f, h), Pair(0f, h / 2f))
                val onEdge = verts.indices.any { i ->
                    val a = verts[i]; val b = verts[(i + 1) % verts.size]
                    segmentDist2(a.first, a.second, b.first, b.second, lx, ly) <= r2
                }
                if (onEdge) true
                else if (filledInterior || payload.fillColorArgb != null) pointInPolygon(lx, ly, verts)
                else false
            }
            ShapeKind.POLYLINE -> {
                if (!obj.bounds().expand(r).contains(lx, ly)) return false
                val verts = if (payload.points.size >= 2) {
                    payload.points
                } else {
                    listOf(
                        Pair(w * 0.25f, 0f), Pair(w * 0.75f, 0f), Pair(w, h * 0.5f),
                        Pair(w * 0.75f, h), Pair(w * 0.25f, h), Pair(0f, h * 0.5f),
                    )
                }
                val closed = payload.points.size < 2 || payload.fillColorArgb != null
                val edgeCount = if (closed) verts.size else verts.size - 1
                val onEdge = (0 until edgeCount).any { i ->
                    val a = verts[i]; val b = verts[(i + 1) % verts.size]
                    segmentDist2(a.first, a.second, b.first, b.second, lx, ly) <= r2
                }
                if (onEdge) true
                else if (closed && (filledInterior || payload.fillColorArgb != null) && verts.size >= 3) pointInPolygon(lx, ly, verts)
                else false
            }
        }
    }

    // Lasso: poligono chiuso. Un oggetto è selezionato se i suoi bounds
    // intersecano il poligono (vertice dentro i bounds, angolo dei bounds
    // dentro il poligono, o spigoli che si intersecano).
    fun lassoSelects(obj: SceneObject, lasso: List<Pair<Float, Float>>, byId: Map<String, SceneObject>): Boolean {
        if (lasso.size < 3) return false
        val bounds = boundsOf(obj, byId)
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for ((px, py) in lasso) {
            if (px < minX) minX = px
            if (py < minY) minY = py
            if (px > maxX) maxX = px
            if (py > maxY) maxY = py
        }
        if (!bounds.intersects(Bounds(minX, minY, maxX, maxY))) return false
        val corners = listOf(
            Pair(bounds.minX, bounds.minY),
            Pair(bounds.maxX, bounds.minY),
            Pair(bounds.maxX, bounds.maxY),
            Pair(bounds.minX, bounds.maxY),
        )
        if (corners.any { pointInPolygon(it.first, it.second, lasso) }) return true
        if (lasso.any { bounds.contains(it.first, it.second) }) return true
        for (i in lasso.indices) {
            val a = lasso[i]
            val b = lasso[(i + 1) % lasso.size]
            if (segmentIntersectsBounds(a.first, a.second, b.first, b.second, bounds)) return true
        }
        return false
    }

    fun pointInPolygon(x: Float, y: Float, polygon: List<Pair<Float, Float>>): Boolean {
        var inside = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val (xi, yi) = polygon[i]
            val (xj, yj) = polygon[j]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    private fun segmentIntersectsBounds(
        ax: Float, ay: Float, bx: Float, by: Float, bounds: Bounds,
    ): Boolean {
        if (bounds.contains(ax, ay) || bounds.contains(bx, by)) return true
        val edges = listOf(
            floatArrayOf(bounds.minX, bounds.minY, bounds.maxX, bounds.minY),
            floatArrayOf(bounds.maxX, bounds.minY, bounds.maxX, bounds.maxY),
            floatArrayOf(bounds.maxX, bounds.maxY, bounds.minX, bounds.maxY),
            floatArrayOf(bounds.minX, bounds.maxY, bounds.minX, bounds.minY),
        )
        return edges.any { e -> segmentsIntersect(ax, ay, bx, by, e[0], e[1], e[2], e[3]) }
    }

    private fun segmentsIntersect(
        ax: Float, ay: Float, bx: Float, by: Float,
        cx: Float, cy: Float, dx: Float, dy: Float,
    ): Boolean {
        val d1 = cross(cx, cy, dx, dy, ax, ay)
        val d2 = cross(cx, cy, dx, dy, bx, by)
        val d3 = cross(ax, ay, bx, by, cx, cy)
        val d4 = cross(ax, ay, bx, by, dx, dy)
        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) &&
            ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))
    }

    private fun cross(ax: Float, ay: Float, bx: Float, by: Float, px: Float, py: Float): Float =
        (bx - ax) * (py - ay) - (by - ay) * (px - ax)

    private fun segmentDist2(ax: Float, ay: Float, bx: Float, by: Float, px: Float, py: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
        val qx = ax + t * dx - px
        val qy = ay + t * dy - py
        return qx * qx + qy * qy
    }
}