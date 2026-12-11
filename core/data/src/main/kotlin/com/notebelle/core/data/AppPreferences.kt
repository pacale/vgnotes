package com.notebelle.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.notebelle.core.model.BackupPrefEntry
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "notebelle_prefs")

// Preferenze persistenti dell'app (DataStore). I valori sono stringhe grezze
// per non accoppiare core:data agli enum dei moduli feature/designsystem.
@Singleton
class AppPreferences @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: Context,
) {
    val toolbarPlacement: Flow<String> = context.dataStore.data.map { it[KEY_TOOLBAR] ?: "TOP" }
    val themeMode: Flow<String> = context.dataStore.data.map { it[KEY_THEME] ?: "AUTO" }

    // Quiete della punta prima dello snap hold-to-shape (ms), configurabile.
    val holdDelayMs: Flow<Int> = context.dataStore.data.map {
        (it[KEY_HOLD_DELAY] ?: DEFAULT_HOLD_DELAY_MS).coerceIn(MIN_HOLD_DELAY_MS, MAX_HOLD_DELAY_MS)
    }

    // Preset del Pen Box serializzati come JSON (lista di PenPreset). Vuoto =
    // nessun preset personalizzato: il VM usa i preset di default.
    val penPresetsJson: Flow<String> = context.dataStore.data.map { it[KEY_PEN_PRESETS] ?: "" }

    // Fase 2 (multi-astuccio): astucci nominati serializzati (lista di PenBox) +
    // astuccio attivo. pen_presets_json resta solo come sorgente di migrazione.
    val penBoxesJson: Flow<String> = context.dataStore.data.map { it[KEY_PEN_BOXES] ?: "" }
    val activePenBoxId: Flow<String> = context.dataStore.data.map { it[KEY_ACTIVE_PEN_BOX] ?: "" }

    // UI del Pen Box: posizione flottante (px, NaN = default), minimizzato,
    // nascondi nomi delle penne.
    val penBoxX: Flow<Float> = context.dataStore.data.map { it[KEY_PENBOX_X] ?: Float.NaN }
    val penBoxY: Flow<Float> = context.dataStore.data.map { it[KEY_PENBOX_Y] ?: Float.NaN }
    val penBoxMinimized: Flow<Boolean> = context.dataStore.data.map { it[KEY_PENBOX_MIN] ?: false }
    val penBoxHideNames: Flow<Boolean> = context.dataStore.data.map { it[KEY_PENBOX_HIDE_NAMES] ?: false }
    // Fase 1: master toggle di visibilità (OFF di default per un foglio pulito al primo avvio),
    // orientamento (AUTO/H/V) e snap opzionale ai bordi.
    val penBoxVisible: Flow<Boolean> = context.dataStore.data.map { it[KEY_PENBOX_VISIBLE] ?: false }
    val penBoxOrientation: Flow<String> = context.dataStore.data.map { it[KEY_PENBOX_ORIENTATION] ?: "AUTO" }
    val penBoxSnap: Flow<Boolean> = context.dataStore.data.map { it[KEY_PENBOX_SNAP] ?: false }
    // Aggiunta automatica pagina a fine documento: OFF di default. Se OFF, le pagine
    // si aggiungono solo manualmente (niente trigger automatico su scrittura/scroll).
    val autoAddPage: Flow<Boolean> = context.dataStore.data.map { it[KEY_AUTO_ADD_PAGE] ?: false }
    // Configurazione strumenti della barra dell'editor (ordine + visibilità, JSON).
    val toolbarItemsJson: Flow<String> = context.dataStore.data.map { it[KEY_TOOLBAR_ITEMS] ?: "" }
    // WP4c: curva pressione (gamma 0.5–2.0, 1.0 = lineare).
    val pressureGamma: Flow<Float> = context.dataStore.data.map {
        (it[KEY_PRESSURE_GAMMA] ?: 1.0f).coerceIn(0.5f, 2.0f)
    }
    // WP4c fallback: velocità→spessore (pressione simulata dalla velocità) quando
    // il pennino non espone pressione reale. Toggle manuale, OFF di default.
    val velocityFallback: Flow<Boolean> = context.dataStore.data.map { it[KEY_VELOCITY_FALLBACK] ?: false }
    // WP4e: mapping pulsanti penna (StylusButtonAction.storedValue).
    val stylusPrimaryAction: Flow<String> = context.dataStore.data.map { it[KEY_STYLUS_PRIMARY] ?: "ERASER" }
    val stylusSecondaryAction: Flow<String> = context.dataStore.data.map { it[KEY_STYLUS_SECONDARY] ?: "NONE" }
    // KeyCode personalizzati (0 = auto-detect standard Android + profili OEM multi-brand).
    val stylusPrimaryKeyCode: Flow<Int> = context.dataStore.data.map { it[KEY_STYLUS_PRIMARY_KEYCODE] ?: 0 }
    val stylusSecondaryKeyCode: Flow<Int> = context.dataStore.data.map { it[KEY_STYLUS_SECONDARY_KEYCODE] ?: 0 }
    // Slot colore personalizzabili nella sub-toolbar (CSV di int ARGB; vuoto = default).
    val toolbarColorSlots: Flow<String> = context.dataStore.data.map { it[KEY_TOOLBAR_COLORS] ?: "" }
    // WP4a: capability rilevate nell'editor e persistite per mostrarle in Settings.
    val stylusHasPressure: Flow<Boolean> = context.dataStore.data.map { it[KEY_STYLUS_CAP_PRESSURE] ?: false }
    val stylusHasTilt: Flow<Boolean> = context.dataStore.data.map { it[KEY_STYLUS_CAP_TILT] ?: false }
    val stylusHasButtons: Flow<Boolean> = context.dataStore.data.map { it[KEY_STYLUS_CAP_BUTTONS] ?: false }
    // Fase 2: memoria ultimo spessore/colore/opacità/pattern per strumento + gomma.
    val toolMemoryJson: Flow<String> = context.dataStore.data.map { it[KEY_TOOL_MEMORY] ?: "" }
    // Fase 2: Handwriting Stabilizer (0.0 = off, 1.0 = max).
    val stabilizerStrength: Flow<Float> = context.dataStore.data.map {
        (it[KEY_STABILIZER] ?: 0f).coerceIn(0f, 1f)
    }
    // Fase 2: spicchi personalizzabili dell'Arc Menu radiale (CSV nomi ArcMenuAction).
    val arcMenuItemsCsv: Flow<String> = context.dataStore.data.map { it[KEY_ARC_MENU_ITEMS] ?: "" }
    // Fase 5 (5B): qualità registrazione audio AAC/m4a (VOICE_64 / STANDARD_96 / HIGH_128).
    val audioQuality: Flow<String> = context.dataStore.data.map { it[KEY_AUDIO_QUALITY] ?: "STANDARD_96" }
    // Pulizia voce e chiarezza (default ON): VOICE_RECOGNITION + NoiseSuppressor/AGC hardware in registrazione.
    val audioVoiceCleanup: Flow<Boolean> = context.dataStore.data.map { it[KEY_AUDIO_VOICE_CLEANUP] ?: true }
    // Filtro anti-ticchettio pennino (default ON): passa-alto 130 Hz + attenuazione colpi sul vetro.
    val audioTapFilter: Flow<Boolean> = context.dataStore.data.map { it[KEY_AUDIO_TAP_FILTER] ?: true }
    // Riduzione brusio nei silenzi / Noise Gate morbido (default OFF).
    val audioNoiseGate: Flow<Boolean> = context.dataStore.data.map { it[KEY_AUDIO_NOISE_GATE] ?: false }
    // Chiarezza voce in riproduzione (default ON): LoudnessEnhancer +6 dB + EQ presenza vocale.
    val audioVoiceBoost: Flow<Boolean> = context.dataStore.data.map { it[KEY_AUDIO_VOICE_BOOST] ?: true }
    // Evidenziazione arancione dei tratti sincronizzati durante il playback audio (default ON).
    val audioStrokeHighlightEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_AUDIO_STROKE_HIGHLIGHT] ?: true }
    // Trascrizione offline post-registrazione automatica (default OFF: su richiesta).
    val audioAutoTranscribe: Flow<Boolean> = context.dataStore.data.map { it[KEY_AUDIO_AUTO_TRANSCRIBE] ?: false }
    // Lingua trascrizione offline ("it", "en", "" per auto).
    val audioTranscriptLanguage: Flow<String> = context.dataStore.data.map { it[KEY_AUDIO_TRANSCRIPT_LANG] ?: "it" }
    // Modello ASR offline selezionato ("fastconformer_eu", "base", "tiny", "parakeet_v3").
    val audioWhisperModelId: Flow<String> = context.dataStore.data.map { it[KEY_AUDIO_WHISPER_MODEL] ?: "fastconformer_eu" }
    // Disegno con il dito (default OFF: solo penna stilo; se ON, 1 dito disegna e 2 dita scorrono/zoomano).
    val fingerDrawingEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_FINGER_DRAWING] ?: false }

    // Fase 6A: Backup completo (.vgbackup) & Backup automatico SAF
    val lastBackupAtMs: Flow<Long> = context.dataStore.data.map { it[KEY_LAST_BACKUP_AT] ?: 0L }
    val autoBackupFolderUri: Flow<String> = context.dataStore.data.map { it[KEY_AUTO_BACKUP_FOLDER_URI] ?: "" }
    val autoBackupFolderLabel: Flow<String> = context.dataStore.data.map { it[KEY_AUTO_BACKUP_FOLDER_LABEL] ?: "" }
    val autoBackupIntervalDays: Flow<Int> = context.dataStore.data.map { it[KEY_AUTO_BACKUP_INTERVAL_DAYS] ?: 0 }
    val autoBackupIncludeAudio: Flow<Boolean> = context.dataStore.data.map { it[KEY_AUTO_BACKUP_INCLUDE_AUDIO] ?: false }
    val lastAutoBackupAtMs: Flow<Long> = context.dataStore.data.map { it[KEY_LAST_AUTO_BACKUP_AT] ?: 0L }
    val lastAutoBackupError: Flow<String> = context.dataStore.data.map { it[KEY_LAST_AUTO_BACKUP_ERROR] ?: "" }

    // Fase 6B: Privacy e blocco biometrico/PIN
    val appLockEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_APP_LOCK_ENABLED] ?: false }
    val appLockTimeoutMs: Flow<Long> = context.dataStore.data.map { it[KEY_APP_LOCK_TIMEOUT_MS] ?: 0L }
    val flagSecureOnLocked: Flow<Boolean> = context.dataStore.data.map { it[KEY_FLAG_SECURE_ON_LOCKED] ?: true }

    // Fase 7C: Riconoscimento scrittura a mano in background (ML Kit Digital Ink)
    val hwrAutoIndexEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_HWR_AUTO_INDEX] ?: true }
    val hwrLanguageTag: Flow<String> = context.dataStore.data.map { it[KEY_HWR_LANGUAGE_TAG] ?: "it-IT" }
    // Fase 7A/7E: Visibilità segnalibri visivi sulla nota (barra destra + bandierine)
    val visualBookmarksVisible: Flow<Boolean> = context.dataStore.data.map { it[KEY_VISUAL_BOOKMARKS_VISIBLE] ?: true }

    // Fase 7D: Backup Cloud WebDAV (credenziali cifrate con Android Keystore, mai esportate nei backup)
    val webDavUrl: Flow<String> = context.dataStore.data.map { it[KEY_WEBDAV_URL] ?: "" }
    val webDavUsername: Flow<String> = context.dataStore.data.map { it[KEY_WEBDAV_USERNAME] ?: "" }
    val webDavEncryptedPassword: Flow<String> = context.dataStore.data.map { it[KEY_WEBDAV_ENC_PASSWORD] ?: "" }
    val webDavEncryptedBackupPassword: Flow<String> = context.dataStore.data.map { it[KEY_WEBDAV_ENC_BACKUP_PW] ?: "" }
    val webDavAutoIntervalDays: Flow<Int> = context.dataStore.data.map { it[KEY_WEBDAV_AUTO_INTERVAL_DAYS] ?: 0 }
    val webDavIncludeAudio: Flow<Boolean> = context.dataStore.data.map { it[KEY_WEBDAV_INCLUDE_AUDIO] ?: false }
    val lastWebDavSyncAtMs: Flow<Long> = context.dataStore.data.map { it[KEY_WEBDAV_LAST_SYNC_AT] ?: 0L }
    val lastWebDavSyncError: Flow<String> = context.dataStore.data.map { it[KEY_WEBDAV_LAST_SYNC_ERROR] ?: "" }

    // Fase 9A: AI Studio (100% opt-in; chiavi API cifrate separatamente per provider con Android Keystore, mai esportate nei backup)
    val aiProvider: Flow<String> = context.dataStore.data.map { it[KEY_AI_PROVIDER] ?: "GEMINI" }
    val aiModel: Flow<String> = context.dataStore.data.map { prefs ->
        val prov = prefs[KEY_AI_PROVIDER] ?: "GEMINI"
        val perProv = prefs[modelKeyForProvider(prov)]
        if (!perProv.isNullOrBlank()) perProv else (prefs[KEY_AI_MODEL] ?: defaultModelForProvider(prov))
    }
    val aiCustomBaseUrl: Flow<String> = context.dataStore.data.map { it[KEY_AI_CUSTOM_BASE_URL] ?: "" }
    val aiEncryptedApiKey: Flow<String> = context.dataStore.data.map { prefs ->
        val prov = prefs[KEY_AI_PROVIDER] ?: "GEMINI"
        encryptedKeyForProvider(prefs, prov)
    }
    val aiEncryptedApiKeysByProvider: Flow<Map<String, String>> = context.dataStore.data.map { prefs ->
        mapOf(
            "GEMINI" to encryptedKeyForProvider(prefs, "GEMINI"),
            "OPENROUTER" to encryptedKeyForProvider(prefs, "OPENROUTER"),
            "OPENAI_COMPATIBLE" to encryptedKeyForProvider(prefs, "OPENAI_COMPATIBLE"),
        )
    }
    val aiModelsByProvider: Flow<Map<String, String>> = context.dataStore.data.map { prefs ->
        val activeProv = prefs[KEY_AI_PROVIDER] ?: "GEMINI"
        val legacyModel = prefs[KEY_AI_MODEL].orEmpty()
        mapOf(
            "GEMINI" to (prefs[KEY_AI_MODEL_GEMINI]?.takeIf { it.isNotBlank() }
                ?: if (activeProv == "GEMINI" && legacyModel.isNotBlank()) legacyModel else defaultModelForProvider("GEMINI")),
            "OPENROUTER" to (prefs[KEY_AI_MODEL_OPENROUTER]?.takeIf { it.isNotBlank() }
                ?: if (activeProv == "OPENROUTER" && legacyModel.isNotBlank()) legacyModel else defaultModelForProvider("OPENROUTER")),
            "OPENAI_COMPATIBLE" to (prefs[KEY_AI_MODEL_OPENAI_COMPAT]?.takeIf { it.isNotBlank() }
                ?: if (activeProv == "OPENAI_COMPATIBLE" && legacyModel.isNotBlank()) legacyModel else defaultModelForProvider("OPENAI_COMPATIBLE")),
        )
    }
    val aiModelSupportsVision: Flow<Boolean> = context.dataStore.data.map { it[KEY_AI_SUPPORTS_VISION] ?: true }
    val aiConsentAccepted: Flow<Boolean> = context.dataStore.data.map { it[KEY_AI_CONSENT_ACCEPTED] ?: false }
    val aiWebService: Flow<String> = context.dataStore.data.map { it[KEY_AI_WEB_SERVICE] ?: "API_CHAT" }
    val aiCustomWebUrl: Flow<String> = context.dataStore.data.map { it[KEY_AI_CUSTOM_WEB_URL] ?: "" }
    val aiResponseStyle: Flow<String> = context.dataStore.data.map { it[KEY_AI_RESPONSE_STYLE] ?: "BALANCED" }
    val onboardingCompleted: Flow<Boolean> = context.dataStore.data.map { it[KEY_ONBOARDING_COMPLETED] ?: false }
    // Controllo aggiornamenti GitHub Releases (100% opzionale, default ON, 1 check / 24h)
    val autoCheckUpdates: Flow<Boolean> = context.dataStore.data.map { it[KEY_AUTO_CHECK_UPDATES] ?: true }
    val lastUpdateCheckMs: Flow<Long> = context.dataStore.data.map { it[KEY_LAST_UPDATE_CHECK_MS] ?: 0L }
    val ignoredUpdateTag: Flow<String> = context.dataStore.data.map { it[KEY_IGNORED_UPDATE_TAG] ?: "" }

    suspend fun setToolbarPlacement(value: String) {
        context.dataStore.edit { it[KEY_TOOLBAR] = value }
    }

    suspend fun setThemeMode(value: String) {
        context.dataStore.edit { it[KEY_THEME] = value }
    }

    suspend fun setHoldDelayMs(value: Int) {
        context.dataStore.edit { it[KEY_HOLD_DELAY] = value.coerceIn(MIN_HOLD_DELAY_MS, MAX_HOLD_DELAY_MS) }
    }

    suspend fun setPenPresetsJson(value: String) {
        context.dataStore.edit { it[KEY_PEN_PRESETS] = value }
    }

    suspend fun setPenBoxesJson(value: String) {
        context.dataStore.edit { it[KEY_PEN_BOXES] = value }
    }

    suspend fun setActivePenBoxId(value: String) {
        context.dataStore.edit { it[KEY_ACTIVE_PEN_BOX] = value }
    }

    suspend fun setPenBoxPosition(x: Float, y: Float) {
        context.dataStore.edit { it[KEY_PENBOX_X] = x; it[KEY_PENBOX_Y] = y }
    }

    suspend fun setPenBoxMinimized(value: Boolean) {
        context.dataStore.edit { it[KEY_PENBOX_MIN] = value }
    }

    suspend fun setPenBoxHideNames(value: Boolean) {
        context.dataStore.edit { it[KEY_PENBOX_HIDE_NAMES] = value }
    }

    suspend fun setPenBoxVisible(value: Boolean) {
        context.dataStore.edit { it[KEY_PENBOX_VISIBLE] = value }
    }

    suspend fun setPenBoxOrientation(value: String) {
        context.dataStore.edit { it[KEY_PENBOX_ORIENTATION] = value }
    }

    suspend fun setPenBoxSnap(value: Boolean) {
        context.dataStore.edit { it[KEY_PENBOX_SNAP] = value }
    }


    suspend fun setAutoAddPage(value: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_ADD_PAGE] = value }
    }

    suspend fun setToolbarItemsJson(value: String) {
        context.dataStore.edit { it[KEY_TOOLBAR_ITEMS] = value }
    }

    suspend fun setPressureGamma(value: Float) {
        context.dataStore.edit { it[KEY_PRESSURE_GAMMA] = value.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setVelocityFallback(value: Boolean) {
        context.dataStore.edit { it[KEY_VELOCITY_FALLBACK] = value }
    }

    suspend fun setStylusPrimaryAction(value: String) {
        context.dataStore.edit { it[KEY_STYLUS_PRIMARY] = value }
    }

    suspend fun setStylusSecondaryAction(value: String) {
        context.dataStore.edit { it[KEY_STYLUS_SECONDARY] = value }
    }

    suspend fun setStylusPrimaryKeyCode(value: Int) {
        context.dataStore.edit { it[KEY_STYLUS_PRIMARY_KEYCODE] = value }
    }

    suspend fun setStylusSecondaryKeyCode(value: Int) {
        context.dataStore.edit { it[KEY_STYLUS_SECONDARY_KEYCODE] = value }
    }

    suspend fun setToolbarColorSlots(value: String) {
        context.dataStore.edit { it[KEY_TOOLBAR_COLORS] = value }
    }

    suspend fun setStylusCapabilities(pressure: Boolean, tilt: Boolean, buttons: Boolean) {
        context.dataStore.edit {
            it[KEY_STYLUS_CAP_PRESSURE] = pressure
            it[KEY_STYLUS_CAP_TILT] = tilt
            it[KEY_STYLUS_CAP_BUTTONS] = buttons
        }
    }

    suspend fun setToolMemoryJson(value: String) {
        context.dataStore.edit { it[KEY_TOOL_MEMORY] = value }
    }

    suspend fun setStabilizerStrength(value: Float) {
        context.dataStore.edit { it[KEY_STABILIZER] = value.coerceIn(0f, 1f) }
    }

    suspend fun setArcMenuItemsCsv(value: String) {
        context.dataStore.edit { it[KEY_ARC_MENU_ITEMS] = value }
    }

    suspend fun setAudioQuality(value: String) {
        context.dataStore.edit { it[KEY_AUDIO_QUALITY] = value }
    }

    suspend fun setAudioVoiceCleanup(value: Boolean) {
        context.dataStore.edit { it[KEY_AUDIO_VOICE_CLEANUP] = value }
    }

    suspend fun setAudioTapFilter(value: Boolean) {
        context.dataStore.edit { it[KEY_AUDIO_TAP_FILTER] = value }
    }

    suspend fun setAudioNoiseGate(value: Boolean) {
        context.dataStore.edit { it[KEY_AUDIO_NOISE_GATE] = value }
    }

    suspend fun setAudioVoiceBoost(value: Boolean) {
        context.dataStore.edit { it[KEY_AUDIO_VOICE_BOOST] = value }
    }

    suspend fun setAudioStrokeHighlightEnabled(value: Boolean) {
        context.dataStore.edit { it[KEY_AUDIO_STROKE_HIGHLIGHT] = value }
    }

    suspend fun setAudioAutoTranscribe(value: Boolean) {
        context.dataStore.edit { it[KEY_AUDIO_AUTO_TRANSCRIBE] = value }
    }

    suspend fun setAudioTranscriptLanguage(value: String) {
        context.dataStore.edit { it[KEY_AUDIO_TRANSCRIPT_LANG] = value }
    }

    suspend fun setAudioWhisperModelId(value: String) {
        context.dataStore.edit { it[KEY_AUDIO_WHISPER_MODEL] = value }
    }

    suspend fun setFingerDrawingEnabled(value: Boolean) {
        context.dataStore.edit { it[KEY_FINGER_DRAWING] = value }
    }

    suspend fun setOnboardingCompleted(value: Boolean) {
        context.dataStore.edit { it[KEY_ONBOARDING_COMPLETED] = value }
    }

    suspend fun setLastBackupAtMs(value: Long) {
        context.dataStore.edit { it[KEY_LAST_BACKUP_AT] = value }
    }

    suspend fun setAutoBackupFolder(uri: String, label: String) {
        context.dataStore.edit {
            it[KEY_AUTO_BACKUP_FOLDER_URI] = uri
            it[KEY_AUTO_BACKUP_FOLDER_LABEL] = label
            it[KEY_LAST_AUTO_BACKUP_ERROR] = ""
        }
    }

    suspend fun clearAutoBackupFolder() {
        context.dataStore.edit {
            it.remove(KEY_AUTO_BACKUP_FOLDER_URI)
            it.remove(KEY_AUTO_BACKUP_FOLDER_LABEL)
            it[KEY_AUTO_BACKUP_INTERVAL_DAYS] = 0
            it[KEY_LAST_AUTO_BACKUP_ERROR] = ""
        }
    }

    suspend fun setAutoBackupIntervalDays(days: Int) {
        context.dataStore.edit { it[KEY_AUTO_BACKUP_INTERVAL_DAYS] = days.coerceAtLeast(0) }
    }

    suspend fun setAutoBackupIncludeAudio(value: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_BACKUP_INCLUDE_AUDIO] = value }
    }

    suspend fun recordAutoBackupSuccess(timestampMs: Long) {
        context.dataStore.edit {
            it[KEY_LAST_BACKUP_AT] = timestampMs
            it[KEY_LAST_AUTO_BACKUP_AT] = timestampMs
            it[KEY_LAST_AUTO_BACKUP_ERROR] = ""
        }
    }

    suspend fun setLastAutoBackupError(message: String) {
        context.dataStore.edit { it[KEY_LAST_AUTO_BACKUP_ERROR] = message }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setAppLockTimeoutMs(timeoutMs: Long) {
        context.dataStore.edit { it[KEY_APP_LOCK_TIMEOUT_MS] = timeoutMs.coerceAtLeast(0L) }
    }

    suspend fun setFlagSecureOnLocked(enabled: Boolean) {
        context.dataStore.edit { it[KEY_FLAG_SECURE_ON_LOCKED] = enabled }
    }

    suspend fun setHwrAutoIndexEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HWR_AUTO_INDEX] = enabled }
    }

    suspend fun setHwrLanguageTag(langTag: String) {
        context.dataStore.edit { it[KEY_HWR_LANGUAGE_TAG] = langTag }
    }

    suspend fun setVisualBookmarksVisible(visible: Boolean) {
        context.dataStore.edit { it[KEY_VISUAL_BOOKMARKS_VISIBLE] = visible }
    }

    suspend fun setWebDavConfig(
        url: String,
        username: String,
        encryptedPassword: String,
        encryptedBackupPassword: String,
    ) {
        context.dataStore.edit {
            it[KEY_WEBDAV_URL] = url.trim()
            it[KEY_WEBDAV_USERNAME] = username.trim()
            it[KEY_WEBDAV_ENC_PASSWORD] = encryptedPassword
            it[KEY_WEBDAV_ENC_BACKUP_PW] = encryptedBackupPassword
            it[KEY_WEBDAV_LAST_SYNC_ERROR] = ""
        }
    }

    suspend fun clearWebDavConfig() {
        context.dataStore.edit {
            it.remove(KEY_WEBDAV_URL)
            it.remove(KEY_WEBDAV_USERNAME)
            it.remove(KEY_WEBDAV_ENC_PASSWORD)
            it.remove(KEY_WEBDAV_ENC_BACKUP_PW)
            it[KEY_WEBDAV_AUTO_INTERVAL_DAYS] = 0
            it[KEY_WEBDAV_LAST_SYNC_ERROR] = ""
        }
    }

    suspend fun setWebDavAutoIntervalDays(days: Int) {
        context.dataStore.edit { it[KEY_WEBDAV_AUTO_INTERVAL_DAYS] = days.coerceAtLeast(0) }
    }

    suspend fun setWebDavIncludeAudio(value: Boolean) {
        context.dataStore.edit { it[KEY_WEBDAV_INCLUDE_AUDIO] = value }
    }

    suspend fun recordWebDavSyncSuccess(timestampMs: Long) {
        context.dataStore.edit {
            it[KEY_LAST_BACKUP_AT] = timestampMs
            it[KEY_WEBDAV_LAST_SYNC_AT] = timestampMs
            it[KEY_WEBDAV_LAST_SYNC_ERROR] = ""
        }
    }

    suspend fun setLastWebDavSyncError(message: String) {
        context.dataStore.edit { it[KEY_WEBDAV_LAST_SYNC_ERROR] = message }
    }

    suspend fun saveAiStudioConfig(
        provider: String,
        model: String,
        customBaseUrl: String,
        encryptedApiKey: String?,
        supportsVision: Boolean,
    ) {
        val normProv = provider.uppercase()
        context.dataStore.edit {
            it[KEY_AI_PROVIDER] = normProv
            it[KEY_AI_MODEL] = model.trim()
            it[modelKeyForProvider(normProv)] = model.trim()
            it[KEY_AI_CUSTOM_BASE_URL] = customBaseUrl.trim()
            if (encryptedApiKey != null) {
                it[encKeyForProvider(normProv)] = encryptedApiKey
                it[KEY_AI_ENC_API_KEY] = encryptedApiKey
            } else {
                // Migra eventuale chiave legacy al nuovo slot dedicato del provider se presente
                val existing = it[encKeyForProvider(normProv)].orEmpty()
                val legacy = it[KEY_AI_ENC_API_KEY].orEmpty()
                if (existing.isEmpty() && legacy.isNotEmpty() && (it[KEY_AI_PROVIDER] ?: "GEMINI") == normProv) {
                    it[encKeyForProvider(normProv)] = legacy
                }
            }
            it[KEY_AI_SUPPORTS_VISION] = supportsVision
        }
    }

    suspend fun clearAiApiKey(provider: String? = null) {
        context.dataStore.edit {
            val targetProv = (provider ?: it[KEY_AI_PROVIDER] ?: "GEMINI").uppercase()
            it.remove(encKeyForProvider(targetProv))
            if ((it[KEY_AI_PROVIDER] ?: "GEMINI").equals(targetProv, ignoreCase = true)) {
                it.remove(KEY_AI_ENC_API_KEY)
            }
        }
    }

    private fun encKeyForProvider(provider: String) = when (provider.uppercase()) {
        "OPENROUTER" -> KEY_AI_ENC_API_KEY_OPENROUTER
        "OPENAI_COMPATIBLE" -> KEY_AI_ENC_API_KEY_OPENAI_COMPAT
        else -> KEY_AI_ENC_API_KEY_GEMINI
    }

    private fun modelKeyForProvider(provider: String) = when (provider.uppercase()) {
        "OPENROUTER" -> KEY_AI_MODEL_OPENROUTER
        "OPENAI_COMPATIBLE" -> KEY_AI_MODEL_OPENAI_COMPAT
        else -> KEY_AI_MODEL_GEMINI
    }

    private fun defaultModelForProvider(provider: String) = when (provider.uppercase()) {
        "OPENROUTER" -> "deepseek/deepseek-chat-v3-0324:free"
        "OPENAI_COMPATIBLE" -> "llama-3.3-70b-versatile"
        else -> "gemini-3.5-flash-lite"
    }

    private fun encryptedKeyForProvider(prefs: Preferences, provider: String): String {
        val norm = provider.uppercase()
        val dedicated = prefs[encKeyForProvider(norm)].orEmpty()
        if (dedicated.isNotEmpty()) return dedicated
        // Fallback/migrazione trasparente per la chiave salvata prima della separazione per provider
        val activeProv = (prefs[KEY_AI_PROVIDER] ?: "GEMINI").uppercase()
        return if (activeProv == norm) prefs[KEY_AI_ENC_API_KEY].orEmpty() else ""
    }

    suspend fun setAiConsentAccepted(accepted: Boolean) {
        context.dataStore.edit { it[KEY_AI_CONSENT_ACCEPTED] = accepted }
    }

    suspend fun setAiWebService(serviceId: String) {
        context.dataStore.edit { it[KEY_AI_WEB_SERVICE] = serviceId }
    }

    suspend fun setAiCustomWebUrl(url: String) {
        context.dataStore.edit { it[KEY_AI_CUSTOM_WEB_URL] = url.trim() }
    }

    suspend fun setAiResponseStyle(styleId: String) {
        context.dataStore.edit { it[KEY_AI_RESPONSE_STYLE] = styleId }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setLastUpdateCheckMs(timestampMs: Long) {
        context.dataStore.edit { it[KEY_LAST_UPDATE_CHECK_MS] = timestampMs }
    }

    suspend fun setIgnoredUpdateTag(tag: String) {
        context.dataStore.edit { it[KEY_IGNORED_UPDATE_TAG] = tag.trim() }
    }

    /**
     * Esporta tutte le preferenze portabili dell'utente (escludendo URI SAF locali,
     * timestamp di backup e capability hardware stilo del dispositivo).
     */
    suspend fun exportPortableEntries(): List<BackupPrefEntry> {
        val current = context.dataStore.data.first()
        val out = mutableListOf<BackupPrefEntry>()
        current.asMap().forEach { (key, value) ->
            val name = key.name
            if (name in NON_PORTABLE_PREF_KEYS) return@forEach
            val entry = when (value) {
                is String -> BackupPrefEntry(name, "STRING", value)
                is Int -> BackupPrefEntry(name, "INT", value.toString())
                is Long -> BackupPrefEntry(name, "LONG", value.toString())
                is Float -> BackupPrefEntry(name, "FLOAT", value.toString())
                is Boolean -> BackupPrefEntry(name, "BOOLEAN", value.toString())
                else -> null
            }
            if (entry != null) out += entry
        }
        return out.sortedBy { it.key }
    }

    /**
     * Ripristina le preferenze portabili dal backup senza toccare URI SAF o stato locale di backup.
     * In modalità `replaceExisting = false` (Unisci), compila solo le chiavi assenti localmente.
     */
    suspend fun importPortableEntries(entries: List<BackupPrefEntry>, replaceExisting: Boolean) {
        context.dataStore.edit { mutable ->
            if (replaceExisting) {
                val toRemove = mutable.asMap().keys.filter { it.name !in NON_PORTABLE_PREF_KEYS }
                toRemove.forEach { mutable.remove(it) }
            }
            entries.forEach { entry ->
                if (entry.key in NON_PORTABLE_PREF_KEYS) return@forEach
                when (entry.type) {
                    "STRING" -> {
                        val k = stringPreferencesKey(entry.key)
                        if (replaceExisting || mutable[k] == null) mutable[k] = entry.value
                    }
                    "INT" -> {
                        val v = entry.value.toIntOrNull() ?: return@forEach
                        val k = intPreferencesKey(entry.key)
                        if (replaceExisting || mutable[k] == null) mutable[k] = v
                    }
                    "LONG" -> {
                        val v = entry.value.toLongOrNull() ?: return@forEach
                        val k = longPreferencesKey(entry.key)
                        if (replaceExisting || mutable[k] == null) mutable[k] = v
                    }
                    "FLOAT" -> {
                        val v = entry.value.toFloatOrNull() ?: return@forEach
                        val k = floatPreferencesKey(entry.key)
                        if (replaceExisting || mutable[k] == null) mutable[k] = v
                    }
                    "BOOLEAN" -> {
                        val v = entry.value.toBooleanStrictOrNull() ?: return@forEach
                        val k = booleanPreferencesKey(entry.key)
                        if (replaceExisting || mutable[k] == null) mutable[k] = v
                    }
                }
            }
        }
    }

    companion object {
        const val MIN_HOLD_DELAY_MS = 200
        const val MAX_HOLD_DELAY_MS = 1500
        const val DEFAULT_HOLD_DELAY_MS = 500

        private val KEY_TOOLBAR = stringPreferencesKey("toolbar_placement")
        private val KEY_THEME = stringPreferencesKey("theme_mode")
        private val KEY_HOLD_DELAY = intPreferencesKey("hold_delay_ms")
        private val KEY_PEN_PRESETS = stringPreferencesKey("pen_presets_json")
        private val KEY_PEN_BOXES = stringPreferencesKey("pen_boxes_json")
        private val KEY_ACTIVE_PEN_BOX = stringPreferencesKey("active_pen_box_id")
        private val KEY_PENBOX_X = floatPreferencesKey("pen_box_x")
        private val KEY_PENBOX_Y = floatPreferencesKey("pen_box_y")
        private val KEY_PENBOX_MIN = booleanPreferencesKey("pen_box_minimized")
        private val KEY_PENBOX_HIDE_NAMES = booleanPreferencesKey("pen_box_hide_names")
        private val KEY_PENBOX_VISIBLE = booleanPreferencesKey("pen_box_visible")
        private val KEY_PENBOX_ORIENTATION = stringPreferencesKey("pen_box_orientation")
        private val KEY_PENBOX_SNAP = booleanPreferencesKey("pen_box_snap")
        private val KEY_AUTO_ADD_PAGE = booleanPreferencesKey("auto_add_page")
        private val KEY_TOOLBAR_ITEMS = stringPreferencesKey("toolbar_items_json")
        private val KEY_PRESSURE_GAMMA = floatPreferencesKey("pressure_gamma")
        private val KEY_VELOCITY_FALLBACK = booleanPreferencesKey("velocity_fallback")
        private val KEY_STYLUS_PRIMARY = stringPreferencesKey("stylus_primary_action")
        private val KEY_STYLUS_SECONDARY = stringPreferencesKey("stylus_secondary_action")
        private val KEY_STYLUS_PRIMARY_KEYCODE = intPreferencesKey("stylus_primary_keycode")
        private val KEY_STYLUS_SECONDARY_KEYCODE = intPreferencesKey("stylus_secondary_keycode")
        private val KEY_TOOLBAR_COLORS = stringPreferencesKey("toolbar_color_slots")
        private val KEY_STYLUS_CAP_PRESSURE = booleanPreferencesKey("stylus_cap_pressure")
        private val KEY_STYLUS_CAP_TILT = booleanPreferencesKey("stylus_cap_tilt")
        private val KEY_STYLUS_CAP_BUTTONS = booleanPreferencesKey("stylus_cap_buttons")
        private val KEY_TOOL_MEMORY = stringPreferencesKey("tool_memory_v1")
        private val KEY_STABILIZER = floatPreferencesKey("handwriting_stabilizer")
        private val KEY_ARC_MENU_ITEMS = stringPreferencesKey("arc_menu_items_csv")
        private val KEY_AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        private val KEY_AUDIO_VOICE_CLEANUP = booleanPreferencesKey("audio_voice_cleanup")
        private val KEY_AUDIO_TAP_FILTER = booleanPreferencesKey("audio_tap_filter")
        private val KEY_AUDIO_NOISE_GATE = booleanPreferencesKey("audio_noise_gate")
        private val KEY_AUDIO_VOICE_BOOST = booleanPreferencesKey("audio_voice_boost")
        private val KEY_AUDIO_STROKE_HIGHLIGHT = booleanPreferencesKey("audio_stroke_highlight_enabled")
        private val KEY_AUDIO_AUTO_TRANSCRIBE = booleanPreferencesKey("audio_auto_transcribe")
        private val KEY_AUDIO_TRANSCRIPT_LANG = stringPreferencesKey("audio_transcript_language")
        private val KEY_AUDIO_WHISPER_MODEL = stringPreferencesKey("audio_whisper_model_id")
        private val KEY_FINGER_DRAWING = booleanPreferencesKey("finger_drawing_enabled")
        private val KEY_LAST_BACKUP_AT = longPreferencesKey("last_backup_at_ms")
        private val KEY_AUTO_BACKUP_FOLDER_URI = stringPreferencesKey("auto_backup_folder_uri")
        private val KEY_AUTO_BACKUP_FOLDER_LABEL = stringPreferencesKey("auto_backup_folder_label")
        private val KEY_AUTO_BACKUP_INTERVAL_DAYS = intPreferencesKey("auto_backup_interval_days")
        private val KEY_AUTO_BACKUP_INCLUDE_AUDIO = booleanPreferencesKey("auto_backup_include_audio")
        private val KEY_LAST_AUTO_BACKUP_AT = longPreferencesKey("last_auto_backup_at_ms")
        private val KEY_LAST_AUTO_BACKUP_ERROR = stringPreferencesKey("last_auto_backup_error")
        private val KEY_APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        private val KEY_APP_LOCK_TIMEOUT_MS = longPreferencesKey("app_lock_timeout_ms")
        private val KEY_FLAG_SECURE_ON_LOCKED = booleanPreferencesKey("flag_secure_on_locked")
        private val KEY_HWR_AUTO_INDEX = booleanPreferencesKey("hwr_auto_index_enabled")
        private val KEY_HWR_LANGUAGE_TAG = stringPreferencesKey("hwr_language_tag")
        private val KEY_VISUAL_BOOKMARKS_VISIBLE = booleanPreferencesKey("visual_bookmarks_visible")
        private val KEY_WEBDAV_URL = stringPreferencesKey("webdav_url")
        private val KEY_WEBDAV_USERNAME = stringPreferencesKey("webdav_username")
        private val KEY_WEBDAV_ENC_PASSWORD = stringPreferencesKey("webdav_enc_password")
        private val KEY_WEBDAV_ENC_BACKUP_PW = stringPreferencesKey("webdav_enc_backup_pw")
        private val KEY_WEBDAV_AUTO_INTERVAL_DAYS = intPreferencesKey("webdav_auto_interval_days")
        private val KEY_WEBDAV_INCLUDE_AUDIO = booleanPreferencesKey("webdav_include_audio")
        private val KEY_WEBDAV_LAST_SYNC_AT = longPreferencesKey("webdav_last_sync_at_ms")
        private val KEY_WEBDAV_LAST_SYNC_ERROR = stringPreferencesKey("webdav_last_sync_error")
        private val KEY_AI_PROVIDER = stringPreferencesKey("ai_provider")
        private val KEY_AI_MODEL = stringPreferencesKey("ai_model")
        private val KEY_AI_CUSTOM_BASE_URL = stringPreferencesKey("ai_custom_base_url")
        private val KEY_AI_ENC_API_KEY = stringPreferencesKey("ai_enc_api_key")
        private val KEY_AI_ENC_API_KEY_GEMINI = stringPreferencesKey("ai_enc_api_key_gemini")
        private val KEY_AI_ENC_API_KEY_OPENROUTER = stringPreferencesKey("ai_enc_api_key_openrouter")
        private val KEY_AI_ENC_API_KEY_OPENAI_COMPAT = stringPreferencesKey("ai_enc_api_key_openai_compat")
        private val KEY_AI_MODEL_GEMINI = stringPreferencesKey("ai_model_gemini")
        private val KEY_AI_MODEL_OPENROUTER = stringPreferencesKey("ai_model_openrouter")
        private val KEY_AI_MODEL_OPENAI_COMPAT = stringPreferencesKey("ai_model_openai_compat")
        private val KEY_AI_SUPPORTS_VISION = booleanPreferencesKey("ai_supports_vision")
        private val KEY_AI_CONSENT_ACCEPTED = booleanPreferencesKey("ai_consent_accepted")
        private val KEY_AI_WEB_SERVICE = stringPreferencesKey("ai_web_service")
        private val KEY_AI_CUSTOM_WEB_URL = stringPreferencesKey("ai_custom_web_url")
        private val KEY_AI_RESPONSE_STYLE = stringPreferencesKey("ai_response_style")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        private val KEY_LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        private val KEY_IGNORED_UPDATE_TAG = stringPreferencesKey("ignored_update_tag")

        private val NON_PORTABLE_PREF_KEYS = setOf(
            "stylus_cap_pressure",
            "stylus_cap_tilt",
            "stylus_cap_buttons",
            "last_backup_at_ms",
            "auto_backup_folder_uri",
            "auto_backup_folder_label",
            "auto_backup_interval_days",
            "auto_backup_include_audio",
            "last_auto_backup_at_ms",
            "last_auto_backup_error",
            "app_lock_enabled",
            "webdav_url",
            "webdav_username",
            "webdav_enc_password",
            "webdav_enc_backup_pw",
            "webdav_auto_interval_days",
            "webdav_include_audio",
            "webdav_last_sync_at_ms",
            "webdav_last_sync_error",
            "ai_enc_api_key",
            "ai_enc_api_key_gemini",
            "ai_enc_api_key_openrouter",
            "ai_enc_api_key_openai_compat",
            "ai_consent_accepted",
            "last_update_check_ms",
            "ignored_update_tag",
        )
    }
}
