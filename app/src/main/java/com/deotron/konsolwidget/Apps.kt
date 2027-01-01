package com.deotron.konsolwidget

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Uygulama envanteri: yalnızca okur. QUERY_ALL_PACKAGES yok; manifest `<queries>` yalnızca ana ekranda
 * simgesi olan uygulamaları görür, diğerleri izinsiz listelenemez.
 */
object Apps {
    enum class Source { STORE, SYSTEM, SIDELOAD, OTHER }

    /** Riskli işaretler. runtime: yalnızca VERİLMİŞSE sayılır; değilse manifestte istenmesi/tanımlı olması yeter. */
    enum class Flag(val weight: Int, val runtime: Boolean, val en: String, val tr: String, vararg val names: String) {
        SMS(1, true, "SMS", "SMS", "READ_SMS", "RECEIVE_SMS", "SEND_SMS"),
        CALL_LOG(1, true, "call log", "çağrı kaydı", "READ_CALL_LOG"),
        CONTACTS(1, true, "contacts", "kişiler", "READ_CONTACTS"),
        LOCATION(1, true, "location", "konum", "ACCESS_FINE_LOCATION"),
        BG_LOCATION(2, true, "background location", "arka planda konum", "ACCESS_BACKGROUND_LOCATION"),
        MIC(1, true, "microphone", "mikrofon", "RECORD_AUDIO"),
        CAMERA(1, true, "camera", "kamera", "CAMERA"),
        OVERLAY(1, false, "draw over other apps", "diğer uygulamaların üstüne çizme", "SYSTEM_ALERT_WINDOW"),
        INSTALL(1, false, "install other apps", "başka uygulama yükleme", "REQUEST_INSTALL_PACKAGES"),
        ALL_FILES(2, false, "all files access", "tüm dosyalara erişim", "MANAGE_EXTERNAL_STORAGE"),
        A11Y(2, false, "accessibility service", "erişilebilirlik servisi", "BIND_ACCESSIBILITY_SERVICE"),
        ADMIN(2, false, "device admin", "cihaz yöneticisi", "BIND_DEVICE_ADMIN"),
        LISTENER(1, false, "notification access", "bildirim erişimi", "BIND_NOTIFICATION_LISTENER_SERVICE");

        val label get() = L(en, tr)
    }

    enum class Filter { ALL, USER, SIDELOAD, HIGH }
    enum class Sort { NAME, SIZE, RISK, UPDATED }

    /** flags: verilmiş/tanımlı riskli işaretler; asked: istenip verilmemiş çalışma zamanı izinleri. size null = bilinmiyor. */
    data class App(
        val name: String, val pkg: String, val version: String, val code: Long, val target: Int, val installed: Long, val updated: Long,
        val system: Boolean, val debuggable: Boolean, val source: Source, val flags: List<Flag>, val asked: List<Flag>, val size: Long?,
    ) {
        val score get() = riskScore(flags)
        val severity get() = riskSeverity(score)
    }

    private val STORES = setOf(
        "com.android.vending", "com.sec.android.app.samsungapps", "com.xiaomi.mipicks", "com.huawei.appmarket", "com.amazon.venezia",
        "com.oppo.market", "com.heytap.market", "com.vivo.appstore", "org.fdroid.fdroid", "com.aurora.store",
    )
    private val PKG_INSTALLERS = setOf(
        "com.google.android.packageinstaller", "com.android.packageinstaller", "com.android.shell", "com.miui.packageinstaller",
    )

    fun source(installer: String?, system: Boolean) = when {
        system -> Source.SYSTEM
        installer in STORES -> Source.STORE
        installer == null || installer in PKG_INSTALLERS -> Source.SIDELOAD
        else -> Source.OTHER
    }

    fun Source.label() = when (this) {
        Source.STORE -> L("store", "mağaza")
        Source.SYSTEM -> L("system", "sistem")
        Source.SIDELOAD -> L("outside a store", "mağaza dışı")
        Source.OTHER -> L("other source", "başka kaynak")
    }

    /** Dürüst açıklama: mağaza dışı olmak zararlı olmak demek değildir. */
    fun Source.note() = if (this == Source.SIDELOAD) L("Installed outside a store (does not mean it is harmful).", "Mağaza dışında yüklenmiş (zararlı olduğu anlamına gelmez).") else ""

    /** AppOps izinleri: manifestte istenmesi verilmiş demek değildir, gerçek durum AppOps'tan okunur. */
    val OPS = mapOf(Flag.OVERLAY to "android:system_alert_window", Flag.INSTALL to "android:request_install_packages", Flag.ALL_FILES to "android:manage_external_storage")

    /** AppOps kipi -> verilmiş mi; null = okunamadı. MODE_DEFAULT'ta karar izin durumuna bağlı. */
    fun opGranted(mode: Int?, permGranted: Boolean): Boolean? = when (mode) {
        null -> null
        AppOpsManager.MODE_ALLOWED -> true
        AppOpsManager.MODE_DEFAULT -> permGranted
        else -> false
    }

