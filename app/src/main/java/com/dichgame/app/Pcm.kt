package com.dichgame.app

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tanh

/** Âm thanh thô 16 bit little-endian. */
class Pcm(val data: ByteArray, val rate: Int, val channels: Int)

/**
 * Chuẩn hóa độ to của giọng đọc tự tạo (giọng AI, giọng offline): giọng quá nhỏ được nâng lên mức nghe rõ, đỉnh âm được
 * nén mềm để không rè, giọng đã đủ to thì giữ nguyên. Không phụ thuộc Android.
 */
object PcmLoudness {
    /** Mức RMS mục tiêu của phần có tiếng nói (khoảng -17 dBFS). */
    const val TARGET_RMS = 0.14
    const val MAX_GAIN = 8.0
    const val MIN_GAIN = 1.0
    private const val ACTIVE_FLOOR = 0.004
    private const val KNEE = 0.72
    private const val CEILING = 0.97

    fun normalize(pcm: Pcm): Pcm {
        val n = pcm.data.size / 2
        if (n < 64) return pcm
        val d = pcm.data
        var sumSq = 0.0
        var active = 0
        var peak = 0.0
        for (i in 0 until n) {
            val v = sample(d, i) / 32768.0
            val a = abs(v)
            if (a > peak) peak = a
            if (a > ACTIVE_FLOOR) { sumSq += v * v; active++ }
        }
        if (active < n / 10 || peak < ACTIVE_FLOOR * 2) return pcm
        val rms = sqrt(sumSq / active)
        var gain = (TARGET_RMS / rms).coerceIn(MIN_GAIN, MAX_GAIN)
        if (gain <= 1.001 && peak <= CEILING) return pcm
        val out = ByteArray(d.size)
        for (i in 0 until n) {
            val v = soft(sample(d, i) / 32768.0 * gain)
            val s = Math.round(v * 32767.0).toInt().coerceIn(-32768, 32767)
            out[2 * i] = (s and 0xFF).toByte()
            out[2 * i + 1] = ((s shr 8) and 0xFF).toByte()
        }
        if (d.size % 2 == 1) out[d.size - 1] = d[d.size - 1]
        return Pcm(out, pcm.rate, pcm.channels)
    }

    private fun sample(d: ByteArray, i: Int): Int = ((d[2 * i].toInt() and 0xFF) or (d[2 * i + 1].toInt() shl 8)).toShort().toInt()

    private fun soft(x: Double): Double {
        val a = abs(x)
        if (a <= KNEE) return x
        val over = tanh((a - KNEE) / (CEILING - KNEE)) * (CEILING - KNEE)
        val y = KNEE + over
        return if (x < 0) -y else y
    }
}
