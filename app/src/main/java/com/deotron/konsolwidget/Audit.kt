package com.deotron.konsolwidget

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.graphics.Color
import java.security.KeyStore
import java.time.LocalDate

// Güvenlik denetimi: yalnızca okur, uyarır, açıklar. Hiçbir ayarı değiştirmez.

enum class Severity { OK, INFO, WARN, CRIT } // sıra önemli: büyük = ağır

// Rapor (Info.securityLock) ve denetim aynı eşikleri buradan alır; çelişen renk kalmasın
fun patchSeverity(days: Long) = if (days > 180) Severity.CRIT else if (days > 90) Severity.WARN else Severity.OK
fun lockSeverity(secure: Boolean) = if (secure) Severity.OK else Severity.CRIT
fun bootloaderSeverity(locked: Boolean) = if (locked) Severity.OK else Severity.WARN
fun bootSeverity(state: String?) = when (state) { "green" -> Severity.OK; "yellow", "orange" -> Severity.WARN; "red" -> Severity.CRIT; else -> null }
fun rootSeverity(signs: List<String>) = if (signs.isEmpty()) Severity.OK else Severity.WARN
val debugSeverity = Severity.INFO // geliştirici seçenekleri ve USB hata ayıklama tek başına normal
fun Severity.level() = when (this) { Severity.CRIT -> Level.CRIT; Severity.WARN -> Level.WARN; Severity.INFO -> Level.NONE; Severity.OK -> Level.OK }

/**
 * settings: açılacak Settings eylemi (yoksa null). card: ilgili "Bilmeye değer" kartı. raw: ham sistem değeri.
 * tab: dokununca açılacak sekme.
 */
data class Finding(
    val id: String, val severity: Severity, val title: String, val why: String, val fix: String, val settings: String? = null,
    val card: String? = null, val raw: String? = null, val tab: Tab? = null,
)

/** Uygulama + kurulum kaynağı (src null = paket görünmüyor, bilinmiyor). */
data class AppRef(val pkg: String, val label: String, val src: Apps.Source?)
data class A11yService(val app: AppRef, val canRead: Boolean, val canTap: Boolean, val tool: Boolean)
data class Keyboard(val app: AppRef, val default: Boolean)
data class AppStats(val bgLocation: Int, val oldSdk: Int, val debuggable: Int)

fun outsideStore(s: Apps.Source?) = s == Apps.Source.SIDELOAD || s == Apps.Source.OTHER
private val TALKBACK = setOf("com.google.android.marvin.talkback", "com.android.talkback")

/** Ekranı okuyup dokunabilen, erişilebilirlik aracı olmayan, mağaza dışı servis (sezgisel). */
fun a11yRisky(s: A11yService) = s.canRead && s.canTap && !s.tool && outsideStore(s.app.src) && s.app.pkg !in TALKBACK

