package app.enfoque

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Generador de audio en tiempo real (sin archivos): tonos binaurales, isocrónicos,
 * monoaurales y ruido de fondo. No pide "audio focus", así que se mezcla con la
 * música u otros sonidos que estén sonando.
 */
class ToneEngine {
    enum class Mode { BINAURAL, ISOCHRONIC, MONAURAL, NOISE_ONLY }
    enum class Noise { NONE, BROWN, PINK, WHITE }

    @Volatile var mode = Mode.BINAURAL
    @Volatile var beatHz = 18.0
    @Volatile var carrierHz = 200.0
    @Volatile var noise = Noise.NONE
    @Volatile var noiseLevel = 0f   // 0..1
    @Volatile var volume = 0.35f    // 0..1 (valor lineal de la barra)

    private val lock = ReentrantLock()
    private val wake = lock.newCondition()
    @Volatile private var active = false
    @Volatile private var stopped = false
    private var thread: Thread? = null

    fun start() {
        thread = Thread({ run() }, "tone-engine").also {
            it.priority = Thread.MAX_PRIORITY
            it.start()
        }
    }

    /** true = suena (con fade-in), false = silencio (con fade-out) y el hilo se duerme. */
    fun setActive(a: Boolean) = lock.withLock {
        active = a
        wake.signalAll()
    }

    fun stop() {
        lock.withLock {
            stopped = true
            wake.signalAll()
        }
        thread?.join(1500)
    }

    private class NoiseGen(seed: Int) {
        private var s = seed
        private var brown = 0.0
        private var b0 = 0.0; private var b1 = 0.0; private var b2 = 0.0
        private var b3 = 0.0; private var b4 = 0.0; private var b5 = 0.0; private var b6 = 0.0

        private fun white(): Double {
            s = s xor (s shl 13); s = s xor (s ushr 17); s = s xor (s shl 5)
            return s / 2147483648.0
        }

        fun next(type: Noise): Double {
            val w = white()
            return when (type) {
                Noise.NONE -> 0.0
                Noise.WHITE -> w * 0.5
                Noise.BROWN -> {
                    brown = (brown + 0.02 * w) / 1.02
                    brown * 3.5
                }
                Noise.PINK -> {
                    b0 = 0.99886 * b0 + w * 0.0555179
                    b1 = 0.99332 * b1 + w * 0.0750759
                    b2 = 0.96900 * b2 + w * 0.1538520
                    b3 = 0.86650 * b3 + w * 0.3104856
                    b4 = 0.55000 * b4 + w * 0.5329522
                    b5 = -0.7616 * b5 - w * 0.0168980
                    val p = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362) * 0.11
                    b6 = w * 0.115926
                    p
                }
            }
        }
    }

    private fun run() {
        val sr = 44100
        val frames = 1024
        val minBuf = AudioTrack.getMinBufferSize(
            sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sr)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(max(minBuf, frames * 2 * 4 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        val buf = FloatArray(frames * 2)
        val twoPi = 2.0 * PI
        val smooth = 1.0 - exp(-1.0 / (sr * 0.30))   // fade ≈ 0,3 s
        var gain = 0.0
        var pL = 0.0; var pR = 0.0; var pC = 0.0; var pB = 0.0
        val nL = NoiseGen(0x1234567); val nR = NoiseGen(0x7654321)

        track.play()
        try {
            while (!stopped) {
                // Dormir cuando está en silencio total (ahorra batería)
                if (!active && gain < 0.0005) {
                    gain = 0.0
                    track.pause()
                    track.flush()
                    lock.withLock {
                        while (!active && !stopped) wake.await()
                    }
                    if (stopped) break
                    track.play()
                }

                val m = mode
                val beat = beatHz
                val fc = carrierHz
                val nType = noise
                val nLevel = noiseLevel * 0.8
                val vol = volume.toDouble()
                val target = if (active) vol * vol else 0.0   // curva cuadrática: más fino a volumen bajo

                val incL: Double; val incR: Double
                when (m) {
                    Mode.BINAURAL, Mode.MONAURAL -> { incL = (fc - beat / 2) / sr; incR = (fc + beat / 2) / sr }
                    else -> { incL = fc / sr; incR = fc / sr }
                }
                val incC = fc / sr
                val incB = beat / sr

                var i = 0
                while (i < frames) {
                    gain += (target - gain) * smooth

                    var l = 0.0; var r = 0.0
                    when (m) {
                        Mode.BINAURAL -> {
                            l = sin(twoPi * pL) * 0.5
                            r = sin(twoPi * pR) * 0.5
                        }
                        Mode.MONAURAL -> {
                            val s = (sin(twoPi * pL) + sin(twoPi * pR)) * 0.25
                            l = s; r = s
                        }
                        Mode.ISOCHRONIC -> {
                            // Pulso con rampas suaves para evitar "clicks"
                            val raw = ((sin(twoPi * pB) + 0.35) / 0.7).coerceIn(0.0, 1.0)
                            val gate = raw * raw * (3 - 2 * raw)
                            val s = sin(twoPi * pC) * 0.5 * gate
                            l = s; r = s
                        }
                        Mode.NOISE_ONLY -> {}
                    }
                    if (nType != Noise.NONE) {
                        l += nL.next(nType) * nLevel
                        r += nR.next(nType) * nLevel
                    }

                    buf[2 * i] = (tanh(l) * gain).toFloat()
                    buf[2 * i + 1] = (tanh(r) * gain).toFloat()

                    pL += incL; if (pL >= 1.0) pL -= 1.0
                    pR += incR; if (pR >= 1.0) pR -= 1.0
                    pC += incC; if (pC >= 1.0) pC -= 1.0
                    pB += incB; if (pB >= 1.0) pB -= 1.0
                    i++
                }
                track.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING)
            }
        } finally {
            try { track.stop() } catch (_: Exception) {}
            track.release()
        }
    }
}
