package com.notebelle.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.withMatrix
import androidx.ink.authoring.compose.InProgressStrokes
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChanged
import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.Bounds
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.InkToolType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.StrokeData
import com.notebelle.core.model.StrokePoint
import com.notebelle.engine.document.BackgroundKind
import com.notebelle.engine.document.ObjectGeometry
import com.notebelle.engine.document.TemplateGenerator
import com.notebelle.engine.ink.InkBrushes
import com.notebelle.engine.ink.InkRenderer
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class InkCacheKey(
    val strokes: List<com.notebelle.engine.ink.RenderStroke>,
    val sceneSeq: Long,
    val zoom: Float,
    val panX: Float,
    val panY: Float,
    val erasePreview: Set<String>,
    val handoffPending: Set<String>,
)

private data class ObjectCacheKey(
    val objects: List<SceneObject>,
    val previewActive: Boolean,
    val editingTextId: String?,
    val previewSelection: Set<String>,
    val zoom: Float,
    val panX: Float,
    val panY: Float,
    val objectErasePreview: Set<String>,
    val darkPaper: Boolean,
    val assetVersion: Int,
)

private data class PendingPatternStroke(
    val strokeId: androidx.ink.authoring.InProgressStrokeId,
    val points: List<com.notebelle.core.model.StrokePoint>,
    val pattern: com.notebelle.core.model.StrokePattern,
    val colorArgb: Int,
    val brushSize: Float,
    val brushOpacity: Float,
    val createdAtMs: Long = android.os.SystemClock.uptimeMillis(),
)

private fun bitmapCoversViewport(
    bitmapZoom: Float,
    bitmapPanX: Float,
    bitmapPanY: Float,
    bitmapWidth: Int,
    bitmapHeight: Int,
    marginPx: Int,
    curZoom: Float,
    curPanX: Float,
    curPanY: Float,
    viewWidth: Int,
    viewHeight: Int,
    density: Float,
): Boolean {
    if (bitmapZoom <= 0f || curZoom <= 0f || density <= 0f || viewWidth <= 0 || viewHeight <= 0) return false
    val kCache = bitmapZoom * density
    val kCur = curZoom * density
    val wl = (-bitmapPanX - marginPx) / kCache
    val wt = (-bitmapPanY - marginPx) / kCache
    val wr = (bitmapWidth + marginPx - bitmapPanX) / kCache
    val wb = (bitmapHeight + marginPx - bitmapPanY) / kCache
    val vMinX = -curPanX / kCur
    val vMinY = -curPanY / kCur
    val vMaxX = (viewWidth - curPanX) / kCur
    val vMaxY = (viewHeight - curPanY) / kCur
    return vMinX >= wl && vMaxX <= wr && vMinY >= wt && vMaxY <= wb
}

private suspend inline fun waitForZoomSettle(
    initialZoom: Float,
    crossinline currentZoom: () -> Float,
    crossinline canDefer: () -> Boolean,
    settleMs: Long = 120L,
) {
    var lastZoom = initialZoom
    var stableMs = 0L
    while (stableMs < settleMs && canDefer()) {
        delay(30L)
        val z = currentZoom()
        if (z != lastZoom) {
            lastZoom = z
            stableMs = 0L
        } else {
            stableMs += 30L
        }
    }
}

private enum class GestureMode {
    NONE, PAN, ERASE, ERASE_LASSO, MOVE, RESIZE, ROTATE, LASSO, MARQUEE, SHAPE, TAP_TEXT, TAP_IMAGE, TAP_EDIT_TEXT,
    RULER_MOVE, RULER_ROTATE, INK_RULER, HL_STRAIGHT, INK_FREEHAND, SHAPE_HOLD,
    PDF_HANDLE_START, PDF_HANDLE_END, PDF_TEXT_DRAG,
    LASER, TEMP_PEN, TAPE, CROP_STICKER, CONNECT,
}

private data class LaserTrailPoint(val worldX: Float, val worldY: Float, val timeMs: Long)
private class LaserTrailStroke(val points: MutableList<LaserTrailPoint>, val colorArgb: Int)
private const val LASER_FADE_MS = 1800L

// Forma snapping durante l'hold (penna premuta): anteprima in coord schermo.
private data class HeldPreview(val kind: ShapeKind, val start: Offset, val end: Offset)

// WP4 cursore hover: posizione schermo e stato gomma effettivo (retro penna / tasto primario).
private data class HoverCursorState(val position: Offset, val isEraser: Boolean)

// Holder non-Compose per il tracciamento 240 Hz del tratto libero (hold-to-shape):
// evita copie O(N²) della lista e invalidazioni di stato su ogni ACTION_MOVE.
private class FreehandTracker {
    var active: Boolean = false
    val points: MutableList<Offset> = ArrayList(256)
    var lastScreen: Offset = Offset.Zero
    var lastMoveMs: Long = 0L

    fun start(world: Offset, screen: Offset, nowMs: Long) {
        points.clear()
        points.add(world)
        lastScreen = screen
        lastMoveMs = nowMs
        active = true
    }

    fun addPoint(world: Offset, screen: Offset, nowMs: Long) {
        points.add(world)
        lastScreen = screen
        lastMoveMs = nowMs
    }

    fun snapshot(): List<Offset> = ArrayList(points)

    fun stop() {
        active = false
        points.clear()
    }
}

// Holder non-Compose per pulsanti stilo e fallback velocità→pressione (scritti a 240 Hz).
private class StylusTrackingState {
    var eraserButtonHeld: Boolean = false
    var primaryRawHeld: Boolean = false
    var secondaryRawHeld: Boolean = false
    var fallbackLastPos: Offset? = null
    var fallbackLastTimeMs: Long = 0L

    fun resetFallback() {
        fallbackLastPos = null
        fallbackLastTimeMs = 0L
    }
}

