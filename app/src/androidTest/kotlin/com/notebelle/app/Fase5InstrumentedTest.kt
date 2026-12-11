package com.notebelle.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.notebelle.core.data.AppPreferences
import com.notebelle.core.data.BookmarkRepository
import com.notebelle.core.data.LinkRepository
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.VersionRepository
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.designsystem.theme.NoteBelleTheme
import com.notebelle.core.designsystem.theme.ThemeMode
import com.notebelle.core.model.AudioQuality
import com.notebelle.core.model.AudioTrackMeta
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.CanvasType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.core.model.StylusButtonAction
import com.notebelle.engine.document.DocumentStore
import com.notebelle.export.NbDocExporter
import com.notebelle.feature.editor.EditorTool
import com.notebelle.feature.editor.EditorViewModel
import com.notebelle.feature.settings.SavedAudioRecordingItem
import com.notebelle.feature.settings.SettingsScreen
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Fase5InstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var tempDir: File
    private lateinit var db: NoteBelleDatabase
    private lateinit var store: DocumentStore
    private lateinit var orgRepo: OrganizationRepository
    private lateinit var versionRepo: VersionRepository
    private lateinit var linkRepo: LinkRepository
    private lateinit var bookmarkRepo: BookmarkRepository
    private lateinit var prefs: AppPreferences

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        tempDir = File(ctx.cacheDir, "fase5_test_${System.currentTimeMillis()}").apply { mkdirs() }
        db = Room.inMemoryDatabaseBuilder(ctx, NoteBelleDatabase::class.java)
            .allowMainThreadQueries()
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK)
            .build()
        store = DocumentStore(tempDir)
        orgRepo = OrganizationRepository(
            db.organizationDao(),
            db.tagDao(),
            db.favoriteDao(),
            db.searchDao(),
            db.versionDao(),
            db.linkDao(),
        )
        versionRepo = VersionRepository(db.versionDao(), ctx)
        linkRepo = LinkRepository(db.linkDao())
        bookmarkRepo = BookmarkRepository(db.bookmarkDao())
        prefs = AppPreferences(ctx)
    }

    @After
    fun tearDown() {
        db.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun settingsSixCategoriesAndConditionalArcMenu() {
        var selectedPrimary = androidx.compose.runtime.mutableStateOf(StylusButtonAction.ERASER_HOLD.storedValue)
        var selectedQuality = androidx.compose.runtime.mutableStateOf(AudioQuality.STANDARD_96)

        composeRule.setContent {
            NoteBelleTheme(darkTheme = false) {
                SettingsScreen(
                    themeMode = ThemeMode.LIGHT,
                    onThemeModeChange = {},
                    onBack = {},
                    stylusPrimaryAction = selectedPrimary.value,
                    onStylusPrimaryActionChange = { selectedPrimary.value = it },
                    audioQuality = selectedQuality.value,
                    onAudioQualityChange = { selectedQuality.value = it },
                    audioStorageBytes = 4_200_000L,
                    audioTrackCount = 2,
                    savedAudioRecordings = listOf(
                        SavedAudioRecordingItem(
                            documentId = "doc-1",
                            documentTitle = "Analisi 1",
                            trackId = "t-1",
                            trackTitle = "Lezione Analisi 1",
                            filePath = "/tmp/nonexistent.m4a",
                            durationMs = 125_000L,
                            sizeBytes = 2_100_000L,
                            createdAtMs = 1_730_000_000_000L,
                            markerCount = 2,
                        ),
                        SavedAudioRecordingItem(
                            documentId = "doc-2",
                            documentTitle = "Fisica 2",
                            trackId = "t-2",
                            trackTitle = "Lezione Fisica 2",
                            filePath = "/tmp/nonexistent2.m4a",
                            durationMs = 90_000L,
                            sizeBytes = 2_100_000L,
                            createdAtMs = 1_729_000_000_000L,
                        ),
                    ),
                )
            }
        }

        // Verifica presenza di tutte e 6 le categorie
        composeRule.onNodeWithTag("settings-cat-appearance").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-cat-stylus").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-cat-editor").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-cat-audio").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-cat-transfer").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-cat-about").assertIsDisplayed()

        // Categoria Scrittura & Stilo: Arc Menu NON deve comparire se non selezionato,
        // e DEVE comparire subito appena si seleziona Arc Menu su un tasto stilo.
        composeRule.onNodeWithTag("settings-cat-stylus").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("arc-config-PEN").assertDoesNotExist()
        composeRule.onNodeWithTag("stylus-primary-ARC_MENU").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("arc-config-PEN").assertExists()

        // Categoria Audio: verifica opzioni 64 / 96 / 128 kbps, 4 controlli pulizia audio, stima compatta ed elenco salvate
        composeRule.onNodeWithTag("settings-cat-audio").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio-quality-VOICE_64").assertIsDisplayed()
        composeRule.onNodeWithTag("audio-quality-STANDARD_96").assertIsDisplayed()
        composeRule.onNodeWithTag("audio-quality-HIGH_128").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-audio-voice-cleanup").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings-audio-tap-filter").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings-audio-noise-gate").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings-audio-voice-boost").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings-audio-stroke-highlight").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings-whisper-model-fastconformer_eu").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings-whisper-model-parakeet_ultra").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings-whisper-model-whisper_small").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings-audio-auto-transcribe").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("audio-estimate-switch").assertDoesNotExist()
        composeRule.onNodeWithText("2 tracce audio locali").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings-saved-audio-multiselect").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("saved-audio-item-t-1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("saved-audio-share-t-1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Lezione Analisi 1").performScrollTo().assertIsDisplayed()

        // Categoria Info app
        composeRule.onNodeWithTag("settings-cat-about").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("100% locale e offline · nessuna telemetria").assertIsDisplayed()
    }

    @Test
    fun splitViewTwoVmsShareSameNoteLiveAndSyncToolStyle() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val nb = orgRepo.createNotebook("SplitNB")
        val sec = orgRepo.createSection(nb.id, "Sec")
        val doc = orgRepo.createDocument(sec.id, "Dispensa Analisi", CanvasType.PAGED)

        val vm1 = EditorViewModel(store, orgRepo, versionRepo, linkRepo, prefs, ctx, bookmarkRepo)
        val vm2 = EditorViewModel(store, orgRepo, versionRepo, linkRepo, prefs, ctx, bookmarkRepo)
        try {
            vm1.open(doc.id)
            vm2.open(doc.id)
            repeat(80) {
                if (vm1.uiState.value.sessionReady && vm2.uiState.value.sessionReady) return@repeat
                delay(25)
            }
            assertTrue(vm1.uiState.value.sessionReady)
            assertTrue(vm2.uiState.value.sessionReady)

            // Aggiunge un testo in vm1 -> deve apparire live anche in vm2 (sessione condivisa)
            vm1.addTextAt(120f, 160f, "Appunto condiviso")
            repeat(60) {
                if (vm2.allObjects().isNotEmpty()) return@repeat
                delay(25)
            }
            assertTrue("Le modifiche su una vista devono sincronizzarsi live sull'altra", vm2.allObjects().isNotEmpty())

            // Sincronizzazione stile toolbar tra pannelli
            vm1.setTool(EditorTool.Ink(BrushType.PENCIL))
            vm1.setColor(0xFFD32F2F.toInt())
            vm2.syncToolStyleFrom(vm1.uiState.value)
            assertEquals(EditorTool.Ink(BrushType.PENCIL), vm2.uiState.value.tool)
            assertEquals(0xFFD32F2F.toInt(), vm2.uiState.value.colorArgb)
        } finally {
            vm1.onExit()
            vm2.onExit()
            delay(150)
        }
    }

    @Test
    fun audioSyncTracksAndVgDocRoundTripWithAudioAndTimestamps() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val nb = orgRepo.createNotebook("AudioNB")
        val sec = orgRepo.createSection(nb.id, "Sec")
        val srcDoc = orgRepo.createDocument(sec.id, "Lezione Fisica", CanvasType.PAGED)

        val audioDir = store.audio.audioDir(srcDoc.id).apply { mkdirs() }
        val fakeAudioBytes = byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70)
        File(audioDir, "rec1.m4a").writeBytes(fakeAudioBytes)
        store.audio.upsertTrack(
            AudioTrackMeta(
                id = "rec1",
                documentId = srcDoc.id,
                title = "Lezione 1",
                fileName = "rec1.m4a",
                durationMs = 45_000L,
                createdAtMs = 123456L,
            ),
        )
        store.audio.addMarker(srcDoc.id, "rec1", 12_500L, "Domanda esame")

        val session = store.openShared(srcDoc.id, CanvasType.PAGED)
        val linkedStroke = StrokeData(
            id = "s-audio-1",
            brush = BrushSpec(BrushType.PEN, 0xFF1B5FAA.toInt(), 4f, 1f),
            points = listOf(StrokePoint(50f, 50f, 0L, 0.5f), StrokePoint(140f, 80f, 20L, 0.5f)),
            audioRecordingId = "rec1",
            audioOffsetMs = 12_500L,
        )
        session.add(listOf(SceneObject(id = "s-audio-1", payload = ObjectPayload.StrokePayload(linkedStroke), z = 1)))

        // Export .vgdoc con audio + import su un nuovo documento
        val out = ByteArrayOutputStream()
        NbDocExporter.exportNbDoc(
            scene = session.scene.value,
            title = "Lezione Fisica",
            assets = store.assets,
            output = out,
            audioDir = store.audio.audioDir(srcDoc.id),
        )
        store.releaseShared(session)

        val dstDoc = orgRepo.createDocument(sec.id, "Importata", CanvasType.PAGED)
        val imported = NbDocExporter.importNbDoc(
            input = ByteArrayInputStream(out.toByteArray()),
            targetDocumentId = dstDoc.id,
            assets = store.assets,
            targetAudioDir = store.audio.audioDir(dstDoc.id),
        )
        assertEquals(1, imported.importedAudioFiles)
        store.audio.rewriteManifestDocumentId(dstDoc.id)
        store.saveInitialScene(imported.scene)

        val restoredTracks = store.audio.listTracks(dstDoc.id)
        assertEquals(1, restoredTracks.size)
        assertEquals("Lezione 1", restoredTracks.first().title)
        assertEquals(1, restoredTracks.first().markers.size)
        assertEquals("Domanda esame", restoredTracks.first().markers.first().label)

        val restoredStroke = (imported.scene.objects.first().payload as ObjectPayload.StrokePayload).stroke
        assertEquals("rec1", restoredStroke.audioRecordingId)
        assertEquals(12_500L, restoredStroke.audioOffsetMs)

        // Verifica selezione tratto collegato -> selectionAudioTarget
        val vm = EditorViewModel(store, orgRepo, versionRepo, linkRepo, prefs, ctx, bookmarkRepo)
        try {
            vm.open(dstDoc.id)
            repeat(80) {
                if (vm.uiState.value.sessionReady && vm.audioTracks.value.isNotEmpty()) return@repeat
                delay(25)
            }
            vm.select("s-audio-1")
            val target = vm.selectionAudioTarget()
            assertNotNull("La selezione di un tratto con timestamp deve esporre il target audio", target)
            assertEquals("rec1", target?.first)
            assertEquals(12_500L, target?.second)
        } finally {
            vm.onExit()
            delay(100)
        }
    }

    @Test
    fun audioDspFiltersRumbleClicksAndQuietHiss() {
        fun rms(samples: ShortArray, start: Int): Double {
            var sum = 0.0
            val count = (samples.size - start).coerceAtLeast(1)
            for (i in start until samples.size) {
                val v = samples[i].toDouble() / 32768.0
                sum += v * v
            }
            return kotlin.math.sqrt(sum / count)
        }

        val sr = 44100
        val n = sr / 2
        // 1) Passa-alto 130 Hz: attenua 40 Hz (urto banco/vetro), preserva voce 1 kHz
        val lowFreq = ShortArray(n) { i -> (kotlin.math.sin(2.0 * kotlin.math.PI * 40.0 * i / sr) * 16000.0).toInt().toShort() }
        val voiceFreq = ShortArray(n) { i -> (kotlin.math.sin(2.0 * kotlin.math.PI * 1000.0 * i / sr) * 16000.0).toInt().toShort() }
        val origLow = rms(lowFreq, n / 4)
        val origVoice = rms(voiceFreq, n / 4)
        com.notebelle.feature.editor.audio.AudioDspProcessor(sr, tapFilterEnabled = true, noiseGateEnabled = false).process(lowFreq, n)
        com.notebelle.feature.editor.audio.AudioDspProcessor(sr, tapFilterEnabled = true, noiseGateEnabled = false).process(voiceFreq, n)
        assertTrue(rms(lowFreq, n / 4) < origLow * 0.25)
        assertTrue(rms(voiceFreq, n / 4) > origVoice * 0.90)

        // 2) Limitatore colpi secchi del pennino
        val clickBuf = ShortArray(2048)
        clickBuf[500] = 30000
        com.notebelle.feature.editor.audio.AudioDspProcessor(sr, tapFilterEnabled = true, noiseGateEnabled = false).process(clickBuf, clickBuf.size)
        assertTrue(kotlin.math.abs(clickBuf[500].toInt()) < 22000)

        // 3) Noise gate morbido: attenua brusio basso (-50 dBFS), preserva voce (-10 dBFS)
        val hiss = ShortArray(sr) { i -> (kotlin.math.sin(2.0 * kotlin.math.PI * 600.0 * i / sr) * 100.0).toInt().toShort() }
        val speech = ShortArray(sr) { i -> (kotlin.math.sin(2.0 * kotlin.math.PI * 600.0 * i / sr) * 10000.0).toInt().toShort() }
        val origHiss = rms(hiss, sr / 2)
        val origSpeech = rms(speech, sr / 2)
        com.notebelle.feature.editor.audio.AudioDspProcessor(sr, tapFilterEnabled = false, noiseGateEnabled = true).process(hiss, sr)
        com.notebelle.feature.editor.audio.AudioDspProcessor(sr, tapFilterEnabled = false, noiseGateEnabled = true).process(speech, sr)
        assertTrue(rms(hiss, sr / 2) < origHiss * 0.35)
        assertTrue(rms(speech, sr / 2) > origSpeech * 0.95)
    }

    @Test
    fun speechChunkerAndTranscriptStoreRoundTrip() {
        // Genera 12 s di audio sintetico: 4 s voce + 1 s silenzio + 5 s voce + 2 s silenzio
        val sr = 16_000
        val pcm = FloatArray(sr * 12)
        for (i in 0 until sr * 4) {
            pcm[i] = (kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / sr) * 0.4).toFloat()
        }
        for (i in (sr * 5) until (sr * 10)) {
            pcm[i] = (kotlin.math.sin(2.0 * kotlin.math.PI * 520.0 * i / sr) * 0.4).toFloat()
        }
        val chunks = com.notebelle.engine.audio.SpeechChunker.chunk(pcm, sr)
        assertTrue("SpeechChunker should produce at least 1 chunk", chunks.isNotEmpty())
        assertTrue("All chunks must stay under 26s for Whisper", chunks.all { (it.endMs - it.startMs) <= 26_000L })

        val docId = "doc-transcript-test"
        val transcript = com.notebelle.core.model.AudioTranscript(
            trackId = "tr-1",
            language = "it",
            modelId = "base",
            createdAtMs = 1_730_000_000_000L,
            segments = listOf(
                com.notebelle.core.model.AudioTranscriptSegment("s1", 0L, 4_000L, "Prima frase della lezione."),
                com.notebelle.core.model.AudioTranscriptSegment("s2", 5_000L, 10_000L, "Seconda frase con formula."),
            ),
        )
        store.audio.saveTranscript(docId, transcript)
        assertTrue(store.audio.hasTranscript(docId, "tr-1"))
        val loaded = store.audio.loadTranscript(docId, "tr-1")
        assertNotNull(loaded)
        assertEquals(2, loaded!!.segments.size)
        val edited = store.audio.updateTranscriptSegment(docId, "tr-1", "s2", "Seconda frase corretta.")
        assertEquals("Seconda frase corretta.", edited?.segments?.get(1)?.text)
        val txt = edited!!.toPlainText("Lezione Analisi")
        assertTrue(txt.contains("[00:00] Prima frase della lezione."))
        assertTrue(txt.contains("[00:05] Seconda frase corretta."))
    }

    @Test
    fun transcriptSplitHostSwapsLeftRightWithoutRecreatingCanvasOrPanel() {
        var canvasCreates = 0
        var panelCreates = 0
        val track = com.notebelle.core.model.AudioTrackMeta(
            id = "t-swap",
            documentId = "doc-swap",
            title = "Lezione Swap",
            fileName = "t-swap.m4a",
            durationMs = 95_000L,
            createdAtMs = System.currentTimeMillis(),
            markers = listOf(com.notebelle.core.model.AudioMarker("m1", 12_000L, "Teorema")),
        )
        val transcript = com.notebelle.core.model.AudioTranscript(
            trackId = "t-swap",
            language = "it",
            modelId = "parakeet_ultra",
            createdAtMs = System.currentTimeMillis(),
            segments = listOf(
                com.notebelle.core.model.AudioTranscriptSegment("s1", 0L, 10_000L, "Dimostrazione del teorema."),
            ),
        )
        composeRule.setContent {
            var onLeft by remember { mutableStateOf(false) }
            var frac by remember { mutableStateOf(0.52f) }
            NoteBelleTheme {
                com.notebelle.feature.editor.audio.TranscriptSplitHost(
                    panelOnLeft = onLeft,
                    splitFraction = frac,
                    onSplitFractionChange = { frac = it },
                    canvasContent = {
                        remember { canvasCreates++; true }
                        androidx.compose.foundation.layout.Box(
                            modifier = androidx.compose.ui.Modifier
                                .fillMaxSize()
                                .testTag("mock-canvas-slot"),
                        )
                    },
                    transcriptPanelContent = {
                        remember { panelCreates++; true }
                        com.notebelle.feature.editor.audio.TranscriptSplitPanel(
                            track = track,
                            transcript = transcript,
                            playback = com.notebelle.feature.editor.audio.AudioPlaybackState(),
                            strokeHighlightEnabled = true,
                            preferredModel = com.notebelle.core.model.WhisperModelOption.FASTCONFORMER_EU,
                            preferredLanguage = com.notebelle.core.model.TranscriptLanguage.ITALIAN,
                            panelOnLeft = onLeft,
                            onToggleStrokeHighlight = {},
                            onSwapSide = { onLeft = !onLeft },
                            onClose = {},
                            onPlayFrom = {},
                            onTogglePlayPause = {},
                            onSeekTo = {},
                            onSeekBy = {},
                            onSpeedChange = {},
                            onRequestTranscribe = { _, _ -> },
                            onCancelTranscribe = {},
                            onEditSegment = { _, _ -> },
                            onInsertTextIntoNote = {},
                            onShareTrack = {},
                        )
                    },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("transcript-split-panel").assertIsDisplayed()
        composeRule.onNodeWithTag("transcript-dock-rec").assertIsDisplayed()
        composeRule.onNodeWithTag("transcript-dock-marker").assertIsDisplayed()
        val rightBounds = composeRule.onNodeWithTag("transcript-split-panel").fetchSemanticsNode().boundsInRoot
        val canvasBoundsInitial = composeRule.onNodeWithTag("mock-canvas-slot").fetchSemanticsNode().boundsInRoot
        assertTrue("Initial panel should be to the right of canvas", rightBounds.left >= canvasBoundsInitial.right - 2f)

        // Sposta a sinistra
        composeRule.onNodeWithTag("transcript-swap-side-btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("transcript-split-panel").assertIsDisplayed()
        val leftBounds = composeRule.onNodeWithTag("transcript-split-panel").fetchSemanticsNode().boundsInRoot
        val canvasBoundsAfter = composeRule.onNodeWithTag("mock-canvas-slot").fetchSemanticsNode().boundsInRoot
        assertTrue("Swapped panel should be to the left of canvas", leftBounds.right <= canvasBoundsAfter.left + 2f)
        assertEquals("Canvas must NEVER be recreated on side swap", 1, canvasCreates)
        assertEquals("Panel must NEVER be recreated on side swap", 1, panelCreates)
    }
}