    /** requested: izin adı (android.permission.X) -> verilmiş mi. declared: servis/alıcı izinleri (BIND_*). ops: AppOps izinlerinin durumu (null = okunamadı). */
    fun flags(requested: Map<String, Boolean>, declared: Set<String>, ops: Map<Flag, Boolean?>) = Flag.entries.filter { f ->
        f.names.any { n ->
            val full = "android.permission.$n"
            when {
                f in OPS -> full in requested && ops[f] == true
                f.runtime -> requested[full] == true
                else -> full in requested || full in declared
            }
        }
    }

    /** İstenmiş ama verilmemiş (ya da AppOps durumu okunamamış) izinler; örtük istek, risk sayılmaz. */
    fun asked(requested: Map<String, Boolean>, ops: Map<Flag, Boolean?>) = Flag.entries.filter { f ->
        val any = f.names.any { "android.permission.$it" in requested }
        if (f in OPS) any && ops[f] != true
        else f.runtime && any && f.names.none { requested["android.permission.$it"] == true }
    }

    /** Kurulum kaynağı; paket görünmüyorsa null (tahmin edilmez). */
    fun sourceOf(pm: PackageManager, ai: ApplicationInfo): Source? {
        if (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) return Source.SYSTEM
        return runCatching {
            source(if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(ai.packageName).installingPackageName else pm.getInstallerPackageName(ai.packageName), false)
        }.getOrNull()
    }

    /** Her işaret kendi ağırlığı kadar: 1; arka planda konum, erişilebilirlik, cihaz yöneticisi, tüm dosyalar: 2. */
    fun riskScore(f: List<Flag>) = f.sumOf { it.weight }

    // Eşikler: 0 tamam (✓), 1-2 düşük (i), 3-4 orta (!), 5+ yüksek (✕). "Yüksek" suçlama değil, "dikkatle bak" demektir.
    fun riskSeverity(score: Int) = when { score >= 5 -> Severity.CRIT; score >= 3 -> Severity.WARN; score >= 1 -> Severity.INFO; else -> Severity.OK }

    fun riskWord(s: Severity) = when (s) {
        Severity.CRIT -> L("high (look closely)", "yüksek (dikkatle bak)")
        Severity.WARN -> L("medium", "orta")
        else -> L("low", "düşük")
    }

    /** Eski hedef SDK bilgi, hata ayıklanabilir uyarı. */
    fun notes(a: App): List<Pair<Severity, String>> = buildList {
        if (a.debuggable) add(Severity.WARN to L("debuggable build (meant for developers)", "hata ayıklanabilir sürüm (geliştiriciler içindir)"))
        if (a.target < 30) add(Severity.INFO to L("written for an old Android version (maybe unmaintained; not a firewall)", "eski sürüm için yazılmış (bakımsız olabilir; güvenlik duvarı değil)"))
    }

    fun filter(l: List<App>, f: Filter) = when (f) {
        Filter.ALL -> l
        Filter.USER -> l.filter { !it.system }
        Filter.SIDELOAD -> l.filter { !it.system && it.source == Source.SIDELOAD }
        Filter.HIGH -> l.filter { !it.system && it.severity == Severity.CRIT }
    }

    fun sort(l: List<App>, s: Sort) = when (s) {
        Sort.NAME -> l.sortedBy { it.name.lowercase() }
        Sort.SIZE -> l.sortedWith(compareByDescending<App> { it.size ?: -1L }.thenBy { it.name.lowercase() })
        Sort.RISK -> l.sortedWith(compareByDescending<App> { it.score }.thenBy { it.name.lowercase() })
        Sort.UPDATED -> l.sortedByDescending { it.updated }
    }

    /** Özet sayıları: toplam, mağaza dışı (sistem hariç), yüksek riskli (sistem hariç). */
    fun counts(l: List<App>) = Triple(l.size, filter(l, Filter.SIDELOAD).size, filter(l, Filter.HIGH).size)

    fun summary(l: List<App>): String = counts(l).let { (n, s, h) ->
        L("$n apps with a launcher icon · $s outside a store · $h high-risk", "$n uygulama ana ekranda simgeli · $s mağaza dışı · $h yüksek riskli")
    }

