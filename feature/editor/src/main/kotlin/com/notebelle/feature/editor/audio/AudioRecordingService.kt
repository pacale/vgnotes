package com.notebelle.feature.editor.audio

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import com.notebelle.core.model.AudioQuality
import com.notebelle.core.model.AudioTrackMeta
import com.notebelle.core.model.l10nText
import com.notebelle.engine.document.DocumentAudioStore
import com.notebelle.feature.editor.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RecordingSessionState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val documentId: String = "",
    val trackId: String = "",
    val title: String = "",
    val fileName: String = "",
    val elapsedMs: Long = 0L,
    val bitrateBps: Int = AudioQuality.STANDARD_96.bitrateBps,
    val error: String? = null,
)

/**
 * Foreground Service per la registrazione AAC (.m4a) legata alla nota corrente.
 * Salva in `filesDir/store/documents/<docId>/audio/` (stessa root di DocumentStore)
 * e continua in background con notifica curata (cronometro nativo, Pausa/Riprendi,
 * Segnalibro rapido e Stop).
 */
class AudioRecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recorder: MediaRecorder? = null
    private var pcmRecorder: PcmAacRecorder? = null
    private var timerJob: Job? = null
    private var outputFile: File? = null
    private var accumulatedMs: Long = 0L
    private var segmentStartUptimeMs: Long = 0L
    private var currentDocId: String = ""
    private var currentTrackId: String = ""
    private var currentTitle: String = ""
    private var currentFileName: String = ""
    private var currentBitrateBps: Int = AudioQuality.STANDARD_96.bitrateBps
    private var startedAtWallMs: Long = 0L

    private fun audioStore(): DocumentAudioStore = DocumentAudioStore(File(filesDir, "store"))

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val docId = intent.getStringExtra(EXTRA_DOC_ID).orEmpty()
                val qualityName = intent.getStringExtra(EXTRA_QUALITY)
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                val voiceCleanup = intent.getBooleanExtra(EXTRA_VOICE_CLEANUP, true)
                val tapFilter = intent.getBooleanExtra(EXTRA_TAP_FILTER, true)
                val noiseGate = intent.getBooleanExtra(EXTRA_NOISE_GATE, false)
                if (docId.isNotBlank()) {
                    startRecording(docId, AudioQuality.fromStored(qualityName), title, voiceCleanup, tapFilter, noiseGate)
                } else {
                    promoteBrieflyAndStop()
                }
            }
            ACTION_PAUSE -> pauseRecording()
            ACTION_RESUME -> resumeRecording()
            ACTION_ADD_MARKER -> addQuickMarkerNow()
            ACTION_STOP -> stopRecordingAndSave()
        }
        return START_NOT_STICKY
    }

    private fun startRecording(
        docId: String,
        quality: AudioQuality,
        customTitle: String,
        voiceCleanup: Boolean = true,
        tapFilter: Boolean = true,
        noiseGate: Boolean = false,
    ) {
        if (_state.value.isRecording) {
            stopRecordingAndSave(stopSelfAfter = false)
        }
        ensureChannel()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _state.value = RecordingSessionState(error = l10nText(it = "Permesso microfono negato o revocato", en = "Microphone permission denied or revoked"))
            promoteBrieflyAndStop()
            return
        }
        val stamp = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date())
        val title = customTitle.trim().ifBlank { l10nText(it = "Lezione $stamp", en = "Lecture $stamp") }
        currentTitle = title
        // Chiama startForeground subito per non superare il timeout di 5s di Android in caso di init audio lenta
        val fgStarted = runCatching {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(paused = false, elapsedMs = 0L),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
            true
        }.getOrElse { err ->
            _state.value = RecordingSessionState(error = err.message ?: l10nText(it = "Impossibile avviare il servizio microfono", en = "Unable to start microphone service"))
            stopSelf()
            false
        }
        if (!fgStarted) return

        val store = audioStore()
        val dir = store.audioDir(docId).apply { mkdirs() }
        val trackId = UUID.randomUUID().toString()
        val fileName = "$trackId.m4a"
        val target = File(dir, fileName)
        val audioSource = if (voiceCleanup) {
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        } else {
            MediaRecorder.AudioSource.MIC
        }

        runCatching {
            val usePcmPipeline = voiceCleanup || tapFilter || noiseGate
            var startedPcm = false
            if (usePcmPipeline) {
                val pcm = PcmAacRecorder(
                    outputFile = target,
                    quality = quality,
                    voiceCleanup = voiceCleanup,
                    tapFilter = tapFilter,
                    noiseGate = noiseGate,
                )
                runCatching {
                    pcm.start()
                    pcmRecorder = pcm
                    startedPcm = true
                }.onFailure {
                    runCatching { pcm.stop() }
                    runCatching { target.delete() }
                }
            }
            if (!startedPcm) {
                val mrAttempts = listOf(
                    audioSource to quality.sampleRateHz,
                    MediaRecorder.AudioSource.MIC to quality.sampleRateHz,
                    MediaRecorder.AudioSource.MIC to 48_000,
                    MediaRecorder.AudioSource.MIC to 44_100,
                ).distinct()
                var startedMr: MediaRecorder? = null
                var lastErr: Throwable? = null
                for ((src, rate) in mrAttempts) {
                    val candidate = MediaRecorder(this)
                    try {
                        candidate.setAudioSource(src)
                        candidate.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                        candidate.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                        candidate.setAudioSamplingRate(rate)
                        candidate.setAudioEncodingBitRate(quality.bitrateBps)
                        candidate.setAudioChannels(1)
                        candidate.setOutputFile(target.absolutePath)
                        candidate.prepare()
                        candidate.start()
                        startedMr = candidate
                        break
                    } catch (t: Throwable) {
                        lastErr = t
                        runCatching { candidate.release() }
                        runCatching { target.delete() }
                    }
                }
                recorder = startedMr ?: throw (lastErr ?: IllegalStateException(l10nText(it = "MediaRecorder non disponibile", en = "MediaRecorder unavailable")))
            }
            outputFile = target
            currentDocId = docId
            currentTrackId = trackId
            currentTitle = title
            currentFileName = fileName
            currentBitrateBps = quality.bitrateBps
            startedAtWallMs = System.currentTimeMillis()
            accumulatedMs = 0L
            segmentStartUptimeMs = SystemClock.uptimeMillis()

            // Registra subito la traccia nel manifest così eventuali segnalibri aggiunti
            // durante la registrazione vengono salvati immediatamente.
            store.upsertTrack(
                AudioTrackMeta(
                    id = trackId,
                    documentId = docId,
                    title = title,
                    fileName = fileName,
                    durationMs = 0L,
                    createdAtMs = startedAtWallMs,
                    bitrateBps = quality.bitrateBps,
                ),
            )

            _state.value = RecordingSessionState(
                isRecording = true,
                isPaused = false,
                documentId = docId,
                trackId = trackId,
                title = title,
                fileName = fileName,
                elapsedMs = 0L,
                bitrateBps = quality.bitrateBps,
                error = null,
            )
            updateNotification(paused = false, elapsedMs = 0L)
            startTimerLoop()
        }.onFailure { err ->
            runCatching { target.delete() }
            recorder = null
            pcmRecorder = null
            _state.value = RecordingSessionState(error = err.message ?: l10nText(it = "Impossibile avviare il microfono", en = "Unable to start microphone"))
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf()
        }
    }

    private fun promoteBrieflyAndStop() {
        ensureChannel()
        runCatching {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(paused = false, elapsedMs = 0L),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopRecordingAndSave(stopSelfAfter = true)
    }

    private fun pauseRecording() {
        val st = _state.value
        if (!st.isRecording || st.isPaused) return
        runCatching {
            pcmRecorder?.pause()
            recorder?.pause()
            accumulatedMs += (SystemClock.uptimeMillis() - segmentStartUptimeMs).coerceAtLeast(0L)
            _state.value = st.copy(isPaused = true, elapsedMs = accumulatedMs)
            updateNotification(paused = true, elapsedMs = accumulatedMs)
        }
    }

    private fun resumeRecording() {
        val st = _state.value
        if (!st.isRecording || !st.isPaused) return
        runCatching {
            pcmRecorder?.resume()
            recorder?.resume()
            segmentStartUptimeMs = SystemClock.uptimeMillis()
            _state.value = st.copy(isPaused = false, elapsedMs = accumulatedMs)
            updateNotification(paused = false, elapsedMs = accumulatedMs)
        }
    }

    private fun addQuickMarkerNow() {
        val st = _state.value
        if (!st.isRecording || currentDocId.isBlank() || currentTrackId.isBlank()) return
        val elapsed = if (st.isPaused) {
            accumulatedMs
        } else {
            accumulatedMs + (SystemClock.uptimeMillis() - segmentStartUptimeMs).coerceAtLeast(0L)
        }
        val totalSec = (elapsed / 1000L).toInt()
        val label = String.format(Locale.US, l10nText(it = "Segnalibro %02d:%02d", en = "Bookmark %02d:%02d"), totalSec / 60, totalSec % 60)
        audioStore().addMarker(currentDocId, currentTrackId, elapsed, label)
        _quickMarkerEvents.tryEmit(currentDocId to label)
    }

    private fun stopRecordingAndSave(stopSelfAfter: Boolean = true) {
        timerJob?.cancel()
        timerJob = null
        val st = _state.value
        val finalElapsed = if (st.isRecording && !st.isPaused) {
            accumulatedMs + (SystemClock.uptimeMillis() - segmentStartUptimeMs).coerceAtLeast(0L)
        } else {
            accumulatedMs
        }
        val pcm = pcmRecorder
        pcmRecorder = null
        runCatching { pcm?.stop() }
        val mr = recorder
        recorder = null
        runCatching { mr?.stop() }
        runCatching { mr?.release() }

        val savedFile = outputFile
        outputFile = null
        val docId = currentDocId
        val trackId = currentTrackId
        val title = currentTitle
        val fileName = currentFileName
        val bitrate = currentBitrateBps
        val createdAt = startedAtWallMs

        _state.value = RecordingSessionState()

        if (docId.isNotBlank() && savedFile != null && savedFile.exists() && savedFile.length() > 0L) {
            val store = audioStore()
            val existingMarkers = store.listTracks(docId).firstOrNull { it.id == trackId }?.markers.orEmpty()
            val meta = AudioTrackMeta(
                id = trackId,
                documentId = docId,
                title = title,
                fileName = fileName,
                durationMs = finalElapsed.coerceAtLeast(500L),
                createdAtMs = createdAt,
                bitrateBps = bitrate,
                markers = existingMarkers,
            )
            store.upsertTrack(meta)
            _completedTracks.tryEmit(meta)
        } else {
            runCatching { savedFile?.delete() }
        }

        if (stopSelfAfter) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun startTimerLoop() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                val st = _state.value
                if (!st.isRecording) break
                val elapsed = if (st.isPaused) {
                    accumulatedMs
                } else {
                    accumulatedMs + (SystemClock.uptimeMillis() - segmentStartUptimeMs).coerceAtLeast(0L)
                }
                if (elapsed != st.elapsedMs) {
                    _state.value = st.copy(elapsedMs = elapsed)
                }
                delay(120L)
            }
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                l10nText(it = "Registrazione audio VGnotes", en = "VGnotes audio recording"),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = l10nText(it = "Mantiene attiva la registrazione audio durante le lezioni", en = "Keeps audio recording active during lectures")
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun updateNotification(paused: Boolean, elapsedMs: Long) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(paused, elapsedMs))
    }

    private fun buildNotification(paused: Boolean, elapsedMs: Long): Notification {
        val totalSec = (elapsedMs / 1000L).toInt()
        val clock = String.format(Locale.US, "%02d:%02d", totalSec / 60, totalSec % 60)
        val statusText = if (paused) {
            l10nText(it = "Registrazione in pausa · $clock", en = "Recording paused · $clock")
        } else {
            l10nText(it = "Registrazione attiva · tocca per tornare alla nota", en = "Recording active · tap to return to note")
        }
        val accent = if (paused) 0xFFE8A33D.toInt() else 0xFFD32F2F.toInt()

        val toggleIntent = Intent(this, AudioRecordingService::class.java).apply {
            action = if (paused) ACTION_RESUME else ACTION_PAUSE
        }
        val togglePi = PendingIntent.getService(
            this, 101, toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val markerIntent = Intent(this, AudioRecordingService::class.java).apply {
            action = ACTION_ADD_MARKER
        }
        val markerPi = PendingIntent.getService(
            this, 103, markerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = Intent(this, AudioRecordingService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this, 102, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentPi = if (launchIntent != null) {
            PendingIntent.getActivity(
                this, 100, launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            null
        }

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vgnotes_mic)
            .setColor(accent)
            .setColorized(true)
            .setSubText("VGnotes · Audio sync")
            .setContentTitle(currentTitle.ifBlank { l10nText(it = "Registrazione lezione", en = "Lecture recording") })
            .setContentText(statusText)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setUsesChronometer(!paused)
            .setWhen(System.currentTimeMillis() - elapsedMs)
            .addAction(
                Notification.Action.Builder(
                    null,
                    if (paused) l10nText(it = "Riprendi", en = "Resume") else l10nText(it = "Pausa", en = "Pause"),
                    togglePi,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    null,
                    l10nText(it = "Segnalibro", en = "Bookmark"),
                    markerPi,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    null,
                    "Stop",
                    stopPi,
                ).build(),
            )
        if (contentPi != null) builder.setContentIntent(contentPi)
        return builder.build()
    }

    override fun onDestroy() {
        if (_state.value.isRecording) {
            stopRecordingAndSave(stopSelfAfter = false)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "vgnotes_audio_recording"
        private const val NOTIFICATION_ID = 4205
        private const val ACTION_START = "com.notebelle.audio.START"
        private const val ACTION_PAUSE = "com.notebelle.audio.PAUSE"
        private const val ACTION_RESUME = "com.notebelle.audio.RESUME"
        private const val ACTION_ADD_MARKER = "com.notebelle.audio.ADD_MARKER"
        private const val ACTION_STOP = "com.notebelle.audio.STOP"
        private const val EXTRA_DOC_ID = "doc_id"
        private const val EXTRA_QUALITY = "quality"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_VOICE_CLEANUP = "voice_cleanup"
        private const val EXTRA_TAP_FILTER = "tap_filter"
        private const val EXTRA_NOISE_GATE = "noise_gate"

        private val _state = MutableStateFlow(RecordingSessionState())
        val state: StateFlow<RecordingSessionState> = _state.asStateFlow()

        private val _completedTracks = MutableSharedFlow<AudioTrackMeta>(extraBufferCapacity = 4)
        val completedTracks: SharedFlow<AudioTrackMeta> = _completedTracks.asSharedFlow()

        private val _quickMarkerEvents = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 4)
        val quickMarkerEvents: SharedFlow<Pair<String, String>> = _quickMarkerEvents.asSharedFlow()

        fun start(
            context: Context,
            documentId: String,
            quality: AudioQuality,
            title: String = "",
            voiceCleanup: Boolean = true,
            tapFilter: Boolean = true,
            noiseGate: Boolean = false,
        ) {
            if (documentId.isBlank() ||
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            ) {
                _state.value = RecordingSessionState(error = l10nText(it = "Permesso microfono necessario", en = "Microphone permission required"))
                return
            }
            val intent = Intent(context, AudioRecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_DOC_ID, documentId)
                putExtra(EXTRA_QUALITY, quality.name)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_VOICE_CLEANUP, voiceCleanup)
                putExtra(EXTRA_TAP_FILTER, tapFilter)
                putExtra(EXTRA_NOISE_GATE, noiseGate)
            }
            runCatching {
                context.startForegroundService(intent)
            }.onFailure { err ->
                _state.value = RecordingSessionState(error = err.message ?: l10nText(it = "Impossibile avviare la registrazione", en = "Unable to start recording"))
            }
        }

        fun pause(context: Context) {
            runCatching {
                context.startService(Intent(context, AudioRecordingService::class.java).apply { action = ACTION_PAUSE })
            }
        }

        fun resume(context: Context) {
            runCatching {
                context.startService(Intent(context, AudioRecordingService::class.java).apply { action = ACTION_RESUME })
            }
        }

        fun addQuickMarker(context: Context) {
            runCatching {
                context.startService(Intent(context, AudioRecordingService::class.java).apply { action = ACTION_ADD_MARKER })
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, AudioRecordingService::class.java).apply { action = ACTION_STOP })
            }
        }
    }
}
