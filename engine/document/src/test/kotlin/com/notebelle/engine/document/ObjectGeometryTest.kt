package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.Bounds
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObjectGeometryTest {

    private val boxA = SceneObject(
        "a",
        ObjectPayload.ShapePayload(ShapeKind.RECT, 100f, 60f, 0xFF000000.toInt(), 2f),
        transform = AffineTransform.translation(0f, 0f),
    )
    private val boxB = SceneObject(
        "b",
        ObjectPayload.ShapePayload(ShapeKind.RECT, 100f, 60f, 0xFF000000.toInt(), 2f),
        transform = AffineTransform.translation(300f, 200f),
    )
    private val connector = SceneObject(
        "c",
        ObjectPayload.ConnectorPayload("a", "b", 0xFF000000.toInt(), 2f),
    )
    private val byId = mapOf("a" to boxA, "b" to boxB, "c" to connector)

    @Test
    fun connectorBoundsSpanEndpoints() {
        assertEquals(Bounds(0f, 0f, 400f, 260f), ObjectGeometry.boundsOf(connector, byId))
    }

    @Test
    fun connectorAnchorsStopAtOuterBorders() {
        val anchors = ObjectGeometry.connectorAnchors(connector.payload as ObjectPayload.ConnectorPayload, byId)!!
        // boxA è [0..100] x [0..60] (centro 50,30), boxB è [300..400] x [200..260] (centro 350,230).
        // La direzione è (300, 200): esce dal bordo inferiore di boxA (y ≈ 60 + pad*uy) ed entra dal bordo superiore di boxB (y ≈ 200 - pad*uy).
        assertTrue("Anchor partenza deve stare appena sotto boxA: ${anchors.first}", anchors.first.second in 60.5f..62.5f)
        assertTrue("Anchor partenza deve stare fuori dal boxA", anchors.first.first > 50f && anchors.first.first <= 102f)
        assertTrue("Anchor arrivo deve stare appena sopra boxB: ${anchors.second}", anchors.second.second in 197.5f..199.5f)
        assertTrue("Anchor arrivo deve stare fuori dal boxB", anchors.second.first >= 298f && anchors.second.first < 350f)
    }

    @Test
    fun connectorAnchorsFollowTriangleSlantedEdges() {
        // Triangolo [0..120] x [0..120]: vertici (60,0), (120,120), (0,120); baricentro (60,80).
        // Al livello y = 80, il lato destro obliquo è a x = 60 + 60 * (80/120) = 100 (NON 120!).
        val tri = SceneObject(
            "tri",
            ObjectPayload.ShapePayload(ShapeKind.TRIANGLE, 120f, 120f, 0xFF000000.toInt(), 2f),
        )
        val rightBox = SceneObject(
            "rb",
            ObjectPayload.ShapePayload(ShapeKind.RECT, 80f, 80f, 0xFF000000.toInt(), 2f),
            transform = AffineTransform.translation(300f, 40f), // centro (340, 80)
        )
        val conn = ObjectPayload.ConnectorPayload("tri", "rb", 0xFF000000.toInt(), 2f)
        val anchors = ObjectGeometry.connectorAnchors(conn, mapOf("tri" to tri, "rb" to rightBox))!!
        // La freccia parte sul lato obliquo del triangolo (~102), molto prima del bordo bounding-box (120).
        assertEquals(102f, anchors.first.first, 1.0f)
        assertEquals(80f, anchors.first.second, 1.0f)
        // E arriva sul lato sinistro del box destro (300 - 2 = 298).
        assertEquals(298f, anchors.second.first, 1.0f)
        assertEquals(80f, anchors.second.second, 1.0f)

        // Freccia verticale verso l'apice del triangolo (60, 0).
        val topBox = SceneObject(
            "tb",
            ObjectPayload.ShapePayload(ShapeKind.RECT, 80f, 40f, 0xFF000000.toInt(), 2f),
            transform = AffineTransform.translation(20f, -140f), // centro (60, -120)
        )
        val upConn = ObjectPayload.ConnectorPayload("tri", "tb", 0xFF000000.toInt(), 2f)
        val upAnchors = ObjectGeometry.connectorAnchors(upConn, mapOf("tri" to tri, "tb" to topBox))!!
        assertEquals(60f, upAnchors.first.first, 1.0f)
        assertEquals(-2f, upAnchors.first.second, 1.0f)
    }

    @Test
    fun connectorAnchorsFollowRotatedShapeEdges() {
        // Quadrato 100x100 ruotato di 45° attorno al centro (50,50): il vertice destro si trova a x = 50 + 50*sqrt(2) ≈ 120.71.
        val angle = (Math.PI / 4.0).toFloat()
        val rot = AffineTransform.translation(50f, 50f) *
            AffineTransform.rotation(angle) *
            AffineTransform.translation(-50f, -50f)
        val diamondRect = SceneObject(
            "rotRect",
            ObjectPayload.ShapePayload(ShapeKind.RECT, 100f, 100f, 0xFF000000.toInt(), 2f),
            transform = rot,
        )
        val target = SceneObject(
            "t",
            ObjectPayload.ShapePayload(ShapeKind.RECT, 60f, 60f, 0xFF000000.toInt(), 2f),
            transform = AffineTransform.translation(300f, 20f), // centro (330, 50)
        )
        val conn = ObjectPayload.ConnectorPayload("rotRect", "t", 0xFF000000.toInt(), 2f)
        val anchors = ObjectGeometry.connectorAnchors(conn, mapOf("rotRect" to diamondRect, "t" to target))!!
        val expectedX = 50f + 50f * kotlin.math.sqrt(2f) + 2f
        assertEquals(expectedX, anchors.first.first, 1.0f)
        assertEquals(50f, anchors.first.second, 1.0f)
    }

    @Test
    fun connectorWithMissingEndpointHasNoAnchors() {
        val payload = ObjectPayload.ConnectorPayload("a", "missing", 0xFF000000.toInt(), 2f)
        assertNull(ObjectGeometry.connectorAnchors(payload, byId))
    }

    @Test
    fun connectorHitTestOnSegment() {
        // Segmento da (50,30) a (350,230): punto medio (200,130).
        assertTrue(ObjectGeometry.hitTest(connector, 200f, 130f, 4f, byId))
        assertFalse(ObjectGeometry.hitTest(connector, 200f, 180f, 4f, byId))
    }

    @Test
    fun hitTestRespectsTransform() {
        val moved = boxA.copy(transform = AffineTransform.translation(500f, 500f))
        val map = mapOf("a" to moved)
        assertTrue(ObjectGeometry.hitTest(moved, 550f, 530f, 2f, map))
        assertFalse(ObjectGeometry.hitTest(moved, 50f, 30f, 2f, map))
    }

    @Test
    fun hitTestRespectsRotation() {
        // Box 100x60 ruotato di 90°: occupa x[-60,0], y[0,100].
        val rotated = boxA.copy(transform = AffineTransform.rotation((Math.PI / 2).toFloat()))
        val map = mapOf("a" to rotated)
        assertTrue(ObjectGeometry.hitTest(rotated, -30f, 50f, 2f, map))
        assertFalse(ObjectGeometry.hitTest(rotated, 50f, 30f, 2f, map))
    }

    @Test
    fun lineShapeHitTestFollowsSegment() {
        val line = SceneObject(
            "l",
            ObjectPayload.ShapePayload(ShapeKind.LINE, 100f, 100f, 0xFF000000.toInt(), 2f),
        )
        val map = mapOf("l" to line)
        assertTrue(ObjectGeometry.hitTest(line, 50f, 50f, 3f, map))
        assertFalse(ObjectGeometry.hitTest(line, 50f, 80f, 3f, map))
    }

    @Test
    fun lassoSelectsObjectInsidePolygon() {
        val lasso = listOf(Pair(-10f, -10f), Pair(110f, -10f), Pair(110f, 70f), Pair(-10f, 70f))
        assertTrue(ObjectGeometry.lassoSelects(boxA, lasso, byId))
        assertFalse(ObjectGeometry.lassoSelects(boxB, lasso, byId))
    }

    @Test
    fun lassoSelectsObjectCrossedByPolygonEdge() {
        // Il poligono attraversa il box A senza contenerne angoli né vertici interni.
        val lasso = listOf(Pair(50f, -50f), Pair(60f, -50f), Pair(60f, 150f), Pair(50f, 150f))
        assertTrue(ObjectGeometry.lassoSelects(boxA, lasso, byId))
    }

    @Test
    fun lassoNeedsThreePoints() {
        assertFalse(ObjectGeometry.lassoSelects(boxA, listOf(Pair(0f, 0f), Pair(10f, 10f)), byId))
    }

    @Test
    fun lassoSelectsConnectorViaResolvedBounds() {
        val lasso = listOf(Pair(180f, 100f), Pair(220f, 100f), Pair(220f, 160f), Pair(180f, 160f))
        assertTrue(ObjectGeometry.lassoSelects(connector, lasso, byId))
    }

    @Test
    fun spatialIndexUsesTransformedBounds() {
        val moved = boxA.copy(transform = AffineTransform.translation(1000f, 1000f))
        val index = SpatialIndex.build(listOf(moved))
        assertTrue(index.query(Bounds(990f, 990f, 1110f, 1070f)).isNotEmpty())
        assertTrue(index.query(Bounds(0f, 0f, 100f, 60f)).isEmpty())
    }

    @Test
    fun hitTestFilledInteriorFalseOnlyHitsShapePerimeter() {
        val rect = SceneObject(
            "r",
            ObjectPayload.ShapePayload(ShapeKind.RECT, 200f, 160f, 0xFF000000.toInt(), 4f),
        )
        val ell = SceneObject(
            "e",
            ObjectPayload.ShapePayload(ShapeKind.ELLIPSE, 200f, 160f, 0xFF000000.toInt(), 4f),
        )
        val tri = SceneObject(
            "t",
            ObjectPayload.ShapePayload(ShapeKind.TRIANGLE, 200f, 160f, 0xFF000000.toInt(), 4f),
        )
        val map = mapOf("r" to rect, "e" to ell, "t" to tri)
        // Selezione (default filledInterior = true): il centro colpisce la figura.
        assertTrue(ObjectGeometry.hitTest(rect, 100f, 80f, 4f, map))
        assertTrue(ObjectGeometry.hitTest(ell, 100f, 80f, 4f, map))
        assertTrue(ObjectGeometry.hitTest(tri, 100f, 100f, 4f, map))
        // Gomma (filledInterior = false): il vuoto centrale NON colpisce la figura,
        // mentre il bordo la colpisce.
        assertFalse(ObjectGeometry.hitTest(rect, 100f, 80f, 4f, map, filledInterior = false))
        assertTrue(ObjectGeometry.hitTest(rect, 0f, 80f, 4f, map, filledInterior = false))
        assertFalse(ObjectGeometry.hitTest(ell, 100f, 80f, 4f, map, filledInterior = false))
        assertTrue(ObjectGeometry.hitTest(ell, 200f, 80f, 4f, map, filledInterior = false))
        assertFalse(ObjectGeometry.hitTest(tri, 100f, 100f, 4f, map, filledInterior = false))
        assertTrue(ObjectGeometry.hitTest(tri, 100f, 160f, 4f, map, filledInterior = false))
    }

    @Test
    fun hitTestArrowIncludesArrowheadWings() {
        val arrow = SceneObject(
            "ar",
            ObjectPayload.ShapePayload(ShapeKind.ARROW, 200f, 0f, 0xFF000000.toInt(), 4f),
        )
        val map = mapOf("ar" to arrow)
        // Aletta superiore della punta (distante dall'asta y=0 ma sopra l'aletta).
        val head = 18f
        val a1 = Math.PI.toFloat() - 0.42f
        val wingMidX = 200f + (head * 0.6f) * kotlin.math.cos(a1)
        val wingMidY = (head * 0.6f) * kotlin.math.sin(a1)
        assertTrue(ObjectGeometry.hitTest(arrow, wingMidX, wingMidY, 2f, map, filledInterior = false))
    }
}