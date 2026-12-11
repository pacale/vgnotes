package com.notebelle.engine.document

import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.core.model.Template
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TemplateAndAssetTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun everyTemplateIsGenerable() {
        Template.entries.forEach { template ->
            val objects = TemplateGenerator.objectsFor(template)
            val background = TemplateGenerator.backgroundFor(template)
            assertTrue(
                "template $template senza contenuto",
                objects.isNotEmpty() || background != null || template == Template.BLANK,
            )
            objects.forEach { assertNotNull(it.id) }
        }
    }

    @Test
    fun cornellHasCueAndSummaryDividers() {
        val objects = TemplateGenerator.objectsFor(Template.CORNELL)
        val lines = objects.filter { it.payload is ObjectPayload.ShapePayload }
        val texts = objects.filter { it.payload is ObjectPayload.TextPayload }
        assertEquals(2, lines.size)
        assertEquals(4, texts.size)
    }

    @Test
    fun templateGeneratorUsesLightColorsOnDarkPaper() {
        val darkObjs = TemplateGenerator.objectsFor(Template.CORNELL, darkPaper = true)
        val text = darkObjs.first { it.payload is ObjectPayload.TextPayload }.payload as ObjectPayload.TextPayload
        val line = darkObjs.first { it.payload is ObjectPayload.ShapePayload }.payload as ObjectPayload.ShapePayload
        assertTrue("testo scuro su carta scura", ((text.colorArgb shr 16) and 0xFF) > 200)
        assertTrue("linea scura su carta scura", ((line.strokeColorArgb shr 16) and 0xFF) > 180)
    }

    @Test
    fun mindmapHasCenterAndFourBranches() {
        val objects = TemplateGenerator.objectsFor(Template.MINDMAP)
        val ellipses = objects.count {
            (it.payload as? ObjectPayload.ShapePayload)?.kind == com.notebelle.core.model.ShapeKind.ELLIPSE
        }
        assertEquals(5, ellipses)
    }

    @Test
    fun tableTemplateHasHeaderCells() {
        val objects = TemplateGenerator.objectsFor(Template.TABLE)
        val table = objects.single().payload as ObjectPayload.TablePayload
        assertEquals(5, table.rows)
        assertEquals(4, table.cols)
        assertEquals("Colonna 1", table.cells[0])
    }

    @Test
    fun backgroundPatternsHavePositiveSpacing() {
        listOf(Template.RULED, Template.GRID, Template.DOTS, Template.WIDE_SHEET).forEach {
            val pattern = TemplateGenerator.backgroundFor(it)!!
            assertTrue(pattern.spacing > 0f)
        }
        assertNull(TemplateGenerator.backgroundFor(Template.BLANK))
        assertNull(TemplateGenerator.backgroundFor(Template.CORNELL))
    }

    @Test
    fun templateSurvivesSceneRoundTrip() {
        Template.entries.forEach { template ->
            val scene = Scene("doc", template = template)
            assertEquals(template, SceneCodec.decode(SceneCodec.encode(scene)).template)
        }
    }

    @Test
    fun templateApplyIsUndoableReplace() {
        val store = DocumentStore(tmp.root)
        val session = store.open("doc")
        val generated = TemplateGenerator.objectsFor(Template.CORNELL)
        session.replaceScene(
            session.scene.value.canvasType,
            session.scene.value.pageSetup,
            generated,
            newTemplate = Template.CORNELL,
        )
        assertEquals(Template.CORNELL, session.scene.value.template)
        assertEquals(generated.size, session.scene.value.objects.size)
        session.undo()
        assertEquals(Template.BLANK, session.scene.value.template)
        assertTrue(session.scene.value.objects.isEmpty())
        session.close()
    }

    @Test
    fun assetSaveReadDeleteRoundTrip() {
        val assets = AssetStore(tmp.root)
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        val assetId = assets.save("doc", bytes, "PNG")
        assertTrue(assetId.endsWith(".png"))
        assertEquals(bytes.toList(), assets.read("doc", assetId)!!.toList())
        assertTrue(assets.delete("doc", assetId))
        assertNull(assets.read("doc", assetId))
    }

    @Test
    fun assetDeleteAllRemovesDirectory() {
        val assets = AssetStore(tmp.root)
        assets.save("doc", byteArrayOf(1), "jpg")
        assets.save("doc", byteArrayOf(2), "jpg")
        assets.deleteAll("doc")
        assertFalse(java.io.File(tmp.root, "documents/doc/assets").exists())
    }

    @Test(expected = IllegalArgumentException::class)
    fun assetIdCannotEscapeDirectory() {
        AssetStore(tmp.root).file("doc", "../secret")
    }

    @Test
    fun unknownExtensionFallsBackToBin() {
        val assets = AssetStore(tmp.root)
        val assetId = assets.save("doc", byteArrayOf(0), "")
        assertTrue(assetId.endsWith(".bin"))
    }
}