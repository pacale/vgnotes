package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.PageLayoutMode
import com.notebelle.core.model.PageSetup
import com.notebelle.core.model.SceneObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageLayoutTest {

    private val setup = PageSetup(width = 800f, height = 1130f, gap = 40f)

    private fun objAt(x: Float, y: Float): SceneObject =
        SceneObject(
            id = "o",
            payload = ObjectPayload.StrokePayload(Fixtures.stroke("s", 0f, 0f)),
            transform = AffineTransform.translation(x, y),
        )

    @Test
    fun verticalPagesStackInSingleColumn() {
        val p0 = PageLayout.pageRect(PageLayoutMode.VERTICAL, setup, 0)
        assertEquals(0f, p0.minX, 0f)
        assertEquals(0f, p0.minY, 0f)
        assertEquals(800f, p0.maxX, 0f)
        assertEquals(1130f, p0.maxY, 0f)
        val p1 = PageLayout.pageRect(PageLayoutMode.VERTICAL, setup, 1)
        assertEquals(0f, p1.minX, 0f)
        assertEquals(1170f, p1.minY, 0f)
        assertEquals(2300f, p1.maxY, 0f)
    }

    @Test
    fun gridPagesArrangeInColumns() {
        val cols = 2
        val p0 = PageLayout.pageRect(PageLayoutMode.GRID, setup, 0, cols)
        assertEquals(0f, p0.minX, 0f)
        val p1 = PageLayout.pageRect(PageLayoutMode.GRID, setup, 1, cols)
        assertEquals(840f, p1.minX, 0f)
        assertEquals(0f, p1.minY, 0f)
        val p2 = PageLayout.pageRect(PageLayoutMode.GRID, setup, 2, cols)
        assertEquals(0f, p2.minX, 0f)
        assertEquals(1170f, p2.minY, 0f)
    }

    @Test
    fun gridColumnsAdaptToViewport() {
        // viewport 2560px, zoom 1, density 2, pagina 800 world → 1600px schermo:
        // 2560/1600 ≈ 1.6 → arrotondato 2 (minimo 2).
        assertEquals(2, PageLayout.gridColumns(2560, 1f, 2f, setup))
        // zoom 0.5 → pagina 800px schermo: 2560/800 ≈ 3.2 → 3 colonne.
        assertEquals(3, PageLayout.gridColumns(2560, 0.5f, 2f, setup))
        // viewport piccolo → minimo 2.
        assertEquals(2, PageLayout.gridColumns(400, 1f, 2f, setup))
    }

    @Test
    fun pageIndexAtMapsWorldToPage() {
        assertEquals(0, PageLayout.pageIndexAt(PageLayoutMode.VERTICAL, setup, 100f, 100f))
        assertEquals(1, PageLayout.pageIndexAt(PageLayoutMode.VERTICAL, setup, 100f, 1200f))
        assertEquals(1, PageLayout.pageIndexAt(PageLayoutMode.GRID, setup, 900f, 100f, 2))
        assertEquals(2, PageLayout.pageIndexAt(PageLayoutMode.GRID, setup, 100f, 1200f, 2))
    }

    @Test
    fun pageCountCoversContentPlusTrailingBlank() {
        assertEquals(2, PageLayout.pageCountForContent(emptyList(), PageLayoutMode.VERTICAL, setup))
        assertEquals(3, PageLayout.pageCountForContent(listOf(objAt(100f, 1200f)), PageLayoutMode.VERTICAL, setup))
    }

    @Test
    fun contentBoundsGridUsesFullRowWidthNotLastPageColumn() {
        // 4 pagine, 3 colonne: riga0 = 3 fogli, riga1 = 1 foglio (col0). La larghezza
        // reale è 3 fogli, NON 1 (la colonna dell'ultima pagina) → pan orizzontale.
        val b = PageLayout.contentBounds(PageLayoutMode.GRID, setup, 4, 3)
        assertEquals(3 * 840f - 40f, b.maxX, 0.01f)
        assertEquals(2 * 1170f - 40f, b.maxY, 0.01f)
        // 2 pagine, 3 colonne: solo 2 colonne occupate.
        val b2 = PageLayout.contentBounds(PageLayoutMode.GRID, setup, 2, 3)
        assertEquals(2 * 840f - 40f, b2.maxX, 0.01f)
        assertEquals(1130f, b2.maxY, 0.01f)
    }

    @Test
    fun contentBoundsVerticalSpansAllPages() {
        val b = PageLayout.contentBounds(PageLayoutMode.VERTICAL, setup, 3, 1)
        assertEquals(800f, b.maxX, 0.01f)
        assertEquals(3 * 1170f - 40f, b.maxY, 0.01f)
    }

    @Test
    fun isInsidePageDetectsSheetVsGapAndOutside() {
        assertTrue(PageLayout.isInsidePage(PageLayoutMode.VERTICAL, setup, 100f, 100f, 1, 2))
        // Gap verticale tra i fogli (y tra 1130 e 1170).
        assertFalse(PageLayout.isInsidePage(PageLayoutMode.VERTICAL, setup, 100f, 1150f, 1, 2))
        // A destra della colonna unica (x > 800).
        assertFalse(PageLayout.isInsidePage(PageLayoutMode.VERTICAL, setup, 900f, 100f, 1, 2))
        // Oltre l'ultima pagina.
        assertFalse(PageLayout.isInsidePage(PageLayoutMode.VERTICAL, setup, 100f, 5000f, 1, 2))
        // GRID: dentro il foglio col1; nel gap tra col0 e col1; oltre le colonne.
        assertTrue(PageLayout.isInsidePage(PageLayoutMode.GRID, setup, 900f, 100f, 3, 4))
        assertFalse(PageLayout.isInsidePage(PageLayoutMode.GRID, setup, 820f, 100f, 3, 4))
        assertFalse(PageLayout.isInsidePage(PageLayoutMode.GRID, setup, 2600f, 100f, 3, 4))
    }

    @Test
    fun relocateObjectsForLayoutMovesPage2ContentFromVerticalToGridAndBack() {
        // Oggetto su Pagina 1 (secondo foglio): in VERTICAL è a x=100, y=1250 (1170 + 80).
        val o = objAt(100f, 1250f)
        val inGrid = PageLayout.relocateObjectsForLayout(
            listOf(o),
            PageLayoutMode.VERTICAL, 1,
            PageLayoutMode.GRID, 2,
            setup,
        ).single()
        // In GRID(2), Pagina 1 è in col=1, row=0 -> minX=840, minY=0 -> x=940, y=80.
        assertEquals(940f, inGrid.transform.tx, 0.01f)
        assertEquals(80f, inGrid.transform.ty, 0.01f)

        // Tornando a VERTICAL, l'oggetto torna esattamente a x=100, y=1250.
        val backToVertical = PageLayout.relocateObjectsForLayout(
            listOf(inGrid),
            PageLayoutMode.GRID, 2,
            PageLayoutMode.VERTICAL, 1,
            setup,
        ).single()
        assertEquals(100f, backToVertical.transform.tx, 0.01f)
        assertEquals(1250f, backToVertical.transform.ty, 0.01f)
    }
}