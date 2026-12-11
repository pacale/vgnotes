package com.notebelle.feature.editor.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import com.notebelle.core.model.AudioQuality
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pipeline di registrazione locale PCM → DSP → AAC (.m4a) basata su `AudioRecord` +
 * `MediaCodec` + `MediaMuxer`. Permette di agganciare `NoiseSuppressor` e
 * `AutomaticGainControl` hardware alla sessione microfonica e applicare in tempo reale
 * `AudioDspProcessor` (passa-alto anti-ticchettio pennino + noise gate) mantenendo
 * pause/resume senza salti di timestamp e file `.m4a` standard.
 */
class PcmAacRecorder(
    private val outputFile: File,
    private val quality: AudioQuality,
    private val voiceCleanup: Boolean,
    private val tapFilter: Boolean,
    private val noiseGate: Boolean,
) {
    private val paused = AtomicBoolean(false)
    private val stopRequested = AtomicBoolean(false)

    private var audioRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var workerThread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start() {
        val sources = if (voiceCleanup) {
            listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        } else {
            listOf(MediaRecorder.AudioSource.MIC)
        }
        val candidateRates = listOf(quality.sampleRateHz, 48_000, 44_100, 16_000).distinct()

        var record: AudioRecord? = null
        var chosenRate = quality.sampleRateHz
        outer@ for (src in sources) {
            for (rate in candidateRates) {
                val minBuf = AudioRecord.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                if (minBuf <= 0) continue
                val bufBytes = maxOf(minBuf * 2, SAMPLES_PER_FRAME * 2 * 4)
                val candidate = runCatching {
                    AudioRecord(
                        src,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufBytes,
                    )
                }.getOrNull() ?: continue
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    record = candidate
                    chosenRate = rate
                    break@outer
                }
                runCatching { candidate.release() }
            }
        }
        val activeRecord = record ?: error("AudioRecord non inizializzato su nessuna configurazione HAL")
        val sampleRate = chosenRate

        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, quality.bitrateBps)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, SAMPLES_PER_FRAME * 2 * 2)
        }
        var enc: MediaCodec? = null
        var outMuxer: MediaMuxer? = null
        try {
            val createdEnc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            enc = createdEnc
            createdEnc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val createdMuxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            outMuxer = createdMuxer

            if (voiceCleanup) {
                runCatching {
                    if (NoiseSuppressor.isAvailable()) {
                        noiseSuppressor = NoiseSuppressor.create(activeRecord.audioSessionId)?.apply { enabled = true }
                    }
                }
                runCatching {
                    if (AutomaticGainControl.isAvailable()) {
                        agc = AutomaticGainControl.create(activeRecord.audioSessionId)?.apply { enabled = true }
                    }
                }
            }

            createdEnc.start()
            activeRecord.startRecording()

            audioRecord = activeRecord
            codec = createdEnc
            muxer = createdMuxer

            val dsp = AudioDspProcessor(
                sampleRateHz = sampleRate,
                tapFilterEnabled = tapFilter,
                noiseGateEnabled = noiseGate,
            )

            val thread = Thread({ runEncodeLoop(activeRecord, createdEnc, createdMuxer, dsp, sampleRate) }, "VGnotes-AudioRec")
            workerThread = thread
            thread.start()
        } catch (t: Throwable) {
            runCatching { noiseSuppressor?.release() }
            noiseSuppressor = null
            runCatching { agc?.release() }
            agc = null
            runCatching { activeRecord.stop() }
            runCatching { activeRecord.release() }
            runCatching { enc?.stop() }
            runCatching { enc?.release() }
            runCatching { outMuxer?.release() }
            audioRecord = null
            codec = null
            muxer = null
            throw t
        }
    }

    fun pause() {
        paused.set(true)
    }

    fun resume() {
        paused.set(false)
    }

    fun stop() {
        stopRequested.set(true)
        // Sblocca subito un'eventuale AudioRecord.read() bloccante su HAL lenti o disconnessi
        runCatching { audioRecord?.stop() }
        val t = workerThread
        workerThread = null
        if (t != null && t !== Thread.currentThread()) {
            runCatching { t.join(2500L) }
        }
    }

    private fun runEncodeLoop(
        record: AudioRecord,
        enc: MediaCodec,
        outMuxer: MediaMuxer,
        dsp: AudioDspProcessor,
        sampleRate: Int,
    ) {
        val pcmShorts = ShortArray(SAMPLES_PER_FRAME)
        val pcmBytes = ByteArray(SAMPLES_PER_FRAME * 2)
        val byteBuf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        val bufferInfo = MediaCodec.BufferInfo()
        var muxerTrack = -1
        var muxerStarted = false
        var totalSamplesEncoded = 0L
        var wasPaused = false

        fun drainCodec(endOfStream: Boolean) {
            val deadlineNs = System.nanoTime() + 1_500_000_000L
            while (true) {
                val outIdx = enc.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream || System.nanoTime() > deadlineNs) break
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            muxerTrack = outMuxer.addTrack(enc.outputFormat)
                            outMuxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        val encoded = enc.getOutputBuffer(outIdx)
                        if (encoded != null && bufferInfo.size > 0 &&
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                            muxerStarted
                        ) {
                            encoded.position(bufferInfo.offset)
                            encoded.limit(bufferInfo.offset + bufferInfo.size)
                            outMuxer.writeSampleData(muxerTrack, encoded, bufferInfo)
                        }
                        enc.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        }

        try {
            var consecutiveErrors = 0
            while (!stopRequested.get()) {
                val read = record.read(pcmShorts, 0, pcmShorts.size)
                if (read < 0) {
                    consecutiveErrors++
                    if (consecutiveErrors >= 3) break
                    continue
                }
                if (read == 0) continue
                consecutiveErrors = 0

                if (paused.get()) {
                    wasPaused = true
                    continue
                }
                if (wasPaused) {
                    wasPaused = false
                    dsp.reset()
                }

                dsp.process(pcmShorts, read)

                byteBuf.clear()
                for (i in 0 until read) {
                    byteBuf.putShort(pcmShorts[i])
                }
                val totalBytes = read * 2
                var offset = 0
                while (offset < totalBytes && !stopRequested.get()) {
                    val inIdx = enc.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = enc.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val chunk = minOf(inBuf.remaining(), totalBytes - offset)
                            inBuf.put(pcmBytes, offset, chunk)
                            val chunkSamples = chunk / 2
                            val ptsUs = (totalSamplesEncoded * 1_000_000L) / sampleRate
                            enc.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)
                            totalSamplesEncoded += chunkSamples
                            offset += chunk
                        }
                    }
                    drainCodec(endOfStream = false)
                }
            }

            // Segnala EOS all'encoder e svuota gli ultimi frame AAC
            val eosIdx = enc.dequeueInputBuffer(50_000L)
            if (eosIdx >= 0) {
                val ptsUs = (totalSamplesEncoded * 1_000_000L) / sampleRate
                enc.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drainCodec(endOfStream = true)
        } finally {
            runCatching { record.stop() }
            runCatching { noiseSuppressor?.release() }
            runCatching { agc?.release() }
            runCatching { record.release() }
            runCatching { enc.stop() }
            runCatching { enc.release() }
            if (muxerStarted) {
                runCatching { outMuxer.stop() }
            }
            runCatching { outMuxer.release() }
            noiseSuppressor = null
            agc = null
            audioRecord = null
            codec = null
            muxer = null
        }
    }

    companion object {
        private const val SAMPLES_PER_FRAME = 1024
    }
}
