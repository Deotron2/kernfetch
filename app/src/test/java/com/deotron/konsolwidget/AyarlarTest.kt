package com.deotron.konsolwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AyarlarTest {
    init { Locale.setDefault(Locale.ROOT) }

    @Test fun sicaklikBirimi() {
        assertEquals("37°C", tempText(false, 36.6))
        assertEquals("98°F", tempText(true, 36.6))
        assertEquals("-5.0°C", tempText(false, -5.0, 1))
        assertEquals("23.0°F", tempText(true, -5.0, 1))
        assertEquals("212°F", tempText(true, 100.0))
    }

    @Test fun sekmeGruplari() {
        // Her sekme tam bir kez bir grupta
        assertEquals(Tab.entries.toSet(), TAB_GROUPS.flatMap { it.second }.toSet())
        assertEquals(Tab.entries.size, TAB_GROUPS.sumOf { it.second.size })
        assertEquals(0, groupIndexOf(Tab.DASHBOARD))
        assertEquals(1, groupIndexOf(Tab.SENSORS))
        assertEquals(3, groupIndexOf(Tab.APPS))
        assertEquals(listOf(Tab.DASHBOARD, Tab.CPU, Tab.STORAGE, Tab.SECURITY, Tab.TESTS), TAB_GROUPS.indices.map { groupFirstTab(it) })
    }

    @Test fun telefonRaporu() {
        val sec = listOf(Section("# battery", listOf(Row("level", "80%"))))
        val karisik = reportText("H", listOf("a" to "PASS", "b" to "FAIL (x)", "c" to null), sec)
        assertTrue(karisik.contains("1 passed, 1 failed, 0 skipped, 1 not run"))
        assertTrue(karisik.contains("verdict: check failed tests"))
        assertTrue(karisik.contains("c".padEnd(13) + "not run"))
        assertTrue(karisik.contains("# battery\nlevel: 80%"))
        assertTrue(reportText("H", listOf("a" to null), emptyList()).contains("verdict: no tests run"))
        assertTrue(reportText("H", listOf("a" to "PASS"), emptyList()).contains("verdict: ok"))
    }

    @Test fun testSonuclari() {
        Tests.TestResults.map.clear()
        Tests.TestResults.put("x", Tests.Result(Tests.Kind.FAIL))
        Tests.TestResults.put("x", Tests.Result(Tests.Kind.PASS))
        assertEquals(1, Tests.TestResults.map.size)
        assertEquals(Tests.Kind.PASS, Tests.TestResults.map["x"]!!.result.kind)
        Tests.TestResults.map.clear()
    }

    @Test fun rapor() {
        val s = listOf(Section("CPU", listOf(Row("cores", "8"), Row("arch", "arm64"))), Section("Boş", emptyList()))
        assertEquals("Kernfetch 1 — X\n\nCPU\ncores: 8\narch: arm64", reportText("Kernfetch 1 — X", s))
    }

    @Test fun cdPaleti() {
        val t = listOf(Tab.DASHBOARD, Tab.CPU, Tab.NETWORK)
        assertEquals(t, filterTabs(t, ""))
        val ters = listOf(Tab.NETWORK, Tab.CPU, Tab.DASHBOARD)
        assertEquals(ters, filterTabs(ters, ""))                      // palet sırası sekme sırasıyla aynı
        assertEquals(listOf(0.0, 0.0), sparkValues(emptyList()))      // boş grafik de iki satır ayırır
        assertEquals(listOf(1.0, 2.0, 3.0), sparkValues(listOf(1.0, 2.0, 3.0)))
        assertEquals(listOf(Tab.CPU), filterTabs(t, "cp"))           // ad
        assertEquals(listOf(Tab.NETWORK), filterTabs(t, "WIFI"))      // açıklama, büyük harf
        assertEquals(emptyList<Tab>(), filterTabs(t, "zzz"))
        assertEquals(listOf(Tab.CPU), filterTabs(t, "işlemci"))      // tr adı
        assertEquals(listOf(Tab.CPU), filterTabs(t, "cpu"))          // en adı, dil ne olursa
        assertEquals(false, Brag.Chip("SoC", "UNKNOWN", androidx.compose.ui.graphics.Color.Red).known)
        assertEquals(false, Brag.Chip("SoC", "", androidx.compose.ui.graphics.Color.Red).known)
        assertEquals(listOf("c", "b", "a"), addRecent(listOf("b", "a"), "c"))
        assertEquals(listOf("a", "c", "b"), addRecent(listOf("c", "b", "a"), "a")) // tekrar başa, 3 sınırı
        assertEquals(listOf("d", "c", "b"), addRecent(listOf("c", "b", "a"), "d"))
    }

    @Test fun guvenlikVePil() {
        val d = java.time.LocalDate.of(2025, 1, 15)
        assertEquals(10L, Info.patchAgeDays("2025-01-05", d))
        assertEquals(null, Info.patchAgeDays("", d))
        assertEquals(null, Info.patchAgeDays("2025-13-99", d))
        assertEquals(0L, Info.patchAgeDays("2026-01-01", d))
        assertEquals(Level.OK, Info.bootLevel("green"))
        assertEquals(Level.WARN, Info.bootLevel("yellow"))
        assertEquals(Level.WARN, Info.bootLevel("orange"))
        assertEquals(Level.CRIT, Info.bootLevel("red"))
        assertEquals(Level.DIM, Info.bootLevel(null))
        assertEquals(Level.OK, Info.batteryVerdict(80))
        assertEquals(Level.WARN, Info.batteryVerdict(79))
        assertEquals(Level.WARN, Info.batteryVerdict(70))
        assertEquals(Level.CRIT, Info.batteryVerdict(69))
    }
}
