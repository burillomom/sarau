package app.sarau.playback

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Non-destructive ExoPlayer audio processor that taps PCM 16-bit samples to compute
 * smoothed FFT spectrum bands without requiring RECORD_AUDIO permission.
 */
@OptIn(UnstableApi::class)
class SpectrumAudioProcessor(
    private val bandCount: Int = 28,
) : BaseAudioProcessor() {
    private val fftSize = 256
    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val sampleRing = FloatArray(fftSize)
    private val window = FloatArray(fftSize) { i ->
        (0.5f - 0.5f * cos(2.0 * PI * i / (fftSize - 1))).toFloat()
    }
    private val smoothedBands = FloatArray(bandCount)
    private var ringIndex = 0
    private var lastEmitMs = 0L
    private var activeChannels = 1

    private val _spectrum = MutableStateFlow(FloatArray(bandCount))
    val spectrum: StateFlow<FloatArray> = _spectrum

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        activeChannels = inputAudioFormat.channelCount.coerceAtLeast(1)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val dup = inputBuffer.slice().order(ByteOrder.LITTLE_ENDIAN)
        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()

        val sampleCount = remaining / 2
        val channels = activeChannels
        var frameSum = 0f
        var ch = 0
        for (i in 0 until sampleCount) {
            if (dup.remaining() < 2) break
            val pcm = dup.short / 32768f
            frameSum += pcm
            ch += 1
            if (ch >= channels) {
                sampleRing[ringIndex] = frameSum / channels
                ringIndex = (ringIndex + 1) % fftSize
                frameSum = 0f
                ch = 0
            }
        }

        val now = SystemClock.uptimeMillis()
        if (now - lastEmitMs >= 30L) {
            lastEmitMs = now
            computeBands()
        }
    }

    override fun onReset() {
        smoothedBands.fill(0f)
        sampleRing.fill(0f)
        ringIndex = 0
        _spectrum.value = FloatArray(bandCount)
    }

    override fun onFlush() {
        smoothedBands.fill(0f)
        _spectrum.value = FloatArray(bandCount)
    }

    private fun computeBands() {
        for (i in 0 until fftSize) {
            val idx = (ringIndex + i) % fftSize
            real[i] = sampleRing[idx] * window[i]
            imag[i] = 0f
        }
        fft(real, imag)

        val half = fftSize / 2
        val snapshot = FloatArray(bandCount)
        val minBin = 1
        val maxBin = (half - 1).coerceAtLeast(minBin + 1)
        val logRange = ln(maxBin.toFloat() / minBin.toFloat())

        for (b in 0 until bandCount) {
            val start = (minBin * Math.exp((logRange * b / bandCount).toDouble())).toInt()
                .coerceIn(minBin, maxBin - 1)
            val end = (minBin * Math.exp((logRange * (b + 1) / bandCount).toDouble())).toInt()
                .coerceIn(start + 1, maxBin)
            var peak = 0f
            for (k in start until end) {
                val mag = sqrt(real[k] * real[k] + imag[k] * imag[k]) / (fftSize * 0.14f)
                if (mag > peak) peak = mag
            }
            val boosted = (peak * (0.85f + b.toFloat() / bandCount * 0.65f)).coerceIn(0f, 1f)
            val prev = smoothedBands[b]
            val next = if (boosted > prev) {
                prev + (boosted - prev) * 0.52f
            } else {
                prev + (boosted - prev) * 0.18f
            }
            smoothedBands[b] = next
            snapshot[b] = next
        }
        _spectrum.value = snapshot
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wLenRe = cos(ang).toFloat()
            val wLenIm = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1f
                var wIm = 0f
                val half = len / 2
                for (k in 0 until half) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + half] * wRe - im[i + k + half] * wIm
                    val vIm = re[i + k + half] * wIm + im[i + k + half] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
