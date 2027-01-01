package com.deotron.konsolwidget

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
class KisayolTest {
    @Test fun harfTusu() {
        assertEquals(Key.S, hotkeyOf('s'))
        assertEquals(Key.S, hotkeyOf('S')) // büyük/küçük fark etmez
        assertNull(hotkeyOf('ş'))
    }

    @Test fun eslesme() {
        var n = 0
        val map = mapOf<Key, () -> Unit>(Key.N to { n++ }, Key.Enter to { n += 10 })
        matchHotkey(Key.N, map)!!()
        matchHotkey(Key.Enter, map)!!()
        assertEquals(11, n)
        assertNull(matchHotkey(Key.X, map))
    }

    @Test fun parilti() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(AppPrefs.glow) // varsayılan kapalı
        AppPrefs.setGlow(ctx, true)
        assertTrue(AppPrefs.glow)
        AppPrefs.load(ctx)
        assertTrue(AppPrefs.glow)
        AppPrefs.setGlow(ctx, false)
    }
}
