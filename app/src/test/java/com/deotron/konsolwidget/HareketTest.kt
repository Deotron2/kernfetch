package com.deotron.konsolwidget

import android.view.HapticFeedbackConstants
import org.junit.Assert.assertEquals
import org.junit.Test

class HareketTest {
    @Test fun cubukHucreleri() {
        assertEquals(0, barCells(0.0, 22))
        assertEquals(11, barCells(0.5, 22))
        assertEquals(22, barCells(1.5, 22)) // taşma kırpılır
        assertEquals(0, barCells(-1.0, 8))
        assertEquals(7, barCells(0.7f.toDouble(), 10)) // float yuvarlaması sınırda hücre kaçırmaz
        assertEquals(3, barCells(0.34, 10)) // ara kareler tam hücre
    }

    @Test fun cubukSigdirma() {
        assertEquals(10, fitCells(100f, 10f, 22)) // dar: genişliğe göre
        assertEquals(22, fitCells(1000f, 10f, 22)) // geniş: üst sınır
        assertEquals(15, fitCells(159f, 10f, 22)) // orta: kesirli kısım atılır, taşmaz
        assertEquals(0, fitCells(0f, 10f, 22)) // sıfır genişlik
        assertEquals(0, fitCells(100f, 0f, 22)) // ölçü yok
    }

    @Test fun pikselDalgasi() {
        assertEquals(0, barCells(0.0, 9)) // başlangıçta boş
        assertEquals(4, barCells(0.5, 9)) // yarıda tam şerit
        assertEquals(9, barCells(1.0, 9)) // bitişte tam dolgu
    }

    @Test fun gecisSuresi() {
        assertEquals(120, smoothMs(0.50f, 0.52f)) // saniyelik küçük değişim
        assertEquals(250, smoothMs(0.1f, 0.9f)) // büyük sıçrama
    }

    @Test fun hareketKapaliyken() {
        assertEquals(false, Motion.enabled(pref = false, systemScale = 1f))
        assertEquals(false, Motion.enabled(pref = true, systemScale = 0f))
        assertEquals(true, Motion.enabled(pref = true, systemScale = 1f))
    }

    @Test fun siraTasima() {
        val l = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "a", "d"), moveItem(l, 0, 2))
        assertEquals(listOf("d", "a", "b", "c"), moveItem(l, 3, 0))
        assertEquals(l, moveItem(l, 0, 4)) // sınır dışı: aynen
        assertEquals(l, moveItem(l, -1, 1))
    }

    @Test fun surukleme() {
        assertEquals(2, dragTarget(0, 130f, 60f, 4)) // 2,17 adım -> 2
        assertEquals(0, dragTarget(1, -500f, 60f, 4)) // üst sınır
        assertEquals(3, dragTarget(1, 500f, 60f, 4)) // alt sınır
        assertEquals(1, dragTarget(1, 20f, 60f, 4)) // yarım adımdan az: yerinde
        // 0 -> 2 sürüklenirken 1 ve 2 yukarı kayar, 3 yerinde
        assertEquals(listOf(-60f, -60f, 0f), listOf(1, 2, 3).map { dragShift(it, 0, 2, 60f) })
        // 3 -> 1 sürüklenirken 1 ve 2 aşağı kayar
        assertEquals(listOf(60f, 60f, 0f), listOf(1, 2, 0).map { dragShift(it, 3, 1, 60f) })
    }

    @Test fun dokunsalSabit() {
        assertEquals(HapticFeedbackConstants.CONFIRM, Haptics.constant(Haptics.Kind.CONFIRM, 30))
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, Haptics.constant(Haptics.Kind.CONFIRM, 26))
        assertEquals(HapticFeedbackConstants.REJECT, Haptics.constant(Haptics.Kind.REJECT, 34))
        assertEquals(HapticFeedbackConstants.LONG_PRESS, Haptics.constant(Haptics.Kind.REJECT, 28))
    }
}
