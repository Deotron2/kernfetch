package com.deotron.konsolwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SensorMathTest {
    @Test fun halkaTamponu150deSinirlar() {
        val b = java.util.ArrayDeque<Int>()
        repeat(200) { SensorMath.push(b, it) }
        assertEquals(150, b.size)
        assertEquals(50, b.first)
        assertEquals(199, b.last)
    }

    @Test fun istatistik() {
        assertNull(SensorMath.stats(emptyList()))
        assertEquals(Triple(1f, 2f, 3f), SensorMath.stats(listOf(1f, 2f, 3f)))
    }

    @Test fun rotasyonVektoruDerece() {
        // z ekseninde 90° dönüş: q = (0, 0, sin45) → azimut 90, pitch/roll 0 (yatay)
        val o = SensorMath.orientation(floatArrayOf(0f, 0f, Math.sin(Math.PI / 4).toFloat()))
        assertEquals(0f, o[1], 0.01f); assertEquals(0f, o[2], 0.01f)
        assertEquals(0f, SensorMath.orientation(floatArrayOf(0f, 0f, 0f))[0], 0.01f)
        assertTrue(Math.abs(o[0] - 90f) < 0.1f || Math.abs(o[0] - 270f) < 0.1f)
    }

    @Test fun isikLogaritmik() {
        assertEquals(0f, SensorMath.logNorm(0f), 1e-6f)
        assertEquals(0.0602f, SensorMath.logNorm(1f), 1e-3f)
        assertEquals(1f, SensorMath.logNorm(100000f), 1e-6f)
        assertEquals(1f, SensorMath.logNorm(1e7f), 1e-6f)
    }

    @Test fun olcekSifiraBolmez() {
        val (lo, hi) = SensorMath.scale(5f, 5f)
        assertTrue(hi - lo > 0)
        val (a, b) = SensorMath.scale(0f, 10f)
        assertEquals(-1f, a, 1e-6f); assertEquals(11f, b, 1e-6f)
    }
}
