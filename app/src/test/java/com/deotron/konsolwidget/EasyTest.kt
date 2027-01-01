package com.deotron.konsolwidget

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.content.Context

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
class EasyTest {
    private fun c(l: Level) = Check("x", l, "")

    @Test fun genelSonuc() {
        assertEquals(Verdict(Level.OK, 0), verdict(emptyList()))
        assertEquals(Verdict(Level.OK, 0), verdict(listOf(c(Level.OK), c(Level.DIM))))
        assertEquals(Verdict(Level.WARN, 1), verdict(listOf(c(Level.OK), c(Level.WARN))))
        assertEquals(Verdict(Level.CRIT, 2), verdict(listOf(c(Level.WARN), c(Level.CRIT))))
    }

    @Test fun esikler() {
        assertEquals(listOf(Level.OK, Level.WARN, Level.WARN, Level.CRIT), listOf(79.0, 80.0, 91.0, 92.0).map { storageLevel(it) })
        assertEquals(listOf(Level.OK, Level.WARN), listOf(84.0, 85.0).map { memoryLevel(it) })
        assertEquals(listOf(Level.OK, Level.WARN, Level.WARN, Level.CRIT), listOf(180L, 181L, 365L, 366L).map { patchLevel(it) })
        assertEquals(listOf(Level.OK, Level.WARN, Level.WARN, Level.CRIT), listOf(39.0, 40.0, 44.0, 45.0).map { heatLevel(it, null) })
        assertEquals(listOf(Level.OK, Level.WARN, Level.WARN, Level.CRIT), listOf(69.0, 70.0, 84.0, 85.0).map { heatLevel(null, it) })
        assertEquals(Level.CRIT, heatLevel(30.0, 90.0)) // ikisinin kötüsü
        assertEquals(Level.DIM, heatLevel(null, null))
    }

    @Test fun satirlarVeTercih() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(easyChecks(ctx).isNotEmpty())
        AppPrefs.load(ctx)
        assertEquals(false, AppPrefs.easyMode) // varsayılan Gelişmiş
        AppPrefs.setEasyMode(ctx, true)
        AppPrefs.load(ctx)
        assertTrue(AppPrefs.easyMode)
        AppPrefs.setEasyMode(ctx, false)
    }
}
