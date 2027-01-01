package com.deotron.konsolwidget

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
class YaziTipiTest {
    @Test fun secimKalici() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(Fonts.VT323, AppPrefs.fontId(ctx))
        AppPrefs.setFontChoice(ctx, Fonts.SYSTEM)
        assertEquals(Fonts.SYSTEM, AppPrefs.fontId(ctx))
        AppPrefs.load(ctx)
        assertEquals(Fonts.SYSTEM, AppPrefs.fontChoice)
    }

    @Test fun olcek() {
        assertEquals(3, Fonts.SCALE.size)
        assertTrue(Fonts.SCALE.values.all { it > 0f })
        assertTrue(Fonts.scale(Fonts.VT323) > 1f)
    }

    @Test fun glyphSafe() {
        assertEquals(0, glyphSafe("").spanStyles.size)
        assertEquals(0, glyphSafe("abc ğüşıİ 123").spanStyles.size)
        val g = glyphSafe("a▁█b↑✓")
        assertEquals(listOf(1 to 3, 4 to 6), g.spanStyles.map { it.start to it.end })
    }
}