/** Ham sistem verisi. null = okunamadı (tahmin edilmez, "kontrol edilemedi" sayılır). */
data class AuditInput(
    val sdk: Int? = null,
    val patch: String? = null,
    val vendorPatch: String? = null, // yoksa sessiz geçilir
    val screenLock: Boolean? = null,
    val face: Boolean = false, // yüz tanıma donanımı/özelliği
    val bioWeak: Boolean? = null, // BIOMETRIC_WEAK ile doğrulama mümkün (kayıtlı)
    val bioStrong: Boolean? = null,
    val bootState: String? = null,
    val bootloaderLocked: Boolean? = null,
    val rootSigns: List<String> = emptyList(), // yalnızca su ikilileri/Superuser.apk
    val testKeys: Boolean = false,
    val devOptions: Boolean? = null,
    val adb: Boolean? = null,
    val adbWifi: Boolean? = null,
    val stayOn: Boolean? = null, // şarjdayken ekran kapanmasın
    val a11y: List<A11yService>? = null,
    val listeners: List<String>? = null,
    val admins: List<String>? = null,
    val encrypted: Boolean? = null,
    val selinuxEnforcing: Boolean? = null,
    val screenOffMs: Long? = null,
    val lockNotifShow: Boolean? = null,
    val lockNotifPrivate: Boolean? = null,
    val wifiWeak: Boolean? = null, // bağlı Wi-Fi açık ya da WEP
    val vpn: Boolean? = null,
    val userCa: Int? = null,
    val proxy: Boolean? = null,
    val privateDns: Boolean? = null,
    val privateDnsName: String? = null,
    val keyboards: List<Keyboard>? = null,
    val sms: AppRef? = null,
    val sideloaded: Int? = null, // yalnızca Apps önbelleği tazeyse; Audit tarama başlatmaz
    val appStats: AppStats? = null, // aynı şekilde yalnızca önbellekten
    val attest: Attestation? = null, // donanım kanıtı; null = alınamadı
    val storage: StorageCheck? = null, // kapasite çapraz kontrolü; null = okunamadı
) {
    companion object {
        fun read(ctx: Context): AuditInput {
            val cr = ctx.contentResolver
            fun g(name: String) = runCatching { Settings.Global.getInt(cr, name) }.getOrNull()
            fun sec(name: String) = runCatching { Settings.Secure.getInt(cr, name) }.getOrNull()
            val pm = ctx.packageManager
            fun label(pkg: String) = runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrDefault(pkg) // paket görünürlüğü kısıtlıysa paket adı
            fun ref(ai: ApplicationInfo) = AppRef(ai.packageName, ai.loadLabel(pm).toString(), Apps.sourceOf(pm, ai))
            fun refOf(pkg: String) = runCatching { ref(pm.getApplicationInfo(pkg, 0)) }.getOrDefault(AppRef(pkg, pkg, null))
            fun names(key: String) = runCatching {
                Settings.Secure.getString(cr, key).orEmpty().split(':').filter { it.isNotBlank() }.map { label(it.substringBefore('/')) }
            }.getOrNull()
            val bm = if (Build.VERSION.SDK_INT >= 30) ctx.getSystemService(BiometricManager::class.java) else null
            fun bio(a: Int) = runCatching { bm!!.canAuthenticate(a) == BiometricManager.BIOMETRIC_SUCCESS }.getOrNull()
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            val caps = runCatching { cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } }.getOrNull()
            val link = runCatching { cm.activeNetwork?.let { cm.getLinkProperties(it) } }.getOrNull()
            val dpm = ctx.getSystemService(DevicePolicyManager::class.java)
            val enc = runCatching { dpm.storageEncryptionStatus }.getOrNull()
            val boot = Info.prop("ro.boot.verifiedbootstate")
            val apps = Apps.cachedList()?.filter { !it.system }
            return AuditInput(
                sdk = Build.VERSION.SDK_INT,
                patch = Build.VERSION.SECURITY_PATCH,
                vendorPatch = Info.prop("ro.vendor.build.security_patch"),
                screenLock = runCatching { ctx.getSystemService(KeyguardManager::class.java).isDeviceSecure }.getOrNull(),
                face = runCatching { pm.hasSystemFeature(PackageManager.FEATURE_FACE) }.getOrDefault(false),
                bioWeak = bio(BiometricManager.Authenticators.BIOMETRIC_WEAK),
                bioStrong = bio(BiometricManager.Authenticators.BIOMETRIC_STRONG),
                bootState = boot,
                bootloaderLocked = Info.prop("ro.boot.flash.locked")?.let { it == "1" } ?: Info.prop("ro.boot.vbmeta.device_state")?.let { it == "locked" },
                rootSigns = Info.rootSigns(),
                testKeys = Info.testKeys(),
                devOptions = g(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)?.let { it == 1 },
                adb = g(Settings.Global.ADB_ENABLED)?.let { it == 1 },
                adbWifi = g("adb_wifi_enabled")?.let { it == 1 },
                stayOn = g(Settings.Global.STAY_ON_WHILE_PLUGGED_IN)?.let { it != 0 },
                a11y = runCatching {
                    ctx.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).map {
                        A11yService(
                            ref(it.resolveInfo.serviceInfo.applicationInfo),
                            it.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT != 0,
                            it.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES != 0,
                            Build.VERSION.SDK_INT >= 31 && it.isAccessibilityTool,
                        )
                    }
                }.getOrNull(),
                listeners = names("enabled_notification_listeners"),
                admins = runCatching { dpm.activeAdmins?.map { label(it.packageName) }.orEmpty() }.getOrNull(),
                encrypted = when (enc) {
                    null, DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED -> null
                    DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE -> false
                    else -> true
                },
                selinuxEnforcing = Info.read("/sys/fs/selinux/enforce")?.let { it == "1" },
                screenOffMs = runCatching { Settings.System.getLong(cr, Settings.System.SCREEN_OFF_TIMEOUT) }.getOrNull(),
                lockNotifShow = sec("lock_screen_show_notifications")?.let { it == 1 },
                lockNotifPrivate = sec("lock_screen_allow_private_notifications")?.let { it == 1 },
                wifiWeak = wifiWeak(ctx, caps),
                vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                userCa = runCatching { KeyStore.getInstance("AndroidCAStore").apply { load(null) }.aliases().toList().count { it.startsWith("user:") } }.getOrNull(),
                proxy = runCatching { cm.defaultProxy != null || link?.httpProxy != null }.getOrNull(),
                privateDns = if (Build.VERSION.SDK_INT >= 28) link?.isPrivateDnsActive else null,
                privateDnsName = if (Build.VERSION.SDK_INT >= 28) link?.privateDnsServerName else null,
                keyboards = runCatching {
                    val def = Settings.Secure.getString(cr, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')
                    ctx.getSystemService(InputMethodManager::class.java).enabledInputMethodList.map {
                        Keyboard(ref(it.serviceInfo.applicationInfo), it.packageName == def)
                    }
                }.getOrNull(),
                sms = runCatching { Telephony.Sms.getDefaultSmsPackage(ctx)?.let { refOf(it) } }.getOrNull(),
                sideloaded = Apps.cachedSideloadCount(),
                attest = Attest.read(), // AuditInput.read zaten arka plandan çağrılır
                storage = StorageCheck.read(),
                appStats = apps?.let { l -> AppStats(l.count { Apps.Flag.BG_LOCATION in it.flags }, l.count { it.target < 23 }, l.count { it.debuggable }) },
            )
        }

        // Konum izni isteyen alanlara (SSID) dokunulmaz; yalnızca güvenlik türü
        @Suppress("DEPRECATION")
        private fun wifiWeak(ctx: Context, caps: NetworkCapabilities?): Boolean? {
            if (Build.VERSION.SDK_INT < 31 || caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return null
            return runCatching {
                val t = ctx.applicationContext.getSystemService(WifiManager::class.java).connectionInfo.currentSecurityType
                if (t < 0) null else t == android.net.wifi.WifiInfo.SECURITY_TYPE_OPEN || t == android.net.wifi.WifiInfo.SECURITY_TYPE_WEP
            }.getOrNull()
        }
    }
}

