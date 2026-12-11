package com.notebelle.app

import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.data.LinkRepository
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.SearchRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.designsystem.theme.NoteBelleTheme
import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.Template
import com.notebelle.engine.document.DocumentStore
import com.notebelle.engine.ink.InkStrokeBridge
import com.notebelle.feature.editor.EditorRoute
import com.notebelle.feature.editor.EditorViewModel
import com.notebelle.feature.editor.EraserMode
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class M3ObjectFlowTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: NoteBelleDatabase
    private lateinit var orgRepo: OrganizationRepository
    private lateinit var searchRepo: SearchRepository
    private lateinit var linkRepo: LinkRepository
    private lateinit var store: DocumentStore
    private lateinit var vm: EditorViewModel
    private lateinit var docId: String

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK).build()
        orgRepo = OrganizationRepository(
            db.organizationDao(), db.tagDao(), db.favoriteDao(), db.searchDao(), db.versionDao(), db.linkDao(),
        )
        searchRepo = SearchRepository(db.searchDao())
        linkRepo = LinkRepository(db.linkDao())
        store = DocumentStore(context.filesDir.resolve("m3-test-${System.nanoTime()}"))
        vm = EditorViewModel(store, orgRepo, VersionRepository(db.versionDao(), context), linkRepo, com.notebelle.core.data.AppPreferences(context), context)
        docId = runBlocking {
            val notebook = orgRepo.createNotebook("M3")
            val section = orgRepo.createSection(notebook.id, "Oggetti")
            orgRepo.createDocument(section.id, "Test M3", CanvasType.INFINITE).id
        }
    }

    private fun openDoc(id: String = docId) {
        vm.open(id)
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        // DataStore è async e singleton di processo: attendi il valore PERSISTITO,
        // altrimenti le emissioni arretrate delle classi precedenti inquinano il delay.
        vm.setHoldDelayMs(300)
        val prefs = com.notebelle.core.data.AppPreferences(
            InstrumentationRegistry.getInstrumentation().targetContext,
        )
        runBlocking { prefs.holdDelayMs.first { it == 300 } }
        rule.waitUntil(8_000) { vm.uiState.value.holdDelayMs == 300 }
        rule.waitForIdle()
    }

    private fun addRect(x: Float, y: Float, w: Float = 100f, h: Float = 60f) {
        vm.addShape(ShapeKind.RECT, x, y, x + w, y + h)
        rule.waitUntil(8_000) { vm.allObjects().any { it.payload is ObjectPayload.ShapePayload } }
    }

    @Test
    fun textObjectIsIndexedForSearch() {
        openDoc()
        vm.addTextAt(10f, 10f, "mitocondrio centrale della cellula")
        rule.waitUntil(8_000) {
            runBlocking { searchRepo.search("mitocondrio").any { it.targetId == docId } }
        }
    }

    @Test
    fun transformGestureIsSingleUndoableEntry() {
        openDoc()
        addRect(0f, 0f)
        val obj = vm.allObjects().first { it.payload is ObjectPayload.ShapePayload }
        vm.select(obj.id)
        vm.beginTransform()
        vm.previewMove(100f, 50f)
        vm.previewMove(150f, 80f)
        vm.commitTransform()
        rule.waitUntil(8_000) {
            vm.allObjects().first { it.id == obj.id }.transform.tx == 150f
        }
        vm.undo()
        rule.waitUntil(8_000) {
            vm.allObjects().first { it.id == obj.id }.transform == AffineTransform.IDENTITY
        }
        vm.redo()
        rule.waitUntil(8_000) {
            vm.allObjects().first { it.id == obj.id }.transform.tx == 150f
        }
    }

    @Test
    fun duplicateGroupLockHideViaLasso() {
        openDoc()
        addRect(0f, 0f)
        addRect(200f, 0f)
        rule.waitUntil(8_000) { vm.allObjects().count { it.payload is ObjectPayload.ShapePayload } == 2 }
        vm.selectByLasso(listOf(Pair(-10f, -10f), Pair(310f, -10f), Pair(310f, 70f), Pair(-10f, 70f)))
        assertEquals(2, vm.uiState.value.selection.size)

        vm.groupSelection()
        rule.waitUntil(8_000) {
            val shapes = vm.allObjects().filter { it.payload is ObjectPayload.ShapePayload }
            shapes.size == 2 && shapes[0].groupId != null && shapes[0].groupId == shapes[1].groupId
        }

        vm.duplicateSelection()
        rule.waitUntil(8_000) { vm.allObjects().count { it.payload is ObjectPayload.ShapePayload } == 4 }

        vm.deleteSelection()
        rule.waitUntil(8_000) { vm.allObjects().count { it.payload is ObjectPayload.ShapePayload } == 2 }

        val remaining = vm.allObjects().filter { it.payload is ObjectPayload.ShapePayload }
        vm.select(remaining[0].id)
        vm.setSelectionLocked(true)
        rule.waitUntil(8_000) { vm.allObjects().first { it.id == remaining[0].id }.locked }
    }

    @Test
    fun templateAppliedOnFirstOpen() {
        val templated = runBlocking {
            val notebook = orgRepo.notebooks.first().first()
            val section = orgRepo.sections(notebook.id).first().first()
            orgRepo.createDocument(section.id, "Cornell", CanvasType.INFINITE, Template.CORNELL).id
        }
        vm.open(templated)
        // Gli elementi (Cornell) sono oggetti inseriti, non uno sfondo: lo
        // sfondo della scena resta BLANK, ma gli oggetti del preset ci sono.
        rule.waitUntil(8_000) {
            vm.uiState.value.sessionReady && vm.allObjects().isNotEmpty()
        }
        assertTrue(vm.allObjects().any { it.payload is ObjectPayload.TextPayload })
    }

    @Test
    fun rulerStraightensStroke() {
        openDoc()
        vm.toggleShapeRecognition() // disattiva il riconoscimento per isolare il righello
        vm.toggleRuler()
        val wobbly = InkStrokeBridge.toInkStroke(
            StrokeData(
                "r", BrushSpec(BrushType.PEN, 0xFF000000.toInt(), 3f),
                (0..20).map { StrokePoint(it * 10f, 100f + (it % 3) * 8f, it * 8L, 0.5f) },
                InkToolType.STYLUS,
            ),
        )
        vm.onStrokesFinished(listOf(wobbly))
        rule.waitUntil(8_000) { vm.allObjects().isNotEmpty() }
        val stroke = (vm.allObjects().first().payload as ObjectPayload.StrokePayload).stroke
        val first = stroke.points.first()
        val last = stroke.points.last()
        val len = kotlin.math.hypot(last.x - first.x, last.y - first.y)
        val maxDev = stroke.points.maxOf { p ->
            kotlin.math.abs((p.x - first.x) * (last.y - first.y) - (p.y - first.y) * (last.x - first.x)) / len
        }
        assertTrue("tratto non dritto: deviazione=$maxDev", maxDev < 1f)
    }

    // Il riconoscimento hold-to-shape con gesto reale (cerchio con bbox reale,
    // linea senza doppio tratto) è coperto da InkBehaviorTest, che pilota il clock
    // virtuale di Compose in configurazione focus mode: qui il monitor di quiete
    // non è pilotabile in modo affidabile (tempo reale vs clock di test).

    @Test
    fun fragmentEraserCutsRecognizedShapePartially() {
        openDoc()
        vm.setEraserMode(EraserMode.FRAGMENT)
        vm.addShape(ShapeKind.RECT, 100f, 100f, 300f, 260f)
        rule.waitUntil(8_000) { vm.allObjects().any { it.payload is ObjectPayload.ShapePayload } }
        // Gomma sul bordo sinistro a metà altezza: deve tagliare solo quel pezzo.
        vm.onErasePoint(100f, 180f)
        vm.onEraseEnd()
        rule.waitForIdle()
        val objs = vm.allObjects()
        assertTrue("forma eliminata interamente invece che a frammenti", objs.isNotEmpty())
        assertTrue("attesi frammenti di tratto dal perimetro", objs.any { it.payload is ObjectPayload.StrokePayload })
        // Nessuna doppia trasformazione: i frammenti hanno transform IDENTITY e
        // restano ancorati a x∈[100,300], non traslati a [200,400].
        val strokeFrags = objs.filter { it.payload is ObjectPayload.StrokePayload }
        assertTrue(strokeFrags.all { it.transform == AffineTransform.IDENTITY })
        val minX = strokeFrags.flatMap { (it.payload as ObjectPayload.StrokePayload).stroke.points }.minOf { it.x }
        assertEquals(100f, minX, 2f)
        // I 4 lati del rettangolo sono tratti rettilinei indipendenti (3 lati interi
        // + 2 spezzoni del lato sinistro tagliato = 5 tratti dritti): nessun frammento
        // contiene curve/pieghe d'angolo che arrotonderebbero gli spigoli.
        assertEquals(5, strokeFrags.size)
        for (fragObj in strokeFrags) {
            val pts = (fragObj.payload as ObjectPayload.StrokePayload).stroke.points
            val a = pts.first()
            val b = pts.last()
            val len = kotlin.math.hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-3f)
            val maxDev = pts.maxOf { p ->
                kotlin.math.abs((p.x - a.x) * (b.y - a.y) - (p.y - a.y) * (b.x - a.x)) / len
            }
            assertTrue("frammento non rettilineo (angolo arrotondato): maxDev=$maxDev", maxDev < 0.05f)
        }
    }

    @Test
    fun fragmentEraserOnArrowPreservesArrowheadWings() {
        openDoc()
        vm.setEraserMode(EraserMode.FRAGMENT)
        vm.addShape(ShapeKind.ARROW, 100f, 400f, 340f, 400f)
        rule.waitUntil(8_000) { vm.allObjects().any { it.payload is ObjectPayload.ShapePayload } }
        // Taglia l'asta a metà (x=200, y=400): devono sopravvivere coda, tratto
        // verso la punta e le due alette della punta.
        vm.onErasePoint(200f, 400f)
        vm.onEraseEnd()
        rule.waitForIdle()
        val frags = vm.allObjects().filter { it.payload is ObjectPayload.StrokePayload }
        assertTrue("attesi almeno 4 frammenti (coda + punta + 2 alette): ${frags.size}", frags.size >= 4)
    }

    @Test
    fun eraserInsideHollowShapeSkipsInteriorWhileSelectionHitsInterior() {
        openDoc()
        vm.addShape(ShapeKind.RECT, 100f, 100f, 400f, 400f)
        rule.waitUntil(8_000) { vm.allObjects().size == 1 }
        val rectId = vm.allObjects().first().id
        // La selezione colpisce anche l'interno della forma.
        assertEquals(rectId, vm.hitTestObject(250f, 250f))
        // La gomma passata al centro vuoto NON deve cancellare la cornice.
        vm.setEraserMode(EraserMode.STROKE)
        vm.onErasePoint(250f, 250f)
        vm.onEraseEnd()
        rule.waitForIdle()
        assertEquals(1, vm.allObjects().size)
        // Passando sul bordo sinistro (x=100, y=250) la cornice viene cancellata.
        vm.onErasePoint(100f, 250f)
        vm.onEraseEnd()
        rule.waitForIdle()
        assertTrue(vm.allObjects().isEmpty())
    }

    @Test
    fun duplicateConnectorRemapsEndpointsAndBringToFrontPreservesRelativeZ() {
        openDoc()
        vm.addShape(ShapeKind.RECT, 50f, 50f, 150f, 120f)
        vm.addShape(ShapeKind.RECT, 250f, 50f, 350f, 120f)
        vm.addShape(ShapeKind.RECT, 450f, 50f, 550f, 120f)
        rule.waitUntil(8_000) { vm.allObjects().size == 3 }
        val shapes = vm.allObjects().sortedBy { it.z }
        val a = shapes[0]
        val b = shapes[1]
        val top = shapes[2]
        vm.addConnector(a.id, b.id)
        rule.waitUntil(8_000) { vm.allObjects().any { it.payload is ObjectPayload.ConnectorPayload } }
        val conn = vm.allObjects().first { it.payload is ObjectPayload.ConnectorPayload }

        // Duplica a, b e il loro connettore: il connettore clonato deve puntare ai nuovi cloni.
        vm.selectByLasso(listOf(Pair(0f, 0f), Pair(400f, 0f), Pair(400f, 200f), Pair(0f, 200f)))
        assertTrue(setOf(a.id, b.id, conn.id).all { it in vm.uiState.value.selection })
        vm.duplicateSelection()
        rule.waitUntil(8_000) { vm.allObjects().count { it.payload is ObjectPayload.ConnectorPayload } == 2 }
        val clonedConn = vm.allObjects().first { it.id != conn.id && it.payload is ObjectPayload.ConnectorPayload }
        val cp = clonedConn.payload as ObjectPayload.ConnectorPayload
        assertTrue("fromId non rimappato al clone", cp.fromId != a.id && cp.fromId in vm.uiState.value.selection)
        assertTrue("toId non rimappato al clone", cp.toId != b.id && cp.toId in vm.uiState.value.selection)

        // Seleziona a e b (z(a) < z(b)) e portali in primo piano: devono superare top ma mantenere z(a) < z(b).
        vm.selectByLasso(listOf(Pair(40f, 40f), Pair(360f, 40f), Pair(360f, 130f), Pair(40f, 130f)))
        vm.bringSelectionToFront()
        rule.waitForIdle()
        val byId = vm.allObjects().associateBy { it.id }
        assertTrue(byId.getValue(a.id).z > byId.getValue(top.id).z)
        assertTrue(byId.getValue(a.id).z < byId.getValue(b.id).z)
    }

    @Test
    fun deleteLayerIsSingleUndoAndLockedLayerSwitchesActiveLayer() {
        openDoc()
        val l1 = vm.uiState.value.layers.first().id
        vm.createLayer("Livello 2")
        rule.waitUntil(8_000) { vm.uiState.value.layers.size == 2 }
        val l2 = vm.uiState.value.activeLayerId!!
        assertTrue(l2 != l1)
        vm.addShape(ShapeKind.RECT, 100f, 100f, 220f, 200f)
        rule.waitUntil(8_000) { vm.allObjects().isNotEmpty() }
        val objId = vm.allObjects().first().id
        assertEquals(l2, vm.allObjects().first().layerId)

        // Elimina l2: l'oggetto passa a l1, e un SINGOLO Undo ripristina sia l2 sia layerId=l2.
        vm.deleteLayer(l2)
        rule.waitUntil(8_000) { vm.uiState.value.layers.size == 1 }
        assertEquals(l1, vm.allObjects().first { it.id == objId }.layerId)
        vm.undo()
        rule.waitUntil(8_000) { vm.uiState.value.layers.size == 2 }
        assertEquals(l2, vm.allObjects().first { it.id == objId }.layerId)

        // Blocca l2 mentre è attivo: l'oggetto non è più selezionabile e il livello attivo passa a l1.
        vm.setActiveLayer(l2)
        vm.select(objId)
        assertTrue(objId in vm.uiState.value.selection)
        vm.setLayerLocked(l2, true)
        rule.waitForIdle()
        assertTrue(vm.uiState.value.selection.isEmpty())
        assertEquals(l1, vm.uiState.value.activeLayerId)
        assertEquals(null, vm.hitTestObject(160f, 150f))
    }

    @Test
    fun rulerSnapsStrokeToNearestRulerEdge() {
        openDoc()
        vm.onViewportChanged(1200, 800, 2f)
        vm.toggleRuler()
        rule.waitForIdle()
        assertTrue(vm.uiState.value.rulerEnabled)
        // Righello centrato nel viewport (x=300, y=200 mondo a zoom=1, density=2).
        val ay = vm.uiState.value.rulerAnchorY
        assertEquals(200f, ay, 1f)
        // Tratto iniziato vicino al bordo inferiore del righello: si aggancia a ay + RULER_HALF_WIDTH_DP.
        vm.addRulerStroke(100f, ay + 35f, 450f, ay + 50f)
        rule.waitUntil(8_000) { vm.allObjects().isNotEmpty() }
        val stroke = (vm.allObjects().first().payload as ObjectPayload.StrokePayload).stroke
        val expectedY = ay + EditorViewModel.RULER_HALF_WIDTH_DP
        assertTrue(stroke.points.all { kotlin.math.abs(it.y - expectedY) < 0.5f })
    }

    @Test
    fun linkCreatesBacklinkAndNavigatesToPoint() {
        openDoc()
        val target = runBlocking {
            val notebook = orgRepo.notebooks.first().first()
            val section = orgRepo.sections(notebook.id).first().first()
            orgRepo.createDocument(section.id, "Destinazione", CanvasType.INFINITE).id
        }
        vm.createLinkFromObject(null, target, label = "Destinazione")
        rule.waitUntil(8_000) { runBlocking { linkRepo.linksFrom(docId).first() }.isNotEmpty() }
        val backlinks = runBlocking { linkRepo.backlinks(target).first() }
        assertEquals(1, backlinks.size)
        assertEquals(docId, backlinks[0].sourceDocId)

        // Link con punto esatto: la navigazione centra la vista sul punto.
        val pointLink = runBlocking {
            linkRepo.createLink(docId, target, targetX = 400f, targetY = 300f)
        }
        val vmTarget = EditorViewModel(store, orgRepo, VersionRepository(db.versionDao(), InstrumentationRegistry.getInstrumentation().targetContext), linkRepo, com.notebelle.core.data.AppPreferences(InstrumentationRegistry.getInstrumentation().targetContext), InstrumentationRegistry.getInstrumentation().targetContext)
        vmTarget.onViewportChanged(1000, 800, 2f)
        vmTarget.open(target)
        rule.waitUntil(8_000) { vmTarget.uiState.value.sessionReady }
        vmTarget.requestInitialJump(pointLink.targetObjectId, pointLink.targetX, pointLink.targetY)
        rule.waitUntil(8_000) {
            val s = vmTarget.uiState.value
            kotlin.math.abs(s.panX - (500f - 400f * 2f)) < 1f &&
                kotlin.math.abs(s.panY - (400f - 300f * 2f)) < 1f
        }
        vmTarget.onExit()
    }

    @Test
    fun intraDocumentLinkAndToolbarCustomizationWork() {
        rule.setContent {
            NoteBelleTheme {
                EditorRoute(documentId = docId, onBack = {}, viewModel = vm)
            }
        }
        rule.waitUntil(8_000) { vm.uiState.value.sessionReady }
        vm.addTextAt(100f, 100f, "Indice")
        vm.addTextAt(900f, 700f, "Capitolo 2")
        rule.waitUntil(8_000) { vm.allObjects().size == 2 }
        val objs = vm.allObjects().sortedBy { it.z }
        val indexObj = objs[0]
        val chapterObj = objs[1]

        // Link intra-documento dall'oggetto "Indice" all'oggetto "Capitolo 2" nella stessa nota.
        vm.createLinkFromObject(
            sourceObjectId = indexObj.id,
            targetDocId = docId,
            targetObjectId = chapterObj.id,
            label = "Capitolo 2",
        )
        rule.waitUntil(8_000) { indexObj.id in vm.uiState.value.linkedObjectIds }
        vm.select(indexObj.id)
        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("Apri link").fetchSemanticsNodes().isNotEmpty()
        }
        val panBefore = vm.uiState.value.panX to vm.uiState.value.panY
        rule.onNodeWithText("Apri link").performClick()
        rule.waitUntil(8_000) {
            val s = vm.uiState.value
            (s.panX to s.panY) != panBefore
        }

        // Personalizzazione toolbar: nascondi Immagine e riordina Gomma prima di Penna.
        vm.setToolbarItemVisible(com.notebelle.core.model.ToolbarAction.IMAGE, false)
        vm.moveToolbarItem(com.notebelle.core.model.ToolbarAction.ERASER, -3)
        rule.waitForIdle()
        assertEquals(
            com.notebelle.core.model.ToolbarAction.ERASER,
            vm.uiState.value.toolbarItems.first().action,
        )
        assertTrue(
            rule.onAllNodesWithContentDescription("Immagine").fetchSemanticsNodes().isEmpty(),
        )
        vm.resetToolbarItems()
        rule.waitUntil(8_000) {
            rule.onAllNodesWithContentDescription("Immagine").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun stress10000ObjectsPanAndHitTest() {
        val session = store.open("m3-stress")
        val objects = (0 until 10_000).map { i ->
            val x = (i % 100) * 120f
            val y = (i / 100) * 90f
            SceneObject(
                id = "o$i",
                payload = if (i % 3 == 0) {
                    ObjectPayload.TextPayload("nota $i", 16f, 0xFF222222.toInt(), 80f, 20f)
                } else {
                    ObjectPayload.ShapePayload(ShapeKind.RECT, 80f, 50f, 0xFF1B5FAA.toInt(), 2f)
                },
                transform = AffineTransform.translation(x, y),
                z = i,
            )
        }
        session.add(objects)
        session.close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val stressVm = EditorViewModel(store, orgRepo, VersionRepository(db.versionDao(), context), linkRepo, com.notebelle.core.data.AppPreferences(context), context)
        val start = SystemClock.elapsedRealtime()
        rule.setContent {
            NoteBelleTheme {
                EditorRoute(documentId = "m3-stress", onBack = {}, viewModel = stressVm)
            }
        }
        rule.waitUntil(20_000) {
            rule.onAllNodesWithText("10000 tratti", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        val openMs = SystemClock.elapsedRealtime() - start
        Log.i("M3-STRESS", "Apertura 10000 oggetti: $openMs ms")
        println("M3-STRESS: open 10000 objects = $openMs ms")
        assertTrue("apertura troppo lenta: $openMs ms", openMs < 8_000)

        // Pan ripetuto: la vista deve restare reattiva e coerente.
        val panStart = SystemClock.elapsedRealtime()
        repeat(60) {
            stressVm.onGesture(500f, 400f, -30f, -10f, 1f)
        }
        val panMs = SystemClock.elapsedRealtime() - panStart
        Log.i("M3-STRESS", "60 pan step: $panMs ms")
        assertTrue("pan troppo lento: $panMs ms", panMs < 3_000)

        // Hit-testing: un punto dentro un oggetto noto deve restituire quell'oggetto
        // (o uno con z superiore che lo copre).
        stressVm.onViewportChanged(1000, 800, 2f)
        val target = objects[5000]
        val b = target.transformedBounds()
        val hit = stressVm.hitTestObject((b.minX + b.maxX) / 2f, (b.minY + b.maxY) / 2f)
        assertNotNull("hit-testing non trova l'oggetto", hit)
        stressVm.onExit()
    }
}