private fun isEraserButtonActionActive(
    e: android.view.MotionEvent,
    primaryActionStr: String,
    secondaryActionStr: String,
    keyEraserHeld: Boolean,
): Boolean {
    if (keyEraserHeld) return true
    if (e.getToolType(e.actionIndex) == android.view.MotionEvent.TOOL_TYPE_ERASER) return true
    val primaryAction = com.notebelle.core.model.StylusButtonAction.fromStored(primaryActionStr)
    val secondaryAction = com.notebelle.core.model.StylusButtonAction.fromStored(secondaryActionStr)
    val primaryDown = (e.buttonState and android.view.MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
    val secondaryDown = (e.buttonState and (android.view.MotionEvent.BUTTON_STYLUS_SECONDARY or android.view.MotionEvent.BUTTON_TERTIARY)) != 0
    return (primaryDown && primaryAction == com.notebelle.core.model.StylusButtonAction.ERASER_HOLD) ||
        (secondaryDown && secondaryAction == com.notebelle.core.model.StylusButtonAction.ERASER_HOLD)
}

// Raggio di aggancio delle maniglie: contenuto, così il trascinamento del
// bordo/interno di una forma piccola resta uno SPOSTAMENTO e non un resize.
private val HANDLE_RADIUS_PX = 16f
private val TAP_SLOP_PX = 12f
private val ROTATE_STEM_PX = 40f

@Composable
internal fun InkCanvas(
    state: EditorUiState,
    vm: EditorViewModel,
    onTextTap: (Float, Float) -> Unit,
    onImageTap: (Float, Float) -> Unit,
    onEditText: (String) -> Unit,
    barMask: androidx.compose.ui.geometry.Rect? = null,
    onStylusPosition: (Offset?) -> Unit = {},
    onCropStickerRegion: (Bounds, List<Pair<Float, Float>>?) -> Unit = { _, _ -> },
) {
    val currentState by rememberUpdatedState(state)
    val currentOnTextTap by rememberUpdatedState(onTextTap)
    val currentOnImageTap by rememberUpdatedState(onImageTap)
    val currentOnEditText by rememberUpdatedState(onEditText)
    val currentOnStylusPosition by rememberUpdatedState(onStylusPosition)
    val currentOnCropStickerRegion by rememberUpdatedState(onCropStickerRegion)
    val livePatternPoints = remember { androidx.compose.runtime.mutableStateListOf<com.notebelle.core.model.StrokePoint>() }
    var livePatternSpec by remember { mutableStateOf<EditorViewModel.StrokePatternOverride?>(null) }
    var livePatternBrushSize by remember { mutableStateOf(4f) }
    // Tratti con pattern speciale appena rilasciati: indicizzati per InProgressStrokeId e rimossi
    // nello stesso frame del commit dry (zero overlap, zero doppio alpha, zero flicker).
    val pendingPatternStrokes = remember { androidx.compose.runtime.mutableStateListOf<PendingPatternStroke>() }
    // Fase 6C: scia Penna Laser a dissolvenza (1.8s) e tratto temporaneo live in Presentazione.
    val laserTrails = remember { mutableListOf<LaserTrailStroke>() }
    var laserAnimActive by remember { mutableStateOf(false) }
    var laserTick by remember { mutableIntStateOf(0) }
    val liveTempPoints = remember { mutableListOf<StrokePoint>() }
    var liveTempRev by remember { mutableIntStateOf(0) }
    var tapePreview by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    // Fase 7B (5A): trascinamento live dai 4 pallini di aggancio per creare connettori smart.
    var connectorDrag by remember { mutableStateOf<Triple<Offset, Offset, Bounds?>?>(null) }
    LaunchedEffect(laserAnimActive) {
        if (!laserAnimActive) return@LaunchedEffect
        while (true) {
            androidx.compose.runtime.withFrameMillis {
                val cutoff = android.os.SystemClock.uptimeMillis() - LASER_FADE_MS
                val iter = laserTrails.iterator()
                while (iter.hasNext()) {
                    val trail = iter.next()
                    while (trail.points.isNotEmpty() && trail.points.first().timeMs < cutoff) {
                        trail.points.removeAt(0)
                    }
                    if (trail.points.isEmpty()) iter.remove()
                }
                laserTick++
                if (laserTrails.isEmpty()) {
                    laserAnimActive = false
                }
            }
            if (!laserAnimActive) break
        }
    }
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val inkRenderer = remember { InkRenderer(context.applicationContext.resources).apply { preloadTextures() } }
    var cacheVersion by remember { mutableIntStateOf(0) }
    var assetVersion by remember { mutableIntStateOf(0) }
    val objectRenderer = remember {
        ObjectRenderer(
            assetFile = { assetId -> vm.assetFile(assetId) },
            onAssetReady = {
                assetVersion++
                cacheVersion++
            },
            pdfSource = vm.pdfSource,
        )
    }
    val screenMatrix = remember { android.graphics.Matrix() }
    val eraseFadePaint = remember { android.graphics.Paint().apply { alpha = 70 } }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val dryCache = remember { DryLayerCache() }
    val objectCache = remember { ObjectLayerCache() }
    val wetView = remember { mutableStateOf<androidx.ink.authoring.InProgressStrokesView?>(null) }
    val wetMaskDirty = remember { booleanArrayOf(false) }
    val renderStrokesById = remember(state.renderStrokes) { state.renderStrokes.associateBy { it.objectId } }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    // Chiude il SurfaceView (e quindi CanvasBufferedRendererV34 / HardwareBufferRenderer)
    // su ON_STOP / ON_DESTROY PRIMA che WindowManager.removeViewImmediate() stacchi il
    // ViewRootImpl (dove viewListener.onViewDetachedFromWindow rimuoverebbe il SurfaceView
    // senza invocare surfaceDestroyed(), lasciando 32MB di EGL mtrack per Activity).
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    wetView.value?.let { v ->
                        v.visibility = android.view.View.VISIBLE
                        setSurfaceViewsVisibility(v, android.view.View.VISIBLE)
                    }
                }
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    wetView.value?.let { v ->
                        runCatching { v.cancelUnfinishedStrokes() }
                        setSurfaceViewsVisibility(v, android.view.View.GONE)
                    }
                }
                androidx.lifecycle.Lifecycle.Event.ON_DESTROY -> {
                    wetView.value?.let { disposeWetView(it) }
                    wetView.value = null
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            wetView.value?.let { disposeWetView(it) }
            wetView.value = null
            objectRenderer.dispose()
            dryCache.clear()
            objectCache.clear()
        }
    }
    // Tratti appena rilasciati ancora mostrati dal wet ink: il layer dry li
    // esclude finché il wet non viene rimosso (handoff senza doppia sovrapposizione).
    var handoffPending by remember { mutableStateOf<Set<String>>(emptySet()) }

    var lassoPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    // Rect live della selezione quadrata (freccia, drag sul vuoto), coord schermo.
    var marqueeRect by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var shapePreview by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    var rulerPreview by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    // Rubber-banding evidenziatore: linea dritta live dal punto di tocco.
    var straightPreview by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    // Hold-to-shape: forma snapping con penna premuta (anteprima live).
    var heldPreview by remember { mutableStateOf<HeldPreview?>(null) }
    // Stato condiviso del tratto libero per il monitor di quiete (hold-to-shape).
    // Holder mutabile non-Compose: aggiornato a 240 Hz senza ricomposizioni né copie O(N²).
    val freehand = remember { FreehandTracker() }
    // Hold-to-shape: ancoraggio della manipolazione live. Per le forme chiuse
    // l'estremo NON deve seguire la punta (che a fine tratto coincide con
    // l'inizio: il quadrato collassava a puntino), ma traslare rispetto al
    // punto di grab partendo dalla bounding box riconosciuta.
    var holdEnd by remember { mutableStateOf(Offset.Zero) }
    var holdGrabTip by remember { mutableStateOf(Offset.Zero) }
    var holdMinSize by remember { mutableStateOf(0f) }
    // Cursore della gomma: cerchio in tempo reale della dimensione esatta.
    var eraserCursor by remember { mutableStateOf<Offset?>(null) }
    // WP4 cursore hover: cerchio della dimensione reale del tratto/gomma quando lo
    // stylus è in hover (non finger). Aggiornato dal dispatch MotionEvent (hover).
    var hoverCursor by remember { mutableStateOf<HoverCursorState?>(null) }
    // WP4c/WP4e: pulsanti stilo e fallback velocità→pressione in holder non-Compose.
    val stylusTracking = remember { StylusTrackingState() }
    // Pull-to-add-page: overscroll accumulato oltre il bordo inferiore (tele PAGED).
    var overscrollPull by remember { mutableStateOf(0f) }
    // Comparsa morbida della nuova pagina (fade-in + slide) quando pageCount cresce.
    var prevPageCount by remember { mutableStateOf(0) }
    var newPageIndex by remember { mutableStateOf(-1) }
    val pageAppear = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(currentState.pageCount) {
        val pc = currentState.pageCount
        if (pc > prevPageCount && prevPageCount > 0 &&
            currentState.canvasType == com.notebelle.core.model.CanvasType.PAGED
        ) {
            newPageIndex = pc - 1
            pageAppear.snapTo(0f)
            pageAppear.animateTo(
                1f,
                animationSpec = androidx.compose.animation.core.tween(
                    durationMillis = 320,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                ),
            )
        }
        prevPageCount = pc
    }

    LaunchedEffect(Unit) {
        snapshotFlow {
            InkCacheKey(
                currentState.renderStrokes,
                currentState.sceneSeq,
                currentState.zoom,
                currentState.panX,
                currentState.panY,
                currentState.erasePreview,
                handoffPending,
            ) to viewportSize
        }.conflate().collect { (_, size) ->
            if (size.width == 0 || size.height == 0) return@collect

            fun filterStrokes(st: EditorUiState, pending: Set<String>) =
                st.renderStrokes.filter { it.objectId !in st.erasePreview && it.objectId !in pending }

            fun dryContentState(st: EditorUiState, pending: Set<String>): Triple<Boolean, Boolean, Map<String, com.notebelle.engine.ink.RenderStroke>> {
                val strokes = filterStrokes(st, pending)
                val newById = strokes.associateBy { it.objectId }
                val prevById = dryCache.strokesRef?.associateBy { it.objectId }
                val allRenderedValid = prevById != null && dryCache.renderedIds.all { id ->
                    val cur = newById[id]
                    cur != null && cur === prevById[id]
                }
                val exactMatch = allRenderedValid &&
                    newById.size == dryCache.renderedIds.size &&
                    st.erasePreview == dryCache.erasePreview
                return Triple(allRenderedValid, exactMatch, newById)
            }

            var latest = currentState
            var pending = handoffPending
            val (_, exactInitial, _) = dryContentState(latest, pending)
            val cameraOrSizeChangedInitial = dryCache.bitmap == null ||
                latest.zoom != dryCache.zoom ||
                dryCache.width != size.width ||
                dryCache.height != size.height ||
                maxOf(abs(latest.panX - dryCache.panX), abs(latest.panY - dryCache.panY)) > DryLayerCache.MARGIN_PX / 2f

            // Se entra un tratto in handoffPending (o esce da renderStrokes solo fuori margine)
            // e i tratti effettivamente rasterizzati sono identici a camera invariata,
            // non allocare né rigenerare il bitmap inutilmente.
            if (exactInitial && !cameraOrSizeChangedInitial) {
                dryCache.strokesRef = latest.renderStrokes
                dryCache.sceneSeq = latest.sceneSeq
                dryCache.handoffPending = pending
                dryCache.erasePreview = latest.erasePreview
                return@collect
            }

            // Durante lo zoom con matita o altri tratti, se il bitmap copre ancora la viewport
            // e non è cambiato contenuto/erase, aspetta che lo zoom si assesti (~120ms):
            // evita scatti frame-by-frame della granella e rigenerazioni sprecate mid-pinch.
            if (dryCache.bitmap != null && exactInitial && latest.zoom != dryCache.zoom &&
                dryCache.width == size.width && dryCache.height == size.height
            ) {
                waitForZoomSettle(
                    initialZoom = latest.zoom,
                    currentZoom = { currentState.zoom },
                    canDefer = {
                        val st = currentState
                        val (_, stillExact, _) = dryContentState(st, handoffPending)
                        stillExact &&
                            dryCache.width == viewportSize.width &&
                            dryCache.height == viewportSize.height &&
                            bitmapCoversViewport(
                                dryCache.zoom, dryCache.panX, dryCache.panY,
                                dryCache.width, dryCache.height, DryLayerCache.MARGIN_PX,
                                st.zoom, st.panX, st.panY,
                                viewportSize.width, viewportSize.height, density,
                            )
                    },
                )
                latest = currentState
                pending = handoffPending
            }

            val snapState = latest
            val snapPending = pending
            val curViewportSize = viewportSize
            if (curViewportSize.width == 0 || curViewportSize.height == 0) return@collect

            val strokes = filterStrokes(snapState, snapPending)
            // Note senza tratti visibili (es. PDF-only o vuote): evita di allocare
            // un bitmap trasparente da ~29 MB per il dry layer.
            if (strokes.isEmpty()) {
                val changed = dryCache.bitmap != null ||
                    dryCache.strokesRef !== snapState.renderStrokes ||
                    dryCache.sceneSeq != snapState.sceneSeq ||
                    dryCache.handoffPending != snapPending ||
                    dryCache.erasePreview != snapState.erasePreview
                val retiredDry = dryCache.clearBitmaps()
                if (retiredDry != null) {
                    launch {
                        androidx.compose.runtime.withFrameNanos { }
                        androidx.compose.runtime.withFrameNanos { }
                        dryCache.recycleIfRetired(retiredDry)
                    }
                }
                dryCache.panX = snapState.panX
                dryCache.panY = snapState.panY
                dryCache.zoom = snapState.zoom
                dryCache.width = curViewportSize.width
                dryCache.height = curViewportSize.height
                dryCache.strokesRef = snapState.renderStrokes
                dryCache.erasePreview = snapState.erasePreview
                dryCache.sceneSeq = snapState.sceneSeq
                dryCache.handoffPending = snapPending
                dryCache.renderedIds = emptySet()
                if (changed) cacheVersion++
                return@collect
            }
            val (allRenderedValid, exactNow, newById) = dryContentState(snapState, snapPending)
            val snapCameraOrSizeChanged = dryCache.bitmap == null ||
                snapState.zoom != dryCache.zoom ||
                dryCache.width != curViewportSize.width ||
                dryCache.height != curViewportSize.height ||
                maxOf(abs(snapState.panX - dryCache.panX), abs(snapState.panY - dryCache.panY)) > DryLayerCache.MARGIN_PX / 2f
            if (exactNow && !snapCameraOrSizeChanged) {
                dryCache.strokesRef = snapState.renderStrokes
                dryCache.sceneSeq = snapState.sceneSeq
                dryCache.handoffPending = snapPending
                dryCache.erasePreview = snapState.erasePreview
                return@collect
            }

            val canIncremental = dryCache.bitmap != null &&
                dryCache.zoom == snapState.zoom &&
                dryCache.panX == snapState.panX &&
                dryCache.panY == snapState.panY &&
                dryCache.width == curViewportSize.width &&
                dryCache.height == curViewportSize.height &&
                allRenderedValid &&
                snapState.erasePreview.none { it in dryCache.renderedIds }
            val incrementalBase = if (canIncremental) dryCache.bitmap else null
            val prevRendered = dryCache.renderedIds
            val newIds = newById.keys

            val spare = dryCache.takeSpare(curViewportSize.width, curViewportSize.height)
            var produced: android.graphics.Bitmap? = null
            dryCache.rendering = true
            try {
                val bitmap = withContext(Dispatchers.Default) {
                    if (incrementalBase != null) {
                        DryLayerCache.renderIncremental(
                            base = incrementalBase,
                            strokes = strokes.filter { it.objectId !in prevRendered },
                            panX = snapState.panX,
                            panY = snapState.panY,
                            zoom = snapState.zoom,
                            density = density,
                            viewportWidth = curViewportSize.width,
                            viewportHeight = curViewportSize.height,
                            inkRenderer = inkRenderer,
                            reuse = spare,
                        )
                    } else {
                        DryLayerCache.renderLayer(
                            strokes = strokes,
                            panX = snapState.panX,
                            panY = snapState.panY,
                            zoom = snapState.zoom,
                            density = density,
                            viewportWidth = curViewportSize.width,
                            viewportHeight = curViewportSize.height,
                            inkRenderer = inkRenderer,
                            reuse = spare,
                        )
                    }
                }.also { produced = it }
                if (dryCache.disposed) {
                    if (!bitmap.isRecycled) bitmap.recycle()
                    return@collect
                }
                val retiredDry = dryCache.commitBitmap(bitmap)
                produced = null
                if (retiredDry != null) {
                    launch {
                        androidx.compose.runtime.withFrameNanos { }
                        androidx.compose.runtime.withFrameNanos { }
                        dryCache.recycleIfRetired(retiredDry)
                    }
                }
                dryCache.panX = snapState.panX
                dryCache.panY = snapState.panY
                dryCache.zoom = snapState.zoom
                dryCache.width = curViewportSize.width
                dryCache.height = curViewportSize.height
                dryCache.strokesRef = snapState.renderStrokes
                dryCache.erasePreview = snapState.erasePreview
                dryCache.sceneSeq = snapState.sceneSeq
                dryCache.handoffPending = snapPending
                dryCache.renderedIds = newIds
                cacheVersion++
            } catch (ce: kotlinx.coroutines.CancellationException) {
                produced?.takeIf { !it.isRecycled }?.recycle()
                if (spare != null && spare !== produced && !spare.isRecycled) spare.recycle()
                throw ce
            } finally {
                dryCache.rendering = false
            }
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow {
            val objs = currentState.renderObjects
            val previewActive = currentState.transformPreview.isNotEmpty() || currentState.objectPreview.isNotEmpty()
            val objErase = if (currentState.erasePreview.isEmpty() || objs.isEmpty()) {
                emptySet()
            } else {
                objs.mapNotNullTo(HashSet()) { o -> o.id.takeIf { it in currentState.erasePreview } }
            }
            ObjectCacheKey(
                objects = objs,
                previewActive = previewActive,
                editingTextId = currentState.editingTextId,
                previewSelection = if (previewActive) currentState.selection else emptySet(),
                zoom = currentState.zoom,
                panX = currentState.panX,
                panY = currentState.panY,
                objectErasePreview = objErase,
                darkPaper = currentState.paperColor == com.notebelle.core.model.PaperColor.DARK,
                assetVersion = assetVersion,
            ) to viewportSize
        }.conflate().collect { (_, size) ->
            if (size.width == 0 || size.height == 0) return@collect

            fun filterObjects(st: EditorUiState): Pair<Boolean, List<SceneObject>> {
                val hasPreview = st.transformPreview.isNotEmpty() || st.objectPreview.isNotEmpty()
                val filtered = st.renderObjects.filter {
                    it.id !in st.erasePreview &&
                        it.id != st.editingTextId &&
                        (!hasPreview || it.id !in st.selection)
                }
                return hasPreview to filtered
            }

            fun objectEraseSet(st: EditorUiState): Set<String> =
                if (st.erasePreview.isEmpty() || st.renderObjects.isEmpty()) emptySet()
                else st.renderObjects.mapNotNullTo(HashSet()) { o -> o.id.takeIf { it in st.erasePreview } }

            var latest = currentState
            var (hasPreview, cacheObjects) = filterObjects(latest)
            var latestObjErase = objectEraseSet(latest)
            var latestPreviewSel = if (hasPreview) latest.selection else emptySet()

            // Note solo-inchiostro o senza oggetti visibili: rilascia eventuali buffer (~29 MB).
            if (cacheObjects.isEmpty()) {
                val changed = objectCache.bitmap != null ||
                    objectCache.objectsRef != latest.renderObjects ||
                    objectCache.erasePreview != latestObjErase ||
                    objectCache.editingTextId != latest.editingTextId
                val retiredObj = objectCache.clearBitmaps()
                if (retiredObj != null) {
                    launch {
                        androidx.compose.runtime.withFrameNanos { }
                        androidx.compose.runtime.withFrameNanos { }
                        objectCache.recycleIfRetired(retiredObj)
                    }
                }
                objectCache.objectsRef = latest.renderObjects
                objectCache.sceneSeq = latest.sceneSeq
                objectCache.previewActive = hasPreview
                objectCache.editingTextId = latest.editingTextId
                objectCache.selection = latestPreviewSel
                objectCache.erasePreview = latestObjErase
                objectCache.panX = latest.panX
                objectCache.panY = latest.panY
                objectCache.zoom = latest.zoom
                objectCache.width = size.width
                objectCache.height = size.height
                if (changed) cacheVersion++
                return@collect
            }

            // Confronto strutturale sugli oggetti visibili (indipendente da sceneSeq dei tratti):
            // scrivere o cancellare tratti NON rigenera mai i PDF!
            val contentSameInitial = objectCache.bitmap != null &&
                latest.renderObjects == objectCache.objectsRef &&
                hasPreview == objectCache.previewActive &&
                latest.editingTextId == objectCache.editingTextId &&
                latestPreviewSel == objectCache.selection &&
                latestObjErase == objectCache.erasePreview

            if (contentSameInitial && latest.zoom != objectCache.zoom &&
                objectCache.width == size.width && objectCache.height == size.height
            ) {
                waitForZoomSettle(
                    initialZoom = latest.zoom,
                    currentZoom = { currentState.zoom },
                    canDefer = {
                        val st = currentState
                        val hp = st.transformPreview.isNotEmpty() || st.objectPreview.isNotEmpty()
                        val stSel = if (hp) st.selection else emptySet()
                        val stObjErase = objectEraseSet(st)
                        st.renderObjects == objectCache.objectsRef &&
                            hp == objectCache.previewActive &&
                            st.editingTextId == objectCache.editingTextId &&
                            stSel == objectCache.selection &&
                            stObjErase == objectCache.erasePreview &&
                            objectCache.width == viewportSize.width &&
                            objectCache.height == viewportSize.height &&
                            bitmapCoversViewport(
                                objectCache.zoom, objectCache.panX, objectCache.panY,
                                objectCache.width, objectCache.height, ObjectLayerCache.MARGIN_PX,
                                st.zoom, st.panX, st.panY,
                                viewportSize.width, viewportSize.height, density,
                            )
                    },
                )
                latest = currentState
                filterObjects(latest).let { (hp, objs) ->
                    hasPreview = hp
                    cacheObjects = objs
                }
                latestObjErase = objectEraseSet(latest)
                latestPreviewSel = if (hasPreview) latest.selection else emptySet()
            }

            val curViewportSize = viewportSize
            if (curViewportSize.width == 0 || curViewportSize.height == 0) return@collect
            if (cacheObjects.isEmpty()) {
                val retiredObj = objectCache.clearBitmaps()
                if (retiredObj != null) {
                    launch {
                        androidx.compose.runtime.withFrameNanos { }
                        androidx.compose.runtime.withFrameNanos { }
                        objectCache.recycleIfRetired(retiredObj)
                    }
                }
                objectCache.objectsRef = latest.renderObjects
                objectCache.sceneSeq = latest.sceneSeq
                objectCache.previewActive = hasPreview
                objectCache.editingTextId = latest.editingTextId
                objectCache.selection = latestPreviewSel
                objectCache.erasePreview = latestObjErase
                objectCache.panX = latest.panX
                objectCache.panY = latest.panY
                objectCache.zoom = latest.zoom
                objectCache.width = curViewportSize.width
                objectCache.height = curViewportSize.height
                cacheVersion++
                return@collect
            }

            val isDarkPaper = latest.paperColor == com.notebelle.core.model.PaperColor.DARK
            val snapAssetVersion = assetVersion
            val needsRegen = objectCache.bitmap == null ||
                latest.renderObjects != objectCache.objectsRef ||
                hasPreview != objectCache.previewActive ||
                latest.editingTextId != objectCache.editingTextId ||
                latestPreviewSel != objectCache.selection ||
                latestObjErase != objectCache.erasePreview ||
                isDarkPaper != objectCache.darkPaper ||
                snapAssetVersion != objectCache.assetVersion ||
                latest.zoom != objectCache.zoom ||
                objectCache.width != curViewportSize.width ||
                objectCache.height != curViewportSize.height ||
                maxOf(abs(latest.panX - objectCache.panX), abs(latest.panY - objectCache.panY)) > ObjectLayerCache.MARGIN_PX / 2f
            if (!needsRegen) return@collect

            val snapLatest = latest
            val snapHasPreview = hasPreview
            val snapObjects = cacheObjects
            val snapObjErase = latestObjErase
            val snapPreviewSel = latestPreviewSel
            val snapDarkPaper = isDarkPaper
            var producedObj: android.graphics.Bitmap? = null
            objectCache.rendering = true
            try {
                val bitmap = withContext(Dispatchers.Default) {
                    ObjectLayerCache.renderLayer(
                        objects = snapObjects,
                        panX = snapLatest.panX,
                        panY = snapLatest.panY,
                        zoom = snapLatest.zoom,
                        density = density,
                        viewportWidth = curViewportSize.width,
                        viewportHeight = curViewportSize.height,
                        renderer = objectRenderer,
                        darkPaper = snapDarkPaper,
                    )
                }.also { producedObj = it }
                if (objectCache.disposed) {
                    if (!bitmap.isRecycled) bitmap.recycle()
                    return@collect
                }
                val retiredObj = objectCache.commitBitmap(bitmap)
                producedObj = null
                if (retiredObj != null) {
                    launch {
                        androidx.compose.runtime.withFrameNanos { }
                        androidx.compose.runtime.withFrameNanos { }
                        objectCache.recycleIfRetired(retiredObj)
                    }
                }
                objectCache.panX = snapLatest.panX
                objectCache.panY = snapLatest.panY
                objectCache.zoom = snapLatest.zoom
                objectCache.width = curViewportSize.width
                objectCache.height = curViewportSize.height
                objectCache.objectsRef = snapLatest.renderObjects
                objectCache.sceneSeq = snapLatest.sceneSeq
                objectCache.previewActive = snapHasPreview
                objectCache.editingTextId = snapLatest.editingTextId
                objectCache.selection = snapPreviewSel
                objectCache.erasePreview = snapObjErase
                objectCache.darkPaper = snapDarkPaper
                objectCache.assetVersion = snapAssetVersion
                cacheVersion++
            } catch (ce: kotlinx.coroutines.CancellationException) {
                producedObj?.takeIf { !it.isRecycled }?.recycle()
                throw ce
            } finally {
                objectCache.rendering = false
            }
        }
    }

    val pointerToWorld = remember(state.zoom, state.panX, state.panY, density) {
        androidx.compose.ui.graphics.Matrix().apply {
            val s = 1f / (state.zoom * density)
            this[0, 0] = s
            this[1, 1] = s
            this[3, 0] = -state.panX * s
            this[3, 1] = -state.panY * s
        }
    }
    val activeLayerWritable = remember(state.activeLayerId, state.layers) {
        val activeId = state.activeLayerId
        val layer = if (activeId != null) state.layers.find { it.id == activeId } else null
        layer == null || (layer.visible && !layer.locked)
    }
    val activeBrush = remember(
        state.tool, state.colorArgb, state.brushSize, state.brushOpacity, state.strokePattern,
        state.highlighterStraightLine, state.rulerEnabled, state.presentationMode, heldPreview, activeLayerWritable,
    ) {
        if (!activeLayerWritable || state.presentationMode) return@remember null
        when (val tool = state.tool) {
            // Hold-to-shape snapped o righello attivo: sopprime il wet ink libero
            // (la forma o la linea guidata dal righello sono disegnate live).
            // Evidenziatore "linea dritta automatica": rubber-banding dal gesto.
            is EditorTool.Ink -> {
                if (heldPreview != null || state.rulerEnabled) null
                else if (tool.brush == com.notebelle.core.model.BrushType.HIGHLIGHTER && state.highlighterStraightLine) null
                else {
                    val customPattern = state.strokePattern != com.notebelle.core.model.StrokePattern.SOLID &&
                        (tool.brush == com.notebelle.core.model.BrushType.PEN || tool.brush == com.notebelle.core.model.BrushType.PENCIL)
                    // Con pattern speciali (Stilografica/Tratteggiato/Puntinato), Jetpack Ink cattura comunque
                    // i punti hardware con alpha=0 mentre il layer live disegna in tempo reale lo stile esatto.
                    InkBrushes.toInk(
                        BrushSpec(
                            type = tool.brush,
                            colorArgb = state.colorArgb,
                            size = state.brushSize,
                            opacity = if (customPattern) 0f else state.brushOpacity,
                        ),
                    )
                }
            }
            else -> null
        }
    }

    // Monitor di quiete della punta (hold-to-shape): quando la penna resta ferma
    // per holdDelayMs (configurabile nelle Impostazioni) durante un tratto libero,
    // riconosce la forma e snappa. Disabilitato quando il righello è attivo.
    // Lo snap è visivo immediato (heldPreview); il gesto passa a SHAPE_HOLD al
    // primo movimento successivo della punta.
    LaunchedEffect(Unit) {
        while (true) {
            val holdMs = currentState.holdDelayMs.toLong()
            kotlinx.coroutines.delay(holdMs / 2)
            if (!freehand.active || heldPreview != null || currentState.rulerEnabled) continue
            if (freehand.points.size < 6) continue
            if (android.os.SystemClock.uptimeMillis() - freehand.lastMoveMs < holdMs) continue
            val tool = currentState.tool
            if (tool !is EditorTool.Ink) continue
            val pts = freehand.snapshot()
            val brush = BrushSpec(tool.brush, currentState.colorArgb, currentState.brushSize, currentState.brushOpacity)
            val sd = StrokeData(
                "hold", brush,
                pts.mapIndexed { i, p -> StrokePoint(p.x, p.y, i * 8L, 0.5f) },
                InkToolType.STYLUS,
            )
            val rec = com.notebelle.engine.document.ShapeRecognizer.recognize(sd)
            if (rec != null) {
                // Usa la geometria restituita da ShapeRecognizer (incluso il cerchio
                // perfetto width==height e l'apice reale della freccia).
                val k = currentState.zoom * density
                val s0 = Offset(rec.transform.tx * k + currentState.panX, rec.transform.ty * k + currentState.panY)
                val e0 = Offset(
                    (rec.transform.tx + rec.width) * k + currentState.panX,
                    (rec.transform.ty + rec.height) * k + currentState.panY,
                )
                holdEnd = e0
                holdGrabTip = freehand.lastScreen
                // Minimo coerente con la bounding box disegnata dall'utente:
                // un quarto del lato minore, mai meno di 8 px schermo.
                holdMinSize = maxOf(8f, minOf(abs(e0.x - s0.x), abs(e0.y - s0.y)) * 0.25f)
                heldPreview = HeldPreview(rec.kind, s0, e0)
                vm.beginShapeHold()
            }
        }
    }

    fun toWorld(position: Offset): Offset {
        val s = currentState.zoom * density
        return Offset(
            (position.x - currentState.panX) / s,
            (position.y - currentState.panY) / s,
        )
    }

    fun toScreen(worldX: Float, worldY: Float): Offset {
        val s = currentState.zoom * density
        return Offset(worldX * s + currentState.panX, worldY * s + currentState.panY)
    }

    // Anteprima evidenziatore dritto: STESSO pennello e stessa mesh del commit
    // (non più una drawLine geometrica con cap round). Spessore, punta e fusione
    // coincidono così pixel per pixel tra live e tratto salvato.
    val previewStrokeCache = remember { com.notebelle.engine.ink.InkStrokeCache() }
    val straightPreviewStroke = remember(
        straightPreview, currentState.colorArgb, currentState.brushSize, currentState.brushOpacity,
        currentState.zoom, currentState.panX, currentState.panY,
    ) {
        val p = straightPreview ?: return@remember null
        val s = toWorld(p.first)
        val e = toWorld(p.second)
        if ((e - s).getDistance() < 0.5f) return@remember null
        val brush = com.notebelle.core.model.BrushSpec(
            com.notebelle.core.model.BrushType.HIGHLIGHTER,
            currentState.colorArgb, currentState.brushSize, currentState.brushOpacity,
        )
        previewStrokeCache.preview(
            com.notebelle.engine.document.StrokeGeometry.straightStroke("hl-preview", brush, s.x, s.y, e.x, e.y),
        )
    }
    val rulerPreviewStroke = remember(
        rulerPreview, currentState.tool, currentState.colorArgb, currentState.brushSize, currentState.brushOpacity,
        currentState.zoom, currentState.panX, currentState.panY,
        currentState.rulerAnchorX, currentState.rulerAnchorY, currentState.rulerAngle,
    ) {
        val p = rulerPreview ?: return@remember null
        val sRaw = toWorld(p.first)
        val eRaw = toWorld(p.second)
        val (p0, p1) = vm.projectOntoRuler(sRaw.x, sRaw.y, eRaw.x, eRaw.y)
        if (kotlin.math.hypot(p1.first - p0.first, p1.second - p0.second) < 0.5f) return@remember null
        val brushType = (currentState.tool as? EditorTool.Ink)?.brush ?: com.notebelle.core.model.BrushType.PEN
        val brush = com.notebelle.core.model.BrushSpec(
            brushType, currentState.colorArgb, currentState.brushSize, currentState.brushOpacity,
        )
        previewStrokeCache.preview(
            com.notebelle.engine.document.StrokeGeometry.straightStroke(
                "ruler-preview", brush, p0.first, p0.second, p1.first, p1.second,
            ),
        )
    }

    // Commit della forma hold-to-shape. Due invarianti:
    //  - dimensione minima ancorata alla bbox disegnata (mai collasso a puntino);
    //  - pennello/opacità dello strumento conservati (una forma riconosciuta con
    //    l'evidenziatore resta traslucida con multiply, non diventa una linea
    //    opaca da penna).
    fun commitHeldPreview() {
        val hp = heldPreview ?: return
        val sw = toWorld(hp.start)
        val ew = toWorld(hp.end)
        val color = currentState.colorArgb
        val swidth = currentState.brushSize
        val brushType = (currentState.tool as? EditorTool.Ink)?.brush ?: com.notebelle.core.model.BrushType.PEN
        val opacity = currentState.brushOpacity
        val k = currentState.zoom * density
        when (hp.kind) {
            ShapeKind.LINE, ShapeKind.ARROW -> {
                val dx = ew.x - sw.x
                val dy = ew.y - sw.y
                val len = kotlin.math.hypot(dx, dy)
                val minLen = 8f / k
                val f = if (len in 1e-4f..minLen) minLen / len else 1f
                vm.commitHeldShape(
                    hp.kind, dx * f, dy * f, AffineTransform.translation(sw.x, sw.y),
                    color, swidth, brushType, opacity,
                )
            }
            else -> {
                val minWorld = holdMinSize / k
                vm.commitHeldShape(
                    hp.kind,
                    maxOf(abs(ew.x - sw.x), minWorld),
                    maxOf(abs(ew.y - sw.y), minWorld),
                    AffineTransform.translation(min(sw.x, ew.x), min(sw.y, ew.y)),
                    color, swidth, brushType, opacity,
                )
            }
        }
        heldPreview = null
    }

    var lastTextTapId by remember { mutableStateOf<String?>(null) }
    var lastTextTapMs by remember { mutableStateOf(0L) }
    val longPressScope = androidx.compose.runtime.rememberCoroutineScope()
    val hostView = androidx.compose.ui.platform.LocalView.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ink-canvas")
            .onSizeChanged { size ->
                viewportSize = size
                vm.onViewportChanged(size.width, size.height, density)
            }
            .pointerInput(Unit) {
                // Tutto nel pass Initial: l'AndroidView di InProgressStrokes intercetta
                // il pass Main, quindi i gesti vanno gestiti prima che lo raggiungano.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    // WP4 coda-gomma: controlla direttamente il MotionEvent nel pass
                    // Initial (prima del pointerInteropFilter) così premere un tasto
                    // mappato ERASER_HOLD (o via KeyEvent hardware) funziona subito.
                    val downMotionEvent = currentEvent.motionEvent
                    val isEraserDown = down.type == PointerType.Eraser ||
                        currentState.stylusKeyEraserHeld ||
                        (downMotionEvent != null &&
                            isEraserButtonActionActive(
                                downMotionEvent,
                                currentState.stylusPrimaryAction,
                                currentState.stylusSecondaryAction,
                                currentState.stylusKeyEraserHeld,
                            )) ||
                        stylusTracking.eraserButtonHeld
                    val tool = if (isEraserDown) {
                        EditorTool.Eraser
                    } else {
                        currentState.tool
                    }
                    // Tocco sul canvas: chiude il pannello colori/spessore/opacità
                    // (niente disegno sotto un menu aperto → niente flickering) ed
                    // esce dalla modalità gestione Pen Box (tap sul foglio = conferma).
                    vm.closeSubToolbar()
                    vm.setPenBoxManageMode(false)
                    var mode = GestureMode.NONE
                    var prevCentroid: Offset? = null
                    var prevSpread = 0f
                    var prevFingerCount = 0
                    var hadMultiTouch = false
                    val startScreen = down.position
                    val startWorld = toWorld(down.position)
                    var lastPosition = down.position
                    var shapeEndWorld: Offset? = null
                    var resizeAnchor = Offset.Zero
                    var resizeHandle: HandleKind? = null
                    var resizeBounds: Bounds? = null
                    var rotateCenter = Offset.Zero
                    var rotateStartAngle = 0f
                    var editTextId: String? = null
                    var editTextOnRelease = false
                    var clearSelectionOnRelease = false
                    var selectLockedPdfOnTapId: String? = null
                    var clearPdfSelectionOnRelease = currentState.pdfTextSelection != null
                    var pdfLongPressJob: kotlinx.coroutines.Job? = null
                    var pdfLongPressTriggered = false
                    var rulerPrevPos = down.position
                    var rulerPrevAngle = 0f
                    var straightSnapAxis = StraightSnapAxis.NONE
                    val lasso = mutableListOf(startWorld)
                    var marqueeEndWorld = startWorld

                    fun cancelToolGesture() {
                        pdfLongPressJob?.cancel()
                        pdfLongPressJob = null
                        when (mode) {
                            GestureMode.MOVE, GestureMode.RESIZE, GestureMode.ROTATE -> vm.cancelTransform()
                            GestureMode.ERASE, GestureMode.ERASE_LASSO -> vm.onEraseCancel()
                            GestureMode.TEMP_PEN -> {
                                liveTempPoints.clear()
                                liveTempRev++
                            }
                            else -> Unit
                        }
                        lasso.clear()
                        // Il path del lazo va distrutto anche su cancel ( gesture
                        // interrotta da due dita / palm rejection ): prima restava
                        // disegnato sul canvas a operazione annullata.
                        lassoPoints = emptyList()
                        marqueeRect = null
                        straightPreview = null
                        straightSnapAxis = StraightSnapAxis.NONE
                        pdfLongPressJob?.cancel()
                    pdfLongPressJob = null
                    rulerPreview = null
                        shapePreview = null
                        tapePreview = null
                        connectorDrag = null
                        // Annulla un eventuale hold-to-shape in corso (niente flag
                        // di soppressione bloccato che mangerebbe il prossimo tratto).
                        heldPreview = null
                        freehand.stop()
                        vm.cancelShapeHold()
                        mode = GestureMode.NONE
                    }

                    // Priorità 1: maniglie di selezione testo PDF (se attiva).
                    val pdfHandleHit = currentState.pdfTextSelection?.let { sel ->
                        hitPdfTextHandle(down.position, sel, density, ::toScreen)
                    }
                    // Priorità 2: maniglie del righello (rotazione e centro) sia con
                    // dito sia con stilo, indipendentemente dallo strumento attivo.
                    val rulerHandleHit = if (pdfHandleHit == null && currentState.rulerEnabled) {
                        hitRulerHandle(down.position, currentState, density, isStylus = down.type == PointerType.Stylus)
                    } else {
                        null
                    }

                    var activeLaserTrail: LaserTrailStroke? = null
                    var tempStrokeStartMs = 0L
                    var connectSourceId: String? = null
                    var connectTargetId: String? = null

                    // Modalità Presentazione (6C): sola lettura sul documento.
                    // Lo stilo usa Laser o Penna Temporanea; le dita scorrono/zoomano normalmente
                    // (a meno che "Disegno con il dito" sia attivo, nel qual caso 2 dita scorrono/zoomano).
                    if (currentState.presentationMode) {
                        down.consume()
                        hoverCursor = null
                        wetView.value?.cancelUnfinishedStrokes()
                        val isFingerPan = down.type == PointerType.Touch && !currentState.fingerDrawingEnabled
                        if (isFingerPan) {
                            mode = GestureMode.PAN
                            prevCentroid = down.position
                            prevFingerCount = 1
                        } else when (currentState.presentationTool) {
                            PresentationTool.LASER -> {
                                val nowMs = android.os.SystemClock.uptimeMillis()
                                val trail = LaserTrailStroke(
                                    mutableListOf(LaserTrailPoint(startWorld.x, startWorld.y, nowMs)),
                                    currentState.laserColorArgb,
                                )
                                laserTrails.add(trail)
                                activeLaserTrail = trail
                                laserAnimActive = true
                                laserTick++
                                mode = GestureMode.LASER
                            }
                            PresentationTool.TEMP_PEN -> {
                                tempStrokeStartMs = android.os.SystemClock.uptimeMillis()
                                liveTempPoints.clear()
                                liveTempPoints.add(
                                    StrokePoint(startWorld.x, startWorld.y, 0L, down.pressure.coerceIn(0.2f, 1f)),
                                )
                                liveTempRev++
                                mode = GestureMode.TEMP_PEN
                            }
                        }
                    } else if (currentState.cropStickerMode) {
                        down.consume()
                        hoverCursor = null
                        wetView.value?.cancelUnfinishedStrokes()
                        marqueeEndWorld = startWorld
                        marqueeRect = androidx.compose.ui.geometry.Rect(startScreen, startScreen)
                        mode = GestureMode.CROP_STICKER
                    } else if (pdfHandleHit != null) {
                        down.consume()
                        clearPdfSelectionOnRelease = false
                        mode = if (pdfHandleHit) GestureMode.PDF_HANDLE_START else GestureMode.PDF_HANDLE_END
                    } else if (rulerHandleHit != null) {
                        down.consume()
                        mode = when (rulerHandleHit) {
                            RulerHandle.ROTATE -> {
                                rulerPrevAngle = atan2(
                                    startWorld.y - currentState.rulerAnchorY,
                                    startWorld.x - currentState.rulerAnchorX,
                                )
                                GestureMode.RULER_ROTATE
                            }
                            RulerHandle.MOVE -> GestureMode.RULER_MOVE
                        }
                    } else when (tool) {
                        is EditorTool.Ink -> {
                            val canDrawDown = down.type == PointerType.Stylus ||
                                (currentState.fingerDrawingEnabled && down.type == PointerType.Touch)
                            if (down.type == PointerType.Touch && !currentState.fingerDrawingEnabled) {
                                // Palm rejection (default): il tocco/palmo non deve disegnare.
                                // Consumato nel pass Initial così InProgressStrokes
                                // (pass Main) riceve solo lo stilo.
                                down.consume()
                                hoverCursor = null
                                wetView.value?.cancelUnfinishedStrokes()
                                mode = GestureMode.PAN
                            } else if (
                                canDrawDown &&
                                !vm.isInsidePage(startWorld.x, startWorld.y)
                            ) {
                                // Fuori dai fogli (PAGED): niente inchiostro, il gesto
                                // serve solo a navigare. Blocco scrittura fuori pagina.
                                down.consume()
                                hoverCursor = null
                                wetView.value?.cancelUnfinishedStrokes()
                                mode = GestureMode.PAN
                            } else if (
                                canDrawDown &&
                                currentState.rulerEnabled
                            ) {
                                // Righello attivo: tratto dritto live col vero pennello
                                // lungo il bordo del righello, senza conflitto Hold-to-Shape.
                                down.consume()
                                mode = GestureMode.INK_RULER
                                rulerPreview = Pair(startScreen, startScreen)
                            } else if (
                                canDrawDown &&
                                tool.brush == com.notebelle.core.model.BrushType.HIGHLIGHTER &&
                                currentState.highlighterStraightLine
                            ) {
                                // Rubber-banding: linea dritta fin dal primo tocco.
                                if (down.type == PointerType.Touch) down.consume()
                                mode = GestureMode.HL_STRAIGHT
                                straightSnapAxis = StraightSnapAxis.NONE
                                straightPreview = Pair(startScreen, startScreen)
                            } else if (canDrawDown && currentState.shapeRecognitionEnabled) {
                                // Freehand con hold-to-shape: il wet ink è renderizzato da
                                // InProgressStrokes; qui tracciamo i punti e la quiete della punta.
                                mode = GestureMode.INK_FREEHAND
                                freehand.start(
                                    world = startWorld,
                                    screen = startScreen,
                                    nowMs = android.os.SystemClock.uptimeMillis(),
                                )
                            }
                        }
                        EditorTool.Eraser -> {
                            if (down.type == PointerType.Stylus || down.type == PointerType.Eraser ||
                                (currentState.fingerDrawingEnabled && down.type == PointerType.Touch)
                            ) {
                                eraserCursor = down.position
                                if (currentState.eraserMode == EraserMode.LASSO) {
                                    mode = GestureMode.ERASE_LASSO
                                } else {
                                    mode = GestureMode.ERASE
                                    vm.onErasePoint(startWorld.x, startWorld.y)
                                }
                            } else {
                                mode = GestureMode.PAN
                            }
                        }
                        EditorTool.Select -> {
                            // Le maniglie rispondono solo se la selezione non contiene elementi bloccati.
                            val selectionLocked = vm.selectionHasLocked()
                            val isSingleText = !selectionLocked && vm.isSingleTextSelection()
                            val allowFreeSides = !selectionLocked && vm.selectionAllowsFreeSideResize()
                            val handle = if (selectionLocked) {
                                null
                            } else {
                                hitHandle(down.position, currentState, density, isSingleText, allowFreeSides, ::toScreen)
                            }
                            val connectorPortHit = if (handle == null && !selectionLocked && vm.isSingleConnectableSelection()) {
                                hitConnectorPort(down.position, currentState, density, ::toScreen)
                            } else {
                                null
                            }
                            when {
                                handle == HandleKind.ROTATE -> {
                                    mode = GestureMode.ROTATE
                                    vm.beginTransform()
                                    currentState.selectionBounds?.let { b ->
                                        rotateCenter = Offset((b.minX + b.maxX) / 2f, (b.minY + b.maxY) / 2f)
                                        rotateStartAngle = atan2(startWorld.y - rotateCenter.y, startWorld.x - rotateCenter.x)
                                    }
                                }
                                handle != null -> {
                                    mode = GestureMode.RESIZE
                                    vm.beginTransform()
                                    resizeHandle = handle
                                    // Bounds ORIGINALI: il denominatore della scala è la
                                    // dimensione della forma, non l'offset del punto di
                                    // grab (piccolo → scala esplosiva, forma deformata).
                                    resizeBounds = currentState.selectionBounds
                                    resizeAnchor = oppositeCorner(handle, currentState.selectionBounds)
                                }
                                connectorPortHit != null -> {
                                    down.consume()
                                    connectSourceId = currentState.selection.firstOrNull()
                                    connectTargetId = null
                                    connectorDrag = Triple(connectorPortHit, down.position, null)
                                    mode = GestureMode.CONNECT
                                }
                                currentState.selectMode == SelectMode.LASSO -> {
                                    // Lazo: dentro il riquadro della selezione attiva si
                                    // trascina l'intero gruppo (drag-to-move), anche sul
                                    // vuoto tra i tratti; fuori si traccia un nuovo cappio.
                                    val b = currentState.selectionBounds
                                    val inside = !selectionLocked && b != null && currentState.selection.isNotEmpty() &&
                                        startWorld.x >= b.minX && startWorld.x <= b.maxX &&
                                        startWorld.y >= b.minY && startWorld.y <= b.maxY
                                    if (inside) {
                                        if (isSingleText) {
                                            val selId = currentState.selection.firstOrNull()
                                            val now = android.os.SystemClock.uptimeMillis()
                                            if (selId != null && selId == lastTextTapId && (now - lastTextTapMs) <= 400L) {
                                                editTextId = selId
                                                editTextOnRelease = true
                                            }
                                            lastTextTapId = selId
                                            lastTextTapMs = now
                                        }
                                        vm.beginTransform(includeFrameChildren = true)
                                        mode = GestureMode.MOVE
                                    } else {
                                        lastTextTapId = null
                                        mode = GestureMode.LASSO
                                    }
                                }
                                else -> {
                                    // Priorità al testo toccato (anche se sovrapposto a una forma o dentro un
                                    // gruppo inserito dalla Libreria) così si può sempre modificare con un tap.
                                    val textHit = vm.hitTestTextObject(startWorld.x, startWorld.y)
                                    val hit = textHit ?: vm.hitTestObject(startWorld.x, startWorld.y)
                                    val b = currentState.selectionBounds
                                    val insideSelection = !selectionLocked && b != null && currentState.selection.isNotEmpty() &&
                                        startWorld.x >= b.minX && startWorld.x <= b.maxX &&
                                        startWorld.y >= b.minY && startWorld.y <= b.maxY
                                    if (hit == null && insideSelection) {
                                        // Drag-to-move del gruppo anche sul vuoto interno
                                        // al riquadro; un tap senza movimento invece deseleziona.
                                        lastTextTapId = null
                                        clearSelectionOnRelease = true
                                        vm.beginTransform(includeFrameChildren = true)
                                        mode = GestureMode.MOVE
                                    } else if (hit != null) {
                                        val alreadySelected = hit in currentState.selection
                                        val isMultiSelected = currentState.selection.size > 1
                                        val isText = textHit != null || vm.textObjectOf(hit) != null
                                        val now = android.os.SystemClock.uptimeMillis()
                                        val isDoubleTap = isText && hit == lastTextTapId && (now - lastTextTapMs) <= 450L
                                        lastTextTapId = if (isText) hit else null
                                        lastTextTapMs = if (isText) now else 0L
                                        if (alreadySelected && isMultiSelected && !isDoubleTap) {
                                            // Mantieni la selezione multipla ("Seleziona tutto" / gruppo) e sposta tutto insieme!
                                            vm.beginTransform(includeFrameChildren = true)
                                            mode = GestureMode.MOVE
                                        } else if (isText && (alreadySelected || isDoubleTap)) {
                                            // Trascinando il corpo si sposta la casella;
                                            // tap su testo già selezionato o doppio tap apre l'editor.
                                            vm.select(hit)
                                            editTextId = hit
                                            editTextOnRelease = true
                                            vm.beginTransform(includeFrameChildren = true)
                                            mode = GestureMode.MOVE
                                        } else {
                                            vm.select(hit)
                                            vm.beginTransform(includeFrameChildren = true)
                                            mode = GestureMode.MOVE
                                        }
                                    } else {
                                        // Nessun oggetto sbloccato sotto il tocco: controlla se è stato
                                        // toccato un elemento bloccato (così l'utente può sbloccarlo).
                                        val lockedHit = vm.hitTestObject(startWorld.x, startWorld.y, includeLocked = true)
                                        if (lockedHit != null && !vm.isPdfPageObject(lockedHit)) {
                                            lastTextTapId = null
                                            vm.select(lockedHit, allowLocked = true)
                                            mode = GestureMode.NONE
                                        } else if (down.type == PointerType.Touch) {
                                            // Freccia + dito sul vuoto o su pagina PDF bloccata:
                                            // trascinamento = pan della tela; tap breve su PDF bloccato = seleziona per sbloccare;
                                            // tap breve sul vuoto = deseleziona.
                                            down.consume()
                                            lastTextTapId = null
                                            selectLockedPdfOnTapId = lockedHit
                                            clearSelectionOnRelease = lockedHit == null
                                            mode = GestureMode.PAN
                                        } else if (lockedHit != null) {
                                            // Stilo su pagina PDF bloccata: tap seleziona il PDF per sbloccarlo,
                                            // drag traccia selezione rettangolare sopra il PDF.
                                            lastTextTapId = null
                                            selectLockedPdfOnTapId = lockedHit
                                            marqueeEndWorld = startWorld
                                            marqueeRect = androidx.compose.ui.geometry.Rect(startScreen, startScreen)
                                            mode = GestureMode.MARQUEE
                                        } else {
                                            // Freccia + stilo sul vuoto: selezione quadrata (marquee);
                                            // tap senza trascinamento deseleziona.
                                            lastTextTapId = null
                                            marqueeEndWorld = startWorld
                                            marqueeRect = androidx.compose.ui.geometry.Rect(startScreen, startScreen)
                                            mode = GestureMode.MARQUEE
                                        }
                                    }
                                }
                            }
                        }
                        EditorTool.Text -> mode = GestureMode.TAP_TEXT
                        EditorTool.Image -> mode = GestureMode.TAP_IMAGE
                        is EditorTool.Shape -> {
                            // Le forme si disegnano con stilo/mouse (o anche con 1 dito se abilitato in Impostazioni).
                            if (down.type == PointerType.Touch && !currentState.fingerDrawingEnabled) {
                                down.consume()
                                mode = GestureMode.PAN
                            } else {
                                mode = GestureMode.SHAPE
                            }
                        }
                        EditorTool.Laser -> {
                            down.consume()
                            hoverCursor = null
                            wetView.value?.cancelUnfinishedStrokes()
                            if (down.type == PointerType.Touch && !currentState.fingerDrawingEnabled) {
                                mode = GestureMode.PAN
                            } else {
                                val nowMs = android.os.SystemClock.uptimeMillis()
                                val trail = LaserTrailStroke(
                                    mutableListOf(LaserTrailPoint(startWorld.x, startWorld.y, nowMs)),
                                    currentState.laserColorArgb,
                                )
                                laserTrails.add(trail)
                                activeLaserTrail = trail
                                laserAnimActive = true
                                laserTick++
                                mode = GestureMode.LASER
                            }
                        }
                        EditorTool.Tape -> {
                            down.consume()
                            hoverCursor = null
                            wetView.value?.cancelUnfinishedStrokes()
                            if (down.type == PointerType.Touch && !currentState.fingerDrawingEnabled) {
                                mode = GestureMode.PAN
                            } else {
                                tapePreview = Pair(startScreen, startScreen)
                                shapeEndWorld = startWorld
                                mode = GestureMode.TAPE
                            }
                        }
                    }

                    if (mode == GestureMode.PAN && down.type == PointerType.Touch) {
                        prevCentroid = down.position
                        prevFingerCount = 1
                        // Long-press col dito sopra una pagina PDF o un'immagine con OCR -> selezione testo (Copia/Evidenzia/Traduci).
                        if (vm.selectableTextTargetAt(startWorld.x, startWorld.y) != null) {
                            pdfLongPressJob = longPressScope.launch {
                                kotlinx.coroutines.delay(420L)
                                pdfLongPressTriggered = true
                                clearPdfSelectionOnRelease = false
                                hostView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                                vm.startPdfTextSelectionAt(startWorld.x, startWorld.y)
                            }
                        }
                    }

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (pdfLongPressTriggered && mode == GestureMode.PAN) {
                            mode = GestureMode.PDF_TEXT_DRAG
                        }
                        // Hold-to-shape: se il monitor di quiete ha già snappable la
                        // forma (penna ferma), passa alla manipolazione live.
                        if (mode == GestureMode.INK_FREEHAND && heldPreview != null) {
                            mode = GestureMode.SHAPE_HOLD
                        }
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        lastPosition = pressed.last().position
                        val styluses = pressed.filter { it.type == PointerType.Stylus }
                        val fingers = pressed.filter { it.type == PointerType.Touch }
                        val allowTouchToInk = !currentState.presentationMode &&
                            currentState.fingerDrawingEnabled &&
                            tool is EditorTool.Ink &&
                            mode != GestureMode.PAN &&
                            mode != GestureMode.INK_RULER &&
                            mode != GestureMode.RULER_MOVE &&
                            mode != GestureMode.RULER_ROTATE &&
                            mode != GestureMode.HL_STRAIGHT &&
                            fingers.size < 2 &&
                            styluses.isEmpty()
                        event.changes.forEach { change ->
                            if (change.type == PointerType.Touch) {
                                if (!allowTouchToInk) change.consume()
                            } else if (currentState.presentationMode || tool !is EditorTool.Ink || mode == GestureMode.INK_RULER || mode == GestureMode.RULER_MOVE || mode == GestureMode.RULER_ROTATE) {
                                change.consume()
                            }
                        }
                        if (pdfLongPressJob != null && !pdfLongPressTriggered) {
                            val moved = (lastPosition - startScreen).getDistance() > maxOf(TAP_SLOP_PX, 16f * density)
                            if (moved || fingers.size >= 2 || styluses.isNotEmpty()) {
                                pdfLongPressJob?.cancel()
                                pdfLongPressJob = null
                            }
                        }

                        if (fingers.size >= 2) {
                            hadMultiTouch = true
                            overscrollPull = 0f
                        }
                        if (fingers.size >= 2 && mode != GestureMode.PAN) {
                            cancelToolGesture()
                            mode = GestureMode.PAN
                            prevCentroid = null
                            prevSpread = 0f
                        }

                        when (mode) {
                            GestureMode.PAN -> {
                                val panPointers = fingers
                                if (panPointers.isNotEmpty()) {
                                    // Cambio numero di dita (es. pinch → pan con un
                                    // dito): azzera il riferimento per evitare salti
                                    // o blocchi del pan dopo lo zoom.
                                    if (panPointers.size != prevFingerCount) {
                                        prevCentroid = null
                                        prevSpread = 0f
                                        if (panPointers.size >= 2 || prevFingerCount >= 2) {
                                            hadMultiTouch = true
                                            overscrollPull = 0f
                                        }
                                    }
                                    prevFingerCount = panPointers.size
                                    val centroid = panPointers.fold(Offset.Zero) { acc, c -> acc + c.position } /
                                        panPointers.size.toFloat()
                                    val spread = panPointers.fold(0f) { acc, c ->
                                        acc + (c.position - centroid).getDistance()
                                    }
                                    val prev = prevCentroid
                                    if (prev != null) {
                                        val delta = centroid - prev
                                        val zoomFactor = if (prevSpread > 0f && spread > 0f) spread / prevSpread else 1f
                                        val prevPanY = vm.uiState.value.panY
                                        vm.onGesture(centroid.x, centroid.y, delta.x, delta.y, zoomFactor)
                                        // Pull-to-add-page: SOLO con 1 singolo dito in scorrimento
                                        // verticale puro oltre il bordo inferiore (MAI in Presentazione o durante/dopo pinch!).
                                        if (currentState.presentationMode || panPointers.size >= 2 || hadMultiTouch || kotlin.math.abs(zoomFactor - 1f) >= 0.005f) {
                                            overscrollPull = 0f
                                        } else if (currentState.canvasType == com.notebelle.core.model.CanvasType.PAGED) {
                                            val newPanY = vm.uiState.value.panY
                                            val verticalDrag = kotlin.math.abs(delta.y) > kotlin.math.abs(delta.x) * 1.25f
                                            if (delta.y < -1.0f && verticalDrag && newPanY >= prevPanY - 0.5f) {
                                                overscrollPull += -delta.y
                                            } else if (delta.y > 0f) {
                                                overscrollPull = 0f
                                            }
                                        }
                                    }
                                    prevCentroid = centroid
                                    prevSpread = spread
                                }
                            }
                            GestureMode.ERASE -> {
                                pressed
                                    .filter {
                                        it.type == PointerType.Stylus ||
                                            it.type == PointerType.Eraser ||
                                            (currentState.fingerDrawingEnabled && it.type == PointerType.Touch)
                                    }
                                    .forEach { change ->
                                        val world = toWorld(change.position)
                                        vm.onErasePoint(world.x, world.y)
                                        eraserCursor = change.position
                                    }
                            }
                            GestureMode.RULER_MOVE -> {
                                val change = pressed.firstOrNull() ?: continue
                                val k = currentState.zoom * density
                                if (k > 0f) {
                                    val delta = change.position - rulerPrevPos
                                    vm.moveRuler(delta.x / k, delta.y / k)
                                }
                                rulerPrevPos = change.position
                            }
                            GestureMode.RULER_ROTATE -> {
                                val change = pressed.firstOrNull() ?: continue
                                val world = toWorld(change.position)
                                val angle = atan2(world.y - currentState.rulerAnchorY, world.x - currentState.rulerAnchorX)
                                vm.rotateRuler(angle - rulerPrevAngle)
                                rulerPrevAngle = angle
                            }
                            GestureMode.INK_RULER -> {
                                val change = styluses.firstOrNull() ?: pressed.firstOrNull() ?: continue
                                rulerPreview = Pair(startScreen, change.position)
                            }
                            GestureMode.HL_STRAIGHT -> {
                                val change = pressed.firstOrNull() ?: continue
                                // Linea dritta live con aggancio magnetico a 0°/90°:
                                // si blocca quando è dritta rispetto all'inizio, ma si libera
                                // appena si supera la soglia angolare.
                                val prevAxis = straightSnapAxis
                                val snapped = StraightLineSnapper.snap(
                                    startX = startScreen.x,
                                    startY = startScreen.y,
                                    rawEndX = change.position.x,
                                    rawEndY = change.position.y,
                                    currentAxis = prevAxis,
                                    minDistancePx = 10f * density,
                                )
                                straightSnapAxis = snapped.axis
                                if (snapped.axis != StraightSnapAxis.NONE && snapped.axis != prevAxis) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                straightPreview = Pair(startScreen, Offset(snapped.endX, snapped.endY))
                            }
                            GestureMode.INK_FREEHAND -> {
                                // Accumula i punti mondo per il riconoscimento hold-to-shape
                                // direttamente nell'holder (O(1) per campione, zero copie).
                                val now = android.os.SystemClock.uptimeMillis()
                                val drawPointers = if (styluses.isNotEmpty()) {
                                    styluses
                                } else if (currentState.fingerDrawingEnabled && fingers.size == 1) {
                                    fingers
                                } else {
                                    emptyList()
                                }
                                drawPointers.forEach { change ->
                                    freehand.addPoint(toWorld(change.position), change.position, now)
                                }
                            }
                            GestureMode.SHAPE_HOLD -> {
                                val change = pressed.firstOrNull() ?: continue
                                val hp = heldPreview ?: continue
                                // Linea/freccia: l'estremità segue la punta (angolo e
                                // lunghezza). Forme chiuse: traslazione rispetto al
                                // punto di grab partendo dalla bbox riconosciuta;
                                // mai estremo = punta, che per una forma chiusa
                                // coincide con l'inizio e collassava il quadrato.
                                heldPreview = if (hp.kind == ShapeKind.LINE || hp.kind == ShapeKind.ARROW) {
                                    hp.copy(end = change.position)
                                } else {
                                    val delta = change.position - holdGrabTip
                                    hp.copy(end = Offset(holdEnd.x + delta.x, holdEnd.y + delta.y))
                                }
                            }
                            GestureMode.MOVE -> {
                                val change = pressed.firstOrNull() ?: continue
                                val world = toWorld(change.position)
                                vm.previewMove(world.x - startWorld.x, world.y - startWorld.y)
                            }
                            GestureMode.RESIZE -> {
                                val change = pressed.firstOrNull() ?: continue
                                val world = toWorld(change.position)
                                val b = resizeBounds ?: continue
                                val handle = resizeHandle ?: continue
                                if (vm.isSingleTextSelection()) {
                                    when (handle) {
                                        HandleKind.E -> vm.previewTextSideResize(isLeftEdge = false, world.x, world.y)
                                        HandleKind.W -> vm.previewTextSideResize(isLeftEdge = true, world.x, world.y)
                                        HandleKind.NW, HandleKind.NE, HandleKind.SE, HandleKind.SW -> {
                                            val corner = cornerOf(handle, b)
                                            vm.previewTextCornerResize(
                                                anchorWorldX = resizeAnchor.x,
                                                anchorWorldY = resizeAnchor.y,
                                                cornerWorldX = corner.x,
                                                cornerWorldY = corner.y,
                                                curWorldX = world.x,
                                                curWorldY = world.y,
                                                isLeftCorner = handle == HandleKind.NW || handle == HandleKind.SW,
                                                isTopCorner = handle == HandleKind.NW || handle == HandleKind.NE,
                                            )
                                        }
                                        else -> Unit
                                    }
                                    continue
                                }
                                when (handle) {
                                    HandleKind.NW, HandleKind.NE, HandleKind.SE, HandleKind.SW -> {
                                        // Angoli: ridimensionamento PROPORZIONALE con proiezione
                                        // con segno sulla diagonale originale (niente rimbalzo se
                                        // si trascina oltre l'ancora opposta).
                                        val corner = cornerOf(handle, b)
                                        val diag = corner - resizeAnchor
                                        val len2 = diag.x * diag.x + diag.y * diag.y
                                        val curVec = world - resizeAnchor
                                        val uniform = if (len2 > 1e-3f) {
                                            ((curVec.x * diag.x + curVec.y * diag.y) / len2).coerceAtLeast(0.05f)
                                        } else {
                                            1f
                                        }
                                        vm.previewResize(resizeAnchor.x, resizeAnchor.y, uniform, uniform)
                                    }
                                    // Lati: un solo asse. Il trascinamento laterale non
                                    // deve mai allungare l'altro asse (forma "lunghissima").
                                    HandleKind.N -> vm.previewResize(
                                        resizeAnchor.x, resizeAnchor.y, 1f,
                                        axisScale(world.y, resizeAnchor.y, b.minY, negative = true),
                                    )
                                    HandleKind.S -> vm.previewResize(
                                        resizeAnchor.x, resizeAnchor.y, 1f,
                                        axisScale(world.y, resizeAnchor.y, b.maxY, negative = false),
                                    )
                                    HandleKind.W -> vm.previewResize(
                                        resizeAnchor.x, resizeAnchor.y,
                                        axisScale(world.x, resizeAnchor.x, b.minX, negative = true), 1f,
                                    )
                                    HandleKind.E -> vm.previewResize(
                                        resizeAnchor.x, resizeAnchor.y,
                                        axisScale(world.x, resizeAnchor.x, b.maxX, negative = false), 1f,
                                    )
                                    else -> Unit
                                }
                            }
                            GestureMode.ROTATE -> {
                                val change = pressed.firstOrNull() ?: continue
                                val world = toWorld(change.position)
                                val angle = atan2(world.y - rotateCenter.y, world.x - rotateCenter.x)
                                vm.previewRotate(rotateCenter.x, rotateCenter.y, angle - rotateStartAngle)
                            }
                            GestureMode.LASSO -> {
                                val change = pressed.firstOrNull() ?: continue
                                val world = toWorld(change.position)
                                lasso.add(world)
                                lassoPoints = lasso.map { toScreen(it.x, it.y) }
                            }
                            GestureMode.MARQUEE -> {
                                val change = pressed.firstOrNull() ?: continue
                                marqueeEndWorld = toWorld(change.position)
                                val a = toScreen(startWorld.x, startWorld.y)
                                val b = change.position
                                marqueeRect = androidx.compose.ui.geometry.Rect(
                                    minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y),
                                )
                            }
                            GestureMode.ERASE_LASSO -> {
                                val change = pressed.firstOrNull() ?: continue
                                val world = toWorld(change.position)
                                eraserCursor = change.position
                                lasso.add(world)
                                lassoPoints = lasso.map { toScreen(it.x, it.y) }
                                vm.previewEraseLasso(lasso.map { Pair(it.x, it.y) })
                            }
                            GestureMode.PDF_HANDLE_START -> {
                                val change = pressed.firstOrNull() ?: continue
                                val world = toWorld(change.position)
                                vm.updatePdfTextSelectionHandle(isStartHandle = true, worldX = world.x, worldY = world.y)
                            }
                            GestureMode.PDF_HANDLE_END, GestureMode.PDF_TEXT_DRAG -> {
                                val change = pressed.firstOrNull() ?: continue
                                val world = toWorld(change.position)
                                vm.updatePdfTextSelectionHandle(isStartHandle = false, worldX = world.x, worldY = world.y)
                            }
                            GestureMode.SHAPE -> {
                                val change = pressed.firstOrNull() ?: continue
                                val world = toWorld(change.position)
                                shapePreview = Pair(startScreen, change.position)
                                shapeEndWorld = world
                            }
                            GestureMode.TAPE -> {
                                val change = pressed.firstOrNull() ?: continue
                                val world = toWorld(change.position)
                                tapePreview = Pair(startScreen, change.position)
                                shapeEndWorld = world
                            }
                            GestureMode.CROP_STICKER -> {
                                val change = pressed.firstOrNull() ?: continue
                                marqueeEndWorld = toWorld(change.position)
                                val a = toScreen(startWorld.x, startWorld.y)
                                val b = change.position
                                marqueeRect = androidx.compose.ui.geometry.Rect(
                                    minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y),
                                )
                            }
                            GestureMode.CONNECT -> {
                                val change = pressed.firstOrNull() ?: continue
                                val world = toWorld(change.position)
                                val src = connectSourceId
                                val hitTarget = if (src != null) vm.connectableTargetAt(world.x, world.y, src) else null
                                connectTargetId = hitTarget?.first
                                val anchorStart = connectorDrag?.first ?: startScreen
                                connectorDrag = Triple(anchorStart, change.position, hitTarget?.second)
                            }
                            GestureMode.LASER -> {
                                val change = pressed.firstOrNull() ?: continue
                                val nowMs = android.os.SystemClock.uptimeMillis()
                                val trail = activeLaserTrail
                                if (trail != null) {
                                    change.historical.forEach { hist ->
                                        val hw = toWorld(hist.position)
                                        trail.points.add(LaserTrailPoint(hw.x, hw.y, nowMs))
                                    }
                                    val world = toWorld(change.position)
                                    trail.points.add(LaserTrailPoint(world.x, world.y, nowMs))
                                    laserAnimActive = true
                                    laserTick++
                                }
                            }
                            GestureMode.TEMP_PEN -> {
                                val change = pressed.firstOrNull() ?: continue
                                val nowMs = android.os.SystemClock.uptimeMillis()
                                val dt = (nowMs - tempStrokeStartMs).coerceAtLeast(1L)
                                change.historical.forEach { hist ->
                                    val hw = toWorld(hist.position)
                                    liveTempPoints.add(StrokePoint(hw.x, hw.y, dt, change.pressure.coerceIn(0.2f, 1f)))
                                }
                                val world = toWorld(change.position)
                                liveTempPoints.add(StrokePoint(world.x, world.y, dt, change.pressure.coerceIn(0.2f, 1f)))
                                liveTempRev++
                            }
                            else -> Unit
                        }
                    }

                    pdfLongPressJob?.cancel()
                    pdfLongPressJob = null
                    rulerPreview = null
                    eraserCursor = null
                    straightPreview = null
                    freehand.stop()
                    // Pull-to-add-page: rilascio oltre la soglia → nuova pagina in coda.
                    // Gesto deliberato sempre attivo; scrivere con la penna non crea
                    // mai pagine (quello è governato da "aggiunta automatica", OFF).
                    if (!currentState.presentationMode &&
                        !hadMultiTouch &&
                        overscrollPull >= 80f * density &&
                        currentState.canvasType == com.notebelle.core.model.CanvasType.PAGED
                    ) {
                        vm.addPage()
                    }
                    overscrollPull = 0f
                    val endWorld = shapeEndWorld
                    when (mode) {
                        GestureMode.PAN -> {
                            val moved = (startScreen - lastPosition).getDistance() > maxOf(TAP_SLOP_PX, 12f * density)
                            if (!moved && !pdfLongPressTriggered) {
                                val tapeToggled = !currentState.presentationMode &&
                                    vm.toggleStudyTapeAt(startWorld.x, startWorld.y)
                                if (!tapeToggled) {
                                    val audioJumped = vm.isAudioSyncSessionActive() &&
                                        vm.seekAudioForStrokeAt(startWorld.x, startWorld.y)
                                    if (!audioJumped) {
                                        val lockedPdf = selectLockedPdfOnTapId
                                        if (lockedPdf != null) {
                                            vm.select(lockedPdf, allowLocked = true)
                                        } else if (clearSelectionOnRelease) {
                                            vm.clearSelection()
                                        }
                                        if (clearPdfSelectionOnRelease) vm.clearPdfTextSelection()
                                    }
                                }
                            }
                        }
                        GestureMode.ERASE -> vm.onEraseEnd()
                        GestureMode.ERASE_LASSO -> {
                            vm.eraseByLasso(lasso.map { Pair(it.x, it.y) })
                            lassoPoints = emptyList()
                        }
                        GestureMode.INK_RULER -> {
                            val endW = toWorld(lastPosition)
                            vm.addRulerStroke(startWorld.x, startWorld.y, endW.x, endW.y)
                        }
                        GestureMode.HL_STRAIGHT -> {
                            val finalSnapped = StraightLineSnapper.snap(
                                startX = startScreen.x,
                                startY = startScreen.y,
                                rawEndX = lastPosition.x,
                                rawEndY = lastPosition.y,
                                currentAxis = straightSnapAxis,
                                minDistancePx = 10f * density,
                            )
                            val endW = toWorld(Offset(finalSnapped.endX, finalSnapped.endY))
                            vm.addStraightHighlighter(startWorld.x, startWorld.y, endW.x, endW.y)
                        }
                        GestureMode.SHAPE_HOLD -> commitHeldPreview()
                        GestureMode.MOVE, GestureMode.RESIZE, GestureMode.ROTATE -> {
                            vm.commitTransform()
                            val moved = (startScreen - lastPosition).getDistance() > maxOf(TAP_SLOP_PX, 12f * density)
                            // Tap senza trascinamento su una casella di testo già
                            // selezionata (o doppio tap): apre l'editor inline.
                            if (mode == GestureMode.MOVE && editTextOnRelease && editTextId != null) {
                                if (!moved) {
                                    lastTextTapId = null
                                    currentOnEditText(editTextId)
                                }
                            } else if (mode == GestureMode.MOVE && clearSelectionOnRelease && !moved) {
                                vm.clearSelection()
                            } else if (mode == GestureMode.MOVE && !moved && currentState.audioPanelOpen) {
                                vm.seekAudioForStrokeAt(startWorld.x, startWorld.y)
                            }
                        }
                        GestureMode.LASSO -> {
                            vm.selectByLasso(lasso.map { Pair(it.x, it.y) })
                            lassoPoints = emptyList()
                        }
                        GestureMode.MARQUEE -> {
                            val moved = (startScreen - lastPosition).getDistance() > maxOf(TAP_SLOP_PX, 12f * density)
                            marqueeRect = null
                            // Il rilascio può avvenire oltre l'ultimo MOVE: il rect
                            // deve chiudersi sul punto di UP, non sull'ultimo campionato.
                            marqueeEndWorld = toWorld(lastPosition)
                            if (moved) {
                                vm.selectInRect(
                                    com.notebelle.core.model.Bounds(
                                        minOf(startWorld.x, marqueeEndWorld.x), minOf(startWorld.y, marqueeEndWorld.y),
                                        maxOf(startWorld.x, marqueeEndWorld.x), maxOf(startWorld.y, marqueeEndWorld.y),
                                    ),
                                )
                            } else if (selectLockedPdfOnTapId != null) {
                                vm.select(selectLockedPdfOnTapId, allowLocked = true)
                            } else {
                                vm.clearSelection()
                            }
                        }
                        GestureMode.SHAPE -> {
                            shapePreview = null
                            if (endWorld != null && tool is EditorTool.Shape) {
                                vm.addShape(tool.kind, startWorld.x, startWorld.y, endWorld.x, endWorld.y)
                            }
                        }
                        GestureMode.TAPE -> {
                            tapePreview = null
                            val moved = (startScreen - lastPosition).getDistance() > maxOf(TAP_SLOP_PX, 12f * density)
                            if (!moved) {
                                vm.toggleStudyTapeAt(startWorld.x, startWorld.y)
                            } else if (endWorld != null) {
                                vm.addStudyTape(startWorld.x, startWorld.y, endWorld.x, endWorld.y)
                            }
                        }
                        GestureMode.CROP_STICKER -> {
                            marqueeRect = null
                            val endW = toWorld(lastPosition)
                            val cropBounds = Bounds(
                                minOf(startWorld.x, endW.x),
                                minOf(startWorld.y, endW.y),
                                maxOf(startWorld.x, endW.x),
                                maxOf(startWorld.y, endW.y),
                            )
                            vm.setCropStickerMode(false)
                            if ((cropBounds.maxX - cropBounds.minX) >= 12f && (cropBounds.maxY - cropBounds.minY) >= 12f) {
                                currentOnCropStickerRegion(cropBounds, null)
                            }
                        }
                        GestureMode.CONNECT -> {
                            connectorDrag = null
                            val src = connectSourceId
                            val dst = connectTargetId
                            connectSourceId = null
                            connectTargetId = null
                            if (src != null && dst != null && src != dst) {
                                vm.addConnector(src, dst)
                            }
                        }
                        GestureMode.TEMP_PEN -> {
                            val committed = liveTempPoints.toList()
                            liveTempPoints.clear()
                            liveTempRev++
                            if (committed.size >= 2) {
                                vm.addPresentationTempStroke(
                                    points = committed,
                                    colorArgb = currentState.presentationTempPenColorArgb,
                                    width = currentState.presentationTempPenWidth,
                                )
                            }
                        }
                        GestureMode.LASER -> Unit
                        GestureMode.TAP_TEXT -> {
                            val moved = (startScreen - lastPosition).getDistance() > maxOf(TAP_SLOP_PX, 12f * density)
                            if (!moved) {
                                val hitText = vm.hitTestTextObject(startWorld.x, startWorld.y)
                                if (hitText != null) {
                                    vm.select(hitText)
                                    currentOnEditText(hitText)
                                } else {
                                    currentOnTextTap(startWorld.x, startWorld.y)
                                }
                            }
                        }
                        GestureMode.TAP_IMAGE -> {
                            val moved = (startScreen - lastPosition).getDistance() > TAP_SLOP_PX
                            if (!moved) currentOnImageTap(startWorld.x, startWorld.y)
                        }
                        GestureMode.TAP_EDIT_TEXT -> {
                            val moved = (startScreen - lastPosition).getDistance() > TAP_SLOP_PX
                            if (!moved) editTextId?.let { currentOnEditText(it) }
                        }
                        else -> Unit
                    }
                    // Fallback: forma snappata durante l'hold ma rilascio senza
                    // movimento successivo → committa comunque la forma.
                    commitHeldPreview()
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE")
            val version = cacheVersion
            @Suppress("UNUSED_VARIABLE")
            val observedSeq = currentState.sceneSeq
            @Suppress("UNUSED_VARIABLE")
            val observedStrokes = currentState.renderStrokes
            @Suppress("UNUSED_VARIABLE")
            val observedObjects = currentState.renderObjects
            if (currentState.canvasType == com.notebelle.core.model.CanvasType.INFINITE) {
                // Infinito: fondo del colore carta scelto + pattern con righe adattive.
                drawRect(Color(currentState.paperColor.paperArgb))
                drawBackgroundPattern(currentState, density, Color(currentState.paperColor.lineArgb))
            } else {
                drawPages(currentState, density, newPageIndex, pageAppear.value)
            }
            val s = currentState.zoom * density
            screenMatrix.setScale(s, s)
            screenMatrix.postTranslate(currentState.panX, currentState.panY)
            val viewport = Bounds(
                minX = -currentState.panX / s,
                minY = -currentState.panY / s,
                maxX = (size.width - currentState.panX) / s,
                maxY = (size.height - currentState.panY) / s,
            )
            val previewActive = currentState.transformPreview.isNotEmpty() || currentState.objectPreview.isNotEmpty()
            // Cache oggetti: il bitmap si usa SOLO se allineato al contenuto
            // corrente. Prima veniva disegnato incondizionatamente: dopo una
            // cancellazione multipla gli elementi eliminati restavano visibili
            // come fantasmi finché un zoom/pan non forzava la rigenerazione.
            val isDarkPaper = currentState.paperColor == com.notebelle.core.model.PaperColor.DARK
            // Blit bilineare fluido anche durante pinch-zoom/pan finché il bitmap
            // copre la viewport (coerente con waitForZoomSettle e DryLayerCache);
            // al settle rigenera nitido alla risoluzione corrente.
            val objectCoversViewport = objectCache.bitmap != null && bitmapCoversViewport(
                objectCache.zoom, objectCache.panX, objectCache.panY,
                objectCache.width, objectCache.height, ObjectLayerCache.MARGIN_PX,
                currentState.zoom, currentState.panX, currentState.panY,
                size.width.toInt(), size.height.toInt(), density,
            )
            val curObjErase = if (currentState.erasePreview.isEmpty() || currentState.renderObjects.isEmpty()) {
                emptySet()
            } else {
                currentState.renderObjects.mapNotNullTo(HashSet()) { o -> o.id.takeIf { it in currentState.erasePreview } }
            }
            val objectCacheCurrent = objectCache.bitmap != null && !previewActive &&
                objectCache.objectsRef == currentState.renderObjects &&
                objectCache.editingTextId == currentState.editingTextId &&
                objectCache.erasePreview == curObjErase &&
                objectCache.darkPaper == isDarkPaper &&
                objectCoversViewport
            if (objectCacheCurrent) {
                drawObjectLayer(objectCache, currentState.panX, currentState.panY, currentState.zoom)
            } else {
                val drawObjects = vm.visibleObjectsFor(viewport)
                if (drawObjects.isNotEmpty()) {
                    val byId = drawObjects.associateBy { it.id }
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.withMatrix(screenMatrix) {
                            for (obj in drawObjects) {
                                if (obj.id in currentState.erasePreview) continue
                                if (obj.id == currentState.editingTextId) continue
                                if (!previewActive && !ObjectGeometry.boundsOf(obj, byId).intersects(viewport)) continue
                                // renderObjects porta già la transform di preview.
                                objectRenderer.draw(canvas.nativeCanvas, obj, byId, darkPaper = isDarkPaper, scalePxPerWorld = currentState.zoom * density, visibleWorld = viewport)
                            }
                        }
                    }
                }
            }
            // Il bitmap raster si usa SOLO quando i tratti già rasterizzati sono ancora
            // validi (identica istanza `===`, non in erasePreview/handoffPending) e il
            // bitmap copre la viewport.
            val erasing = currentState.erasePreview.isNotEmpty()
            // Evita di allocare due HashMap O(N) sul Main thread a ogni frame quando
            // il riferimento alla lista di tratti non è cambiato (hover/pan/zoom/idle).
            val dryInstancesUnchanged = if (dryCache.strokesRef === currentState.renderStrokes) {
                true
            } else {
                val prev = dryCache.strokesRef
                if (prev == null) {
                    false
                } else {
                    val prevById = prev.associateBy { it.objectId }
                    val curById = currentState.renderStrokes.associateBy { it.objectId }
                    dryCache.renderedIds.all {
                        val cur = curById[it]
                        cur != null && cur === prevById[it]
                    }
                }
            }
            // Consente aggiornamenti puramente additivi (dopo handoffPending e in attesa
            // della regen incrementale) senza mai ricadere nel fallback saveLayer globale
            // sulla matita accumulata; undo/erase/transform invalidano invece subito.
            val renderedClean = dryInstancesUnchanged &&
                dryCache.renderedIds.none { it in currentState.erasePreview || it in handoffPending }
            val sceneSeqAligned = dryCache.sceneSeq == currentState.sceneSeq ||
                (dryCache.bitmap != null && renderedClean)
            // Blit bilineare fluido anche durante zoom/pan (inclusa la matita, Opzione 2-A)
            // finché il bitmap copre la viewport; al settle rigenera nitido con mipmap.
            val dryCoversViewport = dryCache.bitmap != null && bitmapCoversViewport(
                dryCache.zoom, dryCache.panX, dryCache.panY,
                dryCache.width, dryCache.height, DryLayerCache.MARGIN_PX,
                currentState.zoom, currentState.panX, currentState.panY,
                size.width.toInt(), size.height.toInt(), density,
            )
            val dryCameraAligned = dryCache.bitmap != null && !erasing && !previewActive &&
                sceneSeqAligned && dryCoversViewport && dryInstancesUnchanged
            if (dryCameraAligned && dryCache.strokesRef === currentState.renderStrokes &&
                dryCache.handoffPending == handoffPending
            ) {
                drawDryLayer(dryCache, currentState.panX, currentState.panY, currentState.zoom)
            } else if (dryCameraAligned) {
                // Bitmap allineato alla camera ma con tratti nuovi non ancora
                // rasterizzati: blit del bitmap esistente + solo i tratti nuovi in vettoriale.
                drawDryLayer(dryCache, currentState.panX, currentState.panY, currentState.zoom)
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    native.withMatrix(screenMatrix) {
                        for (renderStroke in currentState.renderStrokes) {
                            if (renderStroke.objectId in dryCache.renderedIds) continue
                            if (renderStroke.objectId in handoffPending) continue
                            if (renderStroke.objectId in currentState.erasePreview) continue
                            if (renderStroke.bounds.intersects(viewport)) {
                                inkRenderer.drawStroke(native, renderStroke, screenMatrix)
                            }
                        }
                    }
                }
            } else {
                // Fallback vettoriale (zoom-out oltre copertura bitmap, pan veloce,
                // erase, preview): interroga in modo sincrono visibleStrokesFor così
                // nessun tratto dentro viewport sparisce (zero pop-in fin dal 1° frame).
                val drawStrokes = vm.visibleStrokesFor(viewport)
                if (drawStrokes.isNotEmpty()) {
                    val hasHighlighter = drawStrokes.any {
                        it.isHighlighter && it.objectId !in handoffPending && it.objectId !in currentState.erasePreview
                    }
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        // Invariante §3.5.4: saveLayer isolato necessario solo quando ci sono
                        // evidenziatori (multiply non deve fondersi con la carta/tra loro).
                        // Per sole penne/matite evitiamo l'allocazione offscreen full-screen.
                        val layer = if (hasHighlighter) native.saveLayer(null, null) else -1
                        native.withMatrix(screenMatrix) {
                            for (renderStroke in drawStrokes) {
                                if (renderStroke.objectId in handoffPending) continue
                                if (renderStroke.objectId in currentState.erasePreview) continue
                                inkRenderer.drawStroke(native, renderStroke, screenMatrix)
                            }
                        }
                        if (layer >= 0) native.restoreToCount(layer)
                    }
                }
            }
            // Anteprima opacizzata in TUTTE le modalità gomma (tratto/frammenti/
            // lazzo): gli elementi da cancellare restano visibili sbiaditi in
            // tempo reale, eliminati definitivamente solo al rilascio.
            if (currentState.erasePreview.isNotEmpty()) {
                val s = currentState.zoom * density
                screenMatrix.setScale(s, s)
                screenMatrix.postTranslate(currentState.panX, currentState.panY)
                val erasedStrokes = currentState.renderStrokes.filter { it.objectId in currentState.erasePreview }
                val erasedObjects = currentState.renderObjects.filter { it.id in currentState.erasePreview }
                val byId = if (erasedObjects.isNotEmpty()) currentState.renderObjects.associateBy { it.id } else emptyMap()
                // Rettangolo stretto in coordinate schermo sugli elementi in anteprima:
                // evita di allocare un offscreen full-screen 2560x1600 a ogni frame gomma.
                var minX = Float.POSITIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var maxY = Float.NEGATIVE_INFINITY
                for (rs in erasedStrokes) {
                    val b = rs.bounds
                    if (b.minX < minX) minX = b.minX
                    if (b.minY < minY) minY = b.minY
                    if (b.maxX > maxX) maxX = b.maxX
                    if (b.maxY > maxY) maxY = b.maxY
                }
                for (obj in erasedObjects) {
                    val b = ObjectGeometry.boundsOf(obj, byId)
                    if (b.minX < minX) minX = b.minX
                    if (b.minY < minY) minY = b.minY
                    if (b.maxX > maxX) maxX = b.maxX
                    if (b.maxY > maxY) maxY = b.maxY
                }
                if (minX <= maxX && minY <= maxY) {
                    val pad = 8f * density
                    val eraseRect = android.graphics.RectF(
                        (minX * s + currentState.panX - pad).coerceIn(0f, size.width),
                        (minY * s + currentState.panY - pad).coerceIn(0f, size.height),
                        (maxX * s + currentState.panX + pad).coerceIn(0f, size.width),
                        (maxY * s + currentState.panY + pad).coerceIn(0f, size.height),
                    )
                    if (!eraseRect.isEmpty) {
                        drawIntoCanvas { canvas ->
                            val native = canvas.nativeCanvas
                            val layer = native.saveLayer(eraseRect, eraseFadePaint)
                            native.withMatrix(screenMatrix) {
                                erasedStrokes.forEach { rs -> inkRenderer.drawStroke(native, rs, screenMatrix) }
                                erasedObjects.forEach { obj ->
                                    objectRenderer.draw(native, obj, byId, darkPaper = isDarkPaper, scalePxPerWorld = s, visibleWorld = viewport)
                                }
                            }
                            native.restoreToCount(layer)
                        }
                    }
                }
                // Frammenti sopravvissuti ridisegnati normali sopra la parte
                // sbiadita: si vede esattamente la porzione che verrà eliminata.
                if (currentState.eraseFragments.isNotEmpty()) {
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.withMatrix(screenMatrix) {
                            for (rs in currentState.eraseFragments) {
                                if (rs.bounds.intersects(viewport)) {
                                    inkRenderer.drawStroke(canvas.nativeCanvas, rs, screenMatrix)
                                }
                            }
                        }
                    }
                }
            }
            // Maschera fuori-pagina: copre col fondo neutro l'inchiostro dry oltre
            // i bordi dei fogli. Gli overlay UI sono nel layer superiore (sopra il
            // wet ink) così restano visibili anche fuori pagina.
            drawOutsidePageMask(currentState, density)
        }
        // InProgressStrokesView resta sempre montata per preservare la surface
        // front-buffer V33 e il `handoffScope`: cambiare strumento entro 2 frame
        // dal rilascio o attivare Hold-to-Shape non interrompe l'handoff wet→dry.
        val currentBrush by rememberUpdatedState(activeBrush)
        val handoffScope = androidx.compose.runtime.rememberCoroutineScope()
        LaunchedEffect(activeBrush == null) {
            if (activeBrush == null) {
                wetView.value?.cancelUnfinishedStrokes()
            }
        }
        fun buildWetMask(st: EditorUiState): android.graphics.Path {
            val mask = android.graphics.Path()
            barMask?.let { mask.addRect(it.left, it.top, it.right, it.bottom, android.graphics.Path.Direction.CW) }
            if (st.canvasType == com.notebelle.core.model.CanvasType.PAGED &&
                st.viewportWidthPx > 0 && st.viewportHeightPx > 0
            ) {
                val setup = st.pageSetup ?: com.notebelle.core.model.PageSetup()
                val columns = if (st.gridColumns > 0) st.gridColumns
                    else com.notebelle.engine.document.PageLayout.gridColumns(st.viewportWidthPx, 1f, density, setup)
                val k = st.zoom * density
                val region = android.graphics.Region(0, 0, st.viewportWidthPx, st.viewportHeightPx)
                for (i in 0 until st.pageCount) {
                    val r = com.notebelle.engine.document.PageLayout.pageRect(st.pageLayoutMode, setup, i, columns)
                    val pageRegion = android.graphics.Region(
                        (r.minX * k + st.panX).toInt(), (r.minY * k + st.panY).toInt(),
                        (r.maxX * k + st.panX).toInt(), (r.maxY * k + st.panY).toInt(),
                    )
                    region.op(pageRegion, android.graphics.Region.Op.DIFFERENCE)
                }
                mask.op(region.boundaryPath, android.graphics.Path.Op.UNION)
            }
            return mask
        }
        val androidPointerToWorld = remember(state.zoom, state.panX, state.panY, density) {
            android.graphics.Matrix().apply {
                val s = 1f / (state.zoom * density)
                setValues(floatArrayOf(s, 0f, -state.panX * s, 0f, s, -state.panY * s, 0f, 0f, 1f))
            }
        }
        val worldTransformState = rememberUpdatedState(androidPointerToWorld)
        androidx.compose.ui.viewinterop.AndroidView(
            modifier = Modifier
                .fillMaxSize()
                // Feed del wet ink: loop pointerInput come il wrapper InProgressStrokes
                // (pass Main). Il solo pointerInteropFilter smette di dispatchare quando
                // un secondo pointer (palmo) viene consumato dal parent nel pass Initial.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val idMap = HashMap<PointerId, Int>()
                        val active = HashMap<PointerId, Pair<androidx.ink.authoring.InProgressStrokeId, Int>>()
                        stylusTracking.resetFallback()
                        fun canFeedWetInk(type: PointerType): Boolean =
                            type == PointerType.Stylus || (currentState.fingerDrawingEnabled && type == PointerType.Touch)
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val view = wetView.value ?: return@awaitEachGesture
                                val original = event.motionEvent ?: return@awaitEachGesture
                                val brush = currentBrush
                                for (change in event.changes) {
                                    if (change.changedToDownIgnoreConsumed() && canFeedWetInk(change.type)) {
                                        idMap[change.id] = original.getPointerId(original.actionIndex)
                                    }
                                }
                                // WP4c fallback velocità→spessore: pressione simulata dalla
                                // velocità (lento=più spesso) quando il toggle è attivo.
                                var pressureOverride: Float? = null
                                if (currentState.velocityFallback) {
                                    val ch = event.changes.firstOrNull { it.pressed && canFeedWetInk(it.type) }
                                    if (ch != null) {
                                        val now = android.os.SystemClock.uptimeMillis()
                                        val lp = stylusTracking.fallbackLastPos
                                        if (lp != null) {
                                            val dt = now - stylusTracking.fallbackLastTimeMs
                                            pressureOverride = com.notebelle.engine.ink.StylusInput.velocityToPressure(
                                                (ch.position - lp).getDistance(),
                                                dt,
                                            )
                                        }
                                        stylusTracking.fallbackLastPos = ch.position
                                        stylusTracking.fallbackLastTimeMs = now
                                    } else {
                                        stylusTracking.resetFallback()
                                    }
                                } else {
                                    stylusTracking.resetFallback()
                                }
                                val local = obtainLocalMotionEvent(
                                    event, idMap, currentState.pressureGamma, pressureOverride,
                                )
                                if (local == null) {
                                    if (event.changes.none { it.pressed }) return@awaitEachGesture
                                    continue
                                }
                                // WP4 coda-gomma: i pointer ERASER / tasto mappato ERASER_HOLD non
                                // alimentano il wet ink (li gestisce il ramo gomma). Se il
                                // tasto viene premuto a metà tratto, annulla subito il wet
                                // attivo così non resta inchiostro congelato sullo schermo.
                                if (isEraserButtonActionActive(
                                        original,
                                        currentState.stylusPrimaryAction,
                                        currentState.stylusSecondaryAction,
                                        currentState.stylusKeyEraserHeld,
                                    )
                                ) {
                                    if (active.isNotEmpty()) {
                                        active.values.forEach { (id, _) ->
                                            view.cancelStroke(id, local)
                                            pendingPatternStrokes.removeAll { it.strokeId == id }
                                        }
                                        active.clear()
                                    }
                                    if (livePatternPoints.isNotEmpty()) {
                                        livePatternPoints.clear()
                                        livePatternSpec = null
                                    }
                                    stylusTracking.resetFallback()
                                    local.recycle()
                                    if (event.changes.none { it.pressed }) return@awaitEachGesture
                                    continue
                                }
                                try {
                                    if (brush == null) {
                                        if (active.isNotEmpty()) {
                                            active.values.forEach { (id, _) ->
                                                view.cancelStroke(id, local)
                                                pendingPatternStrokes.removeAll { it.strokeId == id }
                                            }
                                            active.clear()
                                        }
                                        if (livePatternPoints.isNotEmpty()) {
                                            livePatternPoints.clear()
                                            livePatternSpec = null
                                        }
                                    } else {
                                        val stPattern = vm.uiState.value
                                        val isLiveCustomPattern = stPattern.strokePattern != com.notebelle.core.model.StrokePattern.SOLID &&
                                            ((stPattern.tool as? EditorTool.Ink)?.brush == com.notebelle.core.model.BrushType.PEN ||
                                                (stPattern.tool as? EditorTool.Ink)?.brush == com.notebelle.core.model.BrushType.PENCIL)
                                        fun effectivePressure(raw: Float): Float =
                                            (pressureOverride ?: com.notebelle.engine.ink.StylusInput.applyGamma(raw, currentState.pressureGamma))
                                                .coerceIn(0f, 1f)
                                        for (change in event.changes) {
                                            val act = active[change.id]
                                            if (!canFeedWetInk(change.type)) {
                                                if (act != null) {
                                                    view.cancelStroke(act.first, local)
                                                    pendingPatternStrokes.removeAll { it.strokeId == act.first }
                                                    active.remove(change.id)
                                                }
                                                continue
                                            }
                                            val mePid = idMap[change.id] ?: continue
                                            if (act != null && change.isConsumed) {
                                                view.cancelStroke(act.first, local)
                                                pendingPatternStrokes.removeAll { it.strokeId == act.first }
                                                active.remove(change.id)
                                                if (isLiveCustomPattern || livePatternSpec != null) {
                                                    livePatternPoints.clear()
                                                    livePatternSpec = null
                                                }
                                                continue
                                            }
                                            when {
                                                change.changedToDown() -> {
                                                    // Blocco scrittura fuori pagina (PAGED): il tratto
                                                    // parte solo se il tocco è dentro un foglio.
                                                    val st = vm.uiState.value
                                                    val k = st.zoom * density
                                                    val wx = (change.position.x - st.panX) / k
                                                    val wy = (change.position.y - st.panY) / k
                                                    if (vm.isInsidePage(wx, wy)) {
                                                        if (wetMaskDirty[0]) {
                                                            view.maskPath = buildWetMask(currentState)
                                                            wetMaskDirty[0] = false
                                                        }
                                                        val id = view.startStroke(local, mePid, brush, worldTransformState.value)
                                                        active[change.id] = id to mePid
                                                        if (isLiveCustomPattern) {
                                                            livePatternPoints.clear()
                                                            livePatternSpec = EditorViewModel.StrokePatternOverride(
                                                                pattern = stPattern.strokePattern,
                                                                colorArgb = stPattern.colorArgb,
                                                                opacity = stPattern.brushOpacity,
                                                            )
                                                            livePatternBrushSize = stPattern.brushSize
                                                            livePatternPoints.add(
                                                                com.notebelle.core.model.StrokePoint(
                                                                    wx, wy, change.uptimeMillis, effectivePressure(change.pressure),
                                                                ),
                                                            )
                                                        } else {
                                                            livePatternSpec = null
                                                        }
                                                    }
                                                    change.consume()
                                                }
                                                act != null && change.changedToUpIgnoreConsumed() -> {
                                                    active.remove(change.id)
                                                    val systemCanceled = original.actionMasked == android.view.MotionEvent.ACTION_CANCEL ||
                                                        (original.flags and android.view.MotionEvent.FLAG_CANCELED) != 0
                                                    if (change.isConsumed || systemCanceled) {
                                                        view.cancelStroke(act.first, local)
                                                        pendingPatternStrokes.removeAll { it.strokeId == act.first }
                                                    } else {
                                                        view.finishStroke(local, act.second, act.first)
                                                        val capturedSpec = livePatternSpec
                                                        if (capturedSpec != null && livePatternPoints.size >= 2) {
                                                            pendingPatternStrokes.add(
                                                                PendingPatternStroke(
                                                                    strokeId = act.first,
                                                                    points = livePatternPoints.toList(),
                                                                    pattern = capturedSpec.pattern,
                                                                    colorArgb = capturedSpec.colorArgb,
                                                                    brushSize = livePatternBrushSize,
                                                                    brushOpacity = capturedSpec.opacity,
                                                                ),
                                                            )
                                                        }
                                                    }
                                                    livePatternPoints.clear()
                                                    livePatternSpec = null
                                                    change.consume()
                                                }
                                                change.positionChanged() -> {
                                                    val st = vm.uiState.value
                                                    val k = st.zoom * density
                                                    val wx = (change.position.x - st.panX) / k
                                                    val wy = (change.position.y - st.panY) / k
                                                    val pNow = effectivePressure(change.pressure)
                                                    fun appendHistoricalAndCurrent() {
                                                        if (livePatternSpec == null) return
                                                        for (h in change.historical) {
                                                            val hwx = (h.position.x - st.panX) / k
                                                            val hwy = (h.position.y - st.panY) / k
                                                            livePatternPoints.add(
                                                                com.notebelle.core.model.StrokePoint(
                                                                    hwx, hwy, h.uptimeMillis, pNow,
                                                                ),
                                                            )
                                                        }
                                                        livePatternPoints.add(
                                                            com.notebelle.core.model.StrokePoint(
                                                                wx, wy, change.uptimeMillis, pNow,
                                                            ),
                                                        )
                                                    }
                                                    if (st.autoAddPage) {
                                                        if (act != null) {
                                                            view.addToStroke(local, act.second, act.first, null)
                                                            appendHistoricalAndCurrent()
                                                        }
                                                    } else {
                                                        if (vm.isInsidePage(wx, wy)) {
                                                            if (act != null) {
                                                                view.addToStroke(local, act.second, act.first, null)
                                                                appendHistoricalAndCurrent()
                                                            } else if (!change.isConsumed && canFeedWetInk(change.type)) {
                                                                val id = view.startStroke(local, mePid, brush, worldTransformState.value)
                                                                active[change.id] = id to mePid
                                                                if (isLiveCustomPattern) {
                                                                    livePatternPoints.clear()
                                                                    livePatternSpec = EditorViewModel.StrokePatternOverride(
                                                                        pattern = stPattern.strokePattern,
                                                                        colorArgb = stPattern.colorArgb,
                                                                        opacity = stPattern.brushOpacity,
                                                                    )
                                                                    livePatternBrushSize = stPattern.brushSize
                                                                    livePatternPoints.add(
                                                                        com.notebelle.core.model.StrokePoint(
                                                                            wx, wy, change.uptimeMillis, pNow,
                                                                        ),
                                                                    )
                                                                }
                                                            }
                                                        } else if (act != null) {
                                                            view.finishStroke(local, act.second, act.first)
                                                            active.remove(change.id)
                                                            val capturedSpec = livePatternSpec
                                                            if (capturedSpec != null && livePatternPoints.size >= 2) {
                                                                pendingPatternStrokes.add(
                                                                    PendingPatternStroke(
                                                                        strokeId = act.first,
                                                                        points = livePatternPoints.toList(),
                                                                        pattern = capturedSpec.pattern,
                                                                        colorArgb = capturedSpec.colorArgb,
                                                                        brushSize = livePatternBrushSize,
                                                                        brushOpacity = capturedSpec.opacity,
                                                                    ),
                                                                )
                                                            }
                                                            livePatternPoints.clear()
                                                            livePatternSpec = null
                                                        }
                                                    }
                                                    change.consume()
                                                }
                                            }
                                        }
                                    }
                                } finally {
                                    local.recycle()
                                }
                                if (event.changes.none { it.pressed }) {
                                    return@awaitEachGesture
                                }
                            }
                        } finally {
                            // Garanzia anti-puntini congelati: se un qualsiasi tratto wet non è
                            // stato chiuso/cancellato prima dell'uscita dalla gesture (es. palmo,
                            // tocco dito o interruzione sistema), lo annulla subito dal front-buffer.
                            if (active.isNotEmpty()) {
                                wetView.value?.cancelUnfinishedStrokes()
                                active.clear()
                            }
                            livePatternPoints.clear()
                            livePatternSpec = null
                            stylusTracking.resetFallback()
                        }
                    }
                }
                // Solo dispatch non bufferizzato (latenza stilo), come il wrapper.
                .pointerInteropFilter { event ->
                    val primaryAction = com.notebelle.core.model.StylusButtonAction.fromStored(currentState.stylusPrimaryAction)
                    val secondaryAction = com.notebelle.core.model.StylusButtonAction.fromStored(currentState.stylusSecondaryAction)
                    val eraserActive = isEraserButtonActionActive(
                        event,
                        currentState.stylusPrimaryAction,
                        currentState.stylusSecondaryAction,
                        currentState.stylusKeyEraserHeld,
                    )
                    // WP4 hover: aggiorna il cursore hover (stylus o retro gomma, non finger)
                    // e la posizione live della penna per aprire l'Arc Menu esattamente sotto la punta.
                    val isStylusEvent = event.getToolType(event.actionIndex) == android.view.MotionEvent.TOOL_TYPE_STYLUS ||
                        event.getToolType(event.actionIndex) == android.view.MotionEvent.TOOL_TYPE_ERASER
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_HOVER_MOVE,
                        android.view.MotionEvent.ACTION_HOVER_ENTER,
                        -> if (com.notebelle.engine.ink.StylusInput.isStylusHover(event)) {
                            val pos = Offset(event.x, event.y)
                            hoverCursor = HoverCursorState(
                                position = pos,
                                isEraser = eraserActive,
                            )
                            currentOnStylusPosition(pos)
                        }
                        android.view.MotionEvent.ACTION_DOWN,
                        android.view.MotionEvent.ACTION_MOVE,
                        -> {
                            hoverCursor = null
                            if (isStylusEvent) currentOnStylusPosition(Offset(event.x, event.y))
                        }
                        android.view.MotionEvent.ACTION_HOVER_EXIT -> {
                            hoverCursor = null
                            currentOnStylusPosition(null)
                        }
                    }
                    // WP4a: capability del pennino dal dispatch MotionEvent.
                    if (event.getToolType(event.actionIndex) == android.view.MotionEvent.TOOL_TYPE_STYLUS ||
                        event.getToolType(event.actionIndex) == android.view.MotionEvent.TOOL_TYPE_ERASER
                    ) {
                        vm.updateStylusCapabilities(event)
                    }
                    // WP4e: traccia i pulsanti configurabili (primary + secondary/tertiary).
                    val primary = (event.buttonState and android.view.MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
                    val secondary = (event.buttonState and (android.view.MotionEvent.BUTTON_STYLUS_SECONDARY or android.view.MotionEvent.BUTTON_TERTIARY)) != 0
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_UP,
                        android.view.MotionEvent.ACTION_CANCEL,
                        android.view.MotionEvent.ACTION_HOVER_EXIT,
                        -> {
                            stylusTracking.eraserButtonHeld = currentState.stylusKeyEraserHeld
                            stylusTracking.primaryRawHeld = false
                            stylusTracking.secondaryRawHeld = false
                        }
                        else -> {
                            stylusTracking.eraserButtonHeld =
                                currentState.stylusKeyEraserHeld ||
                                (primary && primaryAction == com.notebelle.core.model.StylusButtonAction.ERASER_HOLD) ||
                                (secondary && secondaryAction == com.notebelle.core.model.StylusButtonAction.ERASER_HOLD)
                            if (primary && !stylusTracking.primaryRawHeld &&
                                primaryAction != com.notebelle.core.model.StylusButtonAction.ERASER_HOLD &&
                                primaryAction != com.notebelle.core.model.StylusButtonAction.NONE
                            ) {
                                vm.executeStylusButtonAction(primaryAction.storedValue)
                            }
                            if (secondary && !stylusTracking.secondaryRawHeld &&
                                secondaryAction != com.notebelle.core.model.StylusButtonAction.ERASER_HOLD &&
                                secondaryAction != com.notebelle.core.model.StylusButtonAction.NONE
                            ) {
                                vm.executeStylusButtonAction(secondaryAction.storedValue)
                            }
                            stylusTracking.primaryRawHeld = primary
                            stylusTracking.secondaryRawHeld = secondary
                        }
                    }
                    if (currentBrush != null && (isStylusEvent || currentState.fingerDrawingEnabled)) {
                        wetView.value?.requestUnbufferedDispatch(event)
                    }
                    false
                },
            factory = { ctx ->
                // Usa applicationContext per impedire a CanvasInProgressStrokesRenderHelperV33 /
                // HardwareBufferRenderer$RenderRequest di trattenere ComponentActivity dopo il detach.
                androidx.ink.authoring.InProgressStrokesView(ctx.applicationContext).apply {
                    textureBitmapStore = inkRenderer.textureStore
                    rendererFactory = {
                        androidx.ink.rendering.android.canvas.CanvasStrokeRenderer.create(inkRenderer.textureStore)
                    }
                    eagerInit()
                    maskPath = buildWetMask(currentState)
                    addFinishedStrokesListener(
                        object : androidx.ink.authoring.InProgressStrokesFinishedListener {
                            override fun onStrokesFinished(
                                finished: Map<androidx.ink.authoring.InProgressStrokeId, androidx.ink.strokes.Stroke>,
                            ) {
                                if (finished.isEmpty()) return
                                val entries = finished.entries.toList()
                                val strokeIds = finished.keys.toSet()
                                val pendingByStrokeId = pendingPatternStrokes
                                    .filter { it.strokeId in strokeIds }
                                    .associateBy { it.strokeId }
                                val overrides = entries.map { (sid, _) ->
                                    pendingByStrokeId[sid]?.let { p ->
                                        EditorViewModel.StrokePatternOverride(
                                            pattern = p.pattern,
                                            colorArgb = p.colorArgb,
                                            opacity = p.brushOpacity,
                                        )
                                    }
                                }
                                val objectIds = vm.onStrokesFinished(entries.map { it.value }, overrides).toSet()
                                val nowMs = android.os.SystemClock.uptimeMillis()
                                val isCustomPatternBatch = pendingByStrokeId.isNotEmpty()
                                if (isCustomPatternBatch) {
                                    // Per i pattern custom (Stilografica / Tratteggiato / Puntinato), il wet
                                    // SurfaceView ha alpha=0 e il tratto dry è già stato aggiunto in modo
                                    // sincrono a state.renderStrokes da vm.onStrokesFinished: rimuoviamo subito
                                    // l'overlay temporaneo nello STESSO frame senza handoffPending → 0 frame di
                                    // sovrapposizione (niente doppio alpha/cambio colore) e 0 frame di vuoto.
                                    pendingPatternStrokes.removeAll { it.strokeId in strokeIds || (nowMs - it.createdAtMs) > 1_500L }
                                    handoffScope.launch {
                                        androidx.compose.runtime.withFrameNanos { }
                                        removeFinishedStrokes(strokeIds)
                                    }
                                } else {
                                    // Tratti SOLID gestiti dal wet SurfaceView: handoff senza overlap di 2 frame.
                                    pendingPatternStrokes.removeAll { (nowMs - it.createdAtMs) > 1_500L }
                                    handoffPending = handoffPending + objectIds
                                    handoffScope.launch {
                                        androidx.compose.runtime.withFrameNanos { }
                                        androidx.compose.runtime.withFrameNanos { }
                                        handoffPending = handoffPending - objectIds
                                        removeFinishedStrokes(strokeIds)
                                    }
                                }
                            }
                        },
                    )
                    wetView.value = this
                }
            },
            update = { _ ->
                // NON riscrivere maskPath a ogni ricomposizione (es. timer registrazione/overlay):
                // mutare maskPath sul front-buffer wet ink durante tratti attivi lascia puntini
                // colorati sullo schermo. L'aggiornamento avviene solo nel LaunchedEffect sotto
                // quando cambiano davvero camera, pagine, layout o maschera barra.
            },
            onRelease = { view ->
                disposeWetView(view)
                if (wetView.value === view) wetView.value = null
            },
        )
        // Pulizia di sicurezza per eventuali pendingPatternStrokes orfani (>350 ms) così
        // nessun puntino/tratto temporaneo può mai restare sullo schermo.
        LaunchedEffect(pendingPatternStrokes.size) {
            if (pendingPatternStrokes.isNotEmpty()) {
                kotlinx.coroutines.delay(350L)
                val cutoff = android.os.SystemClock.uptimeMillis() - 300L
                pendingPatternStrokes.removeAll { it.createdAtMs < cutoff }
            }
        }
        // Aggiorna la maschera wet con debounce dopo pan/zoom (zero allocazioni Path a 120 Hz durante lo scroll!).
        // Se la punta tocca lo schermo prima degli 80 ms, startStroke() la aggiorna sincronamente al primo frame.
        LaunchedEffect(
            wetView.value,
            currentState.panX, currentState.panY, currentState.zoom,
            currentState.pageCount, currentState.pageLayoutMode, currentState.gridColumns,
            currentState.canvasType, barMask, activeBrush,
        ) {
            wetMaskDirty[0] = true
            kotlinx.coroutines.delay(80L)
            if (wetMaskDirty[0]) {
                wetView.value?.maskPath = buildWetMask(currentState)
                wetMaskDirty[0] = false
            }
        }
        // Layer superiore: maschera fuori-pagina SOPRA il wet ink (copre anche
        // l'handoff HWUI del tratto finito, che il maskPath del front-buffer non
        // maschera → niente flash di 1 frame fuori pagina al rilascio) + overlay
        // UI in primo piano (selezione, guide, lazo, pull-to-add, cursore gomma).
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawOutsidePageMask(currentState, density)
            // Fase 7A: Study Tape disegnato SOPRA i tratti e i PDF così li copre realmente.
            drawStudyTapes(currentState, density)
            drawStudyTapePreview(tapePreview, currentState, density)
            if (currentState.audioStrokeHighlightEnabled && currentState.audioHighlightStrokeIds.isNotEmpty()) {
                val k = currentState.zoom * density
                val pad = 5f * density
                for (id in currentState.audioHighlightStrokeIds) {
                    val rs = renderStrokesById[id] ?: continue
                    val left = rs.bounds.minX * k + currentState.panX - pad
                    val top = rs.bounds.minY * k + currentState.panY - pad
                    val right = rs.bounds.maxX * k + currentState.panX + pad
                    val bottom = rs.bounds.maxY * k + currentState.panY + pad
                    val w = (right - left).coerceAtLeast(12f * density)
                    val h = (bottom - top).coerceAtLeast(12f * density)
                    drawRoundRect(
                        color = Color(0x38FFB300),
                        topLeft = Offset(left, top),
                        size = androidx.compose.ui.geometry.Size(w, h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f * density, 8f * density),
                    )
                    drawRoundRect(
                        color = Color(0xCCFF8F00),
                        topLeft = Offset(left, top),
                        size = androidx.compose.ui.geometry.Size(w, h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f * density, 8f * density),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f * density),
                    )
                }
            }
            drawLinkedObjectBadges(currentState, density)
            val editingSingleText = currentState.editingTextId != null &&
                currentState.selection == setOf(currentState.editingTextId)
            if (!editingSingleText && currentState.selection.isNotEmpty()) {
                val isLockedSelection = vm.selectionHasLocked()
                val isSingleText = !isLockedSelection && currentState.selection.size == 1 && (
                    currentState.renderObjects.any {
                        it.id == currentState.selection.first() && it.payload is ObjectPayload.TextPayload
                    } || vm.isSingleTextSelection()
                )
                val allowFreeSides = !isLockedSelection && vm.selectionAllowsFreeSideResize()
                drawSelectionOverlay(currentState, density, isSingleText, allowFreeSides, isLockedSelection)
                if (!currentState.presentationMode && !isLockedSelection && vm.isSingleConnectableSelection()) {
                    drawConnectorPorts(currentState, density)
                }
            }
            // Evidenziazione temporanea sul punto esatto trovato dalla Ricerca Globale (Fase 7C)
            currentState.searchHighlightBounds?.let { hb ->
                val k = currentState.zoom * density
                val pad = 8f * density
                val left = hb.minX * k + currentState.panX - pad
                val top = hb.minY * k + currentState.panY - pad
                val w = (hb.maxX - hb.minX) * k + pad * 2f
                val h = (hb.maxY - hb.minY) * k + pad * 2f
                drawRoundRect(
                    color = Color(0xFFFFC107).copy(alpha = 0.28f),
                    topLeft = Offset(left, top),
                    size = Size(w.coerceAtLeast(24f * density), h.coerceAtLeast(20f * density)),
                    cornerRadius = CornerRadius(10f * density, 10f * density),
                )
                drawRoundRect(
                    color = Color(0xFFF57C00),
                    topLeft = Offset(left, top),
                    size = Size(w.coerceAtLeast(24f * density), h.coerceAtLeast(20f * density)),
                    cornerRadius = CornerRadius(10f * density, 10f * density),
                    style = Stroke(width = 2.5f * density),
                )
            }
            drawConnectorDragPreview(connectorDrag, currentState, density)
            drawPdfTextSelection(currentState, density)
            drawSmartGuides(currentState.guides, currentState, density)
            drawLasso(lassoPoints)
            drawMarquee(marqueeRect)
            drawShapePreview(shapePreview, currentState)
            for (pending in pendingPatternStrokes) {
                drawLivePatternStroke(
                    points = pending.points,
                    pattern = pending.pattern,
                    colorArgb = pending.colorArgb,
                    brushSize = pending.brushSize,
                    brushOpacity = pending.brushOpacity,
                    screenMatrix = screenMatrix,
                )
            }
            if (livePatternPoints.isNotEmpty()) {
                val spec = livePatternSpec
                drawLivePatternStroke(
                    points = livePatternPoints,
                    pattern = spec?.pattern ?: currentState.strokePattern,
                    colorArgb = spec?.colorArgb ?: currentState.colorArgb,
                    brushSize = if (spec != null) livePatternBrushSize else currentState.brushSize,
                    brushOpacity = spec?.opacity ?: currentState.brushOpacity,
                    screenMatrix = screenMatrix,
                )
            }
            drawStraightHighlighterPreview(rulerPreviewStroke, inkRenderer, screenMatrix)
            drawStraightHighlighterPreview(straightPreviewStroke, inkRenderer, screenMatrix)
            drawHeldShapePreview(heldPreview, currentState)
            if (currentState.rulerEnabled) drawRulerEdge(currentState, density)
            drawEraserCursor(eraserCursor, currentState, density)
            drawHoverCursor(hoverCursor, currentState, density)
            // Fase 6C: tratti temporanei di presentazione + scia Penna Laser a dissolvenza
            @Suppress("UNUSED_VARIABLE")
            val tempRevRead = liveTempRev
            if (currentState.presentationTempStrokes.isNotEmpty() || liveTempPoints.isNotEmpty()) {
                drawPresentationTempStrokes(
                    strokes = currentState.presentationTempStrokes,
                    livePoints = liveTempPoints,
                    liveColorArgb = currentState.presentationTempPenColorArgb,
                    liveWidth = currentState.presentationTempPenWidth,
                    state = currentState,
                    density = density,
                )
            }
            @Suppress("UNUSED_VARIABLE")
            val laserTickRead = laserTick
            if (laserTrails.isNotEmpty()) {
                drawLaserTrails(
                    trails = laserTrails,
                    state = currentState,
                    density = density,
                    nowMs = android.os.SystemClock.uptimeMillis(),
                )
            }
            drawPullToAddIndicator(overscrollPull, density)
        }
    }
}

