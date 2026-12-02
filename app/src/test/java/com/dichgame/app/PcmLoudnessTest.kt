package com.dichgame.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmLoudnessTest {
    private fun tone(amp: Double, n: Int = 24000, hz: Double = 220.0, rate: Int = 24000): Pcm {
        val b = ByteArray(n * 2)
        for (i in 0 until n) {
            val s = (amp * 32767 * sin(2 * PI * hz * i / rate)).toInt()
            b[2 * i] = (s and 0xFF).toByte(); b[2 * i + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return Pcm(b, rate, 1)
    }

    private fun samples(p: Pcm) = IntArray(p.data.size / 2) { ((p.data[2 * it].toInt() and 0xFF) or (p.data[2 * it + 1].toInt() shl 8)).toShort().toInt() }
    private fun rms(p: Pcm): Double { val s = samples(p); return sqrt(s.sumOf { (it / 32768.0) * (it / 32768.0) } / s.size) }
    private fun peak(p: Pcm) = samples(p).maxOf { abs(it) } / 32768.0

    @Test fun quietSpeechIsRaisedToTargetLevel() {
        val q = tone(0.03)
        val out = PcmLoudness.normalize(q)
        assertTrue(rms(out) > rms(q) * 4)
        assertEquals(PcmLoudness.TARGET_RMS, rms(out), 0.03)
    }

    @Test fun alreadyLoudSpeechIsLeftUntouched() {
        val loud = tone(0.5)
        assertSame(loud, PcmLoudness.normalize(loud))
    }

    @Test fun peaksNeverClipOrWrapAround() {
        val p = tone(0.03)
        val s = samples(p).copyOf()
        s[100] = 30000; s[101] = -30000
        val b = ByteArray(s.size * 2)
        for (i in s.indices) { b[2 * i] = (s[i] and 0xFF).toByte(); b[2 * i + 1] = ((s[i] shr 8) and 0xFF).toByte() }
        val out = PcmLoudness.normalize(Pcm(b, 24000, 1))
        val o = samples(out)
        assertTrue(peak(out) <= 0.98)
        assertTrue(o[100] > 20000)
        assertTrue(o[101] < -20000)
    }

    @Test fun silenceStaysSilence() {
        val z = Pcm(ByteArray(48000), 24000, 1)
        assertSame(z, PcmLoudness.normalize(z))
    }

    @Test fun veryShortOrEmptyDataIsReturnedAsIs() {
        val e = Pcm(ByteArray(0), 24000, 1)
        assertSame(e, PcmLoudness.normalize(e))
        val s = Pcm(ByteArray(40), 24000, 1)
        assertSame(s, PcmLoudness.normalize(s))
    }

    @Test fun lengthRateAndChannelsArePreserved() {
        val p = Pcm(tone(0.02).data, 22050, 2)
        val out = PcmLoudness.normalize(p)
        assertEquals(p.data.size, out.data.size)
        assertEquals(22050, out.rate)
        assertEquals(2, out.channels)
    }

    @Test fun gainIsCappedSoNoiseIsNotBlownUp() {
        val hiss = tone(0.003)
        val out = PcmLoudness.normalize(hiss)
        assertTrue(peak(out) < 0.2)
    }

    @Test fun normalizingTwiceDoesNotKeepGrowing() {
        val once = PcmLoudness.normalize(tone(0.03))
        val twice = PcmLoudness.normalize(once)
        assertEquals(rms(once), rms(twice), 0.02)
    }

    @Test fun silentPaddingDoesNotMakeSpeechTooQuietOrTooLoud() {
        val t = tone(0.03, 12000)
        val padded = Pcm(t.data + ByteArray(24000), 24000, 1)
        val out = PcmLoudness.normalize(padded)
        assertTrue(peak(out) > 0.15)
        assertTrue(peak(out) < 0.98)
    }
}
