package com.notebelle.app.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.icons.VgLogoMark
import com.notebelle.core.designsystem.locale.AppLanguage
import com.notebelle.core.designsystem.locale.VgLocaleState
import com.notebelle.core.designsystem.locale.applyAppLocale
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.locale.readCurrentAppLanguage
import com.notebelle.core.designsystem.onboarding.EditorTourAnchors
import com.notebelle.core.designsystem.onboarding.EditorTourTarget
import com.notebelle.core.designsystem.theme.LocalNoteBelleDarkTheme
import com.notebelle.core.designsystem.theme.ThemeMode
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.AudioQuality
import com.notebelle.core.model.ToolbarAction
import com.notebelle.core.model.ToolbarItemConfig
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class OnboardingUiState(
    val themeMode: ThemeMode,
    val toolbarPlacement: String,
    val toolbarItems: List<ToolbarItemConfig>,
    val fingerDrawingEnabled: Boolean,
    val penBoxVisible: Boolean,
    val hwrAutoIndexEnabled: Boolean,
    val hwrLanguageTag: String,
    val hwrInstalledTags: Set<String>,
    val hwrDownloadingTag: String?,
    val audioQuality: AudioQuality,
    val audioVoiceCleanup: Boolean,
    val audioTapFilter: Boolean,
    val audioAutoTranscribe: Boolean,
    val aiWebServiceId: String,
    val aiProviderId: String,
    val aiModel: String,
    val aiCustomBaseUrl: String,
    val aiSavedKeysByProvider: Map<String, Boolean>,
    val aiTesting: Boolean,
    val aiStatusMessage: String?,
    val aiErrorMessage: String?,
)

private data class OnboardingStepMeta(
    val shortIt: String,
    val shortEn: String,
    val titleIt: String,
    val titleEn: String,
    val subtitleIt: String,
    val subtitleEn: String,
    val icon: ImageVector,
)

private val ONBOARDING_STEPS = listOf(
    OnboardingStepMeta(
        shortIt = "Inizio",
        shortEn = "Start",
        titleIt = "Benvenuto su VGnotes",
        titleEn = "Welcome to VGnotes",
        subtitleIt = "Appunti per tablet Android: veloci, offline e tuoi al 100%.",
        subtitleEn = "Notes for Android tablets: fast, offline, and 100% yours.",
        icon = Icons.Default.Edit,
    ),
    OnboardingStepMeta(
        shortIt = "Ricerca",
        shortEn = "Search",
        titleIt = "Ricerca globale & Scrittura a mano",
        titleEn = "Global Search & Handwriting",
        subtitleIt = "Cerca una parola e trovala ovunque: titoli, PDF, audio e perfino ciò che scrivi a mano con la penna.",
        subtitleEn = "Search any word across titles, PDFs, audio transcripts, and even what you write by hand.",
        icon = Icons.Default.Search,
    ),
    OnboardingStepMeta(
        shortIt = "Audio",
        shortEn = "Audio",
        titleIt = "Audio sincronizzato",
        titleEn = "Synced audio",
        subtitleIt = "Registra lezioni e trascrivile offline sul dispositivo.",
        subtitleEn = "Record lectures and transcribe offline on your device.",
        icon = Icons.Default.PlayArrow,
    ),
    OnboardingStepMeta(
        shortIt = "Studio AI",
        shortEn = "AI Studio",
        titleIt = "AI in Split Screen",
        titleEn = "Split-Screen AI",
        subtitleIt = "Affianca la tua AI preferita alla nota. 100% facoltativo.",
        subtitleEn = "Place your favorite AI alongside your note. 100% optional.",
        icon = Icons.Default.Star,
    ),
    OnboardingStepMeta(
        shortIt = "Privacy",
        shortEn = "Privacy",
        titleIt = "Privacy & Backup",
        titleEn = "Privacy & Backup",
        subtitleIt = "Nessun account, nessuna telemetria. I file restano tuoi.",
        subtitleEn = "No account, no telemetry. Your files stay yours.",
        icon = Icons.Default.Lock,
    ),
    OnboardingStepMeta(
        shortIt = "Il tuo foglio",
        shortEn = "Your Canvas",
        titleIt = "Il tuo foglio",
        titleEn = "Your Canvas",
        subtitleIt = "Personalizza la barra e scopri i pulsanti principali dal vivo.",
        subtitleEn = "Customize the toolbar and discover key editor controls live.",
        icon = Icons.Default.Settings,
    ),
    OnboardingStepMeta(
        shortIt = "Pronto",
        shortEn = "Ready",
        titleIt = "Tutto pronto!",
        titleEn = "All set!",
        subtitleIt = "Ecco il riepilogo delle tue scelte. Puoi cambiare tutto nelle Impostazioni.",
        subtitleEn = "Here is a summary of your choices. You can adjust anything in Settings.",
        icon = Icons.Default.Check,
    ),
)

private const val LIVE_EDITOR_STEP = 5