// Rilascio pulito della InProgressStrokesView alla chiusura dell'editor/Activity:
// annulla/drena i tratti pendenti, scollega listener/textureStore/rendererFactory
// (che altrimenti trattengono EditorViewModel, Compose scope e InkRenderer) e
// nasconde i SurfaceView figli (View.GONE) così SurfaceHolder.surfaceDestroyed()
// chiude CanvasBufferedRendererV34 / HardwareBufferRenderer prima del detach.
private fun disposeWetView(view: androidx.ink.authoring.InProgressStrokesView) {
    runCatching { view.cancelUnfinishedStrokes() }
    runCatching { view.flush(50L, java.util.concurrent.TimeUnit.MILLISECONDS, cancelAllInProgress = true) }
    runCatching { view.clearFinishedStrokesListeners() }
    view.maskPath = null
    runCatching { view.textureBitmapStore = androidx.ink.brush.TextureBitmapStore { null } }
    runCatching { view.rendererFactory = { androidx.ink.rendering.android.canvas.CanvasStrokeRenderer.create() } }
    setSurfaceViewsVisibility(view, android.view.View.GONE)
    view.visibility = android.view.View.GONE
}

private fun setSurfaceViewsVisibility(group: android.view.ViewGroup, visibility: Int) {
    for (i in 0 until group.childCount) {
        val child = group.getChildAt(i)
        if (child is android.view.SurfaceView) {
            child.visibility = visibility
        } else if (child is android.view.ViewGroup) {
            setSurfaceViewsVisibility(child, visibility)
        }
    }
}

