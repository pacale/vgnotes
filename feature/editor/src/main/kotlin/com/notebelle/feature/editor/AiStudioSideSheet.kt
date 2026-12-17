package com.notebelle.feature.editor

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.provider.MediaStore
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notebelle.core.data.ai.AiQuizQuestion
import com.notebelle.core.data.ai.AiWebServicePref
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.l10nText
import com.notebelle.feature.settings.AiModelOptionUi
import com.notebelle.feature.settings.AiModelPickerDialog

internal enum class AiAdvancedTool(private val itLabel: String, private val enLabel: String) {
    SUMMARY("Riassunto", "Summary"),
    SCHEMA("Schema", "Outline"),
    QUIZ("Quiz", "Quiz"),
    ;

    val label: String get() = l10nText(itLabel, enLabel)
}

@Composable
private fun quickChatPrompts(): List<String> = listOf(
    l10n("Spiega in modo semplice", "Explain simply"),
    l10n("Formule e definizioni", "Formulas and definitions"),
    l10n("Domande d'esame", "Exam questions"),
    l10n("Collega i concetti", "Connect concepts"),
)

internal interface AiWebViewHost {
    fun onProgress(progress: Int)
    fun onCanGoBackChange(canGoBack: Boolean)
    fun onPermissionRequest(request: PermissionRequest)
    fun onPermissionRequestCanceled(request: PermissionRequest)
    fun onShowFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: WebChromeClient.FileChooserParams?,
    ): Boolean
    fun onDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
    )
}

/**
 * Mantiene vive in memoria le istanze WebView per tutta la permanenza nella nota corrente:
 * - Nascondere/ridurre la Chat stacca la WebView dal contenitore SENZA chiamare `destroy()`.
 * - Riaprire la Chat riaggancia istantaneamente (0ms) la stessa WebView senza ricaricare la pagina!
 * - Uscendo dalla nota (o premendo Chiudi `✕`), distrugge tutto per liberare RAM.
 */
internal class AiWebViewSessionCache {
    private val views = LinkedHashMap<String, WebView>()
    private val loadedUrls = HashMap<String, String>()
    private val hosts = HashMap<String, AiWebViewHost>()

    fun bindHost(key: String, host: AiWebViewHost) {
        hosts[key] = host
    }

    fun unbindHost(key: String, host: AiWebViewHost) {
        if (hosts[key] === host) {
            hosts.remove(key)
        }
    }

    private fun sanitizeWebUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase(java.util.Locale.US)
        if (lower.startsWith("https://")) return trimmed
        if (lower.startsWith("http://")) {
            val allowedLan = runCatching {
                com.notebelle.core.data.network.LanCleartextPolicy.requireHttpsOrPrivateLan(trimmed)
                true
            }.getOrDefault(false)
            return if (allowedLan) trimmed else ""
        }
        return ""
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreate(
        context: Context,
        key: String,
        url: String,
    ): WebView? {
        val safeUrl = sanitizeWebUrl(url)
        val existing = views[key]
        if (existing != null) {
            (existing.parent as? ViewGroup)?.removeView(existing)
            if (loadedUrls[key] != safeUrl && safeUrl.isNotBlank()) {
                loadedUrls[key] = safeUrl
                existing.loadUrl(safeUrl)
            }
            hosts[key]?.onCanGoBackChange(existing.canGoBack())
            return existing
        }

        val wv = runCatching {
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.javaScriptCanOpenWindowsAutomatically = true
                settings.setSupportMultipleWindows(true)
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.userAgentString = settings.userAgentString.replace("; wv", "")

                runCatching {
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(this, true)
                }

                setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, _ ->
                    hosts[key]?.onDownload(downloadUrl, userAgent, contentDisposition, mimetype)
                }

                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, pageUrl: String?) {
                        hosts[key]?.onCanGoBackChange(view?.canGoBack() == true)
                        runCatching { CookieManager.getInstance().flush() }
                    }

                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val u = request?.url?.toString() ?: return false
                        return sanitizeWebUrl(u).isBlank()
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        hosts[key]?.onProgress(newProgress)
                    }

                    override fun onPermissionRequest(request: PermissionRequest?) {
                        if (request == null) return
                        val originStr = request.origin?.toString().orEmpty()
                        if (sanitizeWebUrl(originStr).isBlank()) {
                            request.deny()
                            return
                        }
                        val activeHost = hosts[key]
                        if (activeHost != null) {
                            activeHost.onPermissionRequest(request)
                        } else {
                            request.deny()
                        }
                    }

                    override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                        if (request != null) {
                            hosts[key]?.onPermissionRequestCanceled(request)
                        }
                    }

                    override fun onShowFileChooser(
                        webView: WebView?,
                        filePathCallback: ValueCallback<Array<Uri>>?,
                        fileChooserParams: FileChooserParams?,
                    ): Boolean {
                        if (filePathCallback == null) return false
                        return hosts[key]?.onShowFileChooser(filePathCallback, fileChooserParams) ?: false
                    }

                    override fun onCreateWindow(
                        view: WebView?,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: Message?,
                    ): Boolean {
                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                        val tempPopup = runCatching {
                            WebView(context).apply {
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        popupView: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val targetUrl = request?.url?.toString().orEmpty()
                                        val validated = sanitizeWebUrl(targetUrl)
                                        if (validated.isNotBlank()) {
                                            view?.loadUrl(validated)
                                        }
                                        runCatching {
                                            popupView?.stopLoading()
                                            popupView?.destroy()
                                        }
                                        return true
                                    }
                                }
                            }
                        }.getOrNull() ?: return false
                        // Pulizia di sicurezza nel caso shouldOverrideUrlLoading non venga mai chiamato
                        tempPopup.postDelayed({ runCatching { tempPopup.destroy() } }, 15_000L)
                        transport.webView = tempPopup
                        resultMsg.sendToTarget()
                        return true
                    }
                }

                if (safeUrl.isNotBlank()) {
                    loadUrl(safeUrl)
                }
            }
        }.getOrNull() ?: return null
        views[key] = wv
        loadedUrls[key] = safeUrl
        return wv
    }

    fun peek(key: String): WebView? = views[key]

    fun detach(key: String) {
        val wv = views[key] ?: return
        (wv.parent as? ViewGroup)?.removeView(wv)
    }

    fun destroyAll() {
        runCatching { CookieManager.getInstance().flush() }
        hosts.clear()
        views.values.forEach { wv ->
            runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
            runCatching { wv.destroy() }
        }
        views.clear()
        loadedUrls.clear()
    }
}

