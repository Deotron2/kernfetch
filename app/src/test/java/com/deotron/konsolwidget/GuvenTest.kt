package com.deotron.konsolwidget

import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GuvenTest {
    private val today = LocalDate.of(2026, 6, 1)
    private fun f(id: String, s: Severity) = Finding(id, s, id, "", "")
    private fun cap(stat: Long, part: Long?) = audit(AuditInput(storage = StorageCheck(stat, part)), today).firstOrNull { it.id == "storage_cap" }

    @Test fun depolamaEsigi() {
        val p = 100_000L
        assertEquals(Severity.WARN, cap(p * 111 / 100, p)?.severity)
        assertEquals(Severity.OK, cap(p * 110 / 100, p)?.severity) // tam sınır: normal
        assertEquals(Severity.OK, cap(p, p)?.severity)
        assertEquals(Severity.OK, cap(p * 91 / 100, p)?.severity)
        assertNull(cap(p / 2, p)) // belirgin küçük: şifreleme/meta olabilir, bulgu yok
        assertNull(cap(p, null)) // bölüm okunamadı: bulgu uydurulmaz
        val why = audit(AuditInput(storage = StorageCheck(p, null)), today).first { it.id == "unchecked" }.why
        assertTrue("kernel storage size" in why)
        assertEquals("statTotal=${p * 2} partTotal=$p", cap(p * 2, p)?.raw)
    }

    @Test fun guvenKarari() {
        val ok = Severity.OK
        val table = listOf(
            emptyList<Finding>() to Trust.UNVERIFIED,
            listOf(f("attest_level", Severity.INFO)) to Trust.UNVERIFIED,
            listOf(f("attest_boot", Severity.INFO)) to Trust.UNVERIFIED,
            listOf(f("storage_cap", ok)) to Trust.CONSISTENT,
            listOf(f("attest_patch", ok), f("attest_boot", Severity.INFO)) to Trust.CONSISTENT,
            listOf(f("attest_boot", Severity.CRIT)) to Trust.CONTRADICTION,
            listOf(f("attest_patch", Severity.WARN), f("storage_cap", ok)) to Trust.CONTRADICTION,
            listOf(f("storage_cap", Severity.WARN)) to Trust.CONTRADICTION,
            // root/testkeys/boot/vendor çelişki sayılmaz ve CONSISTENT'i engellemez
            listOf(f("root", Severity.WARN), f("boot", Severity.WARN), f("testkeys", Severity.INFO), f("vendor", Severity.WARN)) to Trust.UNVERIFIED,
            listOf(f("root", Severity.WARN), f("boot", Severity.CRIT), f("storage_cap", ok)) to Trust.CONSISTENT,
            // ilgisiz kimlikler yok sayılır
            listOf(f("lock", Severity.CRIT), f("enc", Severity.CRIT)) to Trust.UNVERIFIED,
        )
        table.forEachIndexed { n, (list, want) -> assertEquals("satır $n", want, trustVerdict(list)) }
    }

    @Test fun onbellekYazOku() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertNull(TrustCache.get(ctx))
        TrustCache.save(ctx, listOf(f("storage_cap", Severity.WARN)), now = 1234L)
        val e = TrustCache.get(ctx)!!
        assertEquals(Trust.CONTRADICTION, e.trust)
        assertEquals(1234L, e.time)
        assertEquals("storage_cap", e.why)
    }
}
