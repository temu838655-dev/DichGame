package com.dichgame.app

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrEnhanceTest {
    private val w = 120
    private val h = 40

    /** Nền [bg] có một nét chữ ngang dày 3 điểm sáng hơn nền [delta] mức. */
    private fun strokeImage(bg: Int, delta: Int, noise: Int = 0): IntArray {
        val rnd = java.util.Random(7)
        return IntArray(w * h) { idx ->
            val j = idx / w; val i = idx % w
            val stroke = j in 18..20 && i in 20..100
            val n = if (noise > 0) rnd.nextInt(noise * 2 + 1) - noise else 0
            (bg + (if (stroke) delta else 0) + n).coerceIn(0, 255)
        }
    }

    private fun contrast(img: IntArray): Int {
        val on = (18..20).flatMap { j -> (30..90).map { i -> img[j * w + i] } }.average()
        val off = (5..10).flatMap { j -> (30..90).map { i -> img[j * w + i] } }.average()
        return abs(on - off).toInt()
    }

    @Test fun flatImageStaysNeutralGray() {
        val out = OcrEnhance.localContrast(IntArray(w * h) { 90 }, w, h, 10)
        assertTrue(out.all { it == 128 })
    }

    @Test fun faintStrokeBecomesMuchMoreContrasty() {
        val img = strokeImage(90, 14)
        val out = OcrEnhance.localContrast(img, w, h, 10)
        assertTrue("trước ${contrast(img)} sau ${contrast(out)}", contrast(out) >= contrast(img) * 4)
    }

    @Test fun strokeDarkerThanBackgroundGoesBelowMid() {
        val img = strokeImage(150, -16)
        val out = OcrEnhance.localContrast(img, w, h, 10)
        val on = out[19 * w + 60]
        val off = out[7 * w + 60]
        assertTrue(on < off)
        assertTrue(off in 120..136)
    }

    @Test fun invertSwapsPolarity() {
        val img = strokeImage(90, 20)
        val a = OcrEnhance.localContrast(img, w, h, 10)
        val b = OcrEnhance.localContrast(img, w, h, 10, invert = true)
        assertEquals(255 - a[19 * w + 60], b[19 * w + 60])
    }

    @Test fun smoothBrightnessGradientDoesNotCreateEdges() {
        val img = IntArray(w * h) { 60 + (it % w) / 2 }
        val out = OcrEnhance.localContrast(img, w, h, 10)
        val mid = out[20 * w + 60]
        assertTrue(abs(mid - 128) < 20)
    }

    @Test fun outputIsAlwaysInByteRange() {
        val rnd = java.util.Random(3)
        val img = IntArray(w * h) { rnd.nextInt(256) }
        val out = OcrEnhance.localContrast(img, w, h, 6)
        assertTrue(out.all { it in 0..255 })
    }

    @Test fun lumaWeightsGreenMost() {
        val l = OcrEnhance.luma(intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFFFF.toInt()))
        assertTrue(l[1] > l[0] && l[0] > l[2])
        assertEquals(255, l[3])
    }

    @Test fun toArgbProducesOpaqueGray() {
        val a = OcrEnhance.toArgb(intArrayOf(0, 128, 255))
        assertEquals(0xFF000000.toInt(), a[0])
        assertEquals(0xFF808080.toInt(), a[1])
        assertEquals(0xFFFFFFFF.toInt(), a[2])
    }

    @Test fun spreadSeparatesFlatFromTexturedImages() {
        assertEquals(0, OcrEnhance.spread(IntArray(100) { 70 }))
        assertTrue(OcrEnhance.spread(IntArray(100) { if (it < 50) 20 else 220 }) > 150)
        assertEquals(0, OcrEnhance.spread(IntArray(0)))
    }

    @Test fun boxMeanOfConstantIsConstantEvenAtEdges() {
        val m = OcrEnhance.boxMean(IntArray(30 * 10) { 42 }, 30, 10, 4)
        assertTrue(m.all { abs(it - 42f) < 0.001f })
    }
}
