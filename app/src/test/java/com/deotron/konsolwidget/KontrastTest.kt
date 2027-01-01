package com.deotron.konsolwidget

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/** Uygulama temalarının WCAG kontrastı; tablo app/build/kontrast.txt'ye yazılır. */
class KontrastTest {
    private fun lum(c: Long): Double {
        fun ch(shift: Int): Double {
            val v = ((c shr shift) and 0xFF) / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
    }

    private fun ratio(a: Long, b: Long): Double {
        val (hi, lo) = lum(a).let { x -> lum(b).let { y -> maxOf(x, y) to minOf(x, y) } }
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test fun temaKontrastlari() {
        val out = StringBuilder("tema        renk    bg     surface  eşik\n")
        val fails = mutableListOf<String>()
        for (t in Themes.ALL) {
            // Hepsi metin rengi olarak da kullanılır (başlık, değer, düzey): 4.5
            val colors = listOf("text" to t.text, "dim" to t.dim, "accent" to t.accent, "ok" to t.ok, "warn" to t.warn, "crit" to t.crit)
            for ((n, c) in colors) {
                val rb = ratio(c, t.bg); val rs = ratio(c, t.surface)
                val bad = rb < 4.5 || rs < 4.5
                out.append("%-10s  %-6s  %5.2f  %5.2f    4.5 %s\n".format(t.id, n, rb, rs, if (bad) "BAŞARISIZ" else ""))
                if (bad) fails += "${t.id}.$n %.2f/%.2f".format(rb, rs)
            }
            // line yalnızca ayraç/kart çerçevesi: muaf, bilgi için
            out.append("%-10s  %-6s  %5.2f  %5.2f    (muaf)\n".format(t.id, "line", ratio(t.line, t.bg), ratio(t.line, t.surface)))
        }
        File("build/kontrast.txt").apply { parentFile.mkdirs() }.writeText(out.toString())
        assertTrue("Kontrast eşiği altında: $fails", fails.isEmpty())
    }

    @Test fun sekmeRenkleri() {
        for (t in Themes.ALL) {
            val renkler = Tab.entries.map { tabColor(it, t) }
            for ((tab, c) in Tab.entries.zip(renkler)) {
                val v = (c.toArgb().toLong() and 0xFFFFFFFFL)
                assertTrue("${t.id}.$tab bg %.2f".format(ratio(v, t.bg)), ratio(v, t.bg) >= 3.0)
                assertTrue("${t.id}.$tab surface %.2f".format(ratio(v, t.surface)), ratio(v, t.surface) >= 3.0)
            }
            // Yan yana sekmeler ayırt edilebilir olmalı
            renkler.zipWithNext().forEach { (a, b) -> assertTrue("${t.id} komşu aynı", a != b) }
            // Ekranda yan yana duran sekmeler ve grup düğmeleri de farklı olmalı
            TAB_GROUPS.forEach { (_, g) -> g.zipWithNext().forEach { (a, b) -> assertTrue("${t.id} grup içi $a/$b aynı", tabColor(a, t) != tabColor(b, t)) } }
            TAB_GROUPS.zipWithNext().forEach { (a, b) -> assertTrue("${t.id} grup düğmesi aynı", tabColor(a.second.first(), t) != tabColor(b.second.first(), t)) }
        }
    }

    @Test fun hareketKurali() {
        assertTrue(Motion.enabled(true, 1f))
        assertTrue(!Motion.enabled(false, 1f))
        assertTrue(!Motion.enabled(true, 0f))
    }
}