/** Saf kurallar (Android çağrısı yok). Sıra: CRIT, WARN, INFO, OK; aynı önemde kural sırası korunur. */
fun audit(i: AuditInput, today: LocalDate): List<Finding> {
    val out = mutableListOf<Finding>()
    val unread = mutableListOf<String>()
    fun add(id: String, sev: Severity, title: String, why: String, fix: String, settings: String? = null, raw: String? = null, card: String? = null, tab: Tab? = null) {
        out += Finding(id, sev, title, why, fix, settings, card, raw, tab)
    }
    fun srcText(a: AppRef) = a.src?.let { s -> Apps.run { s.label() } } ?: L("unknown", "bilinmiyor")
    val sec = Settings.ACTION_SECURITY_SETTINGS
    val dev = Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
    val noLock = i.screenLock == false

    when (i.screenLock) {
        false -> add("lock", lockSeverity(false), L("No screen lock", "Ekran kilidi yok"),
            L("Anyone holding the phone can open it and read everything.", "Telefonu eline alan herkes açıp her şeyi okuyabilir."),
            L("Set a PIN, pattern or password.", "PIN, desen ya da parola belirle."), sec)
        true -> add("lock", Severity.OK, L("Screen lock is set", "Ekran kilidi var"), "", "")
        null -> unread += L("screen lock", "ekran kilidi")
    }

    if (i.face && i.bioStrong == true) add("bio", Severity.OK, L("Biometrics: strong class", "Biyometrik: güçlü sınıf"), "", "")
    else if (i.face && i.bioWeak == true && i.bioStrong == false) add("bio", Severity.WARN, L("Weak-class biometric (face unlock)", "Zayıf sınıf biyometrik (yüz tanıma)"),
        L("Face unlock compares the front camera image with a saved template. Most phones use a 2D system, which is not rated strong: a photo or mask may fool it.",
            "Yüz tanıma ön kamera görüntüsünü kayıtlı şablonla karşılaştırır. Çoğu telefonda 2B sistemdir ve güçlü sınıf sayılmaz; fotoğraf ya da maske kandırabilir."),
        L("For banking and payments prefer fingerprint or PIN.", "Bankacılık ve ödeme için parmak izi ya da PIN tercih et."),
        if (Build.VERSION.SDK_INT >= 30) Settings.ACTION_BIOMETRIC_ENROLL else sec, card = "face")

    // Yama okunamazsa Android sürümü tek başına kanıt olmaz ama uyarı verir
    val days = i.patch?.let { Info.patchAgeDays(it, today) }
    if (days != null) {
        val sev = patchSeverity(days)
        add("patch", sev, L("Security patch is $days days old", "Güvenlik yaması $days günlük"),
            if (sev == Severity.OK) "" else L("Known vulnerabilities fixed in newer patches may still be open on this phone.", "Yeni yamalarda kapanan bilinen açıklar bu telefonda açık olabilir."),
            if (sev == Severity.OK) "" else L("Check for system updates.", "Sistem güncellemesini kontrol et."), Settings.ACTION_DEVICE_INFO_SETTINGS, raw = "security_patch=${i.patch}")
    } else unread.add(L("patch age", "yama yaşı"))

    i.sdk?.let { sdk ->
        val sev = if (days == null) Severity.WARN else Severity.INFO
        add("android", sev, L("Android version (API $sdk)", "Android sürümü (API $sdk)"),
            if (sev == Severity.INFO) "" else L("The patch date could not be read, so it is unknown whether this version still gets updates.", "Yama tarihi okunamadı; bu sürümün güncelleme alıp almadığı bilinmiyor."),
            if (sev == Severity.INFO) "" else L("Check for system updates.", "Sistem güncellemesini kontrol et."), Settings.ACTION_DEVICE_INFO_SETTINGS)
    }

    // Satıcı bileşenleri platform yamasından çok geride kalabilir (prop yoksa sessiz)
    runCatching { Info.patchAgeDays(i.vendorPatch!!, LocalDate.parse(i.patch!!)) }.getOrNull()?.takeIf { it > 180 }?.let { gap ->
        add("vendor", Severity.WARN, L("Vendor patch is $gap days older than the platform patch", "Satıcı yaması platform yamasından $gap gün eski"),
            L("The ROM may keep the platform patch current, but the maker's own and modem components can stay old.", "ROM platform yamasını güncel tutmuş olabilir ama üretici/temel bant bileşenleri eski kalabilir."),
            L("Check whether the ROM maintainer ships vendor updates.", "ROM sürücüsünün satıcı güncellemesi verip vermediğine bak."), Settings.ACTION_DEVICE_INFO_SETTINGS, raw = "ro.vendor.build.security_patch=${i.vendorPatch}")
    }

    val boot = i.bootState
    val bootRaw = boot?.let { "ro.boot.verifiedbootstate=$it" }
    val unlocked = i.bootloaderLocked == false || boot == "orange"
    if (boot == null && i.bootloaderLocked == null) unread += L("bootloader / verified boot", "bootloader / doğrulanmış önyükleme")
    else if (boot == "red") add("boot", Severity.CRIT, L("Boot verification failed (red)", "Önyükleme doğrulaması başarısız (red)"),
        L("The system image does not match what was signed; its integrity is not guaranteed.", "Sistem imajı imzalananla uyuşmuyor, bütünlüğü garanti değil."),
        L("Reinstall an original or properly signed system.", "Orijinal ya da doğru imzalı sistemi yeniden kur."), Settings.ACTION_DEVICE_INFO_SETTINGS, raw = bootRaw)
    else if (unlocked) add("boot", bootloaderSeverity(false),
        L("Bootloader unlocked" + (boot?.let { " ($it)" } ?: ""), "Bootloader kilitsiz" + (boot?.let { " ($it)" } ?: "")),
        L("Fine if you unlocked it on purpose. Someone with physical access could install a modified system, and banking apps may fail Play Integrity.",
            "Bilerek açtıysan normal. Fiziksel erişimi olan değiştirilmiş sistem yükleyebilir; banka uygulamaları Play Integrity'den geçemeyebilir."),
        L("Lock the bootloader again with an original system if you do not need it open.", "Açık kalması gerekmiyorsa orijinal sistemle yeniden kilitle."), Settings.ACTION_DEVICE_INFO_SETTINGS, raw = bootRaw)
    else if (boot == "yellow") add("boot", Severity.WARN, L("Boot verified with a custom key (yellow)", "Önyükleme özel anahtarla doğrulandı (yellow)"),
        L("The system is not signed by the maker's key.", "Sistem üreticinin anahtarıyla imzalı değil."), L("Fine if you installed it on purpose.", "Bilerek kurduysan sorun yok."), raw = bootRaw)
    else add("boot", Severity.OK, L("Bootloader locked, boot verified", "Bootloader kilitli, önyükleme doğrulandı"), "", "", raw = bootRaw)
    if (unlocked && noLock) add("boot_nolock", Severity.CRIT, L("Unlocked bootloader and no screen lock", "Kilitsiz bootloader ve ekran kilidi yok"),
        L("Without a lock, anyone holding the phone can also replace the system.", "Kilit yokken telefonu alan, sistemi de değiştirebilir."),
        L("Set a screen lock first.", "Önce ekran kilidi belirle."), sec, raw = bootRaw)

    // Telefonun beyanı ile donanımın kanıtı; attest yoksa bulgu uydurulmaz
    val at = i.attest
    if (at == null) unread += L("hardware attestation", "donanım kanıtı (attestation)")
    else {
        val rawAt = at.raw()
        fun months(v: Int) = (if (v >= 1_000_000) v / 100 else v).let { it / 100 * 12 + it % 100 }
        val declared = runCatching { LocalDate.parse(i.patch!!).let { it.year * 12 + it.monthValue } }.getOrNull()
        val proven = at.osPatch?.let { months(it) }
        if (declared != null && proven != null) {
            if (declared - proven > 1) add("attest_patch", Severity.WARN, L("Patch date is newer than the hardware proves", "Yama tarihi donanımın kanıtladığından yeni"),
                L("The system says ${i.patch}, but the hardware-backed key reports OS patch ${at.osPatch}. The declared date may be edited.", "Sistem ${i.patch} diyor ama donanım destekli anahtar işletim sistemi yamasını ${at.osPatch} bildiriyor. Beyan edilen tarih değiştirilmiş olabilir."),
                L("Check for system updates and compare with the maker's patch list.", "Sistem güncellemesine bak, üreticinin yama listesiyle karşılaştır."), Settings.ACTION_DEVICE_INFO_SETTINGS, raw = rawAt, tab = Tab.SECURITY)
            else add("attest_patch", Severity.OK, L("Patch date matches the hardware proof", "Yama tarihi donanım kanıtıyla uyumlu"), "", "", raw = rawAt, tab = Tab.SECURITY)
        }
        val attGood = at.bootState == "Verified" && at.deviceLocked == true
        val claimsGood = i.bootState == "green" || i.bootloaderLocked == true
        val claimsKnown = i.bootState != null || i.bootloaderLocked != null
        if (at.bootState != null) {
            val stateText = "${at.bootState}, " + if (at.deviceLocked == true) L("locked", "kilitli") else L("unlocked", "kilitsiz")
            if (!attGood && claimsGood) add("attest_boot", Severity.CRIT, L("Boot state contradicts what the system claims", "Önyükleme durumu beyanla çelişiyor"),
                L("The system properties say locked or verified, but the hardware reports: $stateText. A modified system may be hiding it.", "Sistem özellikleri kilitli/doğrulanmış diyor ama donanım şunu bildiriyor: $stateText. Değiştirilmiş bir sistem bunu gizliyor olabilir."),
                L("Do not trust this phone for banking until you reinstall an original system.", "Orijinal sistemi yeniden kurana kadar bankacılık için güvenme."), Settings.ACTION_DEVICE_INFO_SETTINGS, raw = rawAt, tab = Tab.SECURITY)
            else if (attGood && claimsKnown && claimsGood) add("attest_boot", Severity.OK, L("Hardware confirms: verified and locked", "Donanım doğruluyor: doğrulanmış ve kilitli"), "", "", raw = rawAt, tab = Tab.SECURITY)
            else add("attest_boot", Severity.INFO, L("Hardware reports boot state: $stateText", "Donanımın bildirdiği önyükleme durumu: $stateText"), "", "", raw = rawAt, tab = Tab.SECURITY)
        }
        val soft = at.level == "Software"
        add("attest_level", Severity.INFO,
            if (soft) L("No hardware-backed keystore, proof is weak", "Donanım destekli anahtar deposu yok, kanıt zayıf") else L("Key attestation: ${at.level}", "Anahtar kanıtı: ${at.level}"),
            L("The certificate chain is internally consistent but the root is not pinned to Google, so this is evidence, not proof.", "Sertifika zinciri kendi içinde tutarlı ama kök Google'a sabitlenmedi (kök sabitlenmedi); bu kanıt niteliğinde, kesin değil."), "", raw = rawAt, tab = Tab.SECURITY)
    }

    // Telefonun beyan ettiği kapasite ile kernelin bölüm boyutu; bölüm okunamazsa bulgu uydurulmaz
    val sc = i.storage
    val capSev = sc?.let { storageCapSeverity(it) }
    if (sc?.partTotal == null) unread += L("kernel storage size", "kernel depolama boyutu")
    else if (capSev != null) {
        val raw = "statTotal=${sc.statTotal} partTotal=${sc.partTotal}"
        if (capSev == Severity.WARN) add("storage_cap", capSev, L("Phone reports more storage than the kernel sees", "Telefon, kernelin gördüğünden büyük depolama beyan ediyor"),
            L("The size the system reports for user data is over ${(STORAGE_SLACK * 100).toInt()}% larger than the partition the kernel reports. This is a cross-check, not proof: odd partition layouts can cause it too.",
                "Sistemin kullanıcı verisi için bildirdiği boyut, kernelin bildirdiği bölümden %${(STORAGE_SLACK * 100).toInt()}'dan fazla büyük. Bu bir çapraz kontroldür, kanıt değil; alışılmadık bölüm düzenleri de buna yol açabilir."),
            L("If you bought this phone second-hand, check the capacity with a trusted tool or the maker's spec.", "İkinci else kapasiteyi güvenilir bir araçla ya da üretici bilgisiyle doğrula."), raw = raw, tab = Tab.STORAGE)
        else add("storage_cap", capSev, L("Storage size matches the kernel (cross-check)", "Depolama boyutu kernelle uyumlu (çapraz kontrol)"),
            L("Not proof: this does not test that every byte can be written.", "Kanıt değil: her baytın yazılabildiğini sınamaz."), "", raw = raw, tab = Tab.STORAGE)
    }

    if (i.rootSigns.isNotEmpty()) add("root", rootSeverity(i.rootSigns), L("Possible root (heuristic): ", "Olası root (sezgisel): ") + i.rootSigns.joinToString(", "),
        L("Found signs often left by rooting. This is a guess, not proof.", "Root'tan kalan belirtiler bulundu. Bu bir tahmindir, kanıt değil."),
        L("If you did not root it, treat the phone as untrusted.", "Sen yapmadıysan telefona güvenme."))
    else add("root", Severity.OK, L("No root signs found (heuristic)", "Root belirtisi bulunamadı (sezgisel)"),
        L("Magisk and similar tools can hide root, so this does not prove the phone is not rooted.", "Magisk gibi araçlar root'u gizleyebilir; bu, telefonun root'lu olmadığını kanıtlamaz."), "")
    if (i.testKeys) add("testkeys", Severity.INFO, L("ROM is signed with test keys", "ROM test anahtarıyla imzalı"),
        L("Normal on custom ROMs such as LineageOS.", "LineageOS gibi özel ROM'larda normaldir."), "", raw = "ro.build.tags=test-keys")

    when (i.devOptions) {
        true -> add("dev", debugSeverity, L("Developer options: on (normal)", "Geliştirici seçenekleri: açık (normal)"), "", "", dev, raw = "development_settings_enabled=1")
        false -> add("dev", Severity.OK, L("Developer options are off", "Geliştirici seçenekleri kapalı"), "", "", raw = "development_settings_enabled=0")
        null -> unread += L("developer options", "geliştirici seçenekleri")
    }
    when (i.adb) {
        true -> add("adb", debugSeverity, L("USB debugging: on (normal)", "USB hata ayıklama: açık (normal)"), "", "", dev, raw = "adb_enabled=1")
        false -> add("adb", Severity.OK, L("USB debugging is off", "USB hata ayıklama kapalı"), "", "", raw = "adb_enabled=0")
        null -> unread += L("USB debugging", "USB hata ayıklama")
    }
    when (i.adbWifi) {
        true -> add("adbwifi", debugSeverity, L("Wireless debugging: on (normal)", "Kablosuz hata ayıklama: açık (normal)"), "", "", dev, raw = "adb_wifi_enabled=1")
        false -> {}
        null -> unread += L("wireless debugging", "kablosuz hata ayıklama")
    }
    // Tek başına normal olanlar, birleşince riskli
    if (i.adb == true && noLock) add("adb_nolock", Severity.CRIT, L("USB debugging on and no screen lock", "USB hata ayıklama açık ve ekran kilidi yok"),
        L("Without a lock, anyone holding the phone can accept the debugging prompt and control it from a computer.", "Kilit yokken telefonu alan, hata ayıklama isteğini onaylayıp bilgisayardan yönetebilir."),
        L("Set a screen lock or turn debugging off.", "Ekran kilidi belirle ya da hata ayıklamayı kapat."), sec, raw = "adb_enabled=1")
    if (i.adbWifi == true && noLock) add("adbwifi_nolock", Severity.CRIT, L("Wireless debugging on and no screen lock", "Kablosuz hata ayıklama açık ve ekran kilidi yok"),
        L("Without a lock, anyone near the phone on the same network can try to pair and control it.", "Kilit yokken aynı ağdaki yakın biri eşleşip telefonu yönetmeyi deneyebilir."),
        L("Set a screen lock or turn wireless debugging off.", "Ekran kilidi belirle ya da kablosuz hata ayıklamayı kapat."), sec, raw = "adb_wifi_enabled=1")
    if (i.adbWifi == true && i.wifiWeak == true) add("adbwifi_wifi", Severity.WARN, L("Wireless debugging on an open or WEP Wi-Fi", "Kablosuz hata ayıklama açık ya da WEP Wi-Fi'da"),
        L("Anyone on the same open network can see the phone and try to pair.", "Aynı açık ağdaki herkes telefonu görüp eşleşmeyi deneyebilir."),
        L("Turn wireless debugging off on public networks.", "Herkese açık ağlarda kablosuz hata ayıklamayı kapat."), dev, card = "wifi", raw = "adb_wifi_enabled=1")
    if (i.stayOn == true && i.screenLock == true) add("stayon", Severity.WARN, L("Screen never turns off while charging", "Şarjdayken ekran hiç kapanmaz/kilitlenmez"),
        L("The screen lock never engages while the phone is plugged in, so the lock does not protect it then.", "Telefon şarjdayken ekran kilidi devreye girmez; o sırada kilit koruma sağlamaz."),
        L("Turn off “Stay awake” in developer options if you do not need it.", "Gerekmiyorsa geliştirici seçeneklerinde “Uyanık kal”ı kapat."), dev, raw = "stay_on_while_plugged_in!=0")

    i.a11y?.let { a ->
        val risky = a.filter(::a11yRisky)
        if (a.isEmpty()) add("a11y", Severity.OK, L("No accessibility services on", "Açık erişilebilirlik servisi yok"), "", "")
        else add("a11y", if (risky.isEmpty()) Severity.INFO else Severity.WARN,
            L("Accessibility services on: ", "Açık erişilebilirlik servisleri: ") + a.joinToString(", ") { it.app.label } + (if (risky.isEmpty()) "" else L(" (heuristic)", " (sezgisel)")),
            if (risky.isEmpty()) L("These services can read the screen and tap for you. Most are legitimate (screen readers), but malware abuses them too.", "Bu servisler ekranı okuyabilir ve senin yerine dokunabilir. Çoğu meşrudur (ekran okuyucu) ama kötü yazılımlar da kullanır.")
            else L("${risky.joinToString(", ") { it.app.label }}: can read the screen and tap, is not declared as an accessibility tool and was installed outside a store. Fine if you did it on purpose.",
                "${risky.joinToString(", ") { it.app.label }}: ekranı okuyup dokunabiliyor, erişilebilirlik aracı olarak bildirilmemiş ve mağaza dışından kurulmuş. Bilerek yaptıysan normal."),
            L("Turn off any you do not recognize.", "Tanımadığın varsa kapat."), Settings.ACTION_ACCESSIBILITY_SETTINGS, card = "a11y".takeIf { risky.isNotEmpty() })
    } ?: unread.add(L("accessibility services", "erişilebilirlik servisleri"))
    if (i.keyboards == null) unread.add(L("keyboards", "klavyeler"))
    else if (i.keyboards.isNotEmpty()) i.keyboards.let { ks ->
        val bad = ks.filter { outsideStore(it.app.src) }
        add("ime", if (bad.isEmpty()) Severity.INFO else Severity.WARN,
            L("Keyboards: ", "Klavyeler: ") + ks.joinToString(", ") { it.app.label + if (it.default) L(" (default)", " (varsayılan)") else "" },
            (if (bad.isEmpty()) "" else L("Outside a store: ${bad.joinToString(", ") { it.app.label }}. ", "Mağaza dışı: ${bad.joinToString(", ") { it.app.label }}. ")) +
                L("A keyboard sees everything you type, passwords included. Source: ", "Klavye yazdığın her şeyi görür, parolalar dahil. Kaynak: ") + ks.joinToString(", ") { "${it.app.label} (${srcText(it.app)})" } + ".",
            if (bad.isEmpty()) "" else L("Fine if you installed it on purpose; otherwise switch keyboards.", "Bilerek kurduysan normal; yoksa başka klavyeye geç."),
            Settings.ACTION_INPUT_METHOD_SETTINGS, card = "a11y".takeIf { bad.isNotEmpty() })
    }
    i.sms?.let { s ->
        add("sms", if (outsideStore(s.src)) Severity.WARN else Severity.INFO, L("Default SMS app: ${s.label} (${srcText(s)})", "Varsayılan SMS uygulaması: ${s.label} (${srcText(s)})"),
            L("This app reads your SMS verification codes.", "SMS doğrulama kodlarını bu uygulama okur."),
            if (outsideStore(s.src)) L("Fine if you chose it; otherwise pick another default.", "Sen seçtiysen normal; yoksa başka varsayılan seç.") else "", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
    } ?: unread.add(L("default SMS app", "varsayılan SMS uygulaması"))
    if (i.listeners == null) unread += L("notification access", "bildirim erişimi")
    else if (i.listeners.isNotEmpty()) add("listeners", Severity.INFO, L("Notification access: ", "Bildirim erişimi: ") + i.listeners.joinToString(", "),
        L("These apps can read all your notifications, including codes and messages.", "Bu uygulamalar kod ve mesajlar dahil bütün bildirimlerini okuyabilir."),
        L("Remove access from apps that do not need it.", "İhtiyacı olmayanın erişimini kaldır."), Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, card = "otp")
    if (!i.admins.isNullOrEmpty()) add("admins", Severity.INFO, L("Device admin apps: ", "Cihaz yöneticisi uygulamalar: ") + i.admins.joinToString(", "),
        L("Device admins can lock the phone, enforce policies or wipe it.", "Cihaz yöneticileri telefonu kilitleyebilir, kural koyabilir ya da silebilir."),
        L("Remove any you do not recognize.", "Tanımadığını kaldır."), sec)

    when (i.encrypted) {
        false -> add("enc", Severity.CRIT, L("Storage is not encrypted", "Depolama şifreli değil"),
            L("Anyone with the phone can read the data by removing it from the device.", "Telefonu eline alan, veriyi cihazdan çıkarıp okuyabilir."), L("Enable encryption in system settings.", "Sistem ayarlarından şifrelemeyi aç."), sec)
        true -> add("enc", Severity.OK, L("Storage is encrypted", "Depolama şifreli"), "", "")
        null -> unread += L("storage encryption", "depolama şifreleme")
    }
    when (i.selinuxEnforcing) {
        false -> add("selinux", Severity.CRIT, L("SELinux is permissive", "SELinux permissive"),
            L("The main app-isolation layer is switched off.", "Uygulamaları birbirinden ayıran ana katman kapalı."), L("Use a system with SELinux enforcing.", "SELinux'u enforcing olan bir sistem kullan."), raw = "/sys/fs/selinux/enforce=0")
        true -> add("selinux", Severity.OK, L("SELinux is enforcing", "SELinux enforcing"), "", "")
        null -> unread += "SELinux"
    }

    i.screenOffMs?.let { ms ->
        if (ms > 5 * 60_000) add("timeout", Severity.WARN, L("Screen stays on for ${ms / 60_000} min", "Ekran ${ms / 60_000} dk açık kalıyor"),
            L("If someone picks up the phone it is still unlocked.", "Başkası eline alırsa açık kalır."), L("Set a shorter screen timeout.", "Ekran kapanma süresini kısalt."), Settings.ACTION_DISPLAY_SETTINGS, raw = "screen_off_timeout=$ms")
        else add("timeout", Severity.OK, L("Screen timeout is short enough", "Ekran kapanma süresi yeterince kısa"), "", "")
    } ?: unread.add(L("screen timeout", "ekran kapanma süresi"))
    // Kilit ekranında bildirim hiç gösterilmiyorsa içerik ayarı önemsiz
    if (i.lockNotifShow == false) Unit
    else if (i.lockNotifShow == null || i.lockNotifPrivate == null) unread += L("lock screen notifications", "kilit ekranı bildirimleri")
    else if (i.lockNotifPrivate) add("lockNotif", Severity.INFO, L("Lock screen shows notification content", "Kilit ekranında bildirim içeriği görünüyor"),
        L("Messages and codes can be read without unlocking.", "Mesajlar ve kodlar kilit açılmadan okunabilir."), L("Hide sensitive content on the lock screen.", "Kilit ekranında hassas içeriği gizle."), sec, card = "otp")

    if (i.wifiWeak == true) add("wifi", Severity.WARN, L("Connected Wi-Fi is open or uses WEP", "Bağlı Wi-Fi açık ya da WEP"),
        L("Traffic on this network can be watched or altered by others nearby.", "Bu ağdaki trafiği yakındakiler izleyebilir ya da değiştirebilir."),
        L("Use a WPA2/WPA3 network or a VPN.", "WPA2/WPA3 ağı ya da VPN kullan."), Settings.ACTION_WIFI_SETTINGS, card = "wifi")
    if (i.vpn == true) add("vpn", Severity.INFO, L("VPN is active", "VPN etkin"),
        L("Your traffic goes through the VPN provider, which can see it.", "Trafiğin VPN sağlayıcısından geçiyor; sağlayıcı görebilir."), L("Make sure you trust the provider.", "Sağlayıcıya güvendiğinden emin ol."), Settings.ACTION_WIRELESS_SETTINGS)
    if (i.userCa == null) unread += L("user certificates", "kullanıcı sertifikaları")
    else if (i.userCa > 0) {
        if (i.proxy == null) unread += L("proxy", "vekil sunucu")
        val both = i.proxy == true
        add("ca", if (both) Severity.WARN else Severity.INFO, L("${i.userCa} user-installed CA certificate(s)" + if (both) " and a proxy is set" else "",
            "Kullanıcının kurduğu ${i.userCa} CA sertifikası" + if (both) " ve vekil sunucu ayarlı" else ""),
            L("A user CA lets whoever controls it read your encrypted traffic (man-in-the-middle)." + if (both) " With a proxy set, that traffic may be passing through it now." else "",
                "Kullanıcı CA'sı, onu kontrol edenin şifreli trafiğini okumasına izin verir (araya girme)." + if (both) " Vekil de ayarlıysa trafik şu an ondan geçiyor olabilir." else ""),
            L("Fine if you installed it on purpose (work, debugging). Remove it if you do not recognize it.", "Bilerek kurduysan sorun yok (iş, hata ayıklama). Tanımıyorsan kaldır."), sec, raw = "AndroidCAStore user: aliases=${i.userCa}")
    } else if (i.proxy == null) unread += L("proxy", "vekil sunucu")
    when (i.privateDns) {
        true -> add("pdns", Severity.OK, L("Private DNS is on" + (i.privateDnsName?.let { ": $it" } ?: " (automatic)"), "Özel DNS açık" + (i.privateDnsName?.let { ": $it" } ?: " (otomatik)")), "", "")
        false -> add("pdns", Severity.INFO, L("Private DNS is off", "Özel DNS kapalı"),
            L("Your DNS lookups are visible to the network you use. Nothing forces you to change this.", "DNS sorguların kullandığın ağ tarafından görülebilir. Değiştirmek zorunda değilsin."), "", Settings.ACTION_WIRELESS_SETTINGS)
        null -> unread += L("private DNS", "özel DNS")
    }

    if (i.sideloaded != null && i.sideloaded > 0) add("sideload", Severity.INFO, L("${i.sideloaded} apps installed outside a store", "Mağaza dışında yüklenmiş ${i.sideloaded} uygulama"),
        L("This does not mean they are harmful; stores just add a check. Only apps with a launcher icon are counted.", "Zararlı oldukları anlamına gelmez; mağazalar yalnızca ek bir denetim yapar. Yalnızca ana ekranda simgesi olanlar sayılır."),
        L("Look at the apps tab and remove any you do not recognize.", "Uygulamalar sekmesine bak, tanımadığını kaldır."))
    i.appStats?.takeIf { it.bgLocation + it.oldSdk + it.debuggable > 0 }?.let { s ->
        add("appstats", Severity.INFO, L("App summary: ${s.bgLocation} with background location, ${s.oldSdk} for an old Android (target SDK < 23), ${s.debuggable} debuggable",
            "Uygulama özeti: arka planda konum verilmiş ${s.bgLocation}, eski hedef SDK (<23) ${s.oldSdk}, debuggable ${s.debuggable}"),
            L("Counts user apps with a launcher icon, from the last scan of the apps tab. Not a verdict on any app.", "Ana ekranda simgesi olan kullanıcı uygulamaları, uygulamalar sekmesinin son taramasından. Hiçbir uygulama hakkında hüküm değildir."),
            L("Open the apps tab to see which ones.", "Hangileri olduğunu uygulamalar sekmesinde gör."), tab = Tab.APPS)
    }
    // Uygulamanın izinsiz okuyamadıkları her zaman burada; okunamayan kontroller de eklenir
    add("unchecked", Severity.INFO, L("Could not be checked", "Kontrol edilemeyenler"),
        L("An app cannot read Play Protect status, install-unknown-apps permissions or Smart Lock trusted places. App permissions are read only for apps with a launcher icon.",
            "Bir uygulama Play Protect durumunu, bilinmeyen kaynaklardan yükleme izinlerini ve Smart Lock güvenilir yerleri okuyamaz. Uygulama izinleri yalnızca ana ekranda simgesi olanlar için okunur.") +
            (if (unread.isEmpty()) "" else L(" Also unreadable on this phone: ", " Bu telefonda ayrıca okunamadı: ") + unread.joinToString(", ") + "."),
        L("Look at them in system settings (Security).", "Sistem ayarlarından (Güvenlik) kendin bak."), sec)

    return out.sortedByDescending { it.severity.ordinal } // kararlı sıralama: aynı önemde kural sırası
}

fun auditCount(f: List<Finding>, s: Severity) = f.count { it.severity == s }

/** "2 critical · 3 warnings · 8 ok · i 4 info" (INFO puanı etkilemez) */
fun auditSummary(f: List<Finding>) = L(
    "${auditCount(f, Severity.CRIT)} critical · ${auditCount(f, Severity.WARN)} warnings · ${auditCount(f, Severity.OK)} ok · i ${auditCount(f, Severity.INFO)} info",
    "${auditCount(f, Severity.CRIT)} kritik · ${auditCount(f, Severity.WARN)} uyarı · ${auditCount(f, Severity.OK)} tamam · i ${auditCount(f, Severity.INFO)} bilgi",
)

/** Genel durum: en kötü bulguya göre. */
fun auditVerdict(f: List<Finding>) = when {
    auditCount(f, Severity.CRIT) > 0 -> L("Risky", "Riskli")
    auditCount(f, Severity.WARN) > 0 -> L("Attention", "Dikkat")
    else -> L("Good", "İyi")
}

// Renk tek başına anlam taşımasın: her önemin işareti ve sözcüğü de var
fun Severity.mark() = when (this) { Severity.CRIT -> "✕"; Severity.WARN -> "!"; Severity.INFO -> "i"; Severity.OK -> "✓" }
fun Severity.word() = when (this) { Severity.CRIT -> "CRIT"; Severity.WARN -> "WARN"; Severity.INFO -> "INFO"; Severity.OK -> "OK" }
fun Severity.color(): Color = when (this) { Severity.CRIT -> K.Crit; Severity.WARN -> K.Warn; Severity.INFO -> K.Accent; Severity.OK -> K.Ok }

/** İlgili sistem ayarı sayfasını açar; çözülemezse genel Ayarlar. */
fun openSettings(ctx: Context, action: String?) {
    fun go(a: String) = runCatching { ctx.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    if (action == null || !go(action)) go(Settings.ACTION_SETTINGS)
}