// Ricostruisce un MotionEvent in coordinate LOCALI alla vista, come il wrapper
// InProgressStrokes (obtainLocalMotionEvent): proprietà e pointer-id originali,
// coordinate = change.position (locali al nodo), batch storici inclusi. Serve
// perché motionEventToViewTransform è IDENTITY: il wet ink è disegnato in coord
// locali, mentre la matrice mondo va solo a startStroke per il tratto committato.
private fun obtainLocalMotionEvent(
    event: PointerEvent,
    idMap: Map<PointerId, Int>,
    gamma: Float = 1f,
    pressureOverride: Float? = null,
): android.view.MotionEvent? {
    val original = event.motionEvent ?: return null
    val count = original.pointerCount
    val props = Array(count) { android.view.MotionEvent.PointerProperties() }
    val coords = Array(count) { android.view.MotionEvent.PointerCoords() }
    val first = event.changes.firstOrNull()
    val historyCount = if (first != null) minOf(original.historySize, first.historical.size) else 0

    fun fillHistoricalCoords(h: Int) {
        for (i in 0 until count) {
            original.getPointerProperties(i, props[i])
            original.getHistoricalPointerCoords(i, h, coords[i])
            // WP4c: curva pressione applicata anche allo storico (coerenza wet).
            coords[i].pressure = pressureOverride
                ?: com.notebelle.engine.ink.StylusInput.applyGamma(coords[i].pressure, gamma)
            val mePid = original.getPointerId(i)
            val change = event.changes.firstOrNull { idMap[it.id] == mePid }
            if (change != null && h < change.historical.size) {
                coords[i].x = change.historical[h].position.x
                coords[i].y = change.historical[h].position.y
            }
        }
    }

    fun fillCurrentCoords() {
        for (i in 0 until count) {
            original.getPointerProperties(i, props[i])
            original.getPointerCoords(i, coords[i])
            // WP4c: curva pressione (gamma) sul wet ink, o override velocità.
            coords[i].pressure = pressureOverride
                ?: com.notebelle.engine.ink.StylusInput.applyGamma(coords[i].pressure, gamma)
            val mePid = original.getPointerId(i)
            val change = event.changes.firstOrNull { idMap[it.id] == mePid }
            if (change != null) {
                coords[i].x = change.position.x
                coords[i].y = change.position.y
            }
        }
    }

    if (historyCount == 0 || first == null) {
        fillCurrentCoords()
        return android.view.MotionEvent.obtain(
            original.downTime, original.eventTime, original.action, count, props, coords,
            original.metaState, original.buttonState, original.xPrecision, original.yPrecision,
            original.deviceId, original.edgeFlags, original.source, original.flags,
        )
    }

    // Ordine cronologico crescente: storico più vecchio (h = 0) → storici intermedi → corrente.
    fillHistoricalCoords(0)
    val local = android.view.MotionEvent.obtain(
        original.downTime, first.historical[0].uptimeMillis, original.action, count, props, coords,
        original.metaState, original.buttonState, original.xPrecision, original.yPrecision,
        original.deviceId, original.edgeFlags, original.source, original.flags,
    )
    for (h in 1 until historyCount) {
        fillHistoricalCoords(h)
        local.addBatch(first.historical[h].uptimeMillis, coords, original.metaState)
    }
    fillCurrentCoords()
    local.addBatch(original.eventTime, coords, original.metaState)
    return local
}

