package com.notebelle.feature.editor.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import com.notebelle.core.model.TranscriptLanguage
import com.notebelle.core.model.WhisperModelOption
import com.notebelle.core.model.l10nText
import com.notebelle.engine.audio.WhisperOfflineTranscriber
import com.notebelle.engine.document.DocumentAudioStore
import com.notebelle.feature.editor.R
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground Service (`dataSync`) + `PARTIAL_WAKE_LOCK` per la trascrizione offline:
 * mantiene la CPU attiva e impedisce ad Android/HyperOS di sospendere l'inferenza ONNX
 * quando lo schermo del tablet si spegne o l'app va in background.
 */
class AudioTranscriptionService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var currentTitle: String = ""
    private var currentModelLabel: String = ""
    private var lastNotifyUptimeMs: Long = 0L

    private fun audioStore(): DocumentAudioStore = DocumentAudioStore(File(filesDir, "store"))

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val docId = intent.getStringExtra(EXTRA_DOC_ID).orEmpty()
                val trackId = intent.getStringExtra(EXTRA_TRACK_ID).orEmpty()
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                val audioPath = intent.getStringExtra(EXTRA_AUDIO_PATH).orEmpty()
                val model = WhisperModelOption.fromId(intent.getStringExtra(EXTRA_MODEL_ID))
                val lang = TranscriptLanguage.fromCode(intent.getStringExtra(EXTRA_LANG_CODE))
                if (docId.isBlank() || trackId.isBlank() || audioPath.isBlank()) {
                    ensureChannels()
                    runCatching {
                        startForeground(
                            NOTIFICATION_ID,
                            buildProgressNotification(progressPct = 0, status = l10nText(it = "Trascrizione annullata", en = "Transcription cancelled")),
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                        )
                        stopForeground(STOP_FOREGROUND_REMOVE)
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundJob(docId, trackId, title, File(audioPath), model, lang)
            }
            ACTION_CANCEL -> {
                WhisperOfflineTranscriber.cancel()
                finishAndStop()
            }
            else -> {
                if (!WhisperOfflineTranscriber.state.value.isRunning) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundJob(
        docId: String,
        trackId: String,
        title: String,
        audioFile: File,
        model: WhisperModelOption,
        lang: TranscriptLanguage,
    ) {
        ensureChannels()
        currentTitle = title.ifBlank { l10nText(it = "Registrazione audio", en = "Audio recording") }
        currentModelLabel = model.badge
        lastNotifyUptimeMs = 0L

        val fgOk = runCatching {
            startForeground(
                NOTIFICATION_ID,
                buildProgressNotification(progressPct = 0, status = l10nText(it = "Avvio trascrizione (${model.badge})…", en = "Starting transcription (${model.badge})…")),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
            true
        }.getOrElse {
            stopSelf()
            false
        }
        if (!fgOk) return
        acquireWakeLock()

        WhisperOfflineTranscriber.startTranscription(
            context = applicationContext,
            store = audioStore(),
            documentId = docId,
            trackId = trackId,
            audioFile = audioFile,
            model = model,
            language = lang,
        )

        observerJob?.cancel()
        observerJob = serviceScope.launch {
            var sawRunning = false
            WhisperOfflineTranscriber.state.collect { st ->
                if (st.trackId == trackId && st.isRunning) {
                    sawRunning = true
                    val now = SystemClock.uptimeMillis()
                    if (now - lastNotifyUptimeMs >= 600L) {
                        lastNotifyUptimeMs = now
                        val pct = (st.progress * 100f).toInt().coerceIn(0, 99)
                        val label = st.statusText.ifBlank { l10nText(it = "Trascrizione in corso…", en = "Transcribing…") }
                        val etaPart = formatEtaShort(st.etaMs)?.let { " · ~$it" }.orEmpty()
                        updateProgressNotification(pct, "$currentModelLabel · $label$etaPart")
                    }
                } else if (!st.isRunning && (sawRunning || (st.trackId == trackId && !st.error.isNullOrBlank()))) {
                    val err = st.error
                    if (st.trackId == trackId && err.isNullOrBlank() && st.progress >= 0.99f) {
                        postCompletionNotification(
                            title = l10nText(it = "Trascrizione completata", en = "Transcription complete"),
                            body = l10nText(
                                it = "$currentTitle · ${st.partialSegments.size} frasi ($currentModelLabel)",
                                en = "$currentTitle · ${st.partialSegments.size} segments ($currentModelLabel)",
                            ),
                        )
                    } else if (st.trackId == trackId && !err.isNullOrBlank()) {
                        postCompletionNotification(
                            title = l10nText(it = "Errore trascrizione", en = "Transcription error"),
                            body = err,
                        )
                    }
                    finishAndStop()
                }
            }
        }
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        runCatching {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VGnotes:AudioTranscription")?.apply {
                setReferenceCounted(false)
                // Timeout di sicurezza massimo 45 minuti
                acquire(45L * 60L * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            val wl = wakeLock
            wakeLock = null
            if (wl != null && wl.isHeld) {
                wl.release()
            }
        }
    }

    private fun finishAndStop() {
        observerJob?.cancel()
        observerJob = null
        releaseWakeLock()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Obbligatorio su Android 15+ (targetSdk >= 35) per ForegroundService dataSync
        WhisperOfflineTranscriber.cancel()
        postCompletionNotification(
            title = l10nText(it = "Trascrizione interrotta dal sistema", en = "Transcription stopped by system"),
            body = l10nText(
                it = "Limite tempo in background raggiunto per $currentTitle. Riapri VGnotes per completarla.",
                en = "Background time limit reached for $currentTitle. Reopen VGnotes to complete it.",
            ),
        )
        finishAndStop()
    }

    override fun onDestroy() {
        WhisperOfflineTranscriber.cancel()
        observerJob?.cancel()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                l10nText(it = "Trascrizione offline VGnotes", en = "VGnotes offline transcription"),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = l10nText(it = "Mantiene attiva la trascrizione offline anche a schermo spento", en = "Keeps offline transcription active even with the screen off")
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun updateProgressNotification(pct: Int, status: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildProgressNotification(pct, status))
    }

    private fun buildProgressNotification(progressPct: Int, status: String): Notification {
        val cancelIntent = Intent(this, AudioTranscriptionService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPi = PendingIntent.getService(
            this,
            202,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentPi = if (launchIntent != null) {
            PendingIntent.getActivity(
                this,
                200,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            null
        }
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vgnotes_mic)
            .setSubText(l10nText(it = "VGnotes · Trascrizione offline", en = "VGnotes · Offline transcription"))
            .setContentTitle(currentTitle.ifBlank { l10nText(it = "Trascrizione audio", en = "Audio transcription") })
            .setContentText(status)
            .setProgress(100, progressPct.coerceIn(0, 100), progressPct == 0)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(null, l10nText(it = "Annulla", en = "Cancel"), cancelPi).build(),
            )
        if (contentPi != null) {
            builder.setContentIntent(contentPi)
        }
        return builder.build()
    }

    private fun postCompletionNotification(title: String, body: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentPi = if (launchIntent != null) {
            PendingIntent.getActivity(
                this,
                201,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            null
        }
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vgnotes_mic)
            .setSubText(l10nText(it = "VGnotes · Trascrizione offline", en = "VGnotes · Offline transcription"))
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
        if (contentPi != null) {
            builder.setContentIntent(contentPi)
        }
        nm.notify(DONE_NOTIFICATION_ID, builder.build())
    }

    private fun formatEtaShort(etaMs: Long): String? {
        if (etaMs < 1_000L) return null
        val sec = (etaMs / 1000L).toInt()
        val m = sec / 60
        val s = sec % 60
        return if (m > 0) "${m}m ${s}s" else "${s}s"
    }

    companion object {
        private const val CHANNEL_ID = "vgnotes_audio_transcription"
        private const val NOTIFICATION_ID = 4402
        private const val DONE_NOTIFICATION_ID = 4403

        private const val ACTION_START = "com.notebelle.audio.TRANSCRIBE_START"
        private const val ACTION_CANCEL = "com.notebelle.audio.TRANSCRIBE_CANCEL"

        private const val EXTRA_DOC_ID = "doc_id"
        private const val EXTRA_TRACK_ID = "track_id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_AUDIO_PATH = "audio_path"
        private const val EXTRA_MODEL_ID = "model_id"
        private const val EXTRA_LANG_CODE = "lang_code"

        fun start(
            context: Context,
            documentId: String,
            trackId: String,
            trackTitle: String,
            audioFile: File,
            model: WhisperModelOption,
            language: TranscriptLanguage,
        ) {
            val intent = Intent(context, AudioTranscriptionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_DOC_ID, documentId)
                putExtra(EXTRA_TRACK_ID, trackId)
                putExtra(EXTRA_TITLE, trackTitle)
                putExtra(EXTRA_AUDIO_PATH, audioFile.absolutePath)
                putExtra(EXTRA_MODEL_ID, model.id)
                putExtra(EXTRA_LANG_CODE, language.code)
            }
            val started = runCatching {
                context.startForegroundService(intent)
                true
            }.getOrDefault(false)
            if (!started) {
                WhisperOfflineTranscriber.startTranscription(
                    context = context.applicationContext,
                    store = DocumentAudioStore(File(context.applicationContext.filesDir, "store")),
                    documentId = documentId,
                    trackId = trackId,
                    audioFile = audioFile,
                    model = model,
                    language = language,
                )
            }
        }

        fun cancel(context: Context) {
            WhisperOfflineTranscriber.cancel()
            runCatching {
                context.startService(
                    Intent(context, AudioTranscriptionService::class.java).apply {
                        action = ACTION_CANCEL
                    },
                )
            }
        }
    }
}