/**
 * Sub-Toolbar dedicata all'AI (si apre premendo `✦ AI` nella toolbar principale):
 * - Tasto `Chat`: apre/mostra o riduce istantaneamente la chat scelta nelle Impostazioni (API / ChatGPT / Gemini / Claude / Perplexity).
 * - Menu a cascata servizio (`▾`): cambio rapido del servizio Chat senza uscire dall'editor.
 * - Menu a cascata `AI Avanzata ▾`: Riassunto · Schema · Quiz · Impostazioni AI (indipendente dalla Chat aperta!).
 */
@Composable
internal fun AiSubToolbarContent(
    activeService: AiWebServicePref,
    hasCustomUrl: Boolean,
    chatVisible: Boolean,
    chatSessionActive: Boolean,
    vertical: Boolean,
    onToggleChat: () -> Unit,
    onSelectChatService: (AiWebServicePref) -> Unit,
    onOpenAdvancedTool: (AiAdvancedTool) -> Unit,
    onOpenSettings: () -> Unit,
) {
    var serviceMenuOpen by remember { mutableStateOf(false) }
    var advancedMenuOpen by remember { mutableStateOf(false) }

    val shortServiceName = when (activeService) {
        AiWebServicePref.API_CHAT -> "Chat API"
        AiWebServicePref.CUSTOM -> "Web AI"
        else -> activeService.label
    }

    val controls: @Composable () -> Unit = {
        // 1) Pillola unica unificata [● Chat | ▾] (sinistra apre/nasconde in 0 ms, destra menu a cascata servizio)
        Box {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (chatVisible) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
                border = BorderStroke(
                    1.dp,
                    if (chatVisible) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .clickable(onClick = onToggleChat)
                            .padding(start = 11.dp, end = 8.dp, top = 7.dp, bottom = 7.dp)
                            .testTag("ai-subtoolbar-chat-btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (chatSessionActive) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF2E7D32)),
                            )
                        }
                        Text(
                            text = shortServiceName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (chatVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(18.dp)
                            .background(VgTheme.colors.border),
                    )
                    Box(
                        modifier = Modifier
                            .clickable { serviceMenuOpen = true }
                            .padding(horizontal = 7.dp, vertical = 7.dp)
                            .testTag("ai-subtoolbar-service-picker"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = l10n("Cambia servizio Chat", "Switch chat service"),
                            modifier = Modifier.size(16.dp),
                            tint = if (chatVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            DropdownMenu(
                expanded = serviceMenuOpen,
                onDismissRequest = { serviceMenuOpen = false },
            ) {
                val items = buildList {
                    add(AiWebServicePref.API_CHAT)
                    add(AiWebServicePref.CHATGPT)
                    add(AiWebServicePref.GEMINI)
                    add(AiWebServicePref.CLAUDE)
                    add(AiWebServicePref.PERPLEXITY)
                    if (hasCustomUrl) add(AiWebServicePref.CUSTOM)
                }
                items.forEach { svc ->
                    DropdownMenuItem(
                        text = { Text(svc.label) },
                        trailingIcon = if (svc == activeService) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        onClick = {
                            serviceMenuOpen = false
                            onSelectChatService(svc)
                        },
                    )
                }
            }
        }

        // 2) Menu a cascata AI Avanzata (Riassunto · Schema · Quiz)
        Box {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, VgTheme.colors.border),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { advancedMenuOpen = true }
                    .testTag("ai-subtoolbar-advanced-btn"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = l10n("Studio AI", "AI Studio"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            DropdownMenu(
                expanded = advancedMenuOpen,
                onDismissRequest = { advancedMenuOpen = false },
            ) {
                AiAdvancedTool.entries.forEach { tool ->
                    val toolLabel = when (tool) {
                        AiAdvancedTool.SUMMARY -> l10n("Riassunto", "Summary")
                        AiAdvancedTool.SCHEMA -> l10n("Schema", "Outline")
                        AiAdvancedTool.QUIZ -> "Quiz"
                    }
                    DropdownMenuItem(
                        text = { Text(toolLabel) },
                        onClick = {
                            advancedMenuOpen = false
                            onOpenAdvancedTool(tool)
                        },
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(l10n("Impostazioni AI…", "AI Settings…")) },
                    leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    onClick = {
                        advancedMenuOpen = false
                        onOpenSettings()
                    },
                )
            }
        }
    }

    if (vertical) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.Start,
        ) { controls() }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) { controls() }
    }
}

/**
 * Linguetta discreta sul bordo destro dello schermo quando una sessione Chat è ridotta a icona:
 * 1 tap la riapre istantaneamente in 0ms senza perdere sessione né ricaricare il sito web!
 */
@Composable
internal fun AiMinimizedChatEdgePill(
    serviceLabel: String,
    onLeft: Boolean = false,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = if (onLeft) {
        RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)
    } else {
        RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)
    }
    Surface(
        shape = pillShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        shadowElevation = 6.dp,
        modifier = modifier
            .clip(pillShape)
            .clickable(onClick = onExpand)
            .testTag("ai-minimized-edge-pill"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2E7D32)),
            )
            Text(
                text = "✦",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = serviceLabel.take(3).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * Pannello Chat 50/50 dentro `TranscriptSplitHost` (divisore trascinabile, tela a sinistra 100% libera):
 * - Se `webService == API_CHAT`: Chat nativa completa con sessioni multiple, `+ Nuova chat`, cambio modello dall'header e allegato contesto opzionale.
 * - Altrimenti (`ChatGPT / Gemini / Claude / Perplexity / URL custom`): WebView persistente (mai distrutta quando ridotta!) + tasto `Apri app ↗`.
 * - Pulsante `—` riduce a linguetta sul bordo (0ms reload); `✕` termina la sessione liberando RAM.
 */
@Composable
internal fun AiChatSplitPane(
    vm: EditorViewModel,
    webViewCache: AiWebViewSessionCache,
    initialContextScope: EditorViewModel.AiContextScope?,
    hasSelection: Boolean,
    hasTranscript: Boolean,
    onSwapSide: () -> Unit,
    onMinimize: () -> Unit,
    onCloseSession: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val aiConfig by vm.aiConfig.collectAsStateWithLifecycle()

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ai-chat-split-pane"),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        if (aiConfig.webService == AiWebServicePref.API_CHAT) {
            ApiMultiSessionChatPane(
                vm = vm,
                initialContextScope = initialContextScope,
                hasSelection = hasSelection,
                hasTranscript = hasTranscript,
                onSwapSide = onSwapSide,
                onMinimize = onMinimize,
                onCloseSession = onCloseSession,
                onOpenSettings = onOpenSettings,
            )
        } else {
            PersistentWebAiChatPane(
                service = aiConfig.webService,
                customUrl = aiConfig.customWebUrl,
                webViewCache = webViewCache,
                onSwapSide = onSwapSide,
                onMinimize = onMinimize,
                onCloseSession = onCloseSession,
                onOpenSettings = onOpenSettings,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApiMultiSessionChatPane(
    vm: EditorViewModel,
    initialContextScope: EditorViewModel.AiContextScope?,
    hasSelection: Boolean,
    hasTranscript: Boolean,
    onSwapSide: () -> Unit,
    onMinimize: () -> Unit,
    onCloseSession: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val aiConfig by vm.aiConfig.collectAsStateWithLifecycle()
    val noteState by vm.aiNoteState.collectAsStateWithLifecycle()
    val busy by vm.aiBusy.collectAsStateWithLifecycle()
    val streamingText by vm.aiStreamingText.collectAsStateWithLifecycle()
    val error by vm.aiError.collectAsStateWithLifecycle()
    val visionNotice by vm.aiVisionNotice.collectAsStateWithLifecycle()
    val discoveredModels by vm.aiDiscoveredModels.collectAsStateWithLifecycle()
    val modelsLoading by vm.aiModelsLoading.collectAsStateWithLifecycle()
    val modelsError by vm.aiModelsError.collectAsStateWithLifecycle()

    val sessions = remember(noteState) { noteState.normalizedSessions() }
    val activeSession = remember(noteState) { noteState.activeSession() }
    val messages = activeSession?.messages.orEmpty()

    var sessionsMenuOpen by remember { mutableStateOf(false) }
    var scopeMenuOpen by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var attachedScope by remember(initialContextScope) { mutableStateOf(initialContextScope) }
    var attachViewImage by remember(aiConfig.supportsVision, initialContextScope) {
        mutableStateOf(aiConfig.supportsVision && initialContextScope == EditorViewModel.AiContextScope.SELECTION)
    }
    var chatInput by remember { mutableStateOf("") }

    val shouldAttachImage = aiConfig.supportsVision && attachViewImage

    fun copyText(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(l10nText("Risposta AI", "AI response"), text))
        Toast.makeText(context, l10nText("Copiato", "Copied"), Toast.LENGTH_SHORT).show()
    }

    val modelPickerOptions = remember(discoveredModels) {
        discoveredModels.map { m ->
            AiModelOptionUi(
                id = m.id,
                displayName = m.displayName,
                supportsVision = m.supportsVision,
                isFree = m.isFree,
                contextLength = m.contextLength,
                priceLabel = m.priceLabel,
                description = m.description,
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header stile ChatGPT/Gemini: Sessioni (☰) + Modello (▾) + Nuova chat (+) + Riduci (—) + Chiudi (✕)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box {
                IconButton(onClick = { sessionsMenuOpen = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Menu, contentDescription = l10n("Sessioni chat", "Chat sessions"), modifier = Modifier.size(18.dp))
                }
                DropdownMenu(
                    expanded = sessionsMenuOpen,
                    onDismissRequest = { sessionsMenuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(l10n("Nuova chat", "New chat"), fontWeight = FontWeight.SemiBold) },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        onClick = {
                            sessionsMenuOpen = false
                            vm.createNewAiChatSession()
                        },
                    )
                    if (sessions.isNotEmpty()) {
                        HorizontalDivider()
                        sessions.forEach { sess ->
                            val isCurrent = sess.id == activeSession?.id
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = sess.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                leadingIcon = if (isCurrent) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp)) }
                                } else null,
                                trailingIcon = {
                                    IconButton(
                                        onClick = { vm.deleteAiChatSession(sess.id) },
                                        modifier = Modifier.size(24.dp),
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = l10n("Elimina", "Delete"), modifier = Modifier.size(14.dp))
                                    }
                                },
                                onClick = {
                                    sessionsMenuOpen = false
                                    vm.selectAiChatSession(sess.id)
                                },
                            )
                        }
                    }
                }
            }

            // Pill modello cliccabile
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, VgTheme.colors.border),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable {
                        vm.refreshAiModels(force = false)
                        showModelPicker = true
                    }
                    .testTag("ai-header-model-pill"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = aiConfig.model.substringAfterLast('/'),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }

            Spacer(Modifier.weight(1f))

            IconButton(onClick = { vm.createNewAiChatSession() }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Add, contentDescription = l10n("Nuova chat", "New chat"), modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onSwapSide, modifier = Modifier.size(30.dp).testTag("ai-chat-swap")) {
                Icon(Icons.Default.Refresh, contentDescription = l10n("Scambia sinistra/destra", "Swap left/right"), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(
                onClick = onMinimize,
                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp),
                modifier = Modifier.testTag("ai-chat-minimize"),
            ) {
                Text("—", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            IconButton(
                onClick = onCloseSession,
                modifier = Modifier.size(30.dp).testTag("ai-chat-close"),
            ) {
                Icon(Icons.Default.Close, contentDescription = l10n("Chiudi", "Close"), modifier = Modifier.size(16.dp))
            }
        }

        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.5.dp))
        } else {
            HorizontalDivider(color = VgTheme.colors.border)
        }

        if (!aiConfig.isConfigured) {
            AiOnboardingBlock(
                title = l10n("Configura la tua API AI", "Configure your AI API"),
                description = l10n(
                    "Inserisci una chiave API (Gemini gratis, OpenRouter o Ollama locale) in Impostazioni → AI Studio per usare la Chat integrata.",
                    "Enter an API key (free Gemini, OpenRouter, or local Ollama) in Settings → AI Studio to use Built-in Chat.",
                ),
                buttonLabel = l10n("Apri Impostazioni AI", "Open AI Settings"),
                onAction = onOpenSettings,
            )
            return@Column
        }

        if (!aiConfig.consentAccepted) {
            AiOnboardingBlock(
                title = l10n("Consenso invio dati AI (opt-in)", "AI data sharing consent (opt-in)"),
                description = l10n(
                    "Solo quando invii un messaggio, il testo viene spedito a ${aiConfig.provider.label} (${aiConfig.model}). Nessun invio automatico in background.",
                    "Only when you send a message is the text sent to ${aiConfig.provider.label} (${aiConfig.model}). Nothing is ever sent automatically in the background.",
                ),
                buttonLabel = l10n("Acconsento e continua", "Agree and continue"),
                buttonTag = "ai-accept-consent",
                onAction = { vm.acceptAiConsent() },
            )
            return@Column
        }

        error?.let { errMsg ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Row(modifier = Modifier.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = errMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { vm.clearAiError() }, modifier = Modifier.size(22.dp)) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
        visionNotice?.let { notice ->
            Surface(
                color = Color(0x1FE65100),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = notice,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFB24000),
                    modifier = Modifier.padding(8.dp),
                )
            }
        }

        // Messaggi della sessione attiva (+ bolla live streaming parola-per-parola)
        val chatScroll = rememberScrollState()
        LaunchedEffect(messages.size, activeSession?.id, streamingText.length) {
            chatScroll.animateScrollTo(chatScroll.maxValue)
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(chatScroll)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (messages.isEmpty()) {
                val quickPrompts = quickChatPrompts()
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = activeSession?.title?.takeIf { it != "Nuova chat" && it != "New chat" }
                            ?: l10n("Nuova conversazione", "New conversation"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = l10n(
                            "Chatta liberamente come su ChatGPT/Gemini oppure allega il contesto della nota qui sotto.",
                            "Chat freely like ChatGPT/Gemini or attach your note context below.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        quickPrompts.forEach { starter ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !busy) {
                                        val effectiveScope = attachedScope ?: EditorViewModel.AiContextScope.CURRENT_PAGE
                                        vm.sendAiChat(effectiveScope, 1, 1, shouldAttachImage, starter)
                                    },
                            ) {
                                Text(
                                    text = starter,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }
            messages.forEach { msg ->
                val isUser = msg.role == "user"
                Surface(
                    shape = RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 14.dp,
                        bottomStart = if (isUser) 14.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 14.dp,
                    ),
                    color = if (isUser) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (isUser) 28.dp else 0.dp,
                            end = if (isUser) 0.dp else 14.dp,
                        ),
                ) {
                    Column(modifier = Modifier.padding(11.dp)) {
                        SelectionContainer {
                            Text(
                                text = formatAiMarkdown(msg.content),
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                            )
                        }
                        if (!isUser) {
                            Row(
                                modifier = Modifier.padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                TextButton(
                                    onClick = { vm.insertAiTextIntoNote(null, msg.content) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(l10n("Inserisci", "Insert"), style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(
                                    onClick = { copyText(msg.content) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(l10n("Copia", "Copy"), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
            if (busy && streamingText.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 4.dp, bottomEnd = 14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                    modifier = Modifier.fillMaxWidth().padding(end = 14.dp),
                ) {
                    Column(modifier = Modifier.padding(11.dp)) {
                        Text(
                            text = formatAiMarkdown(streamingText),
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = VgTheme.colors.border)

        // Barra contesto compatta + casella di input
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box {
                val scopeLabel = when (attachedScope) {
                    null -> l10n("Chat libera (nessun allegato)", "Free chat (no attachment)")
                    EditorViewModel.AiContextScope.SELECTION -> l10n("Contesto: Selezione", "Context: Selection")
                    EditorViewModel.AiContextScope.CURRENT_PAGE -> l10n("Contesto: Pagina", "Context: Page")
                    EditorViewModel.AiContextScope.WHOLE_NOTE -> l10n("Contesto: Tutta la nota", "Context: Whole note")
                    EditorViewModel.AiContextScope.TRANSCRIPT_ONLY -> l10n("Contesto: Trascrizione", "Context: Transcript")
                    EditorViewModel.AiContextScope.PAGE_RANGE -> l10n("Contesto: Pagina", "Context: Page")
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (attachedScope != null) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { scopeMenuOpen = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = scopeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (attachedScope != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(14.dp))
                    }
                }
                DropdownMenu(
                    expanded = scopeMenuOpen,
                    onDismissRequest = { scopeMenuOpen = false },
                ) {
                    val optFree = l10n("Chat libera (nessun contesto)", "Free chat (no context)")
                    val optSel = l10n("Selezione", "Selection")
                    val optPage = l10n("Pagina attuale", "Current page")
                    val optWhole = l10n("Tutta la nota", "Whole note")
                    val optTranscript = l10n("Trascrizione", "Transcript")
                    val options: List<Pair<EditorViewModel.AiContextScope?, String>> = buildList {
                        add(null to optFree)
                        if (hasSelection) add(EditorViewModel.AiContextScope.SELECTION to optSel)
                        add(EditorViewModel.AiContextScope.CURRENT_PAGE to optPage)
                        add(EditorViewModel.AiContextScope.WHOLE_NOTE to optWhole)
                        if (hasTranscript) add(EditorViewModel.AiContextScope.TRANSCRIPT_ONLY to optTranscript)
                    }
                    options.forEach { (sc, lbl) ->
                        DropdownMenuItem(
                            text = { Text(lbl) },
                            trailingIcon = if (attachedScope == sc) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp)) }
                            } else null,
                            onClick = {
                                scopeMenuOpen = false
                                attachedScope = sc
                            },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Tasto rapido "📷 Allega vista" (solo se il modello supporta Vision)
                if (aiConfig.supportsVision) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (attachViewImage) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (attachViewImage) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { attachViewImage = !attachViewImage }
                            .testTag("ai-chat-attach-vision"),
                    ) {
                        Text(
                            text = "📷",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = chatInput,
                    onValueChange = { chatInput = it },
                    placeholder = {
                        Text(
                            if (attachViewImage && aiConfig.supportsVision) {
                                l10n("Chiedi sulla vista allegata…", "Ask about the attached view…")
                            } else {
                                l10n("Scrivi un messaggio…", "Write a message…")
                            },
                        )
                    },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("ai-chat-input"),
                )
                if (busy) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable { vm.stopAiGeneration() }
                            .testTag("ai-chat-stop"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.onErrorContainer),
                            )
                        }
                    }
                } else {
                    IconButton(
                        onClick = {
                            val q = chatInput.trim()
                            if (q.isNotEmpty()) {
                                val sendImg = shouldAttachImage
                                chatInput = ""
                                attachViewImage = false
                                vm.sendAiChat(attachedScope, 1, 1, sendImg, q)
                            }
                        },
                        enabled = chatInput.isNotBlank(),
                        modifier = Modifier.testTag("ai-chat-send"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = l10n("Invia", "Send"))
                    }
                }
            }
        }
    }

    if (showModelPicker) {
        AiModelPickerDialog(
            providerLabel = aiConfig.provider.label,
            currentModelId = aiConfig.model,
            models = modelPickerOptions,
            isLiveList = discoveredModels.isNotEmpty(),
            loading = modelsLoading,
            errorMessage = modelsError,
            onRefresh = { vm.refreshAiModels(force = true) },
            onSelectModel = { picked ->
                vm.switchAiModel(picked.id, picked.supportsVision)
                showModelPicker = false
            },
            onDismiss = { showModelPicker = false },
        )
    }
}

private class WebAiInteractionBridge {
    var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    var pendingCameraUri: Uri? = null
    var pendingCameraFile: File? = null
    var pendingPermissionRequest: PermissionRequest? = null

    fun clearPendingFileChooser() {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
        cleanupEmptyCameraFile()
        pendingCameraUri = null
        pendingCameraFile = null
    }

    fun cleanupEmptyCameraFile() {
        val f = pendingCameraFile
        if (f != null && f.exists() && f.length() == 0L) {
            runCatching { f.delete() }
        }
    }

    fun clearPendingPermission() {
        runCatching { pendingPermissionRequest?.deny() }
        pendingPermissionRequest = null
    }

    fun clearAll() {
        clearPendingFileChooser()
        clearPendingPermission()
    }
}

@Composable
private fun PersistentWebAiChatPane(
    service: AiWebServicePref,
    customUrl: String,
    webViewCache: AiWebViewSessionCache,
    onSwapSide: () -> Unit,
    onMinimize: () -> Unit,
    onCloseSession: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val targetUrl = service.resolvedUrl(customUrl)
    val appInstalled = remember(service) { isNativeAiAppInstalled(context, service) }
    var canGoBack by remember(service.id) { mutableStateOf(webViewCache.peek(service.id)?.canGoBack() == true) }
    var loadProgress by remember(service.id) { mutableIntStateOf(0) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val bridge = remember(service.id) { WebAiInteractionBridge() }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pending = bridge.pendingPermissionRequest
        bridge.pendingPermissionRequest = null
        if (pending == null) return@rememberLauncherForActivityResult
        if (granted) {
            runCatching { pending.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) }
        } else {
            runCatching { pending.deny() }
            Toast.makeText(
                context,
                l10nText(
                    "Permesso microfono necessario per usare la voce nella chat AI.",
                    "Microphone permission is required for voice input in AI chat.",
                ),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = bridge.pendingFileCallback
        val cameraUri = bridge.pendingCameraUri
        val cameraFile = bridge.pendingCameraFile
        bridge.pendingFileCallback = null
        bridge.pendingCameraUri = null
        bridge.pendingCameraFile = null
        if (callback == null) {
            if (cameraFile != null && cameraFile.exists() && cameraFile.length() == 0L) {
                runCatching { cameraFile.delete() }
            }
            return@rememberLauncherForActivityResult
        }
        val uris = if (result.resultCode == Activity.RESULT_OK) {
            AiWebFileChooserHelper.extractResultUris(result.data, cameraUri, cameraFile)
        } else {
            null
        }
        if (uris == null || uris.none { it == cameraUri }) {
            if (cameraFile != null && cameraFile.exists() && cameraFile.length() == 0L) {
                runCatching { cameraFile.delete() }
            }
        }
        runCatching { callback.onReceiveValue(uris) }
    }

    val webHost = remember(service.id, context, audioPermissionLauncher, fileChooserLauncher) {
        object : AiWebViewHost {
            override fun onProgress(progress: Int) {
                loadProgress = progress
            }

            override fun onCanGoBackChange(canGoBackValue: Boolean) {
                canGoBack = canGoBackValue
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val handle = Runnable {
                    val requested = request.resources ?: emptyArray()
                    val wantsAudio = PermissionRequest.RESOURCE_AUDIO_CAPTURE in requested
                    val wantsVideo = PermissionRequest.RESOURCE_VIDEO_CAPTURE in requested
                    if (!wantsAudio) {
                        runCatching { request.deny() }
                        if (wantsVideo) {
                            Toast.makeText(
                                context,
                                l10nText(
                                    "Per il video in diretta usa \"Apri app ↗\". Puoi comunque allegare foto con +.",
                                    "For live video use \"Open app ↗\". You can still attach photos with +.",
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        return@Runnable
                    }
                    val hasMic = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasMic) {
                        runCatching { request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) }
                    } else {
                        bridge.clearPendingPermission()
                        bridge.pendingPermissionRequest = request
                        runCatching {
                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }.onFailure {
                            bridge.clearPendingPermission()
                        }
                    }
                }
                if (Looper.myLooper() == Looper.getMainLooper()) handle.run() else mainHandler.post(handle)
            }

            override fun onPermissionRequestCanceled(request: PermissionRequest) {
                if (bridge.pendingPermissionRequest == request) {
                    bridge.pendingPermissionRequest = null
                }
            }

            override fun onShowFileChooser(
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: WebChromeClient.FileChooserParams?,
            ): Boolean {
                bridge.clearPendingFileChooser()
                bridge.pendingFileCallback = filePathCallback

                val filter = AiWebFileChooserHelper.resolveMimeTypes(fileChooserParams?.acceptTypes)
                val allowMultiple = fileChooserParams?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE

                val docIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = filter.primaryType
                    if (filter.extraMimeTypes.isNotEmpty()) {
                        putExtra(Intent.EXTRA_MIME_TYPES, filter.extraMimeTypes.toTypedArray())
                    }
                    if (allowMultiple) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }

                var cameraIntent: Intent? = null
                if (filter.acceptsImages) {
                    runCatching {
                        val scanDir = File(context.cacheDir, "scans").apply { mkdirs() }
                        val photoFile = File(scanDir, "ai_capture_${System.currentTimeMillis()}.jpg")
                        val authority = "${context.packageName}.fileprovider"
                        val photoUri = FileProvider.getUriForFile(context, authority, photoFile)
                        val candidate = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                            putExtra(MediaStore.EXTRA_OUTPUT, photoUri)
                            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        if (candidate.resolveActivity(context.packageManager) != null) {
                            bridge.pendingCameraUri = photoUri
                            bridge.pendingCameraFile = photoFile
                            cameraIntent = candidate
                        }
                    }
                }

                val launchIntent = when {
                    fileChooserParams?.isCaptureEnabled == true && cameraIntent != null -> cameraIntent!!
                    cameraIntent != null -> Intent.createChooser(
                        docIntent,
                        l10nText("Allega file o media", "Attach file or media"),
                    ).apply {
                        putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(cameraIntent!!))
                    }
                    else -> docIntent
                }

                return runCatching {
                    fileChooserLauncher.launch(launchIntent)
                    true
                }.getOrElse {
                    bridge.clearPendingFileChooser()
                    Toast.makeText(
                        context,
                        l10nText("Nessun selettore file disponibile.", "No file picker available."),
                        Toast.LENGTH_SHORT,
                    ).show()
                    false
                }
            }

            override fun onDownload(
                url: String,
                userAgent: String?,
                contentDisposition: String?,
                mimeType: String?,
            ) {
                AiWebFileChooserHelper.downloadFromWebView(
                    context = context,
                    url = url,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                    mimeType = mimeType,
                )
            }
        }
    }

    // Collega subito l'host prima che AndroidView invochi factory/loadUrl, così microfono,
    // selettore file e barra di avanzamento sono attivi dal frame 0 anche dopo minimizzazione.
    remember(service.id, webHost) {
        webViewCache.bindHost(service.id, webHost)
        true
    }

    // Quando il pannello viene nascosto/ridotto, stacca SOLO la vista senza chiamare destroy()!
    DisposableEffect(service.id, webHost) {
        webViewCache.bindHost(service.id, webHost)
        onDispose {
            bridge.clearAll()
            webViewCache.unbindHost(service.id, webHost)
            webViewCache.detach(service.id)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Micro-barra essenziale: ← ↻ Nome · Apri app ↗ · — · ✕
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(
                onClick = { webViewCache.peek(service.id)?.goBack() },
                enabled = canGoBack,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = l10n("Indietro", "Back"), modifier = Modifier.size(16.dp))
            }
            IconButton(
                onClick = { webViewCache.peek(service.id)?.reload() },
                modifier = Modifier.size(30.dp),
            ) {
                Icon(Icons.Default.Refresh, contentDescription = l10n("Ricarica", "Reload"), modifier = Modifier.size(16.dp))
            }
            Text(
                text = service.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp).weight(1f),
            )
            if (appInstalled) {
                TextButton(
                    onClick = { launchNativeAiAppAdjacent(context, service) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.testTag("webai-open-split-app"),
                ) {
                    Text(l10n("Apri app ↗", "Open app ↗"), style = MaterialTheme.typography.labelSmall)
                }
            }
            IconButton(onClick = onSwapSide, modifier = Modifier.size(28.dp).testTag("ai-chat-swap")) {
                Icon(Icons.Default.Refresh, contentDescription = l10n("Scambia sinistra/destra", "Swap left/right"), modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(
                onClick = onMinimize,
                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp),
                modifier = Modifier.testTag("ai-chat-minimize"),
            ) {
                Text("—", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            IconButton(
                onClick = onCloseSession,
                modifier = Modifier.size(30.dp).testTag("ai-chat-close"),
            ) {
                Icon(Icons.Default.Close, contentDescription = l10n("Chiudi sessione", "Close session"), modifier = Modifier.size(16.dp))
            }
        }

        if (loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
        } else {
            HorizontalDivider(color = VgTheme.colors.border)
        }

        if (targetUrl.isBlank()) {
            AiOnboardingBlock(
                title = l10n("Nessun URL personalizzato configurato", "No custom URL configured"),
                description = l10n(
                    "Imposta l'indirizzo del tuo sito AI (es. https://duck.ai o https://chat.mistral.ai) in Impostazioni → AI Studio.",
                    "Set your AI website address (e.g. https://duck.ai or https://chat.mistral.ai) in Settings → AI Studio.",
                ),
                buttonLabel = l10n("Apri Impostazioni AI", "Open AI Settings"),
                onAction = onOpenSettings,
            )
        } else {
            androidx.compose.runtime.key(service.id, targetUrl) {
                AndroidView(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("ai-embedded-webview"),
                    factory = { ctx ->
                        webViewCache.getOrCreate(
                            context = ctx,
                            key = service.id,
                            url = targetUrl,
                        ) ?: android.widget.TextView(ctx).apply {
                            text = l10nText(
                                "Android System WebView non disponibile su questo dispositivo.\nUsa la Chat API integrata o apri il servizio nel browser.",
                                "Android System WebView is unavailable on this device.\nUse Built-in API Chat or open the service in a browser.",
                            )
                            setPadding(40, 48, 40, 48)
                            textSize = 14f
                        }
                    },
                )
            }
        }
    }
}

/**
 * Finestra dedicata "AI Avanzata" (Riassunto · Schema · Quiz):
 * completamente separata dalla Chat 50/50 così non chiude né ricarica mai la sessione Chat in background!
 */
@Composable
internal fun AiAdvancedToolDialog(
    vm: EditorViewModel,
    initialTool: AiAdvancedTool,
    initialScope: EditorViewModel.AiContextScope,
    hasSelection: Boolean,
    hasTranscript: Boolean,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val aiConfig by vm.aiConfig.collectAsStateWithLifecycle()
    val noteState by vm.aiNoteState.collectAsStateWithLifecycle()
    val busy by vm.aiBusy.collectAsStateWithLifecycle()
    val error by vm.aiError.collectAsStateWithLifecycle()
    val visionNotice by vm.aiVisionNotice.collectAsStateWithLifecycle()
    val discoveredModels by vm.aiDiscoveredModels.collectAsStateWithLifecycle()
    val modelsLoading by vm.aiModelsLoading.collectAsStateWithLifecycle()
    val modelsError by vm.aiModelsError.collectAsStateWithLifecycle()

    var activeTool by remember(initialTool) { mutableStateOf(initialTool) }
    var contextScope by remember(initialScope) {
        mutableStateOf(
            if (initialScope == EditorViewModel.AiContextScope.PAGE_RANGE) {
                EditorViewModel.AiContextScope.CURRENT_PAGE
            } else {
                initialScope
            },
        )
    }
    var showModelPicker by remember { mutableStateOf(false) }

    val shouldAttachImage = aiConfig.supportsVision && contextScope == EditorViewModel.AiContextScope.SELECTION

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, l10nText("$label copiato", "$label copied"), Toast.LENGTH_SHORT).show()
    }

    val modelPickerOptions = remember(discoveredModels) {
        discoveredModels.map { m ->
            AiModelOptionUi(
                id = m.id,
                displayName = m.displayName,
                supportsVision = m.supportsVision,
                isFree = m.isFree,
                contextLength = m.contextLength,
                priceLabel = m.priceLabel,
                description = m.description,
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .widthIn(max = 620.dp)
                .fillMaxHeight(0.82f)
                .testTag("ai-advanced-dialog"),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shadowElevation = 16.dp,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = l10n("✦ Studio AI", "✦ AI Studio"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, VgTheme.colors.border),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable {
                                vm.refreshAiModels(force = false)
                                showModelPicker = true
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = aiConfig.model.substringAfterLast('/'),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { onDismiss(); onOpenSettings() }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Settings, contentDescription = l10n("Impostazioni AI", "AI Settings"), modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, contentDescription = l10n("Chiudi", "Close"), modifier = Modifier.size(18.dp))
                    }
                }

                // Switcher pulito Riassunto · Schema · Quiz
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        AiAdvancedTool.entries.forEach { t ->
                            val sel = activeTool == t
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = if (sel) MaterialTheme.colorScheme.surface else Color.Transparent,
                                shadowElevation = if (sel) 1.dp else 0.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable { activeTool = t },
                            ) {
                                Box(modifier = Modifier.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = t.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                // Ambito compatto
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val lblSel = l10n("Selezione", "Selection")
                    val lblPage = l10n("Pagina", "Page")
                    val lblWhole = l10n("Tutta la nota", "Whole note")
                    val lblTranscript = l10n("Trascrizione", "Transcript")
                    val scopes = buildList {
                        if (hasSelection) add(EditorViewModel.AiContextScope.SELECTION to lblSel)
                        add(EditorViewModel.AiContextScope.CURRENT_PAGE to lblPage)
                        add(EditorViewModel.AiContextScope.WHOLE_NOTE to lblWhole)
                        if (hasTranscript) add(EditorViewModel.AiContextScope.TRANSCRIPT_ONLY to lblTranscript)
                    }
                    scopes.forEach { (sc, lbl) ->
                        val sel = contextScope == sc
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (sel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { contextScope = sc },
                        ) {
                            Text(
                                text = lbl,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.5.dp))
                } else {
                    HorizontalDivider(color = VgTheme.colors.border)
                }

                if (!aiConfig.isConfigured) {
                    AiOnboardingBlock(
                        title = l10n("Configura la tua API nelle Impostazioni", "Configure your API in Settings"),
                        description = l10n(
                            "Per Riassunto, Schema e Quiz configura una chiave API (es. Google Gemini gratis o OpenRouter) in Impostazioni → AI Studio.",
                            "For Summary, Outline, and Quiz, configure an API key (e.g. free Google Gemini or OpenRouter) in Settings → AI Studio.",
                        ),
                        buttonLabel = l10n("Apri Impostazioni AI", "Open AI Settings"),
                        onAction = { onDismiss(); onOpenSettings() },
                    )
                    return@Surface
                }

                if (!aiConfig.consentAccepted) {
                    AiOnboardingBlock(
                        title = l10n("Consenso invio dati AI (opt-in)", "AI data sharing consent (opt-in)"),
                        description = l10n(
                            "Solo quando premi Genera, il contenuto dell'ambito scelto viene inviato a ${aiConfig.provider.label} (${aiConfig.model}).",
                            "Only when you tap Generate is the selected content sent to ${aiConfig.provider.label} (${aiConfig.model}).",
                        ),
                        buttonLabel = l10n("Acconsento e continua", "Agree and continue"),
                        buttonTag = "ai-accept-consent",
                        onAction = { vm.acceptAiConsent() },
                    )
                    return@Surface
                }

                error?.let { errMsg ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = errMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { vm.clearAiError() }, modifier = Modifier.size(22.dp)) {
                                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
                visionNotice?.let { notice ->
                    Surface(
                        color = Color(0x1FE65100),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB24000),
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }

                when (activeTool) {
                    AiAdvancedTool.SUMMARY, AiAdvancedTool.SCHEMA -> {
                        val isSchema = activeTool == AiAdvancedTool.SCHEMA
                        val content = if (isSchema) noteState.keyPoints else noteState.summary
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (busy) {
                                    OutlinedButton(onClick = { vm.stopAiGeneration() }) {
                                        Text("Stop")
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            if (isSchema) vm.runAiKeyPoints(contextScope, 1, 1, shouldAttachImage)
                                            else vm.runAiSummary(contextScope, 1, 1, shouldAttachImage)
                                        },
                                        modifier = Modifier.testTag("ai-generate-btn"),
                                    ) {
                                        Text(
                                            if (content.isBlank()) {
                                                l10n("Genera ${activeTool.label}", "Generate ${activeTool.label}")
                                            } else {
                                                l10n("Rigenera", "Regenerate")
                                            },
                                        )
                                    }
                                }
                                if (content.isNotBlank()) {
                                    OutlinedButton(onClick = {
                                        val hdr = if (isSchema) {
                                            l10nText("Schema AI", "AI Outline")
                                        } else {
                                            l10nText("Riassunto AI", "AI Summary")
                                        }
                                        vm.insertAiTextIntoNote(hdr, content)
                                        onDismiss()
                                    }) {
                                        Text(l10n("Inserisci nella nota", "Insert into note"))
                                    }
                                    TextButton(onClick = { copyToClipboard(activeTool.label, content) }) {
                                        Text(l10n("Copia", "Copy"))
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, VgTheme.colors.border),
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(14.dp),
                                ) {
                                    if (content.isBlank()) {
                                        Text(
                                            text = if (isSchema) {
                                                l10n(
                                                    "Estrae uno schema compatto con definizioni, formule e punti chiave pronto per lo studio.",
                                                    "Extracts a compact study outline with definitions, formulas, and key points.",
                                                )
                                            } else {
                                                l10n(
                                                    "Crea un riassunto ordinato e leggibile dell'ambito selezionato.",
                                                    "Creates a clear, structured summary of the selected scope.",
                                                )
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        SelectionContainer {
                                            Text(
                                                text = formatAiMarkdown(content),
                                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AiAdvancedTool.QUIZ -> {
                        AiQuizTabContent(
                            questions = noteState.quiz,
                            busy = busy,
                            onGenerate = { count -> vm.runAiQuiz(contextScope, 1, 1, shouldAttachImage, count = count) },
                            onStop = { vm.stopAiGeneration() },
                            onSelectOption = { qIdx, optIdx -> vm.selectAiQuizOption(qIdx, optIdx) },
                            onRetryWrongOnly = { vm.retryAiQuizWrongOnly() },
                            onResetQuiz = { vm.resetAiQuizAnswers() },
                            onInsertIntoNote = {
                                val text = buildString {
                                    noteState.quiz.forEachIndexed { idx, q ->
                                        append("${idx + 1}. ${q.question}\n")
                                        q.options.forEachIndexed { oi, opt ->
                                            val mark = if (oi == q.correctIndex) "✓" else " "
                                            append("  [$mark] ${'A' + oi}) $opt\n")
                                        }
                                        if (q.explanation.isNotBlank()) append("  → ${q.explanation}\n")
                                        append('\n')
                                    }
                                }.trim()
                                vm.insertAiTextIntoNote(l10nText("Quiz di ripasso", "Review quiz"), text)
                                onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }

    if (showModelPicker) {
        AiModelPickerDialog(
            providerLabel = aiConfig.provider.label,
            currentModelId = aiConfig.model,
            models = modelPickerOptions,
            isLiveList = discoveredModels.isNotEmpty(),
            loading = modelsLoading,
            errorMessage = modelsError,
            onRefresh = { vm.refreshAiModels(force = true) },
            onSelectModel = { picked ->
                vm.switchAiModel(picked.id, picked.supportsVision)
                showModelPicker = false
            },
            onDismiss = { showModelPicker = false },
        )
    }
}

@Composable
private fun AiOnboardingBlock(
    title: String,
    description: String,
    buttonLabel: String,
    buttonTag: String? = null,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = onAction,
            modifier = if (buttonTag != null) Modifier.testTag(buttonTag) else Modifier,
        ) {
            Text(buttonLabel)
        }
    }
}

@Composable
private fun AiQuizTabContent(
    questions: List<AiQuizQuestion>,
    busy: Boolean,
    onGenerate: (count: Int) -> Unit,
    onStop: () -> Unit,
    onSelectOption: (questionIdx: Int, optionIdx: Int) -> Unit,
    onRetryWrongOnly: () -> Unit,
    onResetQuiz: () -> Unit,
    onInsertIntoNote: () -> Unit,
) {
    var questionCount by remember { mutableIntStateOf(5) }
    val answered = questions.count { it.selectedIndex >= 0 }
    val correct = questions.count { it.selectedIndex == it.correctIndex }
    val wrongCount = questions.count { it.selectedIndex >= 0 && it.selectedIndex != it.correctIndex }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Scelta numero domande 3 / 5 / 10
            listOf(3, 5, 10).forEach { n ->
                val sel = questionCount == n
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { questionCount = n },
                ) {
                    Text(
                        text = "$n",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    )
                }
            }
            if (busy) {
                OutlinedButton(onClick = onStop) {
                    Text("Stop")
                }
            } else {
                Button(onClick = { onGenerate(questionCount) }) {
                    Text(
                        if (questions.isEmpty()) {
                            l10n("Genera ($questionCount)", "Generate ($questionCount)")
                        } else {
                            l10n("Nuovo ($questionCount)", "New ($questionCount)")
                        },
                    )
                }
            }
            if (wrongCount > 0) {
                OutlinedButton(onClick = onRetryWrongOnly) {
                    Text(l10n("Ripeti errori ($wrongCount)", "Retry wrong ($wrongCount)"))
                }
            } else if (answered > 0 && answered == questions.size) {
                TextButton(onClick = onResetQuiz) {
                    Text(l10n("Ricomincia", "Restart"))
                }
            }
            if (questions.isNotEmpty()) {
                TextButton(onClick = onInsertIntoNote) {
                    Text(l10n("Inserisci", "Insert"))
                }
                Text(
                    text = "$correct/$answered ✓",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (questions.isEmpty()) {
                Text(
                    text = l10n(
                        "Genera $questionCount domande d'esame a scelta multipla con spiegazione immediata.",
                        "Generate $questionCount multiple-choice exam questions with instant explanations.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            questions.forEachIndexed { qIdx, q ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                    border = BorderStroke(1.dp, VgTheme.colors.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "${qIdx + 1}. ${q.question}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        q.options.forEachIndexed { oIdx, opt ->
                            val isChosen = q.selectedIndex == oIdx
                            val isCorrect = oIdx == q.correctIndex
                            val revealed = q.selectedIndex >= 0
                            val bg = when {
                                revealed && isCorrect -> Color(0x282E7D32)
                                revealed && isChosen && !isCorrect -> Color(0x28D32F2F)
                                else -> MaterialTheme.colorScheme.surface
                            }
                            val border = when {
                                revealed && isCorrect -> Color(0xFF2E7D32)
                                revealed && isChosen && !isCorrect -> Color(0xFFD32F2F)
                                else -> VgTheme.colors.border
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = bg,
                                border = BorderStroke(1.dp, border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectOption(qIdx, oIdx) },
                            ) {
                                Text(
                                    text = "${'A' + oIdx}) $opt",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                )
                            }
                        }
                        if (q.selectedIndex >= 0 && q.explanation.isNotBlank()) {
                            Text(
                                text = l10n("Spiegazione: ${q.explanation}", "Explanation: ${q.explanation}"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Formattatore leggero Markdown → AnnotatedString (titoli `#`, grassetto `**...**`, codice inline `` `...` ``, elenchi puntati).
 */
internal fun formatAiMarkdown(raw: String): AnnotatedString = buildAnnotatedString {
    val lines = raw.replace("\r\n", "\n").lines()
    lines.forEachIndexed { idx, line ->
        val trimmed = line.trimStart()
        when {
            trimmed.startsWith("### ") -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp)) {
                    appendInlineMarkdown(trimmed.removePrefix("### ").trim())
                }
            }
            trimmed.startsWith("## ") -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp)) {
                    appendInlineMarkdown(trimmed.removePrefix("## ").trim())
                }
            }
            trimmed.startsWith("# ") -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp)) {
                    appendInlineMarkdown(trimmed.removePrefix("# ").trim())
                }
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                append("• ")
                appendInlineMarkdown(trimmed.drop(2))
            }
            else -> appendInlineMarkdown(line)
        }
        if (idx < lines.lastIndex) append('\n')
    }
}

private fun AnnotatedString.Builder.appendInlineMarkdown(text: String) {
    var i = 0
    val n = text.length
    while (i < n) {
        if (i + 1 < n && text[i] == '*' && text[i + 1] == '*') {
            val end = text.indexOf("**", i + 2)
            if (end > i + 2) {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    append(text.substring(i + 2, end))
                }
                i = end + 2
                continue
            }
        }
        if (text[i] == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) {
                    append(text.substring(i + 1, end))
                }
                i = end + 1
                continue
            }
        }
        append(text[i])
        i++
    }
}
