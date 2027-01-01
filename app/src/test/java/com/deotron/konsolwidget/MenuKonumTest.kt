package com.deotron.konsolwidget

import org.junit.Assert.assertEquals
import org.junit.Test

class MenuKonumTest {
    @Test fun agacHerSekmeyiBirKezVeDogruDalla() {
        val rows = menuRows()
        assertEquals(TAB_GROUPS.size, rows.count { it.tab == null })
        assertEquals(Tab.entries.toList().sortedBy { it.ordinal }, rows.mapNotNull { it.tab }.sortedBy { it.ordinal })
        TAB_GROUPS.forEach { (_, g) ->
            val branches = rows.filter { it.tab in g }.map { it.branch }
            assertEquals("└", branches.last())
            assertEquals(g.size - 1, branches.count { it == "├" })
        }
    }
}
