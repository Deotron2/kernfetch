package com.deotron.konsolwidget

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class GecisTest {
    @Test fun karsilamaKarari() {
        assertEquals(WelcomeAction.NONE, welcomeAction(true, 5, 5)) // zaten gösterilmiş
        assertEquals(WelcomeAction.SHOW, welcomeAction(false, 5, 5)) // yeni kurulum
        assertEquals(WelcomeAction.MARK, welcomeAction(false, 5, 9)) // güncellemeyle gelen mevcut kullanıcı
    }

    @Test fun sinirAraDegeri() {
        val from = Rect(10f, 20f, 110f, 60f)
        val full = Rect(0f, 0f, 400f, 800f)
        assertEquals(from, expandRect(from, full, 0f))
        assertEquals(full, expandRect(from, full, 1f))
        assertEquals(Rect(5f, 10f, 255f, 430f), expandRect(from, full, 0.5f))
        assertEquals(full, expandRect(from, full, 2f)) // taşma kırpılır
    }

    @Test fun icerikSaydamligi() {
        assertEquals(0f, expandContentAlpha(0.3f), 0f) // küçükken görünmez
        assertEquals(1f, expandContentAlpha(1f), 0f)
    }
}