private enum class HandleKind { NW, N, NE, E, SE, S, SW, W, ROTATE }

private fun handlePositions(
    bounds: Bounds,
    isSingleText: Boolean,
    allowFreeSides: Boolean,
    density: Float,
    toScreen: (Float, Float) -> Offset,
): Map<HandleKind, Offset> {
    val l = bounds.minX
    val t = bounds.minY
    val r = bounds.maxX
    val b = bounds.maxY
    val cx = (l + r) / 2f
    val cy = (t + b) / 2f
    val rotOffset = maxOf(28f, 24f * density)
    val map = LinkedHashMap<HandleKind, Offset>(9)
    map[HandleKind.NW] = toScreen(l, t)
    if (allowFreeSides) map[HandleKind.N] = toScreen(cx, t)
    val ne = toScreen(r, t)
    map[HandleKind.NE] = ne
    if (isSingleText || allowFreeSides) map[HandleKind.E] = toScreen(r, cy)
    map[HandleKind.SE] = toScreen(r, b)
    if (allowFreeSides) map[HandleKind.S] = toScreen(cx, b)
    map[HandleKind.SW] = toScreen(l, b)
    if (isSingleText || allowFreeSides) map[HandleKind.W] = toScreen(l, cy)
    // Maniglia Ruota fuori dall'angolo NE (stile Figma/Canva): libera tutti e 4 i punti di collegamento N/E/S/W.
    map[HandleKind.ROTATE] = Offset(ne.x + rotOffset, ne.y - rotOffset)
    return map
}

