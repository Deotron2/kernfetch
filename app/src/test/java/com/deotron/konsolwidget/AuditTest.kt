package com.deotron.konsolwidget

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AuditTest {
    private val today = LocalDate.of(2026, 6, 1)
    private fun sev(i: AuditInput, id: String) = audit(i, today).firstOrNull { it.id == id }?.severity

    @Test fun raporGuvenlikBolumuBosDegil() {
        assertTrue(Info.securityLock(RuntimeEnvironment.getApplication()).rows.isNotEmpty())
        assertTrue(Info.system(RuntimeEnvironment.getApplication()).none { it.title == L("Security and lock", "Güvenlik ve kilit") })
    }

    @Test fun kilitYoksaKritik() {
        assertEquals(Severity.CRIT, sev(AuditInput(screenLock = false), "lock"))
        assertEquals(Severity.OK, sev(AuditInput(screenLock = true), "lock"))
        assertEquals(null, sev(AuditInput(), "lock")) // okunamadı: bulgu uydurulmaz
    }

    @Test fun zayifBiyometrik() {
        assertEquals(Severity.WARN, sev(AuditInput(face = true, bioWeak = true, bioStrong = false), "bio"))
        assertEquals(Severity.OK, sev(AuditInput(face = true, bioWeak = true, bioStrong = true), "bio"))
        assertEquals(null, sev(AuditInput(face = false, bioWeak = true, bioStrong = false), "bio")) // yüz yoksa konu yok
    }

    @Test fun yamaYasi() {
        fun at(days: Long) = sev(AuditInput(patch = today.minusDays(days).toString()), "patch")
        assertEquals(Severity.OK, at(90))
        assertEquals(Severity.WARN, at(100))
        assertEquals(Severity.WARN, at(180))
        assertEquals(Severity.CRIT, at(200))
    }

    @Test fun sdkSiniri() {
        val p = today.toString()
        assertEquals(Severity.INFO, sev(AuditInput(sdk = 29, patch = p), "android"))
        assertEquals(Severity.INFO, sev(AuditInput(sdk = 34, patch = p), "android"))
        assertEquals(Severity.WARN, sev(AuditInput(sdk = 34), "android")) // yama okunamadı
    }

    @Test fun gelistiriciVeUsb() {
        val i = AuditInput(devOptions = true, adb = true, adbWifi = true)
        assertEquals(listOf(Severity.INFO, Severity.INFO, Severity.INFO), listOf("dev", "adb", "adbwifi").map { sev(i, it) })
        assertEquals(Severity.OK, sev(AuditInput(adb = false), "adb"))
        assertEquals(null, sev(i, "adb_nolock")) // kilit durumu bilinmiyor: birleşim uydurulmaz
    }

    @Test fun birlesimler() {
        val k = AuditInput(screenLock = false, adb = true, adbWifi = true)
        assertEquals(Severity.CRIT, sev(k, "adb_nolock"))
        assertEquals(Severity.CRIT, sev(k, "adbwifi_nolock"))
        val w = AuditInput(screenLock = true, adbWifi = true, wifiWeak = true)
        assertEquals(Severity.WARN, sev(w, "adbwifi_wifi"))
        assertEquals("wifi", audit(w, today).first { it.id == "adbwifi_wifi" }.card)
        assertEquals(null, sev(w, "adb_nolock"))
        assertEquals(Severity.WARN, sev(AuditInput(screenLock = true, stayOn = true), "stayon"))
        assertEquals(null, sev(AuditInput(screenLock = false, stayOn = true), "stayon"))
        assertEquals(Severity.CRIT, sev(AuditInput(screenLock = false, bootloaderLocked = false), "boot_nolock"))
        assertEquals(null, sev(AuditInput(screenLock = true, bootloaderLocked = false), "boot_nolock"))
    }

    @Test fun testKeysRootDegil() {
        val f = audit(AuditInput(testKeys = true), today)
        assertEquals(Severity.INFO, f.first { it.id == "testkeys" }.severity)
        assertEquals(Severity.OK, f.first { it.id == "root" }.severity)
    }

    @Test fun vendorYamaFarki() {
        fun at(vendor: String?) = sev(AuditInput(patch = "2026-05-01", vendorPatch = vendor), "vendor")
        assertEquals(Severity.WARN, at("2025-10-01"))
        assertEquals(null, at("2025-12-01"))
        assertEquals(null, at(null)) // prop yok: sessiz, unread'e de girmez
    }

    @Test fun okunamayanlarUnreadeGirer() {
        val why = audit(AuditInput(), today).first { it.id == "unchecked" }.why
        listOf("wireless debugging", "kablosuz hata ayıklama", "notification access", "bildirim erişimi", "kilit ekranı bildirimleri", "lock screen notifications").let { l ->
            assertTrue(l.count { it in why } >= 3)
        }
        // kilit ekranında bildirim kapalıysa içerik ayarı sorun değil
        assertEquals(null, sev(AuditInput(lockNotifShow = false, lockNotifPrivate = true), "lockNotif"))
        assertEquals(Severity.INFO, sev(AuditInput(lockNotifShow = true, lockNotifPrivate = true), "lockNotif"))
    }

    @Test fun klavyeSmsVeErisilebilirlik() {
        val store = AppRef("a", "Store", Apps.Source.STORE)
        val side = AppRef("b", "Side", Apps.Source.SIDELOAD)
        val unknown = AppRef("c", "Unknown", null)
        assertEquals(Severity.INFO, sev(AuditInput(keyboards = listOf(Keyboard(store, true), Keyboard(unknown, false))), "ime"))
        assertEquals(Severity.WARN, sev(AuditInput(keyboards = listOf(Keyboard(side, true))), "ime"))
        assertEquals(Severity.WARN, sev(AuditInput(sms = side), "sms"))
        assertEquals(Severity.INFO, sev(AuditInput(sms = AppRef("d", "Sys", Apps.Source.SYSTEM)), "sms"))
        fun a(app: AppRef, read: Boolean = true, tap: Boolean = true, tool: Boolean = false) = A11yService(app, read, tap, tool)
        assertEquals(Severity.WARN, sev(AuditInput(a11y = listOf(a(side))), "a11y"))
        assertEquals(Severity.INFO, sev(AuditInput(a11y = listOf(a(side, tool = true))), "a11y"))
        assertEquals(Severity.INFO, sev(AuditInput(a11y = listOf(a(side, tap = false))), "a11y"))
        assertEquals(Severity.INFO, sev(AuditInput(a11y = listOf(a(store))), "a11y"))
        assertEquals(Severity.INFO, sev(AuditInput(a11y = listOf(a(unknown))), "a11y")) // kaynak bilinmiyorsa tahmin yok
        assertEquals(Severity.INFO, sev(AuditInput(a11y = listOf(a(AppRef("com.google.android.marvin.talkback", "TalkBack", Apps.Source.SIDELOAD)))), "a11y"))
    }

    @Test fun sertifikaVeDns() {
        assertEquals(Severity.INFO, sev(AuditInput(userCa = 1, proxy = false), "ca"))
        assertEquals(Severity.WARN, sev(AuditInput(userCa = 1, proxy = true), "ca"))
        assertEquals(null, sev(AuditInput(userCa = 0, proxy = true), "ca"))
        assertEquals(Severity.OK, sev(AuditInput(privateDns = true, privateDnsName = "dns.google"), "pdns"))
        assertEquals(Severity.INFO, sev(AuditInput(privateDns = false), "pdns"))
    }

    @Test fun uygulamaOzetiVeKartlar() {
        val f = audit(AuditInput(appStats = AppStats(2, 1, 0)), today).first { it.id == "appstats" }
        assertEquals(Tab.APPS, f.tab)
        assertEquals(null, sev(AuditInput(appStats = AppStats(0, 0, 0)), "appstats"))
        val found = audit(AuditInput(listeners = listOf("X")), today)
        assertEquals("otp", knowOrder(found).first().first.id)
        assertTrue(knowOrder(found).first().second)
        assertEquals(knowCards().size, knowOrder(found).size)
    }

    @Test fun erisilebilirlik() {
        val f = audit(AuditInput(a11y = listOf(A11yService(AppRef("t", "TalkBack", Apps.Source.SYSTEM), true, true, false), A11yService(AppRef("f", "Foo", Apps.Source.STORE), false, false, false))), today).first { it.id == "a11y" }
        assertEquals(Severity.INFO, f.severity)
        assertTrue("TalkBack" in f.title && "Foo" in f.title)
        assertEquals(Severity.OK, sev(AuditInput(a11y = emptyList()), "a11y"))
    }

    @Test fun bootloaderVeRoot() {
        assertEquals(Severity.WARN, sev(AuditInput(bootState = "orange"), "boot"))
        assertEquals(Severity.WARN, sev(AuditInput(bootloaderLocked = false), "boot"))
        assertEquals(Severity.CRIT, sev(AuditInput(bootState = "red"), "boot"))
        assertEquals(Severity.OK, sev(AuditInput(bootState = "green", bootloaderLocked = true), "boot"))
        assertEquals(Severity.WARN, sev(AuditInput(rootSigns = listOf("su binary")), "root"))
    }

    @Test fun bosGirisCokmezVeKontrolEdilemedi() {
        val f = audit(AuditInput(), today)
        assertEquals(listOf("unchecked", "root"), f.map { it.id }) // özet INFO + root OK
        assertTrue("SELinux" in f.first { it.id == "unchecked" }.why)
    }

    @Test fun siralama() {
        val f = audit(AuditInput(screenLock = false, adb = true, vpn = true), today)
        assertEquals(f.sortedByDescending { it.severity.ordinal }.map { it.id }, f.map { it.id })
        assertEquals(Severity.CRIT, f.first().severity)
        assertEquals(Severity.OK, f.last().severity)
        assertEquals("2 critical · 0 warnings · 1 ok · i 3 info", auditSummary(f))
    }

    @Test fun okumaCokmez() {
        val f = audit(AuditInput.read(RuntimeEnvironment.getApplication()), LocalDate.now())
        assertNotNull(f.firstOrNull { it.id == "unchecked" })
    }

    private fun at(level: String = "TEE", locked: Boolean? = true, state: String? = "Verified", os: Int? = 202605) = Attestation(level, locked, state, os, null, null)

    @Test fun attestYamaEsigi() {
        fun p(declared: String, os: Int) = sev(AuditInput(patch = declared, attest = at(os = os)), "attest_patch")
        assertEquals(Severity.OK, p("2026-05-05", 202605))
        assertEquals(Severity.OK, p("2026-06-05", 202605)) // 1 ay fark tolere edilir
        assertEquals(Severity.WARN, p("2026-07-01", 202605))
        assertEquals(Severity.OK, p("2026-05-05", 20260501)) // YYYYMMDD biçimi
        assertEquals(Severity.WARN, p("2026-07-05", 20260501))
        assertEquals(null, sev(AuditInput(patch = "2026-07-05"), "attest_patch")) // attest yok
    }

    @Test fun attestOnyuklemeCelişkisi() {
        fun b(a: Attestation, boot: String? = "green", locked: Boolean? = true) = sev(AuditInput(bootState = boot, bootloaderLocked = locked, attest = a), "attest_boot")
        assertEquals(Severity.CRIT, b(at(state = "Unverified")))
        assertEquals(Severity.CRIT, b(at(locked = false), boot = null))
        assertEquals(Severity.OK, b(at()))
        assertEquals(Severity.INFO, b(at(), boot = null, locked = null)) // beyan yok: yalnız bilgi
        assertEquals(Severity.INFO, b(at(state = "SelfSigned", locked = false), boot = "orange", locked = false)) // tutarlı
        assertEquals(null, sev(AuditInput(bootState = "green"), "attest_boot"))
    }

    @Test fun attestSeviyesi() {
        assertEquals(Severity.INFO, sev(AuditInput(attest = at(level = "Software")), "attest_level"))
        val w = audit(AuditInput(attest = at(level = "StrongBox")), today).first { it.id == "attest_level" }
        assertTrue("StrongBox" in w.title)
        assertTrue("rootPinned=false" in w.raw!!)
        assertEquals(null, sev(AuditInput(), "attest_level"))
    }

    // Elle kurulmuş KeyDescription: [704] rootOfTrust (tee), [706] osPatch (tee), yazılım listesi boş
    @Test fun derAyristirici() {
        fun tlv(tag: ByteArray, c: ByteArray) = tag + byteArrayOf(c.size.toByte()) + c
        fun seq(vararg c: ByteArray) = tlv(byteArrayOf(0x30), c.fold(ByteArray(0)) { a, x -> a + x })
        fun int(v: Int) = tlv(byteArrayOf(0x02), byteArrayOf((v shr 16).toByte(), (v shr 8).toByte(), v.toByte()).let { if (it[0] < 0) byteArrayOf(0) + it else it })
        fun enum(v: Int) = tlv(byteArrayOf(0x0A), byteArrayOf(v.toByte()))
        val oct = tlv(byteArrayOf(0x04), ByteArray(2))
        val rot = seq(oct, tlv(byteArrayOf(0x01), byteArrayOf(0xFF.toByte())), enum(1))
        val tee = seq(tlv(byteArrayOf(0xBF.toByte(), 0x85.toByte(), 0x40), rot), tlv(byteArrayOf(0xBF.toByte(), 0x85.toByte(), 0x42), int(202605)))
        val kd = seq(int(300), enum(1), int(300), enum(1), oct, oct, seq(), tee)
        val a = Attest.parse(kd)!!
        assertEquals("TEE", a.level)
        assertEquals(true, a.deviceLocked)
        assertEquals("SelfSigned", a.bootState)
        assertEquals(202605, a.osPatch)
        assertEquals(null, a.vendorPatch)
        assertEquals(false, a.rootPinned)
        assertEquals(null, Attest.parse(byteArrayOf(1, 2, 3))) // bozuk veri: null
    }
}
