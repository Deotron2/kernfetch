package com.deotron.konsolwidget

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// Güven rozeti: beyanlar ile donanım/kernel kanıtlarının tutarlılığı. Çapraz kontrol, kanıt değil.

/** Depolama kapasitesi çapraz kontrolü: statfs'in dediği ile kernelin bölüm boyutu (okunamazsa null). */
data class StorageCheck(val statTotal: Long, val partTotal: Long?) {
    companion object {
        fun read(): StorageCheck? = runCatching { StorageCheck(StatFs(Environment.getDataDirectory().path).totalBytes, partTotal()) }.getOrNull()

        private fun sectors(path: String) = Info.read(path)?.toLongOrNull()?.let { it * 512 }

        // by-name bağlantısı sysfs'te yok; bölüm adı uevent'teki PARTNAME'den bulunur
        private fun partNamed(name: String): Long? =
            sectors("/sys/class/block/$name/size") ?: File("/sys/class/block").listFiles()?.firstNotNullOfOrNull { d ->
                if (Info.read("${d.path}/uevent")?.lines()?.contains("PARTNAME=$name") == true) sectors("${d.path}/size") else null
            }

        private fun partTotal(): Long? = runCatching {
            partNamed("userdata") ?: File("/proc/mounts").readLines().map { it.split(' ') }
                .firstOrNull { it.getOrNull(1) == "/data" }?.get(0)?.substringAfterLast('/')?.let { partNamed(it) }
        }.getOrNull()
    }
}

/** Dosya sistemi ek yükü ve alt bölüm farkları normal; statfs bölümden bu orandan fazla büyükse beyan şişirilmiş olabilir. */
const val STORAGE_SLACK = 0.10

/** null = bulgu yok (statfs bölümden belirgin küçük: şifreleme/meta payı olabilir ya da bölüm okunamadı). */
fun storageCapSeverity(c: StorageCheck): Severity? {
    val part = c.partTotal?.takeIf { it > 0 } ?: return null
    return when {
        c.statTotal > part * (1 + STORAGE_SLACK) -> Severity.WARN
        c.statTotal >= part * (1 - STORAGE_SLACK) -> Severity.OK
        else -> null
    }
}

enum class Trust { CONSISTENT, UNVERIFIED, CONTRADICTION }

private val TRUST_IDS = setOf("attest_patch", "attest_boot", "attest_level", "vendor", "storage_cap", "testkeys", "boot", "root")
private val CONTRA_IDS = setOf("attest_boot", "attest_patch", "storage_cap")

/** Yalnızca kanıt bulgularına bakar; root/testkeys/boot WARN çelişki saymaz ama CONSISTENT'i de engellemez. */
fun trustVerdict(f: List<Finding>): Trust {
    val m = f.filter { it.id in TRUST_IDS }
    return when {
        m.any { it.id in CONTRA_IDS && it.severity >= Severity.WARN } -> Trust.CONTRADICTION
        m.any { it.id in CONTRA_IDS && it.severity == Severity.OK } -> Trust.CONSISTENT
        else -> Trust.UNVERIFIED
    }
}

fun Trust.mark() = when (this) { Trust.CONSISTENT -> "✓"; Trust.UNVERIFIED -> "?"; Trust.CONTRADICTION -> "✗" }
fun Trust.word() = when (this) { Trust.CONSISTENT -> "consistent"; Trust.UNVERIFIED -> "unverified"; Trust.CONTRADICTION -> "contradiction" }

/** Rozetin tek satır nedeni. */
fun trustWhy(f: List<Finding>, t: Trust = trustVerdict(f)) = when (t) {
    Trust.CONTRADICTION -> f.firstOrNull { it.id in CONTRA_IDS && it.severity >= Severity.WARN }?.title.orEmpty()
    Trust.CONSISTENT -> L("claims match the hardware and kernel checks", "beyanlar donanım ve kernel kontrolleriyle uyumlu")
    Trust.UNVERIFIED -> L("no hardware or kernel proof could be read", "donanım ya da kernel kanıtı okunamadı")
}

/** Son rozet; widget ağır denetim çalıştırmasın diye denetim her bittiğinde buraya yazılır. */
object TrustCache {
    data class Entry(val trust: Trust, val why: String, val time: Long)

    private const val DAY = 24 * 60 * 60 * 1000L
    private fun p(ctx: Context) = ctx.getSharedPreferences("guven", Context.MODE_PRIVATE)

    fun save(ctx: Context, f: List<Finding>, now: Long = System.currentTimeMillis()) {
        val t = trustVerdict(f)
        p(ctx).edit().putString("trust", t.name).putString("why", trustWhy(f, t)).putLong("time", now).apply()
    }

    fun get(ctx: Context): Entry? {
        val t = p(ctx).getString("trust", null)?.let { n -> Trust.values().firstOrNull { it.name == n } } ?: return null
        return Entry(t, p(ctx).getString("why", "") ?: "", p(ctx).getLong("time", 0))
    }

    /** Ucuz alt küme (Attest + depolama), günde en fazla bir kez; yalnızca arka plan işinden çağrılır. */
    fun refreshIfDue(ctx: Context, now: Long = System.currentTimeMillis()) {
        if (now - (get(ctx)?.time ?: 0) < DAY) return
        val ex = Executors.newSingleThreadExecutor()
        // Attest.read takılırsa iş bloklanmasın; zaman aşımında null = kanıt yok
        val attest = try { ex.submit<Attestation?> { Attest.read() }.get(4, TimeUnit.SECONDS) } catch (e: Exception) { null } finally { ex.shutdownNow() }
        val input = AuditInput(
            patch = Build.VERSION.SECURITY_PATCH,
            bootState = Info.prop("ro.boot.verifiedbootstate"),
            bootloaderLocked = Info.prop("ro.boot.flash.locked")?.let { it == "1" } ?: Info.prop("ro.boot.vbmeta.device_state")?.let { it == "locked" },
            attest = attest, storage = StorageCheck.read(),
        )
        save(ctx, audit(input, LocalDate.now()), now)
    }
}