private fun hitHandle(
    position: Offset,
    state: EditorUiState,
    density: Float,
    isSingleText: Boolean,
    allowFreeSides: Boolean,
    toScreen: (Float, Float) -> Offset,
): HandleKind? {
    val bounds = state.selectionBounds ?: return null
    if (state.selection.isEmpty()) return null
    val handles = handlePositions(bounds, isSingleText, allowFreeSides, density, toScreen)
    val baseRadius = maxOf(HANDLE_RADIUS_PX, 12f * density)
    return handles.entries.firstOrNull { (kind, pos) ->
        val radius = if (isSingleText && (kind == HandleKind.W || kind == HandleKind.E)) {
            maxOf(baseRadius, 20f * density)
        } else {
            baseRadius
        }
        (position - pos).getDistance() <= radius
    }?.key
}

// Corner originale della maniglia: base per la scala proporzionale degli angoli.
private fun cornerOf(handle: HandleKind, b: Bounds): Offset = when (handle) {
    HandleKind.NW -> Offset(b.minX, b.minY)
    HandleKind.NE -> Offset(b.maxX, b.minY)
    HandleKind.SE -> Offset(b.maxX, b.maxY)
    HandleKind.SW -> Offset(b.minX, b.maxY)
    else -> Offset((b.minX + b.maxX) / 2f, (b.minY + b.maxY) / 2f)
}

// Scala di un asse rispetto all'ancora, con denominatore la dimensione
// ORIGINALE della forma: robusta anche se il grab è vicino all'ancora.
private fun axisScale(cur: Float, anchor: Float, original: Float, negative: Boolean): Float {
    val denom = if (negative) anchor - original else original - anchor
    if (abs(denom) < 1e-3f) return 1f
    val numer = if (negative) anchor - cur else cur - anchor
    return numer / denom
}

private fun oppositeCorner(handle: HandleKind, bounds: Bounds?): Offset {
    val b = bounds ?: return Offset.Zero
    return when (handle) {
        HandleKind.NW -> Offset(b.maxX, b.maxY)
        HandleKind.N -> Offset((b.minX + b.maxX) / 2f, b.maxY)
        HandleKind.NE -> Offset(b.minX, b.maxY)
        HandleKind.E -> Offset(b.minX, (b.minY + b.maxY) / 2f)
        HandleKind.SE -> Offset(b.minX, b.minY)
        HandleKind.S -> Offset((b.minX + b.maxX) / 2f, b.minY)
        HandleKind.SW -> Offset(b.maxX, b.minY)
        HandleKind.W -> Offset(b.maxX, (b.minY + b.maxY) / 2f)
        HandleKind.ROTATE -> Offset((b.minX + b.maxX) / 2f, (b.minY + b.maxY) / 2f)
    }
}

// Tele PAGED: fogli A4 con pattern della carta clipperato al singolo foglio e
// bordo sottile, su un fondo neutro che li incornicia. Disposizione Verticale
// (colonna unica) o Griglia (colonne adattive a viewport). Culling per
// pagina: si disegnano solo i fogli che intersecano il viewport, con pattern
// ancorato all'origine di ciascun foglio.
private fun DrawScope.drawPages(state: EditorUiState, density: Float, newPageIndex: Int = -1, appear: Float = 1f) {
    val setup = state.pageSetup ?: com.notebelle.core.model.PageSetup()
    val columns = if (state.gridColumns > 0) state.gridColumns
        else com.notebelle.engine.document.PageLayout.gridColumns(state.viewportWidthPx, 1f, density, setup)
    val k = state.zoom * density
    drawRect(Color(0xFF303034))
    val paper = Color(state.paperColor.paperArgb)
    val border = Color(state.paperColor.lineArgb)
    for (i in 0 until state.pageCount) {
        val rect = com.notebelle.engine.document.PageLayout.pageRect(state.pageLayoutMode, setup, i, columns)
        val l = rect.minX * k + state.panX
        var t = rect.minY * k + state.panY
        val r = rect.maxX * k + state.panX
        var b = rect.maxY * k + state.panY
        if (r < 0f || b < 0f || l > size.width || t > size.height) continue
        // Nuova pagina appena creata: fade-in + slide morbido in posizione (niente scatto).
        var alpha = 1f
        var slide = 0f
        if (i == newPageIndex && appear < 1f) {
            slide = (1f - appear) * 24f * density
            t += slide
            b += slide
            alpha = appear.coerceIn(0f, 1f)
        }
        val tl = Offset(l, t)
        val sz = Size(r - l, b - t)
        drawRect(paper.copy(alpha = alpha), topLeft = tl, size = sz)
        clipRect(l, t, r, b) {
            drawBackgroundPattern(
                state = state,
                density = density,
                lineColor = Color(state.paperColor.lineArgb).copy(alpha = alpha),
                pageOriginWorld = Offset(rect.minX, rect.minY + slide / k),
                screenClip = androidx.compose.ui.geometry.Rect(l, t, r, b),
            )
        }
        drawRect(border.copy(alpha = alpha), topLeft = tl, size = sz, style = Stroke(width = 1f))
    }
}

// Maschera fuori-pagina (tele PAGED): ridisegna il fondo neutro sopra tutto ciò
// che sta fuori dai fogli, così l'inchiostro dry resta rigorosamente dentro.
private fun DrawScope.drawOutsidePageMask(state: EditorUiState, density: Float) {
    if (state.canvasType != com.notebelle.core.model.CanvasType.PAGED) return
    val setup = state.pageSetup ?: com.notebelle.core.model.PageSetup()
    val columns = if (state.gridColumns > 0) state.gridColumns
        else com.notebelle.engine.document.PageLayout.gridColumns(state.viewportWidthPx, 1f, density, setup)
    val k = state.zoom * density
    val path = android.graphics.Path()
    for (i in 0 until state.pageCount) {
        val rect = com.notebelle.engine.document.PageLayout.pageRect(state.pageLayoutMode, setup, i, columns)
        path.addRect(
            rect.minX * k + state.panX, rect.minY * k + state.panY,
            rect.maxX * k + state.panX, rect.maxY * k + state.panY,
            android.graphics.Path.Direction.CW,
        )
    }
    // Region.Op.DIFFERENCE = tutto TRANNE i fogli: ridisegna il fondo neutro fuori
    // pagina, coprendo l'inchiostro dry che sborda.
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val save = native.save()
        native.clipPath(path, android.graphics.Region.Op.DIFFERENCE)
        native.drawColor(0xFF303034.toInt())
        native.restoreToCount(save)
    }
}

// Badge visivo sugli oggetti che possiedono un link in uscita.
private fun DrawScope.drawLinkedObjectBadges(state: EditorUiState, density: Float) {
    if (state.linkedObjectIds.isEmpty()) return
    val k = state.zoom * density
    val r = 8f * density
    val badgeColor = Color(0xFF1B5FAA)
    for (id in state.linkedObjectIds) {
        val bounds = state.renderObjects.firstOrNull { it.id == id }?.transformedBounds()
            ?: state.renderStrokes.firstOrNull { it.objectId == id }?.bounds
            ?: continue
        val cx = bounds.maxX * k + state.panX
        val cy = bounds.minY * k + state.panY
        if (cx + r < 0f || cy + r < 0f || cx - r > size.width || cy - r > size.height) continue
        drawCircle(Color.White, radius = r + 1.5f * density, center = Offset(cx, cy))
        drawCircle(badgeColor, radius = r, center = Offset(cx, cy))
        val d = 3.2f * density
        drawLine(Color.White, Offset(cx - d, cy + d), Offset(cx + d, cy - d), strokeWidth = 1.6f * density)
        drawLine(Color.White, Offset(cx + d, cy - d), Offset(cx, cy - d), strokeWidth = 1.6f * density)
        drawLine(Color.White, Offset(cx + d, cy - d), Offset(cx + d, cy), strokeWidth = 1.6f * density)
    }
}

