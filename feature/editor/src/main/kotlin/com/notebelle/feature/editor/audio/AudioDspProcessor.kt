package com.notebelle.feature.editor.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Processore DSP leggero su PCM 16-bit mono (zero allocazioni nel loop audio):
 * 1. Filtro passa-alto Butterworth del 2° ordine a 130 Hz + limitatore morbido di transienti:
 *    attenua colpi secchi del pennino sul vetro, urti sul banco e ronzio grave.
 * 2. Noise Gate / downward expander morbido: abbassa il brusio d'aula nelle pause tra
 *    una frase e l'altra senza tagli bruschi sulla voce.
 */
class AudioDspProcessor(
    private val sampleRateHz: Int,
    private val tapFilterEnabled: Boolean,
    private val noiseGateEnabled: Boolean,
) {
    // Coefficienti biquad passa-alto Butterworth 2° ordine (fc = 130 Hz, Q = 0.7071)
    private val b0: Double
    private val b1: Double
    private val b2: Double
    private val a1: Double
    private val a2: Double

    // Stato filtri biquad
    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0

    // Stato slew-limiter anti-click per colpi secchi del pennino
    private var prevSample = 0.0

    // Stato envelope e gain del noise gate morbido
    private var envRms = 0.0
    private var gateGain = 1.0
    private val envAlpha: Double
    private val attackAlpha: Double
    private val releaseAlpha: Double

    init {
        val sr = sampleRateHz.coerceAtLeast(8000).toDouble()
        val fc = HIGH_PASS_CUTOFF_HZ.coerceAtMost(sr * 0.45)
        val omega = 2.0 * PI * fc / sr
        val cosW = cos(omega)
        val sinW = sin(omega)
        val alpha = sinW / (2.0 * BUTTERWORTH_Q)
        val a0 = 1.0 + alpha
        b0 = ((1.0 + cosW) * 0.5) / a0
        b1 = (-(1.0 + cosW)) / a0
        b2 = ((1.0 + cosW) * 0.5) / a0
        a1 = (-2.0 * cosW) / a0
        a2 = (1.0 - alpha) / a0

        envAlpha = 1.0 - exp(-1.0 / (sr * 0.015)) // finestra ~15 ms
        attackAlpha = 1.0 - exp(-1.0 / (sr * 0.008)) // apertura rapida ~8 ms
        releaseAlpha = 1.0 - exp(-1.0 / (sr * 0.140)) // chiusura dolce ~140 ms
    }

    fun reset() {
        x1 = 0.0
        x2 = 0.0
        y1 = 0.0
        y2 = 0.0
        prevSample = 0.0
        envRms = 0.0
        gateGain = 1.0
    }

    /** Elabora in-place i primi [count] campioni PCM 16-bit. */
    fun process(samples: ShortArray, count: Int) {
        if (!tapFilterEnabled && !noiseGateEnabled) return
        val n = count.coerceIn(0, samples.size)
        for (i in 0 until n) {
            var s = samples[i].toDouble() / 32768.0

            if (tapFilterEnabled) {
                // 1) Biquad passa-alto 130 Hz (elimina colpi sul vetro/banco e ronzio <130 Hz)
                val y = b0 * s + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1
                x1 = s
                y2 = y1
                y1 = y
                s = y

                // 2) Attenuazione transienti impulsivi secchi (ticchettio punta dura sul vetro)
                val delta = s - prevSample
                if (abs(delta) > CLICK_SLEW_THRESHOLD) {
                    val excess = abs(delta) - CLICK_SLEW_THRESHOLD
                    val damped = CLICK_SLEW_THRESHOLD + excess * 0.35
                    s = prevSample + if (delta >= 0.0) damped else -damped
                }
                prevSample = s
            }

            if (noiseGateEnabled) {
                // Downward expander morbido: sotto soglia attenua gradualmente fino a -18 dB (0.125)
                val sq = s * s
                envRms += envAlpha * (sq - envRms)
                val rms = sqrt(envRms.coerceAtLeast(0.0))
                val targetGain = when {
                    rms >= GATE_OPEN_THRESHOLD -> 1.0
                    rms <= GATE_CLOSE_THRESHOLD -> GATE_FLOOR_GAIN
                    else -> {
                        val t = (rms - GATE_CLOSE_THRESHOLD) / (GATE_OPEN_THRESHOLD - GATE_CLOSE_THRESHOLD)
                        GATE_FLOOR_GAIN + (1.0 - GATE_FLOOR_GAIN) * t * t
                    }
                }
                val coeff = if (targetGain > gateGain) attackAlpha else releaseAlpha
                gateGain += coeff * (targetGain - gateGain)
                s *= gateGain
            }

            val clamped = (s * 32767.0).coerceIn(-32768.0, 32767.0)
            samples[i] = clamped.toInt().toShort()
        }
    }

    companion object {
        const val HIGH_PASS_CUTOFF_HZ = 130.0
        private const val BUTTERWORTH_Q = 0.70710678
        private const val CLICK_SLEW_THRESHOLD = 0.24
        private const val GATE_OPEN_THRESHOLD = 0.016 // ~ -36 dBFS
        private const val GATE_CLOSE_THRESHOLD = 0.005 // ~ -46 dBFS
        private const val GATE_FLOOR_GAIN = 0.125 // ~ -18 dB
    }
}
