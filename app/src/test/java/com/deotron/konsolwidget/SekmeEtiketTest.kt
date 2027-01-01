package com.deotron.konsolwidget

import org.junit.Assert.assertEquals
import org.junit.Test

class SekmeEtiketTest {
    @Test fun enUzunEtiket() {
        assertEquals("depolama", longestTabLabel(listOf("pano", "depolama", "ağ")))
    }
}