// Indicatore pull-to-add-page: cerchio con '+' che cresce col tiraggio oltre il
// bordo inferiore; verde quando si supera la soglia (rilascia per aggiungere).
private fun DrawScope.drawPullToAddIndicator(pull: Float, density: Float) {
    if (pull <= 0f) return
    val threshold = 80f * density
    val progress = (pull / threshold).coerceIn(0f, 1f)
    val ready = progress >= 1f
    val cx = size.width / 2f
    val cy = size.height - 44f * density
    // Scala elastica progressiva (leggero overshoot al raggiungimento della soglia).
    val elastic = if (ready) 1.15f else 0.6f + 0.5f * progress
    val radius = 20f * density * elastic
    val alpha = 0.35f + 0.65f * progress
    val base = if (ready) Color(0xFF2E7D32) else Color(0xFF1B5FAA)
    // Anello di aggancio visibile quando si supera la soglia (rilascia per aggiungere).
    if (ready) {
        drawCircle(Color(0xFF2E7D32).copy(alpha = 0.3f), radius = radius + 6f * density, center = Offset(cx, cy))
    }
    drawCircle(base.copy(alpha = alpha), radius = radius, center = Offset(cx, cy))
    // Icona '+' che ruota progressivamente (0→90°) e scala col tiraggio.
    val arm = 8f * density * elastic
    val angle = progress * (kotlin.math.PI / 2).toFloat()
    val cos = kotlin.math.cos(angle)
    val sin = kotlin.math.sin(angle)
    val fg = Color.White.copy(alpha = alpha)
    val sw = 3f * density
    drawLine(fg, Offset(cx - arm * cos, cy - arm * sin), Offset(cx + arm * cos, cy + arm * sin), strokeWidth = sw)
    drawLine(fg, Offset(cx + arm * sin, cy - arm * cos), Offset(cx - arm * sin, cy + arm * cos), strokeWidth = sw)
}

private fun DrawScope.drawBackgroundPattern(
    state: EditorUiState,
    density: Float,
    lineColor: Color = Color(0xFFD8D8D8),
    pageOriginWorld: Offset = Offset.Zero,
    screenClip: androidx.compose.ui.geometry.Rect? = null,
) {
    val pattern = TemplateGenerator.backgroundFor(state.template) ?: return
    val k = state.zoom * density
    val spacingPx = pattern.spacing * k
    if (spacingPx < 8f) return
    val color = lineColor
    val minScreenX = screenClip?.left?.coerceIn(0f, size.width) ?: 0f
    val minScreenY = screenClip?.top?.coerceIn(0f, size.height) ?: 0f
    val maxScreenX = screenClip?.right?.coerceIn(0f, size.width) ?: size.width
    val maxScreenY = screenClip?.bottom?.coerceIn(0f, size.height) ?: size.height
    if (maxScreenX <= minScreenX || maxScreenY <= minScreenY) return

    val minWorldX = (minScreenX - state.panX) / k
    val minWorldY = (minScreenY - state.panY) / k
    val endWorldX = (maxScreenX - state.panX) / k
    val endWorldY = (maxScreenY - state.panY) / k
    // Allinea righe, quadretti e puntini all'origine del foglio (o a (0,0) su tela infinita).
    val startWorldX = pageOriginWorld.x +
        floor((minWorldX - pageOriginWorld.x) / pattern.spacing) * pattern.spacing
    val startWorldY = pageOriginWorld.y +
        floor((minWorldY - pageOriginWorld.y) / pattern.spacing) * pattern.spacing

    when (pattern.kind) {
        BackgroundKind.RULED, BackgroundKind.WIDE_RULED -> {
            var y = startWorldY
            while (y <= endWorldY) {
                val sy = y * k + state.panY
                if (sy in minScreenY..maxScreenY) {
                    drawLine(color, Offset(minScreenX, sy), Offset(maxScreenX, sy), strokeWidth = 1f)
                }
                y += pattern.spacing
            }
        }
        BackgroundKind.GRID -> {
            var y = startWorldY
            while (y <= endWorldY) {
                val sy = y * k + state.panY
                if (sy in minScreenY..maxScreenY) {
                    drawLine(color, Offset(minScreenX, sy), Offset(maxScreenX, sy), strokeWidth = 1f)
                }
                y += pattern.spacing
            }
            var x = startWorldX
            while (x <= endWorldX) {
                val sx = x * k + state.panX
                if (sx in minScreenX..maxScreenX) {
                    drawLine(color, Offset(sx, minScreenY), Offset(sx, maxScreenY), strokeWidth = 1f)
                }
                x += pattern.spacing
            }
        }
        BackgroundKind.DOTS -> {
            var y = startWorldY
            while (y <= endWorldY) {
                val sy = y * k + state.panY
                if (sy in minScreenY..maxScreenY) {
                    var x = startWorldX
                    while (x <= endWorldX) {
                        val sx = x * k + state.panX
                        if (sx in minScreenX..maxScreenX) {
                            drawCircle(color, radius = 1.5f, center = Offset(sx, sy))
                        }
                        x += pattern.spacing
                    }
                }
                y += pattern.spacing
            }
        }
        BackgroundKind.ISOMETRIC -> {
            // Griglia isometrica: linee verticali + diagonali a ±30° allineate alla pagina.
            val step = pattern.spacing
            val tan30 = 0.57735027f
            var x = startWorldX
            while (x <= endWorldX) {
                val sx = x * k + state.panX
                if (sx in minScreenX..maxScreenX) {
                    drawLine(color, Offset(sx, minScreenY), Offset(sx, maxScreenY), strokeWidth = 1f)
                }
                x += step
            }
            val dy = step * tan30 * 2f
            val spanW = endWorldX - minWorldX
            val baseStart = pageOriginWorld.y +
                floor((minWorldY - spanW * tan30 - pageOriginWorld.y) / dy) * dy
            var y0 = baseStart
            val maxY = endWorldY + spanW * tan30
            clipRect(minScreenX, minScreenY, maxScreenX, maxScreenY) {
                while (y0 <= maxY) {
                    val syL = y0 * k + state.panY
                    val syRDown = (y0 + spanW * tan30) * k + state.panY
                    drawLine(color, Offset(minScreenX, syL), Offset(maxScreenX, syRDown), strokeWidth = 1f)
                    val syRUp = (y0 - spanW * tan30) * k + state.panY
                    drawLine(color, Offset(minScreenX, syL), Offset(maxScreenX, syRUp), strokeWidth = 1f)
                    y0 += dy
                }
            }
        }
        BackgroundKind.STAFF -> {
            // Pentagramma musicale: gruppi di 5 righi separati da spazio comodo.
            val step = pattern.spacing
            val groupStride = step * 9f
            val firstGroup = pageOriginWorld.y +
                floor((minWorldY - pageOriginWorld.y) / groupStride) * groupStride
            var base = firstGroup
            val padX = (14f * k).coerceAtMost((maxScreenX - minScreenX) * 0.1f)
            while (base <= endWorldY) {
                for (line in 0 until 5) {
                    val sy = (base + step * 2f + line * step) * k + state.panY
                    if (sy in minScreenY..maxScreenY) {
                        drawLine(color, Offset(minScreenX + padX, sy), Offset(maxScreenX - padX, sy), strokeWidth = 1.1f)
                    }
                }
                base += groupStride
            }
        }
    }
}

private fun DrawScope.drawSelectionOverlay(
    state: EditorUiState,
    density: Float,
    isSingleText: Boolean,
    allowFreeSides: Boolean,
    isLocked: Boolean = false,
) {
    val bounds = state.selectionBounds ?: return
    if (state.selection.isEmpty()) return
    val k = state.zoom * density
    val l = bounds.minX * k + state.panX
    val t = bounds.minY * k + state.panY
    val r = bounds.maxX * k + state.panX
    val b = bounds.maxY * k + state.panY
    if (isLocked) {
        val lockColor = Color(0xFFE8A33D)
        drawRect(
            lockColor,
            topLeft = Offset(l, t),
            size = Size(r - l, b - t),
            style = Stroke(
                width = 2.5f,
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f),
            ),
        )
        return
    }
    val color = Color(0xFF1B5FAA)
    drawRect(color, topLeft = Offset(l, t), size = Size(r - l, b - t), style = Stroke(width = 2f))
    val handles = handlePositions(bounds, isSingleText, allowFreeSides, density) { wx, wy -> Offset(wx * k + state.panX, wy * k + state.panY) }
    val neCorner = handles.getValue(HandleKind.NE)
    val rotate = handles.getValue(HandleKind.ROTATE)
    drawLine(
        color = color.copy(alpha = 0.55f),
        start = neCorner,
        end = rotate,
        strokeWidth = 1.6f * density.coerceAtLeast(1f),
        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5f * density, 4f * density), 0f),
    )
    val handleRadius = maxOf(7f, 5.5f * density)
    val rotateRadius = maxOf(11f, 9.5f * density)
    handles.forEach { (kind, pos) ->
        if (isSingleText && (kind == HandleKind.W || kind == HandleKind.E)) {
            val pillW = 8f * density
            val pillH = min(24f * density, max(12f * density, (b - t) * 0.7f))
            val tl = Offset(pos.x - pillW / 2f, pos.y - pillH / 2f)
            val sz = Size(pillW, pillH)
            val cr = CornerRadius(pillW / 2f, pillW / 2f)
            drawRoundRect(Color.White, topLeft = tl, size = sz, cornerRadius = cr)
            drawRoundRect(color, topLeft = tl, size = sz, cornerRadius = cr, style = Stroke(width = 2f))
        } else if (kind == HandleKind.ROTATE) {
            drawCircle(Color.White, radius = rotateRadius, center = pos)
            drawCircle(color, radius = rotateRadius, center = pos, style = Stroke(width = 2f))
            val arcR = rotateRadius * 0.52f
            drawArc(
                color = color,
                startAngle = -55f,
                sweepAngle = 275f,
                useCenter = false,
                topLeft = Offset(pos.x - arcR, pos.y - arcR),
                size = Size(arcR * 2f, arcR * 2f),
                style = Stroke(width = maxOf(1.8f, 1.5f * density), cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
            // Piccola punta della freccia di rotazione all'estremità dell'arco (-55°)
            val tipRad = Math.toRadians(-55.0)
            val tipX = pos.x + (arcR * kotlin.math.cos(tipRad)).toFloat()
            val tipY = pos.y + (arcR * kotlin.math.sin(tipRad)).toFloat()
            val barb = arcR * 0.55f
            drawLine(color, Offset(tipX, tipY), Offset(tipX - barb * 0.85f, tipY - barb * 0.1f), strokeWidth = maxOf(1.7f, 1.4f * density))
            drawLine(color, Offset(tipX, tipY), Offset(tipX + barb * 0.1f, tipY - barb * 0.85f), strokeWidth = maxOf(1.7f, 1.4f * density))
        } else {
            drawCircle(Color.White, radius = handleRadius, center = pos)
            drawCircle(color, radius = handleRadius, center = pos, style = Stroke(width = 2f))
        }
    }
}

private fun hitPdfTextHandle(
    screenPos: Offset,
    sel: PdfTextSelection,
    density: Float,
    toScreen: (Float, Float) -> Offset,
): Boolean? {
    val start = sel.startWord ?: return null
    val end = sel.endWord ?: return null
    val r = 24f * density
    val handleOffset = 10f * density
    val startCenter = toScreen(start.minX, start.maxY) + Offset(-handleOffset * 0.4f, handleOffset)
    val endCenter = toScreen(end.maxX, end.maxY) + Offset(handleOffset * 0.4f, handleOffset)
    val dStart = (screenPos - startCenter).getDistance()
    val dEnd = (screenPos - endCenter).getDistance()
    return when {
        dStart <= r && dStart <= dEnd -> true
        dEnd <= r -> false
        else -> null
    }
}

private fun DrawScope.drawPdfTextSelection(state: EditorUiState, density: Float) {
    val sel = state.pdfTextSelection ?: return
    val words = sel.selectedWords
    if (words.isEmpty()) return
    val k = state.zoom * density
    val fill = Color(0x521B5FAA)
    val accent = Color(0xFF1B5FAA)
    for (w in words) {
        val l = w.minX * k + state.panX
        val t = w.minY * k + state.panY
        val r = w.maxX * k + state.panX
        val b = w.maxY * k + state.panY
        drawRoundRect(
            color = fill,
            topLeft = Offset(l - 1f, t - 1f),
            size = Size((r - l).coerceAtLeast(2f) + 2f, (b - t).coerceAtLeast(2f) + 2f),
            cornerRadius = CornerRadius(3f * density, 3f * density),
        )
    }
    val start = sel.startWord ?: return
    val end = sel.endWord ?: return
    val handleRadius = 8.5f * density
    val handleOffset = 10f * density
    val sx = start.minX * k + state.panX
    val syTop = start.minY * k + state.panY
    val syBot = start.maxY * k + state.panY
    val ex = end.maxX * k + state.panX
    val eyTop = end.minY * k + state.panY
    val eyBot = end.maxY * k + state.panY
    drawLine(accent, Offset(sx, syTop), Offset(sx, syBot), strokeWidth = 2.5f * density)
    drawLine(accent, Offset(ex, eyTop), Offset(ex, eyBot), strokeWidth = 2.5f * density)
    val startCenter = Offset(sx - handleOffset * 0.4f, syBot + handleOffset)
    val endCenter = Offset(ex + handleOffset * 0.4f, eyBot + handleOffset)
    drawCircle(accent, radius = handleRadius, center = startCenter)
    drawCircle(Color.White, radius = handleRadius, center = startCenter, style = Stroke(width = 1.8f * density))
    drawCircle(accent, radius = handleRadius, center = endCenter)
    drawCircle(Color.White, radius = handleRadius, center = endCenter, style = Stroke(width = 1.8f * density))
}

private fun DrawScope.drawSmartGuides(guides: List<Guide>, state: EditorUiState, density: Float) {
    if (guides.isEmpty()) return
    val k = state.zoom * density
    val color = Color(0xFFFF4081)
    val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
    for (g in guides) {
        when (g) {
            is Guide.Vertical -> {
                val x = g.x * k + state.panX
                drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.5f, pathEffect = dash)
            }
            is Guide.Horizontal -> {
                val y = g.y * k + state.panY
                drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f, pathEffect = dash)
            }
        }
    }
}

private fun DrawScope.drawLasso(points: List<Offset>) {
    if (points.size < 2) return
    val path = Path()
    path.moveTo(points[0].x, points[0].y)
    points.drop(1).forEach { path.lineTo(it.x, it.y) }
    drawPath(path, Color(0xFF1B5FAA), style = Stroke(width = 2f))
}

// Rettangolo tratteggiato della selezione quadrata (freccia sul vuoto).
private fun DrawScope.drawMarquee(rect: androidx.compose.ui.geometry.Rect?) {
    if (rect == null || rect.width < 1f || rect.height < 1f) return
    drawRect(color = Color(0x331B5FAA), topLeft = rect.topLeft, size = rect.size)
    drawRect(
        color = Color(0xFF1B5FAA),
        topLeft = rect.topLeft,
        size = rect.size,
        style = Stroke(
            width = 2f,
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
        ),
    )
}

private fun DrawScope.drawRulerPreview(preview: Pair<Offset, Offset>?, state: EditorUiState) {
    if (preview == null) return
    val (start, end) = preview
    drawLine(
        color = Color(state.colorArgb),
        start = start,
        end = end,
        strokeWidth = max(1f, state.brushSize * state.zoom),
        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
    )
}

// Anteprima rubber-banding dell'evidenziatore: renderizzata con lo STESSO
// pennello e la stessa mesh del tratto committato (InkRenderer), dentro un layer
// isolato. Spessore, forma della punta e fusione multiply coincidono così con il
// rilascio: niente più cap round geometrico né spessore diverso.
private fun DrawScope.drawLivePatternStroke(
    points: List<com.notebelle.core.model.StrokePoint>,
    pattern: com.notebelle.core.model.StrokePattern,
    colorArgb: Int,
    brushSize: Float,
    brushOpacity: Float,
    screenMatrix: android.graphics.Matrix,
) {
    if (points.isEmpty()) return
    if (pattern == com.notebelle.core.model.StrokePattern.SOLID) return
    val alpha = (brushOpacity * 255f).toInt().coerceIn(0, 255)
    val argb = (colorArgb and 0x00FFFFFF) or (alpha shl 24)
    val baseW = brushSize.coerceAtLeast(1f)
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        native.withMatrix(screenMatrix) {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = argb
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = baseW
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
            }
            if (points.size == 1) {
                paint.style = android.graphics.Paint.Style.FILL
                native.drawCircle(points[0].x, points[0].y, baseW * 0.5f, paint)
                return@withMatrix
            }
            when (pattern) {
                com.notebelle.core.model.StrokePattern.DASHED,
                com.notebelle.core.model.StrokePattern.DOTTED,
                -> {
                    paint.pathEffect = if (pattern == com.notebelle.core.model.StrokePattern.DOTTED) {
                        android.graphics.DashPathEffect(floatArrayOf(0.4f, baseW * 2.1f), 0f)
                    } else {
                        android.graphics.DashPathEffect(floatArrayOf(baseW * 3.0f, baseW * 2.0f), 0f)
                    }
                    val path = android.graphics.Path().apply {
                        moveTo(points[0].x, points[0].y)
                        for (i in 1 until points.size - 1) {
                            val mx = (points[i].x + points[i + 1].x) * 0.5f
                            val my = (points[i].y + points[i + 1].y) * 0.5f
                            quadTo(points[i].x, points[i].y, mx, my)
                        }
                        lineTo(points.last().x, points.last().y)
                    }
                    native.drawPath(path, paint)
                }
                com.notebelle.core.model.StrokePattern.FOUNTAIN -> {
                    com.notebelle.engine.ink.InkRenderer.drawFountainRibbon(
                        canvas = native,
                        pts = points,
                        baseW = baseW,
                        colorArgb = colorArgb,
                        opacity = brushOpacity,
                    )
                }
                else -> Unit
            }
        }
    }
}

private fun DrawScope.drawStraightHighlighterPreview(
    preview: com.notebelle.engine.ink.RenderStroke?,
    inkRenderer: com.notebelle.engine.ink.InkRenderer,
    screenMatrix: android.graphics.Matrix,
) {
    if (preview == null) return
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        // Layer limitato ai bounds del tratto (non full-screen): l'anteprima si
        // ridisegna a ogni movimento della punta, un layer da 2560×1600 per frame
        // sarebbe costo inutile su fascia media.
        val r = android.graphics.RectF(
            preview.bounds.minX, preview.bounds.minY, preview.bounds.maxX, preview.bounds.maxY,
        )
        screenMatrix.mapRect(r)
        r.inset(-96f, -96f)
        val layer = native.saveLayer(r, null)
        native.withMatrix(screenMatrix) {
            inkRenderer.drawStroke(native, preview, screenMatrix)
        }
        native.restoreToCount(layer)
    }
}

// Anteprima della forma snapping durante l'hold (penna premuta): segue la punta.
private fun DrawScope.drawHeldShapePreview(hp: HeldPreview?, state: EditorUiState) {
    if (hp == null) return
    val strokeWidthPx = max(1f, state.brushSize * state.zoom * density)
    drawWithBoundedOpacityLayer(hp.start, hp.end, strokeWidthPx, state.brushOpacity) {
        drawShapeOutlineGeometry(hp.kind, hp.start, hp.end, Color(state.colorArgb), strokeWidthPx)
    }
}

private fun DrawScope.drawWithBoundedOpacityLayer(
    start: Offset,
    end: Offset,
    strokeWidthPx: Float,
    opacity: Float,
    block: () -> Unit,
) {
    val alpha = opacity.coerceIn(0f, 1f)
    if (alpha >= 0.999f) {
        block()
        return
    }
    val pad = max(16f, strokeWidthPx * 5f + 12f)
    val bounds = android.graphics.RectF(
        min(start.x, end.x) - pad,
        min(start.y, end.y) - pad,
        max(start.x, end.x) + pad,
        max(start.y, end.y) + pad,
    )
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val layerPaint = android.graphics.Paint().apply {
            this.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        }
        val layer = native.saveLayer(bounds, layerPaint)
        block()
        native.restoreToCount(layer)
    }
}

private fun DrawScope.drawShapeOutlineGeometry(
    kind: ShapeKind,
    start: Offset,
    end: Offset,
    color: Color,
    strokeWidthPx: Float,
    dashed: Boolean = false,
    fillColor: Color? = null,
) {
    val dashEffect = if (dashed) {
        androidx.compose.ui.graphics.PathEffect.dashPathEffect(
            floatArrayOf(strokeWidthPx * 3.2f, strokeWidthPx * 2.2f),
            0f,
        )
    } else null
    val stroke = Stroke(width = strokeWidthPx, pathEffect = dashEffect)
    when (kind) {
        ShapeKind.LINE -> drawLine(color, start, end, strokeWidth = strokeWidthPx, pathEffect = dashEffect)
        ShapeKind.ARROW -> {
            val dx = end.x - start.x
            val dy = end.y - start.y
            val len = kotlin.math.hypot(dx, dy)
            val angle = atan2(dy, dx)
            val head = minOf(max(12f, strokeWidthPx * 4.5f), len * 0.65f).coerceAtLeast(1f)
            val half = 0.42f
            val baseDist = head * kotlin.math.cos(half)
            if (len > baseDist + 0.5f) {
                val stemEnd = Offset(end.x - kotlin.math.cos(angle) * baseDist, end.y - kotlin.math.sin(angle) * baseDist)
                drawLine(color, start, stemEnd, strokeWidth = strokeWidthPx, pathEffect = dashEffect)
            }
            val a1 = angle + Math.PI.toFloat() - half
            val a2 = angle - Math.PI.toFloat() + half
            val path = Path()
            path.moveTo(end.x, end.y)
            path.lineTo(end.x + head * kotlin.math.cos(a1), end.y + head * kotlin.math.sin(a1))
            path.lineTo(end.x + head * kotlin.math.cos(a2), end.y + head * kotlin.math.sin(a2))
            path.close()
            drawPath(path, color)
        }
        ShapeKind.RECT -> {
            val tl = Offset(min(start.x, end.x), min(start.y, end.y))
            val sz = Size(abs(end.x - start.x), abs(end.y - start.y))
            fillColor?.let { drawRect(it, topLeft = tl, size = sz) }
            drawRect(color, topLeft = tl, size = sz, style = stroke)
        }
        ShapeKind.ELLIPSE -> {
            val tl = Offset(min(start.x, end.x), min(start.y, end.y))
            val sz = Size(abs(end.x - start.x), abs(end.y - start.y))
            fillColor?.let { drawOval(it, topLeft = tl, size = sz) }
            drawOval(color, topLeft = tl, size = sz, style = stroke)
        }
        ShapeKind.TRIANGLE -> {
            val l = min(start.x, end.x)
            val t = min(start.y, end.y)
            val w = abs(end.x - start.x)
            val h = abs(end.y - start.y)
            val path = Path()
            path.moveTo(l + w / 2f, t)
            path.lineTo(l + w, t + h)
            path.lineTo(l, t + h)
            path.close()
            fillColor?.let { drawPath(path, it) }
            drawPath(path, color, style = stroke)
        }
        ShapeKind.DIAMOND -> {
            val l = min(start.x, end.x)
            val t = min(start.y, end.y)
            val w = abs(end.x - start.x)
            val h = abs(end.y - start.y)
            val path = Path()
            path.moveTo(l + w / 2f, t)
            path.lineTo(l + w, t + h / 2f)
            path.lineTo(l + w / 2f, t + h)
            path.lineTo(l, t + h / 2f)
            path.close()
            fillColor?.let { drawPath(path, it) }
            drawPath(path, color, style = stroke)
        }
        ShapeKind.POLYLINE -> {
            val l = min(start.x, end.x)
            val t = min(start.y, end.y)
            val w = abs(end.x - start.x)
            val h = abs(end.y - start.y)
            val path = Path()
            path.moveTo(l + w * 0.25f, t)
            path.lineTo(l + w * 0.75f, t)
            path.lineTo(l + w, t + h * 0.5f)
            path.lineTo(l + w * 0.75f, t + h)
            path.lineTo(l + w * 0.25f, t + h)
            path.lineTo(l, t + h * 0.5f)
            path.close()
            fillColor?.let { drawPath(path, it) }
            drawPath(path, color, style = stroke)
        }
    }
}

