package com.deotron.konsolwidget

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
class ReportStoreTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun clean() { File(ctx.filesDir, "reports.json").delete() }

    @Test fun kaydetListeSilSinirVeBozukDosya() {
        clean()
        assertTrue(ReportStore.list(ctx).isEmpty())
        val a = ReportStore.save(ctx, "a\nb\u0007c  ", "x\n3 passed, 1 failed, 0 skipped, 2 not run\n")
        val b = ReportStore.save(ctx, "y".repeat(60), "t")
        assertEquals("a b c", a.label)
        assertEquals(40, b.label.length)
        assertEquals("3 passed, 1 failed, 0 skipped, 2 not run", a.summary)
        assertEquals(listOf(b.id, a.id), ReportStore.list(ctx).map { it.id })
        assertEquals("t", ReportStore.get(ctx, b.id)!!.text)
        ReportStore.delete(ctx, a.id)
        assertEquals(listOf(b.id), ReportStore.list(ctx).map { it.id })
        repeat(55) { ReportStore.save(ctx, "n$it", "t") }
        val all = ReportStore.list(ctx)
        assertEquals(50, all.size)
        assertEquals("n54", all.first().label)
        File(ctx.filesDir, "reports.json").writeText("{bozuk")
        assertTrue(ReportStore.list(ctx).isEmpty())
        clean()
    }

    @Test fun sarmaVeSayfalama() {
        assertEquals(listOf(""), wrapLines("", 10))
        assertEquals(listOf("aaaa bbbb", "cc"), wrapLines("aaaa bbbb cc", 9))
        assertEquals(listOf("abcd", "efgh", "ij"), wrapLines("abcdefghij", 4))
        assertEquals(listOf("x", "", "y"), wrapLines("x\n\ny", 10))
        assertTrue(wrapLines("söz ".repeat(100), 88).all { it.length <= 88 })
        assertEquals(listOf(emptyList<String>()), paginate(emptyList(), 5))
        assertEquals(2, paginate(List(6) { "l" }, 5).size)
        assertEquals(1, paginate(List(5) { "l" }, 5).size)
    }

    @Test fun pdfVeKomutlar() {
        clean()
        // writePdf burada denenmez: Robolectric'in PdfDocument'ı startPage'de "document is closed" atıyor; cihazda doğrulanır
        assertTrue(Shell.run(ctx, "reports").isNotEmpty())
        assertTrue(Shell.run(ctx, "report save x").joinToString { it.text }.contains("saved: x"))
        assertTrue(Shell.run(ctx, "reports").joinToString { it.text }.startsWith("1  x"))
        Shell.run(ctx, "reports rm 1")
        assertTrue(ReportStore.list(ctx).isEmpty())
        clean()
    }
}
