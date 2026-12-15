package com.notebelle.engine.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.notebelle.core.model.l10nText
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteOrder
import kotlin.math.floor

/**
 * Decodificatore audio **streaming** anti-OOM (usa < 2 MB di RAM anche su lezioni di 3+ ore!).
 * Decodifica file `.m4a` / `.aac` / `.mp3` tramite `MediaExtractor` + `MediaCodec`,
 * ricampiona al volo a **16 kHz mono 16-bit PCM little-endian** e scrive direttamente su un
 * file temporaneo su disco (`32 KB/s` ≈ `1,9 MB/min`), evitando enormi allocazioni `FloatArray`
 * sull'heap Java.
 */
object AudioPcmDecoder {

    const val TARGET_SAMPLE_RATE = 16_000

    /**
     * Decodifica [audioFile] in streaming dentro [outPcm16kFile] (16-bit signed LE mono 16 kHz).
     * Ritorna il numero totale di campioni 16 kHz scritti (0 se annullato o vuoto).
     */
    fun streamDecodeTo16kPcmFile(
        audioFile: File,
        outPcm16kFile: File,
        isCancelled: () -> Boolean = { false },
    ): Long {
        require(audioFile.isFile) { l10nText(it = "File audio non trovato: ${audioFile.name}", en = "Audio file not found: ${audioFile.name}") }
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(audioFile.absolutePath)
            var trackIdx = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIdx = i
                    trackFormat = fmt
                    break
                }
            }
            require(trackIdx >= 0 && trackFormat != null) { l10nText(it = "Nessuna traccia audio nel file", en = "No audio track in file") }
            extractor.selectTrack(trackIdx)

            val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
            var srcSampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            var srcChannels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            val dec = MediaCodec.createDecoderByType(mime)
            codec = dec
            dec.configure(trackFormat, null, null, 0)
            dec.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var writtenSamples = 0L

            // Stato del ricampionatore lineare streaming (zero allocazioni per frame)
            var phase = 0.0
            var prevMono = 0f
            var hasPrev = false
            var monoScratch = FloatArray(8192)
            val outBytes = ByteArray(16_384)
            var outBytePos = 0

            BufferedOutputStream(FileOutputStream(outPcm16kFile), 64 * 1024).use { bos ->
                fun emitShort(s: Int) {
                    val clamped = s.coerceIn(-32768, 32767)
                    outBytes[outBytePos++] = (clamped and 0xFF).toByte()
                    outBytes[outBytePos++] = ((clamped ushr 8) and 0xFF).toByte()
                    writtenSamples++
                    if (outBytePos >= outBytes.size - 2) {
                        bos.write(outBytes, 0, outBytePos)
                        outBytePos = 0
                    }
                }

                while (!outputDone) {
                    if (isCancelled()) return 0L

                    // Alimenta tutti i buffer in ingresso immediatamente disponibili senza attese bloccanti
                    var fedAny = false
                    while (!inputDone) {
                        val inIdx = dec.dequeueInputBuffer(0L)
                        if (inIdx < 0) break
                        fedAny = true
                        val inBuf = dec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }

                    // Drena tutti i buffer PCM pronti; aspetta solo brevemente (1 ms) se non c'è nulla di pronto
                    var drainedAny = false
                    while (!outputDone) {
                        val waitUs = if (!fedAny && !drainedAny) 1_000L else 0L
                        val outIdx = dec.dequeueOutputBuffer(info, waitUs)
                        when {
                            outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                drainedAny = true
                                val outFmt = dec.outputFormat
                                if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                    srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                                }
                                if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                    srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                                }
                            }
                            outIdx >= 0 -> {
                                drainedAny = true
                                val outBuf = dec.getOutputBuffer(outIdx)
                                if (outBuf != null && info.size > 0) {
                                    outBuf.position(info.offset)
                                    outBuf.limit(info.offset + info.size)
                                    val shortBuf = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                    val frames = shortBuf.remaining() / srcChannels
                                    if (frames > 0) {
                                        if (monoScratch.size < frames) {
                                            monoScratch = FloatArray(frames)
                                        }
                                        if (srcChannels == 1) {
                                            for (i in 0 until frames) {
                                                monoScratch[i] = shortBuf.get().toFloat()
                                            }
                                        } else {
                                            val invCh = 1f / srcChannels.toFloat()
                                            for (i in 0 until frames) {
                                                var sum = 0f
                                                for (c in 0 until srcChannels) {
                                                    sum += shortBuf.get().toFloat()
                                                }
                                                monoScratch[i] = sum * invCh
                                            }
                                        }

                                        if (srcSampleRate == TARGET_SAMPLE_RATE) {
                                            for (i in 0 until frames) {
                                                emitShort(monoScratch[i].toInt())
                                            }
                                        } else {
                                            val step = srcSampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
                                            if (!hasPrev) {
                                                prevMono = monoScratch[0]
                                                hasPrev = true
                                            }
                                            // Indice virtuale: -1 corrisponde a prevMono, 0..frames-1 a monoScratch
                                            while (phase < frames) {
                                                val idx = floor(phase).toInt()
                                                val frac = (phase - idx).toFloat()
                                                val s0 = if (idx < 0) prevMono else monoScratch[idx]
                                                val s1 = if (idx + 1 < frames) monoScratch[idx + 1] else monoScratch[frames - 1]
                                                emitShort((s0 + (s1 - s0) * frac).toInt())
                                                phase += step
                                            }
                                            phase -= frames
                                            prevMono = monoScratch[frames - 1]
                                        }
                                    }
                                }
                                dec.releaseOutputBuffer(outIdx, false)
                                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    outputDone = true
                                }
                            }
                        }
                    }
                }
                if (outBytePos > 0) {
                    bos.write(outBytes, 0, outBytePos)
                    outBytePos = 0
                }
                bos.flush()
            }
            return writtenSamples
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Legge un singolo chunk `[startSample, endSample)` dal file PCM 16-bit in `FloatArray` (`-1f..1f`). */
    fun readFloatRange(pcmFile: File, startSample: Long, endSample: Long): FloatArray {
        val count = (endSample - startSample).coerceAtLeast(0L).toInt()
        if (count <= 0) return FloatArray(0)
        val out = FloatArray(count)
        RandomAccessFile(pcmFile, "r").use { raf ->
            raf.seek(startSample * 2L)
            val byteBuf = ByteArray(16_384)
            var outIdx = 0
            while (outIdx < count) {
                val wantBytes = minOf(byteBuf.size, (count - outIdx) * 2)
                val read = raf.read(byteBuf, 0, wantBytes)
                if (read <= 0) break
                val pairs = read / 2
                for (p in 0 until pairs) {
                    val lo = byteBuf[p * 2].toInt() and 0xFF
                    val hi = byteBuf[p * 2 + 1].toInt()
                    val sample = ((hi shl 8) or lo).toShort()
                    out[outIdx++] = sample.toFloat() / 32768f
                }
            }
        }
        return out
    }
}