// Righello visibile completo: fascia semitrasparente con due bordi dritti utili,
// tacche graduate su entrambi i lati, bussola centrale con lettura in gradi e
// maniglia di rotazione (manipolabile sia con dito sia con stilo).
private fun DrawScope.drawRulerEdge(state: EditorUiState, density: Float) {
    val k = state.zoom * density
    val ax = state.rulerAnchorX * k + state.panX
    val ay = state.rulerAnchorY * k + state.panY
    val dx = kotlin.math.cos(state.rulerAngle)
    val dy = kotlin.math.sin(state.rulerAngle)
    val nx = -dy
    val ny = dx
    val halfW = EditorViewModel.RULER_HALF_WIDTH_DP * density
    val len = max(size.width, size.height) * 2f
    val accent = Color(0xFF1B5FAA)

    // Corpo della fascia del righello (poligono lungo l'asse con semi-larghezza halfW).
    val bodyPath = Path().apply {
        moveTo(ax - dx * len + nx * halfW, ay - dy * len + ny * halfW)
        lineTo(ax + dx * len + nx * halfW, ay + dy * len + ny * halfW)
        lineTo(ax + dx * len - nx * halfW, ay + dy * len - ny * halfW)
        lineTo(ax - dx * len - nx * halfW, ay - dy * len - ny * halfW)
        close()
    }
    drawPath(bodyPath, Color(0x241B5FAA))
    // Linea d'asse centrale discreta + due bordi operativi nitidi.
    drawLine(
        Color(0x551B5FAA),
        Offset(ax - dx * len, ay - dy * len),
        Offset(ax + dx * len, ay + dy * len),
        strokeWidth = 1f * density,
    )
    drawLine(
        accent,
        Offset(ax - dx * len + nx * halfW, ay - dy * len + ny * halfW),
        Offset(ax + dx * len + nx * halfW, ay + dy * len + ny * halfW),
        strokeWidth = 2f * density,
    )
    drawLine(
        accent,
        Offset(ax - dx * len - nx * halfW, ay - dy * len - ny * halfW),
        Offset(ax + dx * len - nx * halfW, ay + dy * len - ny * halfW),
        strokeWidth = 2f * density,
    )

    // Tacche di misurazione perpendicolari su entrambi i bordi (ogni 10dp: corte,
    // medie ogni 5, lunghe ogni 10).
    val tickStep = 10f * density
    val maxSteps = (len / tickStep).toInt()
    for (step in -maxSteps..maxSteps) {
        val t = step * tickStep
        val cx = ax + dx * t
        val cy = ay + dy * t
        if (cx < -halfW || cx > size.width + halfW || cy < -halfW || cy > size.height + halfW) continue
        val absStep = kotlin.math.abs(step)
        val tickLen = when {
            absStep % 10 == 0 -> 12f * density
            absStep % 5 == 0 -> 8f * density
            else -> 4.5f * density
        }
        val sw = if (absStep % 10 == 0) 1.6f * density else 1f * density
        // Tacca sul bordo +halfW (rientrante verso l'interno)
        val e1x = cx + nx * halfW
        val e1y = cy + ny * halfW
        drawLine(accent, Offset(e1x, e1y), Offset(e1x - nx * tickLen, e1y - ny * tickLen), strokeWidth = sw)
        // Tacca sul bordo -halfW (rientrante verso l'interno)
        val e2x = cx - nx * halfW
        val e2y = cy - ny * halfW
        drawLine(accent, Offset(e2x, e2y), Offset(e2x + nx * tickLen, e2y + ny * tickLen), strokeWidth = sw)
    }

    val centerRadius = 12f * density
    val rotateRadius = 10f * density
    val (moveCenter, rotateCenter) = rulerHandlePositions(state, density)
    drawLine(accent, moveCenter, rotateCenter, strokeWidth = 2f * density)
    drawCircle(Color.White, radius = centerRadius, center = moveCenter)
    drawCircle(accent, radius = centerRadius, center = moveCenter, style = Stroke(width = 2f * density))
    drawCircle(Color.White, radius = rotateRadius, center = rotateCenter)
    drawCircle(accent, radius = rotateRadius, center = rotateCenter, style = Stroke(width = 2f * density))
    drawCircle(accent, radius = 3.5f * density, center = rotateCenter)

    // Indicatore dell'angolo in gradi (0–180) vicino all'ancoraggio.
    val deg = ((Math.toDegrees(state.rulerAngle.toDouble()) % 180.0) + 180.0) % 180.0
    val textPaint = android.graphics.Paint().apply {
        color = android.graphics.Color.parseColor("#1B5FAA")
        textSize = 13f * density
        isAntiAlias = true
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    drawContext.canvas.nativeCanvas.drawText("${Math.round(deg)}°", ax + 16f * density, ay - 14f * density, textPaint)
}

// Cursore della gomma: cerchio in tempo reale della dimensione esatta.
// Visibile sia con lo strumento Gomma sia con coda-gomma / tasto laterale stilo.
private fun DrawScope.drawEraserCursor(cursor: Offset?, state: EditorUiState, density: Float) {
    if (cursor == null) return
    val radius = state.eraserSize / 2f * density
    drawCircle(Color(0x221B5FAA), radius = radius, center = cursor)
    drawCircle(Color(0xFF1B5FAA), radius = radius, center = cursor, style = Stroke(width = 2f))
}

// WP4 cursore hover: cerchio della dimensione REALE su schermo del tratto (o della
// gomma, inclusi retro penna e tasto laterale) quando lo stylus è in hover.
private fun DrawScope.drawHoverCursor(hover: HoverCursorState?, state: EditorUiState, density: Float) {
    if (hover == null) return
    val radius = com.notebelle.engine.ink.StylusInput.hoverCursorRadiusPx(
        isEraserActive = hover.isEraser || state.tool == EditorTool.Eraser,
        isInkActive = state.tool is EditorTool.Ink,
        eraserSizeDp = state.eraserSize,
        brushSizeWorld = state.brushSize,
        zoom = state.zoom,
        density = density,
    ) ?: return
    if (radius < 1f) return
    drawCircle(Color(0x1A1B5FAA), radius = radius, center = hover.position)
    drawCircle(Color(0xFF1B5FAA), radius = radius, center = hover.position, style = Stroke(width = 1.5f))
}

private enum class RulerHandle { MOVE, ROTATE }

private fun rulerHandlePositions(state: EditorUiState, density: Float): Pair<Offset, Offset> {
    val k = state.zoom * density
    val ax = state.rulerAnchorX * k + state.panX
    val ay = state.rulerAnchorY * k + state.panY
    val dx = kotlin.math.cos(state.rulerAngle)
    val dy = kotlin.math.sin(state.rulerAngle)
    val rotateDist = maxOf(RULER_ROTATE_HANDLE_PX, 44f * density)
    return Offset(ax, ay) to Offset(ax - dy * rotateDist, ay + dx * rotateDist)
}

private fun hitRulerHandle(
    position: Offset,
    state: EditorUiState,
    density: Float,
    isStylus: Boolean = false,
): RulerHandle? {
    val (move, rotate) = rulerHandlePositions(state, density)
    val handleRadius = maxOf(RULER_HANDLE_RADIUS_PX, 20f * density)
    if ((position - rotate).getDistance() <= handleRadius) return RulerHandle.ROTATE
    if ((position - move).getDistance() <= handleRadius) return RulerHandle.MOVE
    if (isStylus) return null
    // Con il dito, toccare qualsiasi punto dentro la fascia del righello lo sposta.
    val k = state.zoom * density
    val ax = state.rulerAnchorX * k + state.panX
    val ay = state.rulerAnchorY * k + state.panY
    val dx = kotlin.math.cos(state.rulerAngle)
    val dy = kotlin.math.sin(state.rulerAngle)
    val dist = abs((position.x - ax) * dy - (position.y - ay) * dx)
    val bodyHalfWidth = maxOf(RULER_HANDLE_RADIUS_PX, EditorViewModel.RULER_HALF_WIDTH_DP * density)
    return if (dist <= bodyHalfWidth) RulerHandle.MOVE else null
}

private val RULER_ROTATE_HANDLE_PX = 64f
private val RULER_HANDLE_RADIUS_PX = 28f

private fun DrawScope.drawShapePreview(preview: Pair<Offset, Offset>?, state: EditorUiState) {
    if (preview == null) return
    val tool = state.tool as? EditorTool.Shape ?: return
    val (start, end) = preview
    val strokeWidthPx = max(1f, state.brushSize * state.zoom * density)
    val fillCol = if (state.shapeFillEnabled) Color(state.colorArgb).copy(alpha = 0.28f) else null
    drawWithBoundedOpacityLayer(start, end, strokeWidthPx, state.brushOpacity) {
        drawShapeOutlineGeometry(
            kind = tool.kind,
            start = start,
            end = end,
            color = Color(state.colorArgb),
            strokeWidthPx = strokeWidthPx,
            dashed = state.shapeDashed,
            fillColor = fillCol,
        )
    }
}

private fun DrawScope.drawPresentationTempStrokes(
    strokes: List<TempAnnotationStroke>,
    livePoints: List<StrokePoint>,
    liveColorArgb: Int,
    liveWidth: Float,
    state: EditorUiState,
    density: Float,
) {
    val k = state.zoom * density
    fun drawPolyline(pts: List<StrokePoint>, colorArgb: Int, widthWorld: Float) {
        if (pts.isEmpty()) return
        val col = Color(colorArgb)
        val strokePx = max(2f, widthWorld * k)
        if (pts.size == 1) {
            drawCircle(
                color = col,
                radius = strokePx / 2f,
                center = Offset(pts[0].x * k + state.panX, pts[0].y * k + state.panY),
            )
            return
        }
        val path = Path()
        path.moveTo(pts[0].x * k + state.panX, pts[0].y * k + state.panY)
        for (i in 1 until pts.size) {
            path.lineTo(pts[i].x * k + state.panX, pts[i].y * k + state.panY)
        }
        drawPath(
            path = path,
            color = col,
            style = Stroke(
                width = strokePx,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
    }
    strokes.forEach { s -> drawPolyline(s.points, s.colorArgb, s.width) }
    if (livePoints.isNotEmpty()) {
        drawPolyline(livePoints, liveColorArgb, liveWidth)
    }
}

private fun DrawScope.drawLaserTrails(
    trails: List<LaserTrailStroke>,
    state: EditorUiState,
    density: Float,
    nowMs: Long,
) {
    val k = state.zoom * density
    val minStepPx = max(1.5f, 1.4f * density)

    for (trail in trails) {
        val rawPts = trail.points
        if (rawPts.isEmpty()) continue
        val beamColor = Color(trail.colorArgb)

        // Filtra i soli punti ancora vivi e decima micro-jitter (< 1.5dp) per curve morbide senza kinks.
        val screenPts = ArrayList<Pair<Offset, Float>>(rawPts.size)
        var lastKept: Offset? = null
        for (idx in rawPts.indices) {
            val p = rawPts[idx]
            val age = (nowMs - p.timeMs).coerceAtLeast(0L)
            val life = (1f - age.toFloat() / LASER_FADE_MS).coerceIn(0f, 1f)
            if (life <= 0.01f) continue
            val pos = Offset(p.xScreen(k, state.panX), p.yScreen(k, state.panY))
            val isLast = idx == rawPts.lastIndex
            if (lastKept == null || isLast || (pos - lastKept).getDistance() >= minStepPx) {
                screenPts.add(pos to life)
                lastKept = pos
            }
        }
        if (screenPts.isEmpty()) continue

        if (screenPts.size == 1) {
            val (pos, life) = screenPts[0]
            val alpha = life * life
            drawCircle(beamColor.copy(alpha = 0.24f * alpha), radius = 12f * density, center = pos)
            drawCircle(beamColor.copy(alpha = 0.72f * alpha), radius = 6.2f * density, center = pos)
            drawCircle(Color.White.copy(alpha = 0.96f * alpha), radius = 2.8f * density, center = pos)
            continue
        }

        // Raggruppa la scia in bande continue (max 10 bande) costruite come curve di Bézier quadratiche:
        // ogni banda è un unico Path continuo con StrokeJoin.Round e StrokeCap.Butt sulle giunzioni interne
        // (zero sovrapposizione di cappucci tondi = zero effetto "puntini"!).
        val m = screenPts.size
        val bandCount = min(10, max(1, (m - 1) / 3))
        data class LaserBand(val path: Path, val life: Float, val isFirst: Boolean, val isLast: Boolean)
        val bands = ArrayList<LaserBand>(bandCount)

        // Calcola i punti medi tra vertici consecutivi per giuntare perfettamente le Bézier tra bande adiacenti.
        fun mid(i: Int): Offset {
            val a = screenPts[i].first
            val b = screenPts[i + 1].first
            return Offset((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
        }

        val totalSegs = m - 1
        for (bIdx in 0 until bandCount) {
            val segStart = (bIdx * totalSegs) / bandCount
            val segEnd = ((bIdx + 1) * totalSegs) / bandCount
            if (segEnd <= segStart) continue

            val path = Path()
            val startPos = if (segStart == 0) screenPts[0].first else mid(segStart - 1)
            path.moveTo(startPos.x, startPos.y)
            for (s in segStart until segEnd) {
                val ctrl = screenPts[s].first
                val nextMid = if (s == totalSegs - 1) screenPts[m - 1].first else mid(s)
                if (s == 0 && segStart == 0) {
                    path.lineTo(nextMid.x, nextMid.y)
                } else {
                    path.quadraticTo(ctrl.x, ctrl.y, nextMid.x, nextMid.y)
                }
            }
            if (segEnd == totalSegs) {
                val tail = screenPts[m - 1].first
                path.lineTo(tail.x, tail.y)
            }
            val midIdx = ((segStart + segEnd) / 2).coerceIn(0, m - 1)
            bands.add(
                LaserBand(
                    path = path,
                    life = screenPts[midIdx].second,
                    isFirst = bIdx == 0,
                    isLast = bIdx == bandCount - 1,
                ),
            )
        }

        // 3 passaggi SEPARATI (alone esterno -> bagliore medio -> nucleo bianco) così il bagliore
        // non sporca né spezza mai il nucleo bianco centrale.
        val join = androidx.compose.ui.graphics.StrokeJoin.Round
        for (band in bands) {
            val alpha = band.life * band.life
            val taper = 0.40f + 0.60f * band.life
            val cap = if (band.isFirst && band.isLast) androidx.compose.ui.graphics.StrokeCap.Round
            else androidx.compose.ui.graphics.StrokeCap.Butt
            drawPath(
                path = band.path,
                color = beamColor.copy(alpha = 0.22f * alpha),
                style = Stroke(width = 14.5f * density * taper, cap = cap, join = join),
            )
        }
        for (band in bands) {
            val alpha = band.life * band.life
            val taper = 0.40f + 0.60f * band.life
            val cap = if (band.isFirst && band.isLast) androidx.compose.ui.graphics.StrokeCap.Round
            else androidx.compose.ui.graphics.StrokeCap.Butt
            drawPath(
                path = band.path,
                color = beamColor.copy(alpha = 0.58f * alpha),
                style = Stroke(width = 7.5f * density * taper, cap = cap, join = join),
            )
        }
        for (band in bands) {
            val alpha = band.life * band.life
            val taper = 0.40f + 0.60f * band.life
            val cap = if (band.isFirst && band.isLast) androidx.compose.ui.graphics.StrokeCap.Round
            else androidx.compose.ui.graphics.StrokeCap.Butt
            drawPath(
                path = band.path,
                color = Color.White.copy(alpha = 0.94f * alpha),
                style = Stroke(width = 2.8f * density * taper, cap = cap, join = join),
            )
        }

        // Punta luminosa viva sul punto più recente
        val tip = rawPts.last()
        val tipAge = (nowMs - tip.timeMs).coerceAtLeast(0L)
        if (tipAge < 260L) {
            val tipAlpha = (1f - tipAge / 260f).coerceIn(0f, 1f)
            val pos = Offset(tip.xScreen(k, state.panX), tip.yScreen(k, state.panY))
            drawCircle(beamColor.copy(alpha = 0.30f * tipAlpha), radius = 12f * density, center = pos)
            drawCircle(beamColor.copy(alpha = 0.85f * tipAlpha), radius = 6f * density, center = pos)
            drawCircle(Color.White.copy(alpha = tipAlpha), radius = 2.8f * density, center = pos)
        }
    }
}

private fun LaserTrailPoint.xScreen(k: Float, panX: Float): Float = worldX * k + panX
private fun LaserTrailPoint.yScreen(k: Float, panY: Float): Float = worldY * k + panY

private fun DrawScope.drawStudyTapes(state: EditorUiState, density: Float) {
    val tapes = state.renderObjects.filter { !it.hidden && it.payload is ObjectPayload.TapePayload }
    if (tapes.isEmpty()) return
    val k = state.zoom * density
    for (obj in tapes) {
        if (obj.id in state.erasePreview) continue
        val p = obj.payload as ObjectPayload.TapePayload
        val t = obj.transform
        val left = t.tx * k + state.panX
        val top = t.ty * k + state.panY
        val sx = kotlin.math.hypot(t.a, t.b).coerceAtLeast(1e-3f)
        val sy = kotlin.math.hypot(t.c, t.d).coerceAtLeast(1e-3f)
        val w = p.width * sx * k
        val h = p.height * sy * k
        if (left + w < 0f || top + h < 0f || left > size.width || top > size.height) continue
        val col = Color(p.colorArgb)
        val radius = CornerRadius(6f * density, 6f * density)
        if (p.revealed) {
            // Rivelato: semi-trasparente (16%) + bordo tratteggiato così si legge tutto sotto
            drawRoundRect(
                color = col.copy(alpha = 0.16f),
                topLeft = Offset(left, top),
                size = Size(w, h),
                cornerRadius = radius,
            )
            drawRoundRect(
                color = col.copy(alpha = 0.85f),
                topLeft = Offset(left, top),
                size = Size(w, h),
                cornerRadius = radius,
                style = Stroke(
                    width = 1.8f * density,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                        floatArrayOf(8f * density, 6f * density),
                    ),
                ),
            )
        } else {
            // Coperto: opaco + strisce diagonali discrete tipo masking tape
            drawRoundRect(
                color = col.copy(alpha = 0.97f),
                topLeft = Offset(left, top),
                size = Size(w, h),
                cornerRadius = radius,
            )
            clipRect(left = left, top = top, right = left + w, bottom = top + h) {
                val step = max(14f * density, h * 0.45f)
                var x = left - h
                while (x < left + w + h) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.24f),
                        start = Offset(x, top + h),
                        end = Offset(x + h * 0.7f, top),
                        strokeWidth = 3f * density,
                    )
                    x += step
                }
            }
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.18f),
                topLeft = Offset(left, top),
                size = Size(w, h),
                cornerRadius = radius,
                style = Stroke(width = 1.2f * density),
            )
        }
    }
}

private fun DrawScope.drawStudyTapePreview(
    preview: Pair<Offset, Offset>?,
    state: EditorUiState,
    density: Float,
) {
    if (preview == null) return
    val (start, end) = preview
    val dx = abs(end.x - start.x)
    val dy = abs(end.y - start.y)
    val stripH = state.tapeHeight.coerceIn(18f, 100f) * state.zoom * density
    val left = min(start.x, end.x)
    val top = if (!state.tapeRectMode) (start.y + end.y) / 2f - stripH / 2f else min(start.y, end.y)
    val w = max(dx, 24f)
    val h = if (!state.tapeRectMode) stripH else max(dy, 18f)
    val col = Color(state.tapeColorArgb)
    drawRoundRect(
        color = col.copy(alpha = 0.72f),
        topLeft = Offset(left, top),
        size = Size(w, h),
        cornerRadius = CornerRadius(6f * density, 6f * density),
    )
    drawRoundRect(
        color = col,
        topLeft = Offset(left, top),
        size = Size(w, h),
        cornerRadius = CornerRadius(6f * density, 6f * density),
        style = Stroke(width = 2f * density),
    )
}

// Fase 7B (5A): 4 pallini di aggancio esterni sui lati (N/E/S/W) dell'oggetto selezionato.
private fun connectorPortPositions(
    bounds: Bounds,
    density: Float,
    toScreen: (Float, Float) -> Offset,
): List<Offset> {
    val cx = (bounds.minX + bounds.maxX) / 2f
    val cy = (bounds.minY + bounds.maxY) / 2f
    val gap = 24f * density
    val topPt = toScreen(cx, bounds.minY)
    val rightPt = toScreen(bounds.maxX, cy)
    val bottomPt = toScreen(cx, bounds.maxY)
    val leftPt = toScreen(bounds.minX, cy)
    return listOf(
        Offset(topPt.x, topPt.y - gap),
        Offset(rightPt.x + gap, rightPt.y),
        Offset(bottomPt.x, bottomPt.y + gap),
        Offset(leftPt.x - gap, leftPt.y),
    )
}

private fun hitConnectorPort(
    position: Offset,
    state: EditorUiState,
    density: Float,
    toScreen: (Float, Float) -> Offset,
): Offset? {
    val bounds = state.selectionBounds ?: return null
    val hitRadius = maxOf(18f, 15f * density)
    return connectorPortPositions(bounds, density, toScreen).firstOrNull { port ->
        (position - port).getDistance() <= hitRadius
    }
}

private fun DrawScope.drawConnectorPorts(state: EditorUiState, density: Float) {
    val bounds = state.selectionBounds ?: return
    val k = state.zoom * density
    val ports = connectorPortPositions(bounds, density) { wx, wy ->
        Offset(wx * k + state.panX, wy * k + state.panY)
    }
    val outerR = 7.5f * density
    val innerR = 4.5f * density
    val accent = Color(0xFF1B5FAA)
    ports.forEach { port ->
        drawCircle(color = Color.White, radius = outerR, center = port)
        drawCircle(color = accent.copy(alpha = 0.25f), radius = outerR + 2f * density, center = port)
        drawCircle(color = accent, radius = innerR, center = port)
    }
}

private fun DrawScope.drawConnectorDragPreview(
    drag: Triple<Offset, Offset, Bounds?>?,
    state: EditorUiState,
    density: Float,
) {
    if (drag == null) return
    val (start, cur, targetBounds) = drag
    val accent = Color(0xFF1B5FAA)
    val k = state.zoom * density
    if (targetBounds != null) {
        val left = targetBounds.minX * k + state.panX - 4f * density
        val top = targetBounds.minY * k + state.panY - 4f * density
        val w = (targetBounds.maxX - targetBounds.minX) * k + 8f * density
        val h = (targetBounds.maxY - targetBounds.minY) * k + 8f * density
        drawRoundRect(
            color = accent.copy(alpha = 0.14f),
            topLeft = Offset(left, top),
            size = Size(w, h),
            cornerRadius = CornerRadius(10f * density, 10f * density),
        )
        drawRoundRect(
            color = accent,
            topLeft = Offset(left, top),
            size = Size(w, h),
            cornerRadius = CornerRadius(10f * density, 10f * density),
            style = Stroke(width = 2.2f * density),
        )
    }
    drawLine(
        color = accent,
        start = start,
        end = cur,
        strokeWidth = 2.6f * density,
        cap = androidx.compose.ui.graphics.StrokeCap.Round,
    )
    drawCircle(color = accent, radius = 5f * density, center = cur)
}
