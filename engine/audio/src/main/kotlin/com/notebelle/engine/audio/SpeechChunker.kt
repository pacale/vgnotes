package com.notebelle.engine.audio

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import kotlin.math.sqrt

data class AudioSpeechChunk(
    val startMs: Long,
    val endMs: Long,
    val samples: FloatArray,
)

data class AudioChunkRange(
    val startSample: Long,
    val endSample: Long,
    val startMs: Long,
    val endMs: Long,
)

/**
 * Suddivide un tracciato PCM 16 kHz in segmenti naturali (frasi/respiri da ~5–16 s,
 * tetto massimo 24 s) tagliando sui silenzi reali. Supporta sia l'analisi streaming
 * direttamente da file PCM 16-bit (O(1) RAM anche su lezioni di ore!) sia in memoria.
 */
object SpeechChunker {

    private const val FRAME_MS = 20
    private const val TARGET_MIN_SEC = 5.0
    private const val TARGET_IDEAL_SEC = 14.0
    private const val MAX_CHUNK_SEC = 24.0
    private const val MIN_VOICE_RMS = 0.008f
    private const val SILENCE_RUN_FRAMES = 18 // 360 ms di pausa

    /** Analizza in streaming un file PCM 16-bit mono 16 kHz senza mai caricarlo tutto in RAM. */
    fun scanChunksFromPcmFile(
        pcmFile: File,
        totalSamples: Long,
        sampleRate: Int = AudioPcmDecoder.TARGET_SAMPLE_RATE,
    ): List<AudioChunkRange> {
        if (!pcmFile.isFile || totalSamples <= 0L || sampleRate <= 0) return emptyList()
        val frameSize = (sampleRate * FRAME_MS) / 1000 // 320 campioni = 640 byte
        val totalFrames = (totalSamples / frameSize).toInt()
        if (totalFrames <= 0) {
            return listOf(AudioChunkRange(0L, totalSamples, 0L, (totalSamples * 1000L) / sampleRate))
        }

        val frameRms = FloatArray(totalFrames)
        var maxRms = 0f
        val frameBytes = ByteArray(frameSize * 2)
        BufferedInputStream(FileInputStream(pcmFile), 64 * 1024).use { bis ->
            for (f in 0 until totalFrames) {
                var filled = 0
                while (filled < frameBytes.size) {
                    val n = bis.read(frameBytes, filled, frameBytes.size - filled)
                    if (n <= 0) break
                    filled += n
                }
                if (filled < 2) break
                val pairs = filled / 2
                var sumSq = 0.0
                for (p in 0 until pairs) {
                    val lo = frameBytes[p * 2].toInt() and 0xFF
                    val hi = frameBytes[p * 2 + 1].toInt()
                    val v = ((hi shl 8) or lo).toShort().toDouble() / 32768.0
                    sumSq += v * v
                }
                val r = sqrt(sumSq / pairs).toFloat()
                frameRms[f] = r
                if (r > maxRms) maxRms = r
            }
        }
        return buildRangesFromRms(frameRms, maxRms, frameSize, totalSamples, sampleRate)
    }

    /** Versione in-memory (usata dai test unitari/strumentati su brevi campioni). */
    fun chunk(samples: FloatArray, sampleRate: Int = AudioPcmDecoder.TARGET_SAMPLE_RATE): List<AudioSpeechChunk> {
        if (samples.isEmpty() || sampleRate <= 0) return emptyList()
        val frameSize = (sampleRate * FRAME_MS) / 1000
        val totalFrames = samples.size / frameSize
        if (totalFrames <= 0) {
            return listOf(AudioSpeechChunk(0L, (samples.size * 1000L) / sampleRate, samples))
        }
        val frameRms = FloatArray(totalFrames)
        var maxRms = 0f
        for (f in 0 until totalFrames) {
            var sumSq = 0.0
            val off = f * frameSize
            for (i in 0 until frameSize) {
                val s = samples[off + i]
                sumSq += s * s
            }
            val r = sqrt(sumSq / frameSize).toFloat()
            frameRms[f] = r
            if (r > maxRms) maxRms = r
        }
        return buildRangesFromRms(frameRms, maxRms, frameSize, samples.size.toLong(), sampleRate).map { r ->
            AudioSpeechChunk(
                startMs = r.startMs,
                endMs = r.endMs,
                samples = samples.copyOfRange(r.startSample.toInt(), r.endSample.toInt()),
            )
        }
    }

    private fun buildRangesFromRms(
        frameRms: FloatArray,
        maxRms: Float,
        frameSize: Int,
        totalSamples: Long,
        sampleRate: Int,
    ): List<AudioChunkRange> {
        val totalFrames = frameRms.size
        val voiceThreshold = maxOf(MIN_VOICE_RMS, maxRms * 0.06f)
        val minFrames = ((TARGET_MIN_SEC * 1000.0) / FRAME_MS).toInt()
        val idealFrames = ((TARGET_IDEAL_SEC * 1000.0) / FRAME_MS).toInt()
        val maxFrames = ((MAX_CHUNK_SEC * 1000.0) / FRAME_MS).toInt()

        val ranges = mutableListOf<AudioChunkRange>()
        var cursor = 0

        while (cursor < totalFrames) {
            while (cursor < totalFrames && frameRms[cursor] < voiceThreshold) {
                cursor++
            }
            if (cursor >= totalFrames) break
            val startFrame = (cursor - 10).coerceAtLeast(0)
            val maxEnd = (startFrame + maxFrames).coerceAtMost(totalFrames)

            var splitFrame = maxEnd
            var quietRun = 0
            var bestQuietCenter = -1
            var bestQuietEnergy = Float.MAX_VALUE

            var f = (startFrame + minFrames).coerceAtMost(maxEnd)
            while (f < maxEnd) {
                if (frameRms[f] < voiceThreshold) {
                    quietRun++
                    if (quietRun >= SILENCE_RUN_FRAMES) {
                        splitFrame = f - (quietRun / 2)
                        break
                    }
                } else {
                    quietRun = 0
                }
                if (f >= startFrame + idealFrames && frameRms[f] < bestQuietEnergy) {
                    bestQuietEnergy = frameRms[f]
                    bestQuietCenter = f
                }
                f++
            }
            if (splitFrame == maxEnd && maxEnd < totalFrames && bestQuietCenter > startFrame + minFrames) {
                splitFrame = bestQuietCenter
            }

            val startSample = (startFrame.toLong() * frameSize).coerceIn(0L, totalSamples)
            val endSample = (splitFrame.toLong() * frameSize).coerceIn(startSample, totalSamples)
            if (endSample - startSample >= sampleRate / 4) {
                ranges += AudioChunkRange(
                    startSample = startSample,
                    endSample = endSample,
                    startMs = (startSample * 1000L) / sampleRate,
                    endMs = (endSample * 1000L) / sampleRate,
                )
            }
            cursor = splitFrame.coerceAtLeast(cursor + 1)
        }

        if (ranges.isEmpty() && totalSamples >= sampleRate / 4) {
            val step = sampleRate.toLong() * 20L
            var offset = 0L
            while (offset < totalSamples) {
                val end = (offset + step).coerceAtMost(totalSamples)
                ranges += AudioChunkRange(
                    startSample = offset,
                    endSample = end,
                    startMs = (offset * 1000L) / sampleRate,
                    endMs = (end * 1000L) / sampleRate,
                )
                offset = end
            }
        }
        return ranges
    }
}
