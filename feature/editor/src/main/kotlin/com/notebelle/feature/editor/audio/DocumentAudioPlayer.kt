package com.notebelle.feature.editor.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AudioPlaybackState(
    val trackId: String? = null,
    val title: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
)

/**
 * Player audio locale per le tracce AAC (.m4a) della nota con velocità regolabile
 * (0.75x–2.0x), seek preciso al millisecondo (SEEK_CLOSEST) per sincronizzazione tratti
 * e aggiornamento posizione a ~60 ms durante la riproduzione.
 */
class DocumentAudioPlayer(
    private val scope: CoroutineScope,
    context: Context? = null,
) {
    private val appContext: Context? = context?.applicationContext
    private val audioManager: AudioManager? = appContext?.getSystemService(AudioManager::class.java)
    private var focusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered = false
    private var loadJob: Job? = null

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pausePlayback()
            }
        }
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> pausePlayback()
        }
    }

    private fun requestFocusAndNoisy(): Boolean {
        val am = audioManager ?: return true
        val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()
            .also { focusRequest = it }
        val granted = runCatching {
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(true)
        val ctx = appContext
        if (granted && !noisyReceiverRegistered && ctx != null) {
            runCatching {
                ctx.registerReceiver(
                    noisyReceiver,
                    IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    Context.RECEIVER_NOT_EXPORTED,
                )
                noisyReceiverRegistered = true
            }
        }
        return granted
    }

    private fun abandonFocusAndNoisy() {
        val ctx = appContext
        if (noisyReceiverRegistered && ctx != null) {
            runCatching { ctx.unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
        val am = audioManager
        val req = focusRequest
        if (am != null && req != null) {
            runCatching { am.abandonAudioFocusRequest(req) }
        }
    }

    private fun pausePlayback() {
        val mp = player ?: return
        val cur = _state.value
        if (!cur.isPlaying) return
        runCatching { mp.pause() }
        pollJob?.cancel()
        abandonFocusAndNoisy()
        val safePos = runCatching { mp.currentPosition.toLong() }.getOrDefault(cur.positionMs)
        _state.value = cur.copy(isPlaying = false, positionMs = safePos)
    }

    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    private var player: MediaPlayer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var voiceEqualizer: Equalizer? = null
    private var voiceBoostEnabled: Boolean = true
    private var pollJob: Job? = null

    fun setVoiceBoost(enabled: Boolean) {
        voiceBoostEnabled = enabled
        runCatching {
            loudnessEnhancer?.enabled = enabled
            if (enabled) loudnessEnhancer?.setTargetGain(VOICE_BOOST_MB)
        }
        runCatching {
            voiceEqualizer?.enabled = enabled
        }
    }

    fun playTrack(file: File, trackId: String, title: String, startMs: Long = 0L) {
        loadAndMaybePlay(file, trackId, title, startMs, autoStart = true)
    }

    /** Carica la traccia in pausa al millisecondo esatto (es. apertura da Ricerca Globale), pronta al Play 1-tap. */
    fun prepareTrack(file: File, trackId: String, title: String, startMs: Long = 0L) {
        loadAndMaybePlay(file, trackId, title, startMs, autoStart = false)
    }

    private fun loadAndMaybePlay(
        file: File,
        trackId: String,
        title: String,
        startMs: Long,
        autoStart: Boolean,
    ) {
        if (!file.exists()) return
        val cur = _state.value
        if (cur.trackId == trackId && player != null) {
            seekTo(startMs)
            if (autoStart && !cur.isPlaying) {
                runCatching {
                    requestFocusAndNoisy()
                    player?.start()
                    applySpeed(cur.speed)
                    _state.value = _state.value.copy(isPlaying = true)
                    startPolling()
                }
            }
            return
        }
        stop()
        val speed = _state.value.speed
        loadJob = scope.launch {
            val preparedMp = withContext(Dispatchers.IO) {
                runCatching {
                    MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build(),
                        )
                        setDataSource(file.absolutePath)
                        prepare()
                    }
                }.getOrNull()
            }
            if (!isActive || preparedMp == null) {
                runCatching { preparedMp?.release() }
                return@launch
            }
            runCatching {
                preparedMp.setOnCompletionListener {
                    pollJob?.cancel()
                    abandonFocusAndNoisy()
                    _state.value = _state.value.copy(isPlaying = false, positionMs = _state.value.durationMs)
                }
                preparedMp.setOnErrorListener { _, _, _ ->
                    stop()
                    true
                }
                player = preparedMp
                runCatching {
                    loudnessEnhancer = LoudnessEnhancer(preparedMp.audioSessionId).apply {
                        setTargetGain(VOICE_BOOST_MB)
                        enabled = voiceBoostEnabled
                    }
                }
                runCatching {
                    voiceEqualizer = Equalizer(0, preparedMp.audioSessionId).apply {
                        val range = bandLevelRange
                        val minLv = range[0].toInt()
                        val maxLv = range[1].toInt()
                        for (band in 0 until numberOfBands.toInt()) {
                            val b = band.toShort()
                            val centerHz = getCenterFreq(b) / 1000
                            val deltaMb = when {
                                centerHz < 160 -> -300
                                centerHz in 900..4000 -> 250
                                else -> 0
                            }
                            setBandLevel(b, deltaMb.coerceIn(minLv, maxLv).toShort())
                        }
                        enabled = voiceBoostEnabled
                    }
                }
                val dur = preparedMp.duration.toLong().coerceAtLeast(1L)
                val clampedStart = startMs.coerceIn(0L, dur)
                if (clampedStart > 0L) {
                    preparedMp.seekTo(clampedStart, MediaPlayer.SEEK_CLOSEST)
                }
                if (autoStart) {
                    requestFocusAndNoisy()
                    preparedMp.start()
                    applySpeed(speed)
                }
                _state.value = AudioPlaybackState(
                    trackId = trackId,
                    title = title,
                    isPlaying = autoStart,
                    positionMs = clampedStart,
                    durationMs = dur,
                    speed = speed,
                )
                if (autoStart) {
                    startPolling()
                }
            }.onFailure {
                stop()
            }
        }
    }

    fun togglePlayPause() {
        val mp = player ?: return
        val cur = _state.value
        if (cur.isPlaying) {
            pausePlayback()
        } else {
            runCatching {
                requestFocusAndNoisy()
                if (cur.positionMs >= cur.durationMs - 100L) {
                    mp.seekTo(0L, MediaPlayer.SEEK_CLOSEST)
                }
                mp.start()
                applySpeed(cur.speed)
                _state.value = cur.copy(isPlaying = true)
                startPolling()
            }
        }
    }

    fun seekTo(ms: Long) {
        val mp = player ?: return
        val cur = _state.value
        val target = ms.coerceIn(0L, cur.durationMs.coerceAtLeast(0L))
        runCatching { mp.seekTo(target, MediaPlayer.SEEK_CLOSEST) }
        _state.value = cur.copy(positionMs = target)
    }

    fun seekBy(deltaMs: Long) {
        seekTo(_state.value.positionMs + deltaMs)
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.5f)
        _state.value = _state.value.copy(speed = clamped)
        if (_state.value.isPlaying) {
            applySpeed(clamped)
        }
    }

    fun updateLoadedTrackTitle(trackId: String, title: String) {
        if (_state.value.trackId == trackId) {
            _state.value = _state.value.copy(title = title)
        }
    }

    fun stop() {
        loadJob?.cancel()
        loadJob = null
        pollJob?.cancel()
        pollJob = null
        abandonFocusAndNoisy()
        val mp = player
        player = null
        val le = loudnessEnhancer
        loudnessEnhancer = null
        val eq = voiceEqualizer
        voiceEqualizer = null
        runCatching { le?.release() }
        runCatching { eq?.release() }
        runCatching { mp?.stop() }
        runCatching { mp?.release() }
        _state.value = AudioPlaybackState(speed = _state.value.speed)
    }

    fun release() {
        stop()
    }

    private fun applySpeed(speed: Float) {
        runCatching {
            player?.playbackParams = PlaybackParams().setSpeed(speed)
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                val mp = player ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(_state.value.positionMs)
                _state.value = _state.value.copy(positionMs = pos, isPlaying = playing)
                if (!playing) break
                delay(60L)
            }
        }
    }

    companion object {
        val SPEED_STEPS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        // +6 dB (600 mB): rende più chiara e udibile la voce del docente senza distorsioni.
        private const val VOICE_BOOST_MB = 600
    }
}
