package com.deotron.konsolwidget

import androidx.test.core.app.ApplicationProvider
import com.deotron.konsolwidget.Apps.Filter
import com.deotron.konsolwidget.Apps.Flag
import com.deotron.konsolwidget.Apps.Source
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppsTest {
    private fun app(name: String, flags: List<Flag> = emptyList(), system: Boolean = false, source: Source = Source.STORE, size: Long? = null, updated: Long = 0) =
        Apps.App(name, "p.$name", "1", 1, 34, 0, updated, system, false, source, flags, emptyList(), size)

    @Test fun kaynak() {
        assertEquals(Source.STORE, Apps.source("com.android.vending", false))
        assertEquals(Source.SIDELOAD, Apps.source(null, false))
        assertEquals(Source.SIDELOAD, Apps.source("com.google.android.packageinstaller", false))
        assertEquals(Source.OTHER, Apps.source("com.example.market", false))
        assertEquals(Source.SYSTEM, Apps.source(null, true))
    }

    @Test fun izinEslemesi() {
        val p = "android.permission."
        // Verilmemiş çalışma zamanı izni sayılmaz, "asked" olur
        val req = mapOf(p + "READ_SMS" to true, p + "CAMERA" to false, p + "SYSTEM_ALERT_WINDOW" to false)
        // AppOps izni manifestte istenmiş olsa da gerçek durum ops'tan gelir
        assertEquals(listOf(Flag.SMS), Apps.flags(req, emptySet(), mapOf(Flag.OVERLAY to false)))
        assertEquals(listOf(Flag.SMS, Flag.OVERLAY), Apps.flags(req, emptySet(), mapOf(Flag.OVERLAY to true)))
        assertEquals(listOf(Flag.CAMERA, Flag.OVERLAY), Apps.asked(req, mapOf(Flag.OVERLAY to false)))
        assertEquals(listOf(Flag.SMS), Apps.flags(req, emptySet(), mapOf(Flag.OVERLAY to null))) // okunamadı: puana girmez
        assertEquals(listOf(Flag.CAMERA, Flag.OVERLAY), Apps.asked(req, mapOf(Flag.OVERLAY to null)))
        assertEquals(listOf(Flag.CAMERA), Apps.asked(req, mapOf(Flag.OVERLAY to true)))
        assertEquals(listOf(Flag.A11Y), Apps.flags(emptyMap(), setOf(p + "BIND_ACCESSIBILITY_SERVICE"), emptyMap()))
    }

    @Test fun appOpsEslemesi() {
        assertEquals(true, Apps.opGranted(android.app.AppOpsManager.MODE_ALLOWED, false))
        assertEquals(true, Apps.opGranted(android.app.AppOpsManager.MODE_DEFAULT, true))
        assertEquals(false, Apps.opGranted(android.app.AppOpsManager.MODE_DEFAULT, false))
        assertEquals(false, Apps.opGranted(android.app.AppOpsManager.MODE_IGNORED, true))
        assertEquals(null, Apps.opGranted(null, true))
    }

    @Test fun riskPuaniVeEsik() {
        assertEquals(0, Apps.riskScore(emptyList()))
        assertEquals(5, Apps.riskScore(listOf(Flag.BG_LOCATION, Flag.A11Y, Flag.SMS)))
        assertEquals(Severity.OK, Apps.riskSeverity(0))
        assertEquals(Severity.INFO, Apps.riskSeverity(2))
        assertEquals(Severity.WARN, Apps.riskSeverity(3))
        assertEquals(Severity.WARN, Apps.riskSeverity(4))
        assertEquals(Severity.CRIT, Apps.riskSeverity(5))
    }

    @Test fun filtreVeSiralama() {
        val hi = listOf(Flag.BG_LOCATION, Flag.A11Y, Flag.SMS)
        val l = listOf(app("b", hi, size = 5, updated = 1), app("a", source = Source.SIDELOAD, size = 9, updated = 3), app("s", hi, system = true, updated = 2))
        assertEquals(listOf("b", "a"), Apps.filter(l, Filter.USER).map { it.name })
        assertEquals(listOf("a"), Apps.filter(l, Filter.SIDELOAD).map { it.name })
        assertEquals(listOf("b"), Apps.filter(l, Filter.HIGH).map { it.name }) // sistem uygulaması yüksek riske sayılmaz
        assertEquals(listOf("a", "b", "s"), Apps.sort(l, Apps.Sort.NAME).map { it.name })
        assertEquals(listOf("a", "b", "s"), Apps.sort(l, Apps.Sort.SIZE).map { it.name })
        assertEquals(listOf("b", "s", "a"), Apps.sort(l, Apps.Sort.RISK).map { it.name })
        assertEquals(listOf("a", "s", "b"), Apps.sort(l, Apps.Sort.UPDATED).map { it.name })
    }

    @Test fun taramaCokmez() {
        val l = runBlocking { Apps.scan(ApplicationProvider.getApplicationContext()) }
        assertTrue(l.size >= 0)
        Apps.lines(l, ""); Apps.lines(l, "sideload"); Apps.lines(l, "zzz")
    }
}