    fun date(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    private const val TTL_MS = 5 * 60_000L
    @Volatile private var cache: Triple<Long, Boolean, List<App>>? = null

    /** Denetim satırı için: yalnızca önbellek tazeyse sayı, yoksa null (Audit'e tarama sokulmaz). */
    fun cachedList(): List<App>? = cache?.takeIf { System.currentTimeMillis() - it.first < TTL_MS }?.third
    fun cachedSideloadCount(): Int? = cachedList()?.let { filter(it, Filter.SIDELOAD).size }

    /** Arka thread'de çağrılır; iptalde döngü durur. Okunamayan paket atlanır, hiçbir hata çökertmez. */
    @Suppress("DEPRECATION")
    suspend fun scan(ctx: Context, onProgress: (Int, Int) -> Unit = { _, _ -> }): List<App> {
        val access = runCatching { hasUsageAccess(ctx) }.getOrDefault(false)
        cache?.let { (at, a, l) -> if (a == access && System.currentTimeMillis() - at < TTL_MS) return l }
        val pm = ctx.packageManager
        val appOps = ctx.getSystemService(AppOpsManager::class.java)
        val pkgs = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.distinct()
        // Boyut için StorageMap'in önbelleği/ortak yükleyicisi; erişim yoksa hiç sorulmaz
        val sizes = if (access) runCatching { StorageMap.load(ctx, true, onProgress).items.filter { it.pkg != null }.associate { it.pkg!! to it.bytes } }.getOrDefault(emptyMap()) else emptyMap()
        val out = ArrayList<App>()
        pkgs.forEach { pkg ->
            currentCoroutineContext().ensureActive()
            runCatching {
                val pi = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
                val ai = pi.applicationInfo!!
                val req = pi.requestedPermissions.orEmpty().mapIndexed { i, n ->
                    n to ((pi.requestedPermissionsFlags?.getOrNull(i) ?: 0) and android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED != 0)
                }.toMap()
                val ops = OPS.mapValues { (f, op) ->
                    val perm = "android.permission.${f.names[0]}"
                    opGranted(runCatching { if (Build.VERSION.SDK_INT >= 29) appOps.unsafeCheckOpNoThrow(op, ai.uid, pkg) else appOps.checkOpNoThrow(op, ai.uid, pkg) }.getOrNull(), req[perm] == true)
                }
                // Ayrı çağrı: büyük manifestte Binder sınırı aşılırsa yalnızca BIND_* bilgisi kaybolur
                val declared = runCatching {
                    val d = pm.getPackageInfo(pkg, PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS)
                    (d.services.orEmpty().mapNotNull { it.permission } + d.receivers.orEmpty().mapNotNull { it.permission }).toSet()
                }.getOrDefault(emptySet())
                val system = ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                val installer = if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName else pm.getInstallerPackageName(pkg)
                out += App(
                    pm.getApplicationLabel(ai).toString(), pkg, pi.versionName ?: "?", pi.longVersionCode, ai.targetSdkVersion, pi.firstInstallTime, pi.lastUpdateTime,
                    system, ai.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0, source(installer, system), flags(req, declared, ops), asked(req, ops), sizes[pkg],
                )
            }
            onProgress(out.size, pkgs.size)
        }
        return out.also { cache = Triple(System.currentTimeMillis(), access, it) }
    }

    /** Terminal: `apps` özet + riskli ilk 10; `apps sideload` mağaza dışı; `apps <ad parçası>` ayrıntı. Renk + etiket birlikte. */
    fun lines(l: List<App>, arg: String): List<Pair<String, Severity?>> {
        fun row(a: App) = "${a.severity.mark()} ${a.name} [${a.source.label()}] ${riskWord(a.severity).substringBefore(' ')}" to a.severity
        return when {
            arg.isEmpty() -> listOf<Pair<String, Severity?>>(summary(l) to null) + sort(filter(l, Filter.USER), Sort.RISK).filter { it.score > 0 }.take(10).map(::row)
            arg == "sideload" -> filter(l, Filter.SIDELOAD).sortedBy { it.name.lowercase() }.map(::row).ifEmpty { listOf(L("none", "yok") to null) }
            else -> l.filter { arg.lowercase() in it.name.lowercase() || arg.lowercase() in it.pkg.lowercase() }.take(3).flatMap { a ->
                listOf<Pair<String, Severity?>>(row(a), "  ${a.pkg}" to null, "  v${a.version} (${a.code}), target SDK ${a.target}" to null,
                    "  ${L("installed", "kuruldu")} ${date(a.installed)}, ${L("updated", "güncellendi")} ${date(a.updated)}" to null,
                    "  ${L("size", "boyut")}: ${a.size?.let { StorageMap.sizeText(it) } ?: "n/a"}" to null) +
                    (if (a.flags.isEmpty()) emptyList() else listOf("  ${L("granted", "verilmiş")}: ${a.flags.joinToString(", ") { it.label }}" to a.severity)) +
                    (if (a.asked.isEmpty()) emptyList() else listOf("  ${L("requested only", "yalnızca istenmiş")}: ${a.asked.joinToString(", ") { it.label }}" to null)) +
                    (if (a.source == Source.SIDELOAD) listOf("  ${a.source.note()}" to null) else emptyList()) +
                    notes(a).map { "  [${it.first.word()}] ${it.second}" to it.first }
            }.ifEmpty { listOf(L("no such app (only apps with a launcher icon are listed)", "böyle uygulama yok (yalnızca ana ekranda simgesi olanlar listelenir)") to null) }
        }
    }
}
