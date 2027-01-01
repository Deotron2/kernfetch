package com.deotron.konsolwidget

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import com.deotron.konsolwidget.StorageMap.Item
import com.deotron.konsolwidget.StorageMap.Kind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StorageMapTest {
    private val sample = listOf("a" to 500L, "b" to 300L, "c" to 120L, "d" to 50L, "e" to 20L, "f" to 10L, "g" to 0L, "h" to -5L)

    @Test fun alanKorunur() {
        val r = squarify(sample, 400f, 300f)
        assertEquals(6, r.size)
        assertEquals(400.0 * 300.0, r.sumOf { it.second.width.toDouble() * it.second.height }, 1.0)
    }

    @Test fun ortusmezVeSinirIcinde() {
        val r = squarify(sample, 400f, 300f).map { it.second }
        val eps = 0.01f
        r.forEach { assertTrue(it.left >= -eps && it.top >= -eps && it.right <= 400f + eps && it.bottom <= 300f + eps) }
        for (i in r.indices) for (j in i + 1 until r.size) {
            val w = minOf(r[i].right, r[j].right) - maxOf(r[i].left, r[j].left)
            val h = minOf(r[i].bottom, r[j].bottom) - maxOf(r[i].top, r[j].top)
            assertTrue("$i-$j", w <= eps || h <= eps)
        }
    }

    @Test fun buyuktenKucuge() {
        val ids = squarify(sample.reversed(), 400f, 300f).map { it.first }
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), ids)
        val areas = squarify(sample, 400f, 300f).map { it.second.width * it.second.height }
        assertTrue(areas.zipWithNext().all { (x, y) -> x >= y - 0.01f })
    }

    @Test fun bosTekVeSifirBoyut() {
        assertTrue(squarify(emptyList<Pair<String, Long>>(), 100f, 100f).isEmpty())
        assertTrue(squarify(listOf("a" to 0L), 100f, 100f).isEmpty())
        assertTrue(squarify(listOf("a" to 5L), 0f, 100f).isEmpty())
        assertEquals(Rect(0f, 0f, 100f, 50f), squarify(listOf("a" to 5L), 100f, 50f).single().second)
    }

    private fun app(n: String, b: Long) = Item(n, n, Kind.APP, b)

    @Test fun sistemDigerHesabi() {
        val d = StorageMap.assemble(1000, 300, listOf(app("x", 200)), images = 100, video = null, audio = 50)
        assertEquals(700, d.used)
        assertEquals(350, d.items.first { it.kind == Kind.SYSTEM_OTHER }.bytes) // 700 - 200 - 100 - 50
        assertEquals(300, d.items.first { it.kind == Kind.FREE }.bytes)
        assertTrue(d.items.none { it.kind == Kind.VIDEO }) // 0 bayt blok yok
        // bilinen > kullanılan: negatif olmaz
        val e = StorageMap.assemble(1000, 900, listOf(app("x", 500)), null, null, null)
        assertTrue(e.items.none { it.kind == Kind.SYSTEM_OTHER })
    }

    @Test fun kucukKalemlerBirlesir() {
        val items = listOf(app("big", 900), app("s1", 5), app("s2", 4), app("s3", 3)) // eşik 912*%1.5 ≈ 13.7
        val m = StorageMap.mergeSmall(items)
        assertEquals(2, m.size)
        assertEquals(12, m.last().bytes)
        assertTrue(m.last().name.contains("3"))
        // tek küçük kalem yerinde kalır
        assertEquals(2, StorageMap.mergeSmall(listOf(app("big", 900), app("s1", 5))).size)
    }

    @Test fun yaziKontrasti() {
        listOf(Color(0xFF3DAEE9), Color(0xFF1CDC9A), Color(0xFF7A6AB0), Color(0xFF232627), Color(0xFFFDBC4B), Color.Gray).forEach { bg ->
            val fg = StorageMap.onColor(bg)
            val (hi, lo) = listOf(fg.luminance2(), bg.luminance2()).let { maxOf(it[0], it[1]) to minOf(it[0], it[1]) }
            assertTrue((hi + 0.05) / (lo + 0.05) >= 4.5)
        }
    }

    private fun Color.luminance2() = this.luminance().toDouble()

    @Test fun erisimYokkenCokmez() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val d = runBlocking { StorageMap.load(ctx, false) { _, _ -> } }
        assertTrue(d.items.none { it.kind == Kind.IMAGES })
        assertTrue(StorageMap.duLines(d, false).any { it.startsWith("not") })
    }
}