@Composable
fun InteractiveOnboardingOverlay(
    state: OnboardingUiState,
    onThemeModeChange: (ThemeMode) -> Unit,
    onToolbarPlacementChange: (String) -> Unit,
    onToolbarItemsChange: (List<ToolbarItemConfig>) -> Unit,
    onFingerDrawingChange: (Boolean) -> Unit,
    onPenBoxVisibleChange: (Boolean) -> Unit,
    onHwrAutoIndexChange: (Boolean) -> Unit,
    onHwrLanguageChange: (String) -> Unit,
    onDownloadHwrLanguage: (String) -> Unit,
    onCancelHwrDownload: (String) -> Unit,
    onAudioQualityChange: (AudioQuality) -> Unit,
    onAudioCleanupChange: (Boolean) -> Unit,
    onAudioAutoTranscribeChange: (Boolean) -> Unit,
    onAiWebServiceChange: (String) -> Unit,
    onSaveAndTestAi: (providerId: String, model: String, customBaseUrl: String, newApiKey: String?, supportsVision: Boolean) -> Unit,
    onEnterLiveEditorTour: () -> Unit,
    onExitLiveEditorTour: () -> Unit,
    onComplete: () -> Unit,
) {
    // rememberSaveable conserva lo step corrente
    var stepIndex by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val currentLang = VgLocaleState.language ?: remember(context) { readCurrentAppLanguage(context) }
    val isDark = LocalNoteBelleDarkTheme.current
    val inLiveEditor = stepIndex == LIVE_EDITOR_STEP

    LaunchedEffect(inLiveEditor) {
        if (inLiveEditor) onEnterLiveEditorTour() else onExitLiveEditorTour()
    }
    DisposableEffect(Unit) {
        onDispose { onExitLiveEditorTour() }
    }

    if (inLiveEditor) {
        // =========================================================================
        // PASSO 6 — IL TUO FOGLIO: mini-guida interattiva dal vivo prima di Pronto!
        // =========================================================================
        LiveEditorTourOverlay(
            state = state,
            onToolbarPlacementChange = onToolbarPlacementChange,
            onToolbarItemsChange = onToolbarItemsChange,
            onBack = { stepIndex = LIVE_EDITOR_STEP - 1 },
            onNext = { stepIndex = LIVE_EDITOR_STEP + 1 },
            onSkip = {
                EditorTourAnchors.reset()
                onExitLiveEditorTour()
                onComplete()
            },
        )
        return
    }

    val backdropBrush = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.background.copy(alpha = 0.96f),
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.22f else 0.16f),
            MaterialTheme.colorScheme.background.copy(alpha = 0.98f),
        ),
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdropBrush)
            .systemBarsPadding()
            .displayCutoutPadding()
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 18.dp)
            .testTag("onboarding-overlay"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, VgTheme.colors.border),
            shadowElevation = 10.dp,
            modifier = Modifier
                .widthIn(max = 860.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header compatto
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        VgLogoMark(size = 34.dp)
                        Column {
                            Text(
                                text = "VGnotes",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = l10n(
                                    "Passo ${stepIndex + 1} di ${ONBOARDING_STEPS.size}",
                                    "Step ${stepIndex + 1} of ${ONBOARDING_STEPS.size}",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    TextButton(
                        onClick = onComplete,
                        modifier = Modifier.testTag("onboarding-skip-btn"),
                    ) {
                        Text(l10n("Salta", "Skip"))
                    }
                }

                // Stepper cliccabile
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ONBOARDING_STEPS.forEachIndexed { idx, s ->
                        val active = idx == stepIndex
                        val done = idx < stepIndex
                        Surface(
                            onClick = { stepIndex = idx },
                            shape = RoundedCornerShape(12.dp),
                            color = when {
                                active -> MaterialTheme.colorScheme.primary
                                done -> VgTheme.colors.successBg
                                else -> VgTheme.colors.tonal
                            },
                            border = BorderStroke(
                                1.dp,
                                when {
                                    active -> MaterialTheme.colorScheme.primary
                                    done -> VgTheme.colors.successFg.copy(alpha = 0.35f)
                                    else -> VgTheme.colors.border
                                },
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = if (done) Icons.Default.Check else s.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = when {
                                        active -> MaterialTheme.colorScheme.onPrimary
                                        done -> VgTheme.colors.successFg
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                Text(
                                    text = l10n(s.shortIt, s.shortEn),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    color = when {
                                        active -> MaterialTheme.colorScheme.onPrimary
                                        done -> VgTheme.colors.successFg
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = VgTheme.colors.border)

                // Contenuto animato dello step
                AnimatedContent(
                    targetState = stepIndex,
                    transitionSpec = {
                        (fadeIn(tween(200)) + scaleIn(initialScale = 0.985f, animationSpec = tween(200)))
                            .togetherWith(fadeOut(tween(130)) + scaleOut(targetScale = 0.99f, animationSpec = tween(130)))
                    },
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth(),
                    label = "onboarding-step",
                ) { currentStep ->
                    val meta = ONBOARDING_STEPS[currentStep]
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = l10n(meta.titleIt, meta.titleEn),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = l10n(meta.subtitleIt, meta.subtitleEn),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        when (currentStep) {
                            0 -> StepWelcomeSimple(
                                currentLang = currentLang,
                                onSelectLang = { lang ->
                                    applyAppLocale(context, lang)
                                },
                                themeMode = state.themeMode,
                                onThemeModeChange = onThemeModeChange,
                                fingerDrawingEnabled = state.fingerDrawingEnabled,
                                onFingerDrawingChange = onFingerDrawingChange,
                            )
                            1 -> StepSearchAndHandwriting(
                                hwrAutoIndexEnabled = state.hwrAutoIndexEnabled,
                                selectedLangTag = state.hwrLanguageTag,
                                installedTags = state.hwrInstalledTags,
                                downloadingTag = state.hwrDownloadingTag,
                                onHwrAutoIndexChange = onHwrAutoIndexChange,
                                onSelectHwrLang = onHwrLanguageChange,
                                onDownloadHwrLang = onDownloadHwrLanguage,
                                onCancelHwrDownload = onCancelHwrDownload,
                            )
                            2 -> StepAudioSimple(
                                audioQuality = state.audioQuality,
                                voiceCleanup = state.audioVoiceCleanup && state.audioTapFilter,
                                autoTranscribe = state.audioAutoTranscribe,
                                onAudioQualityChange = onAudioQualityChange,
                                onAudioCleanupChange = onAudioCleanupChange,
                                onAudioAutoTranscribeChange = onAudioAutoTranscribeChange,
                            )
                            3 -> StepAiSplitScreen(
                                state = state,
                                onAiWebServiceChange = onAiWebServiceChange,
                                onSaveAndTestAi = onSaveAndTestAi,
                            )
                            4 -> StepPrivacyClean()
                            6 -> StepFinalSummary(state = state, currentLang = currentLang)
                        }
                    }
                }

                HorizontalDivider(color = VgTheme.colors.border)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (stepIndex > 0) {
                        OutlinedButton(onClick = { stepIndex-- }) {
                            Text(l10n("Indietro", "Back"))
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    if (stepIndex < ONBOARDING_STEPS.lastIndex) {
                        Button(
                            onClick = { stepIndex++ },
                            modifier = Modifier.testTag("onboarding-next-btn"),
                        ) {
                            Text(
                                if (stepIndex == LIVE_EDITOR_STEP - 1) l10n("Apri il tuo foglio →", "Open your canvas →")
                                else l10n("Avanti", "Next"),
                            )
                        }
                    } else {
                        Button(
                            onClick = onComplete,
                            modifier = Modifier.testTag("onboarding-finish-btn"),
                        ) {
                            Text(l10n("Inizia a scrivere", "Start writing"))
                        }
                    }
                }
            }
        }
    }
}

private data class TourSpotlightSpec(
    val target: EditorTourTarget,
    val badgeIt: String,
    val badgeEn: String,
    val titleIt: String,
    val titleEn: String,
    val bodyIt: String,
    val bodyEn: String,
)

private val EDITOR_SPOTLIGHTS = listOf(
    TourSpotlightSpec(
        target = EditorTourTarget.AUDIO,
        badgeIt = "Audio",
        badgeEn = "Audio",
        titleIt = "Qui registri audio sincronizzato",
        titleEn = "Record synced audio here",
        bodyIt = "Registra lezioni o riunioni: i tratti che scrivi restano sincronizzati al secondo esatto dell'audio e puoi trascrivere tutto offline.",
        bodyEn = "Record lectures or meetings: your ink strokes sync to the exact audio timestamp and can be transcribed offline.",
    ),
    TourSpotlightSpec(
        target = EditorTourTarget.PRESENTATION,
        badgeIt = "Presentazione",
        badgeEn = "Presentation",
        titleIt = "Qui attivi la Modalità Presentazione",
        titleEn = "Start Presentation Mode here",
        bodyIt = "Nasconde le barre per presentare a schermo intero con puntatore laser e annotazioni temporanee.",
        bodyEn = "Hides toolbars for full-screen presenting with laser pointer and temporary annotations.",
    ),
    TourSpotlightSpec(
        target = EditorTourTarget.SPLIT_VIEW,
        badgeIt = "Split Screen",
        badgeEn = "Split Screen",
        titleIt = "Qui apri lo Split Screen",
        titleEn = "Open Split Screen here",
        bodyIt = "Affianca due note diverse — o un PDF e i tuoi appunti — sullo stesso schermo con divisore trascinabile.",
        bodyEn = "View two notes side by side — or a PDF beside your notes — with a draggable divider.",
    ),
    TourSpotlightSpec(
        target = EditorTourTarget.BOOKMARKS,
        badgeIt = "Segnalibri",
        badgeEn = "Bookmarks",
        titleIt = "Qui gestisci i Segnalibri",
        titleEn = "Manage Bookmarks here",
        bodyIt = "Segna le pagine importanti: appaiono anche come linguette rapide cliccabili sul bordo del foglio.",
        bodyEn = "Mark key pages: they also appear as quick clickable tabs along the page edge.",
    ),
)

/**
 * Mini-guida interattiva dal vivo sopra il VERO Editor VGnotes (Passo 2):
 * - Fase 0 (1/6): Personalizza posizione e strumenti della barra in tempo reale.
 * - Fasi 1..4 (2/6..5/6): Spotlight interattivo sulle vere icone in alto (Audio, Presentazione, Split Screen, Segnalibri).
 * - Fase 5 (6/6): Mostra dal vivo la vera Pen Box flottante sul foglio, spiega cos'è e lascia scegliere se attivarla.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveEditorTourOverlay(
    state: OnboardingUiState,
    onToolbarPlacementChange: (String) -> Unit,
    onToolbarItemsChange: (List<ToolbarItemConfig>) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    var tourStage by rememberSaveable { mutableIntStateOf(0) } // 0=Barra, 1..4=Spotlight icone, 5=Pen Box live
    var minimized by rememberSaveable { mutableStateOf(false) }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    var overlaySize by remember { mutableStateOf(Size.Zero) }

    DisposableEffect(Unit) {
        EditorTourAnchors.tourActive = true
        onDispose { EditorTourAnchors.reset() }
    }
    LaunchedEffect(tourStage) {
        EditorTourAnchors.forceShowPenBoxPreview = (tourStage == 5)
        if (tourStage > 0) minimized = false
    }

    val placement = state.toolbarPlacement.uppercase()
    val anchorTop = placement == "BOTTOM"
    val totalStages = 6

    val customizableTools = remember {
        listOf(
            Triple(ToolbarAction.SHAPE, "Forme", "Shapes"),
            Triple(ToolbarAction.IMPORT_PDF, "PDF", "PDF"),
            Triple(ToolbarAction.TAPE, "Study Tape", "Study Tape"),
            Triple(ToolbarAction.LASER, "Laser", "Laser"),
            Triple(ToolbarAction.RULER, "Righello", "Ruler"),
            Triple(ToolbarAction.AI_STUDIO, "Studio AI", "AI Studio"),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                overlayOrigin = it.positionInWindow()
                overlaySize = Size(it.size.width.toFloat(), it.size.height.toFloat())
            }
            .testTag("onboarding-live-editor-tour"),
    ) {
        // =========================================================================
        // FASI 1..4: Spotlight interattivo sulle 4 icone vere della barra in alto
        // =========================================================================
        if (tourStage in 1..4) {
            val spec = EDITOR_SPOTLIGHTS[tourStage - 1]
            val targetWin = EditorTourAnchors.bounds[spec.target]
            val localTarget = targetWin?.let {
                Rect(
                    left = it.left - overlayOrigin.x,
                    top = it.top - overlayOrigin.y,
                    right = it.right - overlayOrigin.x,
                    bottom = it.bottom - overlayOrigin.y,
                )
            }
            val pulse by rememberInfiniteTransition(label = "tour-pulse").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "pulse",
            )
            val primaryColor = MaterialTheme.colorScheme.primary
            val density = LocalDensity.current.density

            // Scrim scuro con ritaglio luminoso esattamente sull'icona reale
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        tourStage++
                    },
            ) {
                drawRect(color = Color.Black.copy(alpha = 0.44f))
                if (localTarget != null) {
                    val pad = 7f * density
                    val cutRect = Rect(
                        left = localTarget.left - pad,
                        top = localTarget.top - pad,
                        right = localTarget.right + pad,
                        bottom = localTarget.bottom + pad,
                    )
                    val radius = CornerRadius(14f * density, 14f * density)
                    drawRoundRect(
                        color = Color.Transparent,
                        topLeft = cutRect.topLeft,
                        size = cutRect.size,
                        cornerRadius = radius,
                        blendMode = BlendMode.Clear,
                    )
                    val ringExpand = (3f + 4f * pulse) * density
                    drawRoundRect(
                        color = primaryColor.copy(alpha = 0.45f + 0.35f * (1f - pulse)),
                        topLeft = Offset(cutRect.left - ringExpand, cutRect.top - ringExpand),
                        size = Size(cutRect.width + ringExpand * 2f, cutRect.height + ringExpand * 2f),
                        cornerRadius = CornerRadius(18f * density, 18f * density),
                        style = Stroke(width = 2.6f * density),
                    )
                    drawRoundRect(
                        color = Color.White,
                        topLeft = cutRect.topLeft,
                        size = cutRect.size,
                        cornerRadius = radius,
                        style = Stroke(width = 2.2f * density),
                    )
                    // Freccia luminosa dall'icona verso la scheda spiegazione
                    val arrowStart = Offset(cutRect.center.x, cutRect.bottom + 4f * density)
                    val arrowEnd = Offset(cutRect.center.x, cutRect.bottom + 36f * density)
                    drawLine(
                        color = Color.White,
                        start = arrowStart,
                        end = arrowEnd,
                        strokeWidth = 2.6f * density,
                        cap = StrokeCap.Round,
                    )
                    val tip = Path().apply {
                        moveTo(arrowStart.x, arrowStart.y)
                        lineTo(arrowStart.x - 6f * density, arrowStart.y + 9f * density)
                        lineTo(arrowStart.x + 6f * density, arrowStart.y + 9f * density)
                        close()
                    }
                    drawPath(tip, color = Color.White)
                }
            }

            // Scheda callout posizionata pulita sotto la barra in alto
            val topPadDp = with(LocalDensity.current) {
                ((localTarget?.bottom ?: (104f * density)) + 40f * density).toDp().coerceIn(76.dp, 220.dp)
            }
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                shadowElevation = 14.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = topPadDp, end = 24.dp, start = 24.dp)
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = "${tourStage + 1}/$totalStages · ${l10n(spec.badgeIt, spec.badgeEn)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        TextButton(onClick = onSkip) {
                            Text(l10n("Salta", "Skip"))
                        }
                    }
                    Text(
                        text = l10n(spec.titleIt, spec.titleEn),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = l10n(spec.bodyIt, spec.bodyEn),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(onClick = { tourStage-- }) {
                            Text(l10n("Indietro", "Back"))
                        }
                        Button(
                            onClick = { tourStage++ },
                            modifier = Modifier.testTag("onboarding-live-next-btn"),
                        ) {
                            Text(l10n("Avanti →", "Next →"))
                        }
                    }
                }
            }
            return@Box
        }

        // =========================================================================
        // FASE 5 (6/6): PEN BOX DAL VIVO sul foglio reale + scelta ON/OFF!
        // Nessuno scrim che blocca i tocchi: puoi vedere e provare la vera Pen Box!
        // =========================================================================
        if (tourStage == 5) {
            val penBoxWin = EditorTourAnchors.bounds[EditorTourTarget.PEN_BOX_WIDGET]
            val localPenBox = penBoxWin?.let {
                Rect(
                    left = it.left - overlayOrigin.x,
                    top = it.top - overlayOrigin.y,
                    right = it.right - overlayOrigin.x,
                    bottom = it.bottom - overlayOrigin.y,
                )
            }
            val penBoxInBottomHalf = localPenBox == null || localPenBox.center.y >= (overlaySize.height * 0.48f)
            val pulse by rememberInfiniteTransition(label = "penbox-pulse").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "pulse",
            )
            val primaryColor = MaterialTheme.colorScheme.primary
            val density = LocalDensity.current.density

            // Anello luminoso non bloccante intorno alla vera Pen Box sul foglio
            if (localPenBox != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pad = 7f * density
                    val expand = (3f + 4f * pulse) * density
                    drawRoundRect(
                        color = primaryColor.copy(alpha = 0.85f),
                        topLeft = Offset(localPenBox.left - pad, localPenBox.top - pad),
                        size = Size(localPenBox.width + pad * 2f, localPenBox.height + pad * 2f),
                        cornerRadius = CornerRadius(18f * density, 18f * density),
                        style = Stroke(width = 2.6f * density),
                    )
                    drawRoundRect(
                        color = primaryColor.copy(alpha = 0.35f * (1f - pulse)),
                        topLeft = Offset(localPenBox.left - pad - expand, localPenBox.top - pad - expand),
                        size = Size(localPenBox.width + (pad + expand) * 2f, localPenBox.height + (pad + expand) * 2f),
                        cornerRadius = CornerRadius(22f * density, 22f * density),
                        style = Stroke(width = 2.2f * density),
                    )
                }
            }

            val penBoxToolbarItem = state.toolbarItems.firstOrNull { it.action == ToolbarAction.PEN_BOX }
            val penBoxInToolbar = penBoxToolbarItem?.visible == true

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        top = if (penBoxInBottomHalf) 128.dp else 18.dp,
                        bottom = if (penBoxInBottomHalf) 18.dp else 24.dp,
                    ),
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .align(if (penBoxInBottomHalf) Alignment.TopCenter else Alignment.BottomCenter)
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = "6/$totalStages · Pen Box",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                            TextButton(onClick = onSkip) {
                                Text(l10n("Salta", "Skip"))
                            }
                        }
                        Text(
                            text = l10n("Ecco la Pen Box dal vivo", "Meet your Pen Box live"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = l10n(
                                "La tua barra flottante con penne, spessori e colori preferiti: puoi provarla subito qui sotto.",
                                "Your floating dock with favorite pens, sizes, and colors — try it right below.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PenBoxGestureCard(
                                kind = 0,
                                title = l10n("Sposta", "Move"),
                                subtitle = l10n("Trascina i 3 puntini ovunque sul foglio", "Drag the 3 dots anywhere on screen"),
                                modifier = Modifier.weight(1f),
                            )
                            PenBoxGestureCard(
                                kind = 1,
                                title = l10n("Ruota", "Rotate"),
                                subtitle = l10n("Avvicinala ai bordi per girarla", "Bring near edges to flip vertical"),
                                modifier = Modifier.weight(1f),
                            )
                            PenBoxGestureCard(
                                kind = 2,
                                title = l10n("Riduci · Salva", "Minimize · Save"),
                                subtitle = l10n("Tieni premuto i 3 puntini o tocca «+»", "Long-press 3 dots or tap «+»"),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OnboardingToggleCard(
                            title = l10n("Mostra pulsante Pen Box nella barra", "Show Pen Box button on toolbar"),
                            subtitle = if (penBoxInToolbar) {
                                l10n(
                                    "Attivo: l'icona resta nella barra per aprirla o chiuderla quando vuoi (ricorda l'ultimo stato).",
                                    "On: button stays on the toolbar to open or close it anytime (remembers its last state).",
                                )
                            } else {
                                l10n(
                                    "Disattivato dalla barra strumenti. Puoi riattivarlo quando vuoi in Impostazioni → Barra.",
                                    "Hidden from the toolbar. You can re-enable it anytime in Settings → Toolbar.",
                                )
                            },
                            checked = penBoxInToolbar,
                            onCheckedChange = { show ->
                                val updated = if (penBoxToolbarItem != null) {
                                    state.toolbarItems.map {
                                        if (it.action == ToolbarAction.PEN_BOX) it.copy(visible = show) else it
                                    }
                                } else {
                                    state.toolbarItems + ToolbarItemConfig(ToolbarAction.PEN_BOX, visible = show)
                                }
                                onToolbarItemsChange(updated)
                            },
                            tag = "onboarding-penbox-toolbar-toggle",
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(onClick = { tourStage = 4 }) {
                                Text(l10n("Indietro", "Back"))
                            }
                            Button(
                                onClick = {
                                    EditorTourAnchors.forceShowPenBoxPreview = false
                                    onNext()
                                },
                                modifier = Modifier.testTag("onboarding-live-next-btn"),
                            ) {
                                Text(l10n("Continua guida →", "Continue guide →"))
                            }
                        }
                    }
                }
            }
            return@Box
        }

        // =========================================================================
        // FASE 0 (1/6): Personalizza posizione & strumenti della barra in tempo reale
        // =========================================================================
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(
                    start = if (placement == "LEFT") 84.dp else 18.dp,
                    end = if (placement == "RIGHT") 84.dp else 18.dp,
                    top = if (anchorTop) 72.dp else 16.dp,
                    bottom = if (anchorTop) 16.dp else 18.dp,
                ),
        ) {
            if (minimized) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .align(if (anchorTop) Alignment.TopEnd else Alignment.BottomEnd),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(onClick = { minimized = false }) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(l10n("Controlli", "Controls"))
                        }
                        Button(
                            onClick = { tourStage = 1 },
                            modifier = Modifier.testTag("onboarding-live-next-btn"),
                        ) {
                            Text(l10n("Scopri le icone →", "Tour buttons →"))
                        }
                    }
                }
                return@Box
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.2.dp, VgTheme.colors.border),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .align(if (anchorTop) Alignment.TopCenter else Alignment.BottomCenter)
                    .widthIn(max = 760.dp)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = l10n("1/$totalStages · Barra strumenti", "1/$totalStages · Toolbar"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                text = l10n(
                                    "Scegli posizione e strumenti: vedi subito le modifiche sulla barra (sempre modificabili in Impostazioni).",
                                    "Pick position & tools: updates apply live to your toolbar (changeable anytime in Settings).",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { minimized = true }) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(2.dp))
                            Text(l10n("Riduci", "Hide"), style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    // Riga 1: posizione barra dal vivo
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = l10n("Barra:", "Bar:"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        listOf(
                            "TOP" to l10n("In alto", "Top"),
                            "BOTTOM" to l10n("In basso", "Bottom"),
                            "LEFT" to l10n("Sinistra", "Left"),
                            "RIGHT" to l10n("Destra", "Right"),
                        ).forEach { (id, label) ->
                            val selected = placement == id
                            Surface(
                                onClick = { onToolbarPlacementChange(id) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(modifier = Modifier.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    // Riga 2: strumenti rapidi visibili nella barra
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        customizableTools.forEach { (action, labelIt, labelEn) ->
                            val item = state.toolbarItems.firstOrNull { it.action == action }
                            val isVisible = item?.visible == true
                            FilterChip(
                                selected = isVisible,
                                onClick = {
                                    val updated = if (item != null) {
                                        state.toolbarItems.map {
                                            if (it.action == action) it.copy(visible = !it.visible) else it
                                        }
                                    } else {
                                        state.toolbarItems + ToolbarItemConfig(action, visible = true)
                                    }
                                    onToolbarItemsChange(updated)
                                },
                                leadingIcon = if (isVisible) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                } else null,
                                label = { Text(l10n(labelIt, labelEn), style = MaterialTheme.typography.labelMedium) },
                            )
                        }
                    }

                    // Footer pulito
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onBack) {
                                Text(l10n("Indietro", "Back"))
                            }
                            TextButton(onClick = onSkip) {
                                Text(l10n("Salta", "Skip"))
                            }
                        }
                        Button(
                            onClick = { tourStage = 1 },
                            modifier = Modifier.testTag("onboarding-live-next-btn"),
                        ) {
                            Text(l10n("Avanti · Mini-tour →", "Next · Quick tour →"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepWelcomeSimple(
    currentLang: AppLanguage,
    onSelectLang: (AppLanguage) -> Unit,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    fingerDrawingEnabled: Boolean,
    onFingerDrawingChange: (Boolean) -> Unit,
) {
    val isDark = LocalNoteBelleDarkTheme.current

    // 1) Lingua
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = VgTheme.colors.tonal,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = l10n("Lingua", "Language"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    AppLanguage.ITALIAN to "Italiano",
                    AppLanguage.ENGLISH to "English",
                    AppLanguage.SYSTEM to l10n("Sistema", "System"),
                ).forEach { (lang, label) ->
                    val selected = currentLang == lang
                    Surface(
                        onClick = { onSelectLang(lang) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                        ),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }

    // 2) Tema con animazione morph Sole <-> Luna (parte ESATTA sul tema salvato: zero scatti al cambio lingua!)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = VgTheme.colors.tonal,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AnimatedSunMoonOrb(isDark = isDark)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = l10n("Tema", "Theme"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        ThemeMode.LIGHT to l10n("Chiaro", "Light"),
                        ThemeMode.DARK to l10n("Scuro", "Dark"),
                        ThemeMode.AUTO to l10n("Sistema", "System"),
                    ).forEach { (mode, label) ->
                        val selected = themeMode == mode
                        Surface(
                            onClick = { onThemeModeChange(mode) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                if (selected) 1.5.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 3) Input penna / dito
    OnboardingToggleCard(
        title = l10n("Disegno con il dito", "Finger drawing"),
        subtitle = if (fingerDrawingEnabled) {
            l10n(
                "Attivo (senza pennino): scrivi e disegni con 1 dito; per scorrere la pagina o fare zoom usa 2 dita.",
                "On (no stylus): write and draw with 1 finger; use 2 fingers to scroll and zoom the page.",
            )
        } else {
            l10n(
                "Spento (consigliato con pennino): scrivi solo con la penna e puoi appoggiare il palmo sul vetro; con le dita scorri e fai zoom.",
                "Off (recommended for stylus): write with stylus only and rest your palm freely; use fingers to scroll and zoom.",
            )
        },
        checked = fingerDrawingEnabled,
        onCheckedChange = onFingerDrawingChange,
        tag = "onboarding-finger-toggle",
    )
}

@Composable
private fun AnimatedSunMoonOrb(isDark: Boolean) {
    // Inizializzato sul valore corrente esatto -> zero animazione spuria al cambio lingua!
    val anim = remember { Animatable(if (isDark) 1f else 0f) }
    LaunchedEffect(isDark) {
        val target = if (isDark) 1f else 0f
        if (anim.value != target) {
            anim.animateTo(target, animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing))
        }
    }
    val progress = anim.value
    val orbBg = Color(
        red = 1.0f + (0.10f - 1.0f) * progress,
        green = 0.96f + (0.15f - 0.96f) * progress,
        blue = 0.86f + (0.22f - 0.86f) * progress,
    )
    val orbBorder = if (progress > 0.5f) Color(0xFF3E5680) else Color(0xFFF3C969)

    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(CircleShape)
            .background(orbBg)
            .padding(2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension * 0.25f

            drawCircle(
                color = orbBorder.copy(alpha = 0.35f),
                radius = size.minDimension * 0.47f,
                center = c,
                style = Stroke(width = 2.dp.toPx()),
            )

            val rayAlpha = (1f - progress).coerceIn(0f, 1f)
            if (rayAlpha > 0.02f) {
                val rayColor = Color(0xFFF59E0B).copy(alpha = rayAlpha)
                val rotOffset = progress * 45f
                for (i in 0 until 8) {
                    val deg = i * 45f + rotOffset
                    val rad = deg * (PI / 180.0)
                    val inner = r * 1.28f
                    val outer = r * 1.62f
                    drawLine(
                        color = rayColor,
                        start = Offset(c.x + (cos(rad) * inner).toFloat(), c.y + (sin(rad) * inner).toFloat()),
                        end = Offset(c.x + (cos(rad) * outer).toFloat(), c.y + (sin(rad) * outer).toFloat()),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }

            val bodyColor = Color(
                red = 0.96f + (0.78f - 0.96f) * progress,
                green = 0.68f + (0.85f - 0.68f) * progress,
                blue = 0.14f + (0.98f - 0.14f) * progress,
            )
            drawCircle(color = bodyColor, radius = r, center = c)

            if (progress > 0.05f) {
                val cutOffset = Offset(
                    x = c.x + r * (1.6f - 1.1f * progress),
                    y = c.y - r * 0.35f * progress,
                )
                drawCircle(color = orbBg, radius = r * 0.82f * progress, center = cutOffset)
            }
        }
    }
}

@Composable
private fun StepSearchAndHandwriting(
    hwrAutoIndexEnabled: Boolean,
    selectedLangTag: String,
    installedTags: Set<String>,
    downloadingTag: String?,
    onHwrAutoIndexChange: (Boolean) -> Unit,
    onSelectHwrLang: (String) -> Unit,
    onDownloadHwrLang: (String) -> Unit,
    onCancelHwrDownload: (String) -> Unit,
) {
    // 100% coerente: mostra solo cosa trova la Ricerca Globale!
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactFeaturePill(l10n("Titoli & Testo", "Titles & Text"), Modifier.weight(1f))
        CompactFeaturePill("PDF / OCR", Modifier.weight(1f))
        CompactFeaturePill(l10n("Trascrizioni", "Transcripts"), Modifier.weight(1f))
        CompactFeaturePill(l10n("Scritto a mano", "Handwritten"), Modifier.weight(1f))
    }

    OnboardingToggleCard(
        title = l10n("Riconosci ciò che scrivi a mano per la ricerca", "Recognize handwriting for search"),
        subtitle = l10n(
            "Trasforma in background i tuoi appunti scritti a penna in testo ricercabile (100% offline, ~20 MB per lingua). Scarica solo quella che ti serve:",
            "Converts your handwritten ink strokes into searchable text offline (~20 MB per language). Download only what you need:",
        ),
        checked = hwrAutoIndexEnabled,
        onCheckedChange = onHwrAutoIndexChange,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        listOf(
            Triple("it-IT", "Italiano (IT)", "~20 MB"),
            Triple("en-US", "English (EN)", "~20 MB"),
        ).forEach { (tag, label, sizeLabel) ->
            val selected = selectedLangTag == tag
            val installed = tag in installedTags
            val downloading = downloadingTag == tag
            Surface(
                onClick = { onSelectHwrLang(tag) },
                shape = RoundedCornerShape(14.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else VgTheme.colors.tonal,
                border = BorderStroke(
                    if (selected) 1.5.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(sizeLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    when {
                        downloading -> Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LinearProgressIndicator(modifier = Modifier.weight(1f))
                            TextButton(onClick = { onCancelHwrDownload(tag) }) {
                                Text(l10n("Annulla", "Cancel"), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        installed -> Text(
                            text = l10n("Installato offline ✓", "Installed offline ✓"),
                            style = MaterialTheme.typography.labelSmall,
                            color = VgTheme.colors.successFg,
                            fontWeight = FontWeight.SemiBold,
                        )
                        else -> OutlinedButton(
                            onClick = {
                                onSelectHwrLang(tag)
                                onDownloadHwrLang(tag)
                            },
                            enabled = downloadingTag == null,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(l10n("Scarica ($sizeLabel)", "Download ($sizeLabel)"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepAudioSimple(
    audioQuality: AudioQuality,
    voiceCleanup: Boolean,
    autoTranscribe: Boolean,
    onAudioQualityChange: (AudioQuality) -> Unit,
    onAudioCleanupChange: (Boolean) -> Unit,
    onAudioAutoTranscribeChange: (Boolean) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AudioQuality.entries.forEach { q ->
            val selected = audioQuality == q
            val label = when (q) {
                AudioQuality.VOICE_64 -> l10n("Voce", "Voice")
                AudioQuality.STANDARD_96 -> l10n("Standard", "Standard")
                AudioQuality.HIGH_128 -> l10n("Alta", "High")
            }
            Surface(
                onClick = { onAudioQualityChange(q) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else VgTheme.colors.tonal,
                border = BorderStroke(
                    if (selected) 1.5.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Text("${q.bitrateBps / 1000} kbps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    OnboardingToggleCard(
        title = l10n("Pulizia voce & anti-ticchettio pennino", "Voice clarity & stylus tap filter"),
        subtitle = l10n("Riduce i colpi della penna sullo schermo.", "Reduces stylus tapping noise on glass."),
        checked = voiceCleanup,
        onCheckedChange = onAudioCleanupChange,
    )
    OnboardingToggleCard(
        title = l10n("Trascrizione offline automatica", "Auto offline transcription"),
        subtitle = l10n("Modelli locali scaricabili in Impostazioni → Audio.", "Local models downloadable in Settings → Audio."),
        checked = autoTranscribe,
        onCheckedChange = onAudioAutoTranscribeChange,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepAiSplitScreen(
    state: OnboardingUiState,
    onAiWebServiceChange: (String) -> Unit,
    onSaveAndTestAi: (providerId: String, model: String, customBaseUrl: String, newApiKey: String?, supportsVision: Boolean) -> Unit,
) {
    var selectedProvider by remember(state.aiProviderId) { mutableStateOf(state.aiProviderId) }
    var apiKeyDraft by remember { mutableStateOf("") }
    var baseUrlDraft by remember(state.aiCustomBaseUrl) { mutableStateOf(state.aiCustomBaseUrl) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VgTheme.colors.tonal,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .width(96.dp)
                    .height(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(l10n("Nota", "Note"), style = MaterialTheme.typography.labelSmall)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("AI", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = l10n("Split Screen affiancato", "Side-by-side Split Screen"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = l10n(
                        "Scegli cosa aprire accanto alla nota, ridimensionabile liberamente.",
                        "Pick what opens beside your note, freely resizable.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
            "API_CHAT" to l10n("Chat API integrata", "Built-in API Chat"),
            "CHATGPT" to "ChatGPT",
            "GEMINI" to "Gemini",
            "CLAUDE" to "Claude",
            "PERPLEXITY" to "Perplexity",
        ).forEach { (id, label) ->
            FilterChip(
                selected = state.aiWebServiceId.equals(id, ignoreCase = true),
                onClick = { onAiWebServiceChange(id) },
                label = { Text(label) },
            )
        }
    }

    HorizontalDivider(color = VgTheme.colors.border)

    Text(
        text = l10n("Collega una chiave API ora (facoltativo)", "Connect an API key now (optional)"),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
    )

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
            "GEMINI" to "Google Gemini",
            "OPENROUTER" to "OpenRouter",
            "OPENAI_COMPATIBLE" to "Groq / OpenAI / Ollama",
        ).forEach { (id, label) ->
            val hasSaved = state.aiSavedKeysByProvider[id] == true
            FilterChip(
                selected = selectedProvider == id,
                onClick = { selectedProvider = id },
                label = { Text(if (hasSaved) "$label ✓" else label) },
            )
        }
    }

    if (selectedProvider == "OPENAI_COMPATIBLE") {
        OutlinedTextField(
            value = baseUrlDraft,
            onValueChange = { baseUrlDraft = it },
            label = { Text("Endpoint URL") },
            placeholder = { Text("https://api.groq.com/openai/v1") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    val defaultModel = when (selectedProvider) {
        "GEMINI" -> "gemini-2.5-flash"
        "OPENROUTER" -> "openrouter/free"
        else -> "llama-3.3-70b-versatile"
    }
    val hasSavedForSelected = state.aiSavedKeysByProvider[selectedProvider] == true
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = apiKeyDraft,
            onValueChange = { apiKeyDraft = it },
            label = {
                Text(
                    if (hasSavedForSelected) l10n("Chiave salvata ✓", "Key saved ✓")
                    else l10n("API Key (opzionale)", "API Key (optional)"),
                )
            },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(
            onClick = {
                val key = apiKeyDraft.trim().takeIf { it.isNotEmpty() }
                val effectiveModel = if (selectedProvider == state.aiProviderId && state.aiModel.isNotBlank()) state.aiModel else defaultModel
                onSaveAndTestAi(selectedProvider, effectiveModel, baseUrlDraft.trim(), key, selectedProvider != "OPENAI_COMPATIBLE")
                apiKeyDraft = ""
            },
            enabled = !state.aiTesting && (apiKeyDraft.isNotBlank() || hasSavedForSelected || selectedProvider == "OPENAI_COMPATIBLE"),
        ) {
            if (state.aiTesting) {
                CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(6.dp))
            }
            Text(l10n("Verifica", "Verify"))
        }
    }

    state.aiStatusMessage?.let { msg ->
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = VgTheme.colors.successBg,
            border = BorderStroke(1.dp, VgTheme.colors.successFg.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(msg, style = MaterialTheme.typography.bodySmall, color = VgTheme.colors.successFg, modifier = Modifier.padding(10.dp))
        }
    }
    state.aiErrorMessage?.let { err ->
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(10.dp))
        }
    }
}

@Composable
private fun StepPrivacyClean() {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FeatureMiniCard(
            title = l10n("Blocco Biometrico", "Biometric Lock"),
            body = l10n(
                "Proteggi l'app o singole note con impronta, PIN e blocco screenshot.",
                "Protect the app or individual notes with fingerprint, PIN, and screenshot blocking.",
            ),
            modifier = Modifier.weight(1f),
        )
        FeatureMiniCard(
            title = l10n("Backup .vgbackup & WebDAV", ".vgbackup & WebDAV"),
            body = l10n(
                "Backup locale cifrato AES-256 o sincronizzazione sul tuo NAS / Nextcloud.",
                "AES-256 encrypted local backup or sync to your own NAS / Nextcloud.",
            ),
            modifier = Modifier.weight(1f),
        )
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VgTheme.colors.successBg,
        border = BorderStroke(1.dp, VgTheme.colors.successFg.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = l10n(
                "Zero server proprietari, zero tracciamento. Le chiavi API sono cifrate localmente con Android Keystore.",
                "Zero proprietary servers, zero tracking. API keys are encrypted locally via Android Keystore.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = VgTheme.colors.successFg,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
private fun StepFinalSummary(state: OnboardingUiState, currentLang: AppLanguage) {
    val langText = when (currentLang) {
        AppLanguage.ITALIAN -> "Italiano"
        AppLanguage.ENGLISH -> "English"
        AppLanguage.SYSTEM -> l10n("Sistema", "System")
    }
    val themeText = when (state.themeMode) {
        ThemeMode.LIGHT -> l10n("Chiaro", "Light")
        ThemeMode.DARK -> l10n("Scuro", "Dark")
        ThemeMode.AUTO -> l10n("Sistema", "System")
    }
    val barText = when (state.toolbarPlacement.uppercase()) {
        "BOTTOM" -> l10n("In basso", "Bottom")
        "LEFT" -> l10n("Sinistra", "Left")
        "RIGHT" -> l10n("Destra", "Right")
        else -> l10n("In alto", "Top")
    }
    val activeToolCount = state.toolbarItems.count { it.visible }
    val hwrText = if (state.hwrAutoIndexEnabled) {
        val code = if (state.hwrLanguageTag.startsWith("en")) "EN" else "IT"
        val inst = state.hwrLanguageTag in state.hwrInstalledTags
        if (inst) l10n("Attivo ($code · pronto)", "On ($code · ready)")
        else l10n("Attivo ($code · ~20 MB)", "On ($code · ~20 MB)")
    } else {
        l10n("Disattivo", "Off")
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = VgTheme.colors.tonal,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SummaryRow(l10n("Lingua & Tema", "Language & Theme"), "$langText · $themeText")
            SummaryRow(
                l10n("Input", "Input"),
                if (state.fingerDrawingEnabled) l10n("Pennino + dito", "Stylus + finger")
                else l10n("Solo pennino (palm rejection)", "Stylus only (palm rejection)"),
            )
            SummaryRow(
                l10n("Il tuo foglio", "Your Canvas"),
                "$barText · $activeToolCount " + l10n("strumenti", "tools"),
            )
            SummaryRow(l10n("Ricerca scrittura a mano", "Handwriting search"), hwrText)
            SummaryRow(l10n("AI Split Screen", "Split-Screen AI"), state.aiWebServiceId)
            SummaryRow(l10n("Privacy & Dati", "Privacy & Data"), l10n("100% locale · nessuna telemetria", "100% local · zero telemetry"))
        }
    }
}

@Composable
private fun PenBoxGestureCard(
    kind: Int,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VgTheme.colors.tonal,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    val sw = 1.7.dp.toPx()
                    when (kind) {
                        0 -> {
                            // 3 puntini + freccia spostamento
                            val r = 1.4.dp.toPx()
                            val x = size.width * 0.34f
                            drawCircle(accent, r, Offset(x, size.height * 0.24f))
                            drawCircle(accent, r, Offset(x, size.height * 0.50f))
                            drawCircle(accent, r, Offset(x, size.height * 0.76f))
                            drawLine(
                                accent,
                                Offset(size.width * 0.56f, size.height * 0.50f),
                                Offset(size.width * 0.88f, size.height * 0.50f),
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                accent,
                                Offset(size.width * 0.74f, size.height * 0.34f),
                                Offset(size.width * 0.88f, size.height * 0.50f),
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                accent,
                                Offset(size.width * 0.74f, size.height * 0.66f),
                                Offset(size.width * 0.88f, size.height * 0.50f),
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                        }
                        1 -> {
                            // Arco di rotazione pulito
                            drawArc(
                                color = accent,
                                startAngle = -140f,
                                sweepAngle = 250f,
                                useCenter = false,
                                topLeft = Offset(size.width * 0.14f, size.height * 0.14f),
                                size = Size(size.width * 0.72f, size.height * 0.72f),
                                style = Stroke(width = sw, cap = StrokeCap.Round),
                            )
                            drawLine(
                                accent,
                                Offset(size.width * 0.72f, size.height * 0.16f),
                                Offset(size.width * 0.86f, size.height * 0.34f),
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                accent,
                                Offset(size.width * 0.62f, size.height * 0.36f),
                                Offset(size.width * 0.86f, size.height * 0.34f),
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                        }
                        else -> {
                            // Pillola compatta con +
                            drawRoundRect(
                                color = accent,
                                topLeft = Offset(size.width * 0.12f, size.height * 0.12f),
                                size = Size(size.width * 0.76f, size.height * 0.76f),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                                style = Stroke(width = sw),
                            )
                            drawLine(
                                accent,
                                Offset(size.width * 0.50f, size.height * 0.32f),
                                Offset(size.width * 0.50f, size.height * 0.68f),
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                accent,
                                Offset(size.width * 0.32f, size.height * 0.50f),
                                Offset(size.width * 0.68f, size.height * 0.50f),
                                strokeWidth = sw,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun CompactFeaturePill(label: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = VgTheme.colors.tonal,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = modifier,
    ) {
        Box(modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun OnboardingToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String? = null,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VgTheme.colors.tonal,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
            )
        }
    }
}

@Composable
private fun FeatureMiniCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VgTheme.colors.tonal,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
