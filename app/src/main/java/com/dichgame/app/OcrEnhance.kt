package com.dichgame.app

import kotlin.math.abs

/**
 * Làm rõ chữ mờ, chữ chìm trong hình video trước khi đưa cho bộ đọc chữ: lấy độ sáng, trừ đi mức sáng trung bình của vùng lân cận
 * rồi khuếch đại phần chênh lệch, nên nét chữ nhạt hơn nền chỉ vài chục mức sáng vẫn nổi lên. Không phụ thuộc Android.
 */
object OcrEnhance {
    /** Độ sáng 0..255 từ điểm ảnh ARGB. */
    fun luma(argb: IntArray): IntArray = IntArray(argb.size) {
        val c = argb[it]
        ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10
    }

    /** Trung bình độ sáng trong ô vuông bán kính [r] quanh mỗi điểm (ảnh tích phân, mép ảnh lấy phần trong ảnh). */
    internal fun boxMean(y: IntArray, w: Int, h: Int, r: Int): FloatArray {
        val sw = w + 1
        val integral = LongArray(sw * (h + 1))
        for (j in 0 until h) {
            var row = 0L
            for (i in 0 until w) {
                row += y[j * w + i]
                integral[(j + 1) * sw + i + 1] = integral[j * sw + i + 1] + row
            }
        }
        val out = FloatArray(w * h)
        for (j in 0 until h) {
            val y0 = maxOf(0, j - r); val y1 = minOf(h, j + r + 1)
            for (i in 0 until w) {
                val x0 = maxOf(0, i - r); val x1 = minOf(w, i + r + 1)
                val sum = integral[y1 * sw + x1] - integral[y0 * sw + x1] - integral[y1 * sw + x0] + integral[y0 * sw + x0]
                out[j * w + i] = sum.toFloat() / ((x1 - x0) * (y1 - y0))
            }
        }
        return out
    }

    /**
     * Tăng tương phản cục bộ. Kết quả là độ sáng 0..255 với mức 128 là "bằng nền xung quanh": nét sáng hơn nền ra trên 128,
     * nét tối hơn nền ra dưới 128. Hệ số khuếch đại tự chọn theo mức chênh lệch lớn nhất trong ảnh (giới hạn để không phóng đại nhiễu hạt).
     * [invert] đảo sáng tối cho bộ đọc chữ quen chữ tối trên nền sáng.
     */
    fun localContrast(y: IntArray, w: Int, h: Int, radius: Int, invert: Boolean = false): IntArray {
        require(y.size == w * h) { "kích thước ảnh không khớp" }
        if (y.isEmpty()) return y
        val smooth = boxMean(y, w, h, 1)
        val local = boxMean(y, w, h, radius.coerceAtLeast(2))
        val diff = FloatArray(y.size) { smooth[it] - local[it] }
        val mags = IntArray(y.size) { minOf(255, abs(diff[it]).toInt()) }
        val hist = IntArray(256)
        for (m in mags) hist[m]++
        val target = (y.size * 0.98).toInt()
        var acc = 0
        var p98 = 0
        for (v in 0..255) { acc += hist[v]; if (acc >= target) { p98 = v; break } }
        val gain = (100f / maxOf(p98, 6)).coerceIn(1.5f, 12f)
        return IntArray(y.size) {
            val v = (128f + gain * diff[it]).toInt().coerceIn(0, 255)
            if (invert) 255 - v else v
        }
    }

    /** Điểm ảnh ARGB xám từ độ sáng. */
    fun toArgb(y: IntArray): IntArray = IntArray(y.size) { val v = y[it]; (0xFF shl 24) or (v shl 16) or (v shl 8) or v }

    /** Chênh lệch độ sáng giữa phần sáng nhất và tối nhất của ảnh (mức 2% và 98%): ảnh phẳng thì nhỏ. */
    fun spread(y: IntArray): Int {
        if (y.isEmpty()) return 0
        val hist = IntArray(256)
        for (v in y) hist[v.coerceIn(0, 255)]++
        fun at(frac: Double): Int {
            val t = (y.size * frac).toInt()
            var acc = 0
            for (v in 0..255) { acc += hist[v]; if (acc > t) return v }
            return 255
        }
        return at(0.98) - at(0.02)
    }
}
