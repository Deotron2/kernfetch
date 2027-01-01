package com.deotron.konsolwidget

import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveTest {
    @Test fun esikler() {
        assertEquals(WindowWidth.COMPACT, windowWidthOf(599))
        assertEquals(WindowWidth.MEDIUM, windowWidthOf(600))
        assertEquals(WindowWidth.MEDIUM, windowWidthOf(839))
        assertEquals(WindowWidth.EXPANDED, windowWidthOf(840))
    }
}
