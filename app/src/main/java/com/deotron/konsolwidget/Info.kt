package com.deotron.konsolwidget

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.biometrics.BiometricManager
import android.hardware.camera2.CameraCharacteristics
import android.graphics.ImageFormat
import android.hardware.camera2.CameraManager
import android.media.MediaDrm
import android.media.MediaRecorder
import android.opengl.EGL14
import android.opengl.GLES20
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sqrt

/** Ekranlardaki bütün bilgiler; hepsi izinsiz ve telefonun içinden okunur. */
object Info {
    fun read(path: String): String? = runCatching { File(path).readText().trim() }.getOrNull()
    private fun gb(bytes: Long) = "%.1f GB".format(bytes / 1e9)
    private fun mb(bytes: Long) = "%.0f MB".format(bytes / 1e6)

    fun androidName(sdk: Int = Build.VERSION.SDK_INT): String = when (sdk) {
        36 -> "Baklava"; 35 -> "Vanilla Ice Cream"; 34 -> "Upside Down Cake"; 33 -> "Tiramisu"
        32, 31 -> "Snow Cone"; 30 -> "Red Velvet Cake"; 29 -> "Quince Tart"; 28 -> "Pie"; 27, 26 -> "Oreo"
        else -> ""
    }

    // ---- Cihaz ----

    fun device(ctx: Context): List<Section> {
        val pm = ctx.packageManager
        fun has(feature: String) = pm.hasSystemFeature(feature)
        val features = listOf(
            "NFC" to PackageManager.FEATURE_NFC,
            "NFC HCE" to PackageManager.FEATURE_NFC_HOST_CARD_EMULATION,
            L("Fingerprint", "Parmak izi") to PackageManager.FEATURE_FINGERPRINT,
            L("Face unlock", "Yüz tanıma") to "android.hardware.biometrics.face",
            "Bluetooth" to PackageManager.FEATURE_BLUETOOTH,
            "Bluetooth LE" to PackageManager.FEATURE_BLUETOOTH_LE,
            L("IR emitter", "Kızılötesi") to PackageManager.FEATURE_CONSUMER_IR,
            "UWB" to "android.hardware.uwb",
            "Wi-Fi" to PackageManager.FEATURE_WIFI,
            "GPS" to PackageManager.FEATURE_LOCATION_GPS,
            "USB host" to PackageManager.FEATURE_USB_HOST,
            L("Flashlight", "Fener") to PackageManager.FEATURE_CAMERA_FLASH,
            L("Telephony", "Telefon") to PackageManager.FEATURE_TELEPHONY,
            "eSIM" to "android.hardware.telephony.euicc",
        )
        return listOf(
            Section(
                "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
                listOf(
                    Row(L("Model", "Model"), Build.MODEL),
                    Row(L("Manufacturer", "Üretici"), Build.MANUFACTURER),
                    Row(L("Brand", "Marka"), Build.BRAND),
                    Row(L("Device", "Cihaz kodu"), Build.DEVICE),
                    Row(L("Board", "Kart"), Build.BOARD),
                    Row(L("Hardware", "Donanım"), Build.HARDWARE),
                    Row(L("Product", "Ürün"), Build.PRODUCT),
                    Row("Bootloader", Build.BOOTLOADER),
                ),
            ),
            Section(
                L("Features", "Özellikler"),
                features.map { (name, f) -> if (has(f)) Row(name, "✓", Level.OK) else Row(name, "✗", Level.DIM) },
            ),
        ) + cameras(ctx)
    }

    // Kamera özellikleri sabit; sayfa her saniye yenilense de bir kez okunur
    @Volatile private var cameraCache: List<Section>? = null

    private fun cameras(ctx: Context): List<Section> = cameraCache ?: run {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val rows = runCatching { cm.cameraIdList.toList() }.getOrDefault(emptyList()).mapNotNull { id ->
            runCatching {
                val c = cm.getCameraCharacteristics(id)
                val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_BACK -> "back"
                    CameraCharacteristics.LENS_FACING_FRONT -> "front"
                    else -> "external"
                }
                val px = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                val size = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                val level = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "legacy"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "limited"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "full"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "level 3"
                    else -> "external"
                }
                val ois = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.any { it != 0 } == true
                val physical = if (Build.VERSION.SDK_INT >= 28) c.physicalCameraIds.takeIf { it.isNotEmpty() } else null
                val parts = listOfNotNull(
                    c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.firstOrNull()?.let { "f/$it" },
                    c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()?.let { "$it mm" },
                    size?.let { "%.1f×%.1f mm".format(it.width, it.height) },
                    px?.let { "%.1f MP".format(it.width * it.height / 1e6) },
                    if (ois) "OIS" else null,
                    level,
                    if (c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) L("flash", "flaş") else null,
                    physical?.let { L("physical", "fiziksel") + " " + it.joinToString("/") },
                )
                Row("#$id $facing", parts.joinToString(", "))
            }.getOrNull()
        }
        val details = runCatching { cm.cameraIdList.toList() }.getOrDefault(emptyList()).mapNotNull { id ->
            runCatching { cameraDetails(id, cm.getCameraCharacteristics(id)) }.getOrNull()
        }
        (listOf(Section(L("Cameras", "Kameralar"), rows)) + details).takeIf { rows.isNotEmpty() }.orEmpty().also { cameraCache = it }
    }

    // Uzun listeyi ~44 karakterlik en çok 3 satıra böler
    private fun wrapList(items: List<String>): String {
        val lines = mutableListOf("")
        for (i in items) {
            if (lines.last().isNotEmpty() && lines.last().length + i.length + 2 > 44 && lines.size < 3) lines += ""
            lines[lines.lastIndex] = if (lines.last().isEmpty()) i else lines.last() + ", " + i
        }
        return lines.joinToString("\n")
    }

    private fun cameraDetails(id: String, c: CameraCharacteristics): Section? {
        fun names(a: IntArray?, m: Map<Int, String>): String? =
            a?.toList()?.mapNotNull { m[it] }?.takeIf { it.isNotEmpty() }?.let { wrapList(it) }
        fun ms(ns: Long) = if (ns >= 1_000_000_000L) "%.1f s".format(ns / 1e9) else "%.3g ms".format(ns / 1e6)
        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        fun biggest(sizes: Array<out android.util.Size>?) = sizes?.maxByOrNull { it.width.toLong() * it.height }
        val jpeg = biggest(map?.getOutputSizes(ImageFormat.JPEG))
        val video = biggest(map?.getOutputSizes(MediaRecorder::class.java))
        val raw = map?.getOutputSizes(ImageFormat.RAW_SENSOR)?.isNotEmpty()
        val iso = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val exp = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val zoom = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)
        val ev = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        val step = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
        val faces = c.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES)
            ?.toList()?.mapNotNull { mapOf(1 to L("simple", "basit"), 2 to L("full", "tam"))[it] }?.takeIf { it.isNotEmpty() }
        val caps = mapOf(
            1 to "manual sensor", 2 to "manual post", 3 to "RAW", 4 to "private reprocess", 5 to "read settings",
            6 to "burst", 7 to "YUV reprocess", 8 to "depth", 9 to "high speed", 10 to "motion tracking",
            11 to "logical multi", 12 to "mono", 13 to "secure", 14 to "system camera", 15 to "offline reprocess",
            16 to "ultra high res", 17 to "remosaic", 18 to "10-bit HDR", 19 to "stream use case", 20 to "color spaces",
        )
        val rows = listOfNotNull(
            iso?.let { Row("ISO", "${it.lower}–${it.upper}") },
            exp?.let { Row(L("Exposure time", "Pozlama süresi"), "${ms(it.lower)} – ${ms(it.upper)}") },
            zoom?.takeIf { it > 0 }?.let { Row(L("Max digital zoom", "Maks. dijital zoom"), "%.1f×".format(it)) },
            names(c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES), mapOf(0 to "off", 1 to "auto", 2 to "macro", 3 to "continuous video", 4 to "continuous picture", 5 to "EDOF"))
                ?.let { Row(L("Autofocus", "Otomatik odak"), it) },
            names(c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES), mapOf(0 to "off", 1 to "on", 2 to "auto flash", 3 to "always flash", 4 to "red-eye", 5 to "external flash"))
                ?.let { Row(L("Auto exposure", "Otomatik poz"), it) },
            names(c.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES), mapOf(0 to "off", 1 to "auto", 2 to "incandescent", 3 to "fluorescent", 4 to "warm fluorescent", 5 to "daylight", 6 to "cloudy", 7 to "twilight", 8 to "shade"))
                ?.let { Row(L("White balance", "Beyaz denge"), it) },
            if (ev != null && step != null && ev.upper > 0) Row(L("Exposure comp.", "Poz telafisi"), "%.1f – %.1f EV (%.2f)".format(ev.lower * step.toFloat(), ev.upper * step.toFloat(), step.toFloat())) else null,
            names(c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES), caps)
                ?.let { Row(L("Capabilities", "Yetenekler"), it) },
            jpeg?.let { Row(L("Max JPEG", "En büyük JPEG"), "${it.width}×${it.height} (%.1f MP)".format(it.width.toLong() * it.height / 1e6)) },
            video?.let { Row(L("Max video size", "En büyük video"), "${it.width}×${it.height}") },
            raw?.let { Row("RAW", if (it) "✓" else "✗") },
            faces?.let { Row(L("Face detection", "Yüz algılama"), it.joinToString(", ")) },
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)?.let { Row(L("Flash", "Flaş"), if (it) "✓" else "✗") },
        )
        return Section(L("Camera $id details", "Kamera $id ayrıntı"), rows).takeIf { rows.isNotEmpty() }
    }

    // ---- Sistem ----

    fun system(ctx: Context): List<Section> {
        val tz = TimeZone.getDefault()
        val offset = tz.getOffset(System.currentTimeMillis()) / 60000
        return listOf(
            Section(
                "Android ${Build.VERSION.RELEASE} ${androidName()}",
                listOfNotNull(
                    Row(L("API level", "API seviyesi"), "${Build.VERSION.SDK_INT}"),
                    Row(L("Security patch", "Güvenlik yaması"), Build.VERSION.SECURITY_PATCH),
                    Row(L("Build", "Derleme"), Build.DISPLAY),
                    Row("Build ID", Build.ID),
                    Row(L("Build time", "Derleme zamanı"), DateFormat.getDateTimeInstance().format(Date(Build.TIME))),
                    Build.getRadioVersion()?.takeIf { it.isNotBlank() }?.let { Row(L("Baseband", "Modem"), it) },
                    Row(L("Fingerprint", "Parmak izi"), Build.FINGERPRINT),
                ),
            ),
            Section(
                L("Runtime", "Çalışma ortamı"),
                listOf(
                    Row(L("Kernel", "Çekirdek"), System.getProperty("os.version") ?: "-"),
                    Row(L("Architecture", "Mimari"), System.getProperty("os.arch") ?: "-"),
                    Row("Java VM", "${System.getProperty("java.vm.name")} ${System.getProperty("java.vm.version")}"),
                    Row(L("Uptime", "Açık kalma"), duration(ctx, SystemClock.elapsedRealtime() / 1000)),
                    Row(L("Language", "Dil"), Locale.getDefault().displayName),
                    Row(L("Time zone", "Saat dilimi"), "%s (GMT%+03d:%02d)".format(tz.id, offset / 60, abs(offset % 60))),
                ),
            ),
            graphicsSecurity(ctx),
        )
    }

    // ---- Güvenlik ve kilit ----

    fun prop(name: String): String? = runCatching {
        ProcessBuilder("getprop", name).start().inputStream.bufferedReader().readText().trim()
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    /** Yama tarihinden bugüne gün; geçersiz tarih null, gelecek tarih 0. */
    fun patchAgeDays(patch: String, today: java.time.LocalDate): Long? =
        runCatching { java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.parse(patch), today).coerceAtLeast(0) }.getOrNull()

    fun bootLevel(state: String?): Level = bootSeverity(state)?.level() ?: Level.DIM

    /** Olası root belirtileri (sezgisel): kök gizlenmişse (Magisk) bulunmaz, kesin garanti değildir. test-keys root sayılmaz, ayrı döner. */
    fun rootSigns(): List<String> {
        val su = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/vendor/bin/su", "/system/sbin/su", "/su/bin/su", "/system/app/Superuser.apk").any { File(it).exists() }
        return listOfNotNull("su binary".takeIf { su })
    }

    fun testKeys() = Build.TAGS?.contains("test-keys") == true

    fun securityLock(ctx: Context): Section {
        val unknown = L("unknown", "bilinmiyor")
        fun row(label: String, value: String?, level: Level) =
            if (value == null) Row(label, unknown, Level.DIM) else Row(label, value, level)
        fun setting(name: String) = runCatching { Settings.Global.getInt(ctx.contentResolver, name) == 1 }.getOrNull()
        fun onOff(label: String, on: Boolean?) =
            row(label, on?.let { if (it) L("on", "açık") else L("off", "kapalı") }, if (on == true) debugSeverity.level() else Level.OK)

        val boot = prop("ro.boot.verifiedbootstate")
        val bootText = when (boot) {
            "green" -> L("green: verified", "green: doğrulandı")
            "yellow" -> L("yellow: custom key", "yellow: özel anahtar")
            "orange" -> L("orange: unlocked bootloader", "orange: kilitsiz bootloader")
            "red" -> L("red: failed", "red: doğrulama başarısız")
            else -> boot
        }
        val locked = prop("ro.boot.flash.locked")?.let { it == "1" } ?: prop("ro.boot.vbmeta.device_state")?.let { it == "locked" }
        val rootText = rootSigns()
        val selinux = read("/sys/fs/selinux/enforce")?.let { it == "1" }
        val enc = runCatching { ctx.getSystemService(android.app.admin.DevicePolicyManager::class.java).storageEncryptionStatus }.getOrNull()
        val secure = runCatching { ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure }.getOrNull()
        val age = patchAgeDays(Build.VERSION.SECURITY_PATCH, java.time.LocalDate.now())
        return Section(
            L("Security and lock", "Güvenlik ve kilit"),
            listOfNotNull(
                row(L("Verified boot", "Önyükleme doğrulaması"), bootText, bootLevel(boot)),
                row(L("Bootloader", "Bootloader"), locked?.let { if (it) L("locked", "kilitli") else L("unlocked", "kilitsiz") }, locked?.let { bootloaderSeverity(it).level() } ?: Level.OK),
                if (testKeys()) Row(L("Build keys", "Derleme anahtarı"), "test-keys", Level.NONE) else null,
                if (rootText.isEmpty()) Row(L("Root signs", "Root belirtileri"), L("none found", "belirti yok"), Level.OK)
                else Row(L("Root signs", "Root belirtileri"), L("possible: ", "olası: ") + rootText.joinToString(", "), rootSeverity(rootText).level()),
                onOff(L("USB debugging", "USB hata ayıklama"), setting(Settings.Global.ADB_ENABLED)),
                onOff(L("Developer options", "Geliştirici seçenekleri"), setting(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)),
                row("SELinux", selinux?.let { if (it) "enforcing" else "permissive" }, if (selinux == false) Level.CRIT else Level.OK),
                when (enc) {
                    DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED -> null
                    DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE -> Row(L("Disk encryption", "Disk şifreleme"), L("off", "kapalı"), Level.CRIT)
                    null -> Row(L("Disk encryption", "Disk şifreleme"), unknown, Level.DIM)
                    else -> Row(L("Disk encryption", "Disk şifreleme"), L("encrypted", "şifreli"), Level.OK)
                },
                row(L("Screen lock", "Ekran kilidi"), secure?.let { if (it) L("set", "var") else L("none", "yok") }, secure?.let { lockSeverity(it).level() } ?: Level.OK),
                row(L("Patch age", "Yama yaşı"), age?.let { "${Build.VERSION.SECURITY_PATCH} ($it " + L("days old", "gün önce") + ")" },
                    age?.let { patchSeverity(it).level() } ?: Level.DIM),
            ),
        )
    }

    // EGL açmak pahalı ve değerler sabit; sonuç bir kez okunur
    private val glStrings by lazy {
        runCatching {
            val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            var eglCtx = EGL14.EGL_NO_CONTEXT
            var surf = EGL14.EGL_NO_SURFACE
            try {
                val v = IntArray(2)
                check(EGL14.eglInitialize(dpy, v, 0, v, 1))
                val cfg = arrayOfNulls<android.opengl.EGLConfig>(1)
                val n = IntArray(1)
                EGL14.eglChooseConfig(dpy, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE), 0, cfg, 0, 1, n, 0)
                check(n[0] > 0)
                eglCtx = EGL14.eglCreateContext(dpy, cfg[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
                surf = EGL14.eglCreatePbufferSurface(dpy, cfg[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
                check(EGL14.eglMakeCurrent(dpy, surf, surf, eglCtx))
                listOf(GLES20.GL_RENDERER, GLES20.GL_VENDOR, GLES20.GL_VERSION, GLES20.GL_EXTENSIONS).map { GLES20.glGetString(it) ?: "" }
            } finally {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf)
                if (eglCtx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, eglCtx)
                EGL14.eglTerminate(dpy)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private val widevine by lazy {
        runCatching {
            val drm = MediaDrm(UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L))
            try { drm.getPropertyString("securityLevel") } finally { drm.release() }
        }.getOrNull()
    }

    private fun graphicsSecurity(ctx: Context): Section {
        val pm = ctx.packageManager
        val vk = runCatching { pm.systemAvailableFeatures.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }?.version }.getOrNull()
        val biometric = if (Build.VERSION.SDK_INT >= 30) ctx.getSystemService(BiometricManager::class.java) else null
        fun bio(auth: Int) = when (biometric?.canAuthenticate(auth)) {
            BiometricManager.BIOMETRIC_SUCCESS -> "✓"
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE, BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> L("no hardware", "donanım yok")
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> L("none enrolled", "kayıt yok")
            null -> null
            else -> L("none", "yok")
        }
        val gl = glStrings
        val ext = gl?.getOrNull(3)?.split(' ')?.filter { it.isNotBlank() }.orEmpty()
        fun has(vararg p: String) = ext.any { e -> p.any { e.contains(it) } }
        fun mark(b: Boolean) = if (b) "✓" else "✗"
        val es = runCatching { ctx.getSystemService(ActivityManager::class.java).deviceConfigurationInfo.reqGlEsVersion }.getOrNull()
        fun feat(n: String) = runCatching { pm.systemAvailableFeatures.firstOrNull { it.name == n } }.getOrNull()
        return Section(
            L("Graphics and security", "Grafik ve güvenlik"),
            listOfNotNull(
                vk?.takeIf { it > 0 }?.let { Row("Vulkan", "%d.%d.%d".format(it ushr 22, it shr 12 and 0x3ff, it and 0xfff)) },
                runCatching { ctx.getSystemService(ActivityManager::class.java).deviceConfigurationInfo.glEsVersion }.getOrNull()?.let { Row("OpenGL ES", it) },
                gl?.get(0)?.takeIf { it.isNotBlank() }?.let { Row("GL renderer", it) },
                gl?.get(1)?.takeIf { it.isNotBlank() }?.let { Row("GL vendor", it) },
                gl?.get(2)?.takeIf { it.isNotBlank() }?.let { Row("GL version", it) },
                ext.size.takeIf { it > 0 }?.let { Row(L("GL extensions", "GL uzantıları"), "$it") },
                ext.takeIf { it.isNotEmpty() }?.let { Row("ASTC LDR", mark(has("texture_compression_astc_ldr", "texture_compression_astc"))) },
                ext.takeIf { it.isNotEmpty() }?.let { Row("ETC2", mark(has("compressed_ETC2", "ETC2") || (es ?: 0) >= 0x30000)) },
                ext.takeIf { it.isNotEmpty() }?.let { Row("PVRTC", mark(has("pvrtc"))) },
                ext.takeIf { it.isNotEmpty() }?.let { Row("BPTC", mark(has("bptc"))) },
                ext.takeIf { it.isNotEmpty() }?.let { Row("S3TC", mark(has("s3tc", "dxt1"))) },
                ext.takeIf { it.isNotEmpty() }?.let { Row("Tessellation", mark(has("tessellation_shader"))) },
                ext.takeIf { it.isNotEmpty() }?.let { Row("Geometry shader", mark(has("geometry_shader"))) },
                es?.let { Row("Compute (ES 3.1+)", mark(it >= 0x30001)) },
                ext.takeIf { it.isNotEmpty() }?.let { Row("Anisotropic", mark(has("texture_filter_anisotropic"))) },
                ext.takeIf { it.isNotEmpty() }?.let { Row("Debug", mark(has("GL_KHR_debug"))) },
                feat(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)?.let { Row(L("Vulkan level", "Vulkan seviyesi"), "${it.version}") },
                feat(PackageManager.FEATURE_VULKAN_HARDWARE_COMPUTE)?.let { Row(L("Vulkan compute", "Vulkan compute"), "${it.version}") },
                Row("Widevine", widevine ?: L("none", "yok")),
                Row("StrongBox", if (pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)) "✓" else "✗"),
                Row(L("Hardware keystore", "Donanım anahtar deposu"), if (pm.hasSystemFeature("android.hardware.hardware_keystore")) "✓" else "✗"),
                runCatching { bio(BiometricManager.Authenticators.BIOMETRIC_STRONG) }.getOrNull()?.let { Row(L("Biometric strong", "Biyometrik güçlü"), it) },
                runCatching { bio(BiometricManager.Authenticators.BIOMETRIC_WEAK) }.getOrNull()?.let { Row(L("Biometric weak", "Biyometrik zayıf"), it) },
            ),
        )
    }

    // ---- İşlemci ----

    data class Core(val index: Int, val currentMhz: Int?, val maxMhz: Int?)

    fun cores(): List<Core> {
        val possible = read("/sys/devices/system/cpu/possible")?.substringAfter('-')?.toIntOrNull()
        val count = (possible?.plus(1)) ?: Runtime.getRuntime().availableProcessors()
        return (0 until count).map { i ->
            val base = "/sys/devices/system/cpu/cpu$i/cpufreq"
            Core(i, read("$base/scaling_cur_freq")?.toIntOrNull()?.div(1000), read("$base/cpuinfo_max_freq")?.toIntOrNull()?.div(1000))
        }
    }

    fun soc(): String = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE

    fun cpu(): List<Section> {
        val cores = cores()
        // Aynı en yüksek frekanstaki çekirdekler bir küme sayılır: "2 x 4608 MHz"
        val clusters = cores.groupBy { it.maxMhz }.entries.sortedByDescending { it.key ?: 0 }
            .joinToString("\n") { (max, list) -> "${list.size} x ${max ?: "?"} MHz" }
        return listOf(
            Section(
                soc(),
                listOfNotNull(
                    Row(L("Cores", "Çekirdek"), "${cores.size}"),
                    Row(L("Clusters", "Kümeler"), clusters),
                    Row("ABI", Build.SUPPORTED_ABIS.joinToString(", ")),
                    read("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor")?.let { Row(L("Governor", "Yönetici"), it) },
                    Row(L("Hardware", "Donanım"), Build.HARDWARE),
                ),
            ),
        )
    }

    // ---- Ağ ----

    @Suppress("DEPRECATION")
    fun network(ctx: Context): List<Section> {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val active = cm.activeNetwork
        val caps = cm.getNetworkCapabilities(active)
        val link = cm.getLinkProperties(active)
        val type = when {
            caps == null -> L("Not connected", "Bağlı değil")
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> L("Mobile data", "Mobil veri")
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> L("Other", "Diğer")
        }
        val sections = mutableListOf(
            Section(
                type,
                listOfNotNull(
                    link?.interfaceName?.let { Row(L("Interface", "Arayüz"), it) },
                    link?.linkAddresses?.takeIf { it.isNotEmpty() }?.let { a -> Row("IP", a.joinToString("\n") { it.address.hostAddress ?: "" }) },
                    link?.routes?.firstOrNull { it.isDefaultRoute && it.gateway != null }?.let { Row(L("Gateway", "Ağ geçidi"), it.gateway!!.hostAddress ?: "") },
                    link?.dnsServers?.takeIf { it.isNotEmpty() }?.let { d -> Row("DNS", d.joinToString("\n") { it.hostAddress ?: "" }) },
                    caps?.let { Row("VPN", if (it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) L("on", "açık") else L("off", "kapalı")) },
                ),
            ),
        )
        if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
            val info = ctx.applicationContext.getSystemService(WifiManager::class.java).connectionInfo
            val standard = if (Build.VERSION.SDK_INT >= 30) when (info.wifiStandard) {
                4 -> "Wi-Fi 4 (802.11n)"; 5 -> "Wi-Fi 5 (802.11ac)"; 6 -> "Wi-Fi 6 (802.11ax)"; 8 -> "Wi-Fi 7 (802.11be)"
                else -> null
            } else null
            sections += Section(
                "Wi-Fi",
                listOfNotNull(
                    Row(L("Signal", "Sinyal"), "${info.rssi} dBm (${pctText((2 * (info.rssi + 100)).coerceIn(0, 100))})", level(-info.rssi.toDouble(), 60.0, 70.0)),
                    standard?.let { Row(L("Standard", "Standart"), it) },
                    Row(L("Link speed", "Bağlantı hızı"), "${info.linkSpeed} Mbps"),
                    Row(L("Frequency", "Frekans"), "${info.frequency} MHz"),
                ),
            )
        }
        wifiCapabilities(ctx)?.let { sections += it }
        val tm = ctx.getSystemService(TelephonyManager::class.java)
        if (tm != null && tm.simState == TelephonyManager.SIM_STATE_READY) {
            val dbm = if (Build.VERSION.SDK_INT >= 28) tm.signalStrength?.cellSignalStrengths?.firstOrNull()?.dbm else null
            sections += Section(
                L("Mobile network", "Mobil şebeke"),
                listOfNotNull(
                    tm.networkOperatorName?.takeIf { it.isNotBlank() }?.let { Row(L("Operator", "Operatör"), it) },
                    dbm?.takeIf { it in -150..-20 }?.let { Row(L("Signal", "Sinyal"), "$it dBm", level(-it.toDouble(), 95.0, 110.0)) },
                    Row(L("Roaming", "Dolaşım"), if (tm.isNetworkRoaming) L("yes", "evet") else L("no", "hayır")),
                ),
            )
        }
        val total = TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes()
        val mobile = TrafficStats.getMobileRxBytes() + TrafficStats.getMobileTxBytes()
        sections += Section(
            L("Traffic since boot", "Açılıştan beri trafik"),
            listOf(
                Row(L("Download", "İndirilen"), mb(TrafficStats.getTotalRxBytes())),
                Row(L("Upload", "Yüklenen"), mb(TrafficStats.getTotalTxBytes())),
                Row(L("Mobile data", "Mobil veri"), mb(mobile)),
                Row(L("Wi-Fi and other", "Wi-Fi ve diğer"), mb(total - mobile)),
            ),
        )
        return sections
    }

    private fun wifiCapabilities(ctx: Context): Section? {
        val wm = ctx.applicationContext.getSystemService(WifiManager::class.java) ?: return null
        val pm = ctx.packageManager
        fun mark(b: Boolean) = if (b) "✓" else "✗"
        fun yes(n: String, f: () -> Boolean) = runCatching { f() }.getOrNull()?.let { Row(n, mark(it)) }
        fun feature(n: String, f: String) = Row(n, mark(pm.hasSystemFeature(f)))
        // Standartlar yalnızca destekleniyorsa listelenir
        val std = if (Build.VERSION.SDK_INT >= 30) listOf(
            4 to "Wi-Fi 4 (11n)", 5 to "Wi-Fi 5 (11ac)", 6 to "Wi-Fi 6 (11ax)",
        ) + (if (Build.VERSION.SDK_INT >= 33) listOf(8 to "Wi-Fi 7 (11be)") else emptyList()) else emptyList()
        val sup = std.filter { (k, _) -> runCatching { wm.isWifiStandardSupported(k) }.getOrDefault(false) }.map { it.second }
        val rows = listOfNotNull(
            yes("5 GHz") { wm.is5GHzBandSupported },
            if (Build.VERSION.SDK_INT >= 30) yes("6 GHz") { wm.is6GHzBandSupported } else null,
            yes("Wi-Fi Direct") { wm.isP2pSupported },
            sup.takeIf { it.isNotEmpty() }?.let { Row(L("Standards", "Standartlar"), wrapList(it)) },
            feature("Wi-Fi Aware", PackageManager.FEATURE_WIFI_AWARE),
            feature("Wi-Fi RTT", PackageManager.FEATURE_WIFI_RTT),
            feature("Passpoint", PackageManager.FEATURE_WIFI_PASSPOINT),
        )
        return Section(L("Wi-Fi capabilities", "Wi-Fi yetenekleri"), rows)
    }

    /** Wi-Fi ve mobil şebeke sinyali (dBm); bağlı değilse null. */
    @Suppress("DEPRECATION")
    fun signals(ctx: Context): Pair<Int?, Int?> {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val wifi = if (cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
            ctx.applicationContext.getSystemService(WifiManager::class.java).connectionInfo.rssi.takeIf { it in -126..-1 }
        } else null
        val tm = ctx.getSystemService(TelephonyManager::class.java)
        val mobile = if (Build.VERSION.SDK_INT >= 28 && tm?.simState == TelephonyManager.SIM_STATE_READY) {
            tm.signalStrength?.cellSignalStrengths?.firstOrNull()?.dbm?.takeIf { it in -150..-20 }
        } else null
        return wifi to mobile
    }

    // ---- Depolama ve bellek ----

    data class Memory(val total: Long, val available: Long, val swapTotal: Long, val swapFree: Long, val cached: Long)

    fun memory(ctx: Context): Memory {
        val info = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val meminfo = read("/proc/meminfo").orEmpty().lines().associate { line ->
            line.substringBefore(':') to (line.substringAfter(':').trim().substringBefore(' ').toLongOrNull() ?: 0L) * 1024
        }
        return Memory(info.totalMem, info.availMem, meminfo["SwapTotal"] ?: 0, meminfo["SwapFree"] ?: 0, meminfo["Cached"] ?: 0)
    }

    data class Storage(val total: Long, val available: Long)

    fun storageStats(): Storage {
        val s = StatFs(Environment.getDataDirectory().path)
        return Storage(s.totalBytes, s.availableBytes)
    }

    fun storage(ctx: Context): List<Section> {
        val s = storageStats()
        val m = memory(ctx)
        val used = m.total - m.available
        return listOf(
            Section(
                L("Internal storage", "Dahili depolama"),
                listOf(
                    Row(L("Used", "Kullanılan"), "${gb(s.total - s.available)} / ${gb(s.total)}", level((s.total - s.available) * 100.0 / s.total, 80.0, 92.0)),
                    Row(L("Free", "Boş"), gb(s.available)),
                ),
            ),
            Section(
                L("Memory (RAM)", "Bellek (RAM)"),
                listOfNotNull(
                    Row(L("Used", "Kullanılan"), "${gb(used)} / ${gb(m.total)}", level(used * 100.0 / m.total, 80.0, 92.0)),
                    Row(L("Available", "Kullanılabilir"), gb(m.available)),
                    Row(L("Cache", "Önbellek"), gb(m.cached)),
                    m.swapTotal.takeIf { it > 0 }?.let { Row("Swap / ZRAM", "${gb(m.swapTotal - m.swapFree)} / ${gb(it)}") },
                ),
            ),
        )
    }

    // ---- Pil ----

    data class Battery(val percent: Int, val status: String, val plugged: String?, val voltage: Double?, val tempC: Double?, val powerW: Double?, val currentMa: Int?, val fullMin: Int? = null, val emptyMin: Int? = null)

    fun battery(ctx: Context): Battery? {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = when (i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> L("Charging", "Şarj oluyor")
            BatteryManager.BATTERY_STATUS_DISCHARGING -> L("Discharging", "Pilde")
            BatteryManager.BATTERY_STATUS_FULL -> L("Full", "Dolu")
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> L("Not charging", "Şarj beklemede")
            else -> L("Unknown", "Bilinmiyor")
        }
        val plugged = when (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> L("Charger", "Şarj aleti")
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> L("Wireless", "Kablosuz")
            else -> null
        }
        val rawV = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        val volts = if (rawV > 100) rawV / 1000.0 else rawV.toDouble()
        val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }?.div(10.0)
        // Akım çoğu cihazda µA, bazılarında mA; işareti üreticiye göre değişir
        val raw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).takeIf { it != Int.MIN_VALUE && it != 0 }
        val ma = raw?.let { if (abs(it) < 20_000) it else it / 1000 }
        val charging = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
        val fullMin = if (charging && Build.VERSION.SDK_INT >= 28) bm.computeChargeTimeRemaining().takeIf { it > 0 }?.let { (it / 60_000).toInt() } else null
        // Bitmeye kalan: kalan µAh / anlık akım; akım ya da sayaç okunamazsa tahmin yok
        val uah = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 0 }
        val emptyMin = if (!charging && plugged == null && uah != null && ma != null) (uah.toLong() * 60 / 1000 / abs(ma)).toInt() else null
        return Battery(level, status, plugged, volts.takeIf { it > 0 }, temp, ma?.let { abs(it) / 1000.0 * volts }, ma, fullMin, emptyMin)
    }

    /** Sağlık yüzdesine göre değerlendirme: >=80 iyi, 70-79 yıpranmış, altı değişim yakın. */
    fun batteryVerdict(percent: Int): Level = if (percent >= 80) Level.OK else if (percent >= 70) Level.WARN else Level.CRIT

    /** Pil sağlığı (%): önce sistem değeri, yoksa sysfs'ten tam/tasarım kapasite oranı; okunamazsa null. */
    fun batteryHealth(ctx: Context): Int? {
        val sys = if (Build.VERSION.SDK_INT >= 34) runCatching { ctx.getSystemService(BatteryManager::class.java).getIntProperty(10) }.getOrNull()?.takeIf { it in 1..100 } else null
        fun sysfs(n: String) = runCatching { read("/sys/class/power_supply/battery/$n")?.toLong() }.getOrNull()?.takeIf { it > 0 }
        val full = sysfs("charge_full")
        val design = sysfs("charge_full_design")
        return sys ?: if (full != null && design != null) (100.0 * full / design).toInt() else null
    }

    fun batterySections(ctx: Context): List<Section> {
        val b = battery(ctx) ?: return emptyList()
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))!!
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val health = when (i.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> L("Good", "İyi") to Level.OK
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> L("Overheat", "Aşırı ısınma") to Level.CRIT
            BatteryManager.BATTERY_HEALTH_DEAD -> L("Dead", "Ölü") to Level.CRIT
            BatteryManager.BATTERY_HEALTH_COLD -> L("Cold", "Soğuk") to Level.WARN
            else -> L("Unknown", "Bilinmiyor") to Level.DIM
        }
        val charge = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 0 }
        val cycles = if (Build.VERSION.SDK_INT >= 34) i.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1).takeIf { it > 0 } else null
        val remaining = if (Build.VERSION.SDK_INT >= 28) bm.computeChargeTimeRemaining().takeIf { it > 0 } else null
        // Tam şarj kapasitesi sysfs'ten (µAh); tasarım değeri de okunursa sağlık yüzdesi çıkar
        val full = runCatching { read("/sys/class/power_supply/battery/charge_full")?.toLong() }.getOrNull()?.takeIf { it > 0 }
        val design = runCatching { read("/sys/class/power_supply/battery/charge_full_design")?.toLong() }.getOrNull()?.takeIf { it > 0 }
        val energy = runCatching { bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER) }.getOrNull()?.takeIf { it > 0 && it != Long.MIN_VALUE }
        // Android 14+ sistem değeri; geçersiz (0, MIN_VALUE) ise yok sayılır. Sabit SDK'da genel değil, değeri 10
        val BATTERY_PROPERTY_STATE_OF_HEALTH = 10
        val sysHealth = if (Build.VERSION.SDK_INT >= 34) runCatching { bm.getIntProperty(BATTERY_PROPERTY_STATE_OF_HEALTH) }.getOrNull()?.takeIf { it in 1..100 } else null
        // Sabitler SDK'da genel değil (7, 8); değer saniye cinsinden epoch, 0/yok = desteklenmiyor
        fun batDate(prop: Int) = if (Build.VERSION.SDK_INT >= 34) runCatching { bm.getIntProperty(prop) }.getOrNull()?.takeIf { it > 0 && it != Int.MIN_VALUE }
            ?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it * 1000L)) } else null
        val sysfsHealth = if (full != null && design != null) (100.0 * full / design).toInt() else null
        val best = sysHealth ?: sysfsHealth
        return listOf(
            Section(
                L("Details", "Ayrıntılar"),
                listOfNotNull(
                    Row(L("Health", "Sağlık"), health.first, health.second),
                    b.plugged?.let { Row(L("Power source", "Güç kaynağı"), it) },
                    Row(L("Technology", "Teknoloji"), i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "-"),
                    b.voltage?.let { Row(L("Voltage", "Gerilim"), "%.2f V".format(it)) },
                    b.tempC?.let { Row(L("Temperature", "Sıcaklık"), tempText(ctx, it, 1), level(it, 40.0, 45.0)) },
                    b.currentMa?.let { Row(L("Current", "Akım"), "$it mA") },
                    charge?.let { Row(L("Remaining charge", "Kalan yük"), "${it / 1000} mAh") },
                    cycles?.let { Row(L("Cycle count", "Döngü sayısı"), "$it") },
                    batDate(7)?.let { Row(L("Manufactured", "Üretim tarihi"), it) },
                    batDate(8)?.let { Row(L("First used", "İlk kullanım"), it) },
                    full?.let { Row(L("Full capacity", "Tam şarj kapasitesi"), "${it / 1000} mAh") },
                    if (full != null && design != null) (100.0 * full / design).let { Row(L("Capacity health (estimated)", "Kapasite sağlığı (tahmini)"), "%.0f%%".format(it), level(100 - it, 20.0, 30.0)) } else null,
                    sysHealth?.let { Row(L("Battery health (system)", "Pil sağlığı (sistem)"), "$it%", batteryVerdict(it)) },
                    best?.let { b -> batteryVerdict(b).let { v -> Row(L("Battery verdict", "Pil değerlendirmesi"),
                        when (v) { Level.OK -> L("good", "iyi"); Level.WARN -> L("worn", "yıpranmış"); else -> L("replace soon", "değişim yakın") } +
                            if (sysHealth == null) L(" (estimated)", " (tahmini)") else "", v) } },
                    energy?.let { Row(L("Energy counter", "Enerji sayacı"), "%.0f mWh".format(it / 1e6)) },
                    remaining?.let { Row(L("Full in", "Dolmasına"), duration(ctx, it / 1000)) },
                ),
            ),
        )
    }

    // ---- Ekran ----

    @Suppress("DEPRECATION")
    data class Screen(val width: Int, val height: Int, val inches: Double, val rates: List<Int>, val current: Int, val hdr: List<String>, val wideColor: Boolean)

    @Suppress("DEPRECATION")
    fun screen(ctx: Context): Screen {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val display: Display = if (Build.VERSION.SDK_INT >= 30) ctx.display!! else wm.defaultDisplay
        val real = DisplayMetrics().also { display.getRealMetrics(it) }
        val dm = ctx.resources.displayMetrics
        val inches = sqrt((real.widthPixels / dm.xdpi).let { it * it } + (real.heightPixels / dm.ydpi).let { it * it }).toDouble()
        val hdrTypes: IntArray = display.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
        return Screen(
            minOf(real.widthPixels, real.heightPixels), maxOf(real.widthPixels, real.heightPixels), inches,
            display.supportedModes.map { it.refreshRate.toInt() }.distinct().sortedDescending(), display.refreshRate.toInt(),
            hdrTypes.toList().mapNotNull { when (it) { 1 -> "Dolby Vision"; 2 -> "HDR10"; 3 -> "HLG"; 4 -> "HDR10+"; else -> null } },
            display.isWideColorGamut,
        )
    }

    fun display(ctx: Context): List<Section> {
        val dm = ctx.resources.displayMetrics
        val sc = screen(ctx)
        val timeout = runCatching { Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT) }.getOrNull()
        val auto = runCatching { Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE) == 1 }.getOrNull()
        return listOf(
            Section(
                L("Details", "Ayrıntılar"),
                listOfNotNull(
                    Row(L("Density", "Yoğunluk"), "${dm.densityDpi} dpi"),
                    Row("xdpi / ydpi", "%.0f / %.0f".format(dm.xdpi, dm.ydpi)),
                    Row(L("Wide color", "Geniş renk"), if (sc.wideColor) L("yes", "evet") else L("no", "hayır")),
                    auto?.let { Row(L("Brightness", "Parlaklık"), if (it) L("Adaptive", "Otomatik") else L("Manual", "Elle")) },
                    timeout?.let { Row(L("Screen timeout", "Ekran zaman aşımı"), duration(ctx, it / 1000L).takeIf { t -> it >= 60_000 } ?: "${it / 1000} " + L("s", "sn")) },
                    Row(L("Font scale", "Yazı ölçeği"), "%.2f".format(ctx.resources.configuration.fontScale)),
                ),
            ),
        )
    }

    // ---- Sıcaklık ----

    // Sıcaklık olmayan bölgeler: pil yüzdesi (soc), gerilim (vbat), akım (ibat), akım sınırlama seviyeleri (bcl, lvl)
    private val NOT_TEMPERATURE = Regex("(?i)(^socd?$|soc_|vbat|ibat|bcl|lvl|cdev|limit|current|volt|isense)")

    /** /sys/class/thermal altındaki sensörler; birçok telefonda izinsiz okunabilir. */
    fun thermalZones(dir: File = File("/sys/class/thermal"), sorted: Boolean = true): List<Pair<String, Double>> {
        // Sayfada satırlar yer değiştirmesin diye sabit sıra: thermal_zoneN numarası
        val files = dir.listFiles { f -> f.name.startsWith("thermal_zone") }.orEmpty().sortedBy { it.name.removePrefix("thermal_zone").toIntOrNull() ?: Int.MAX_VALUE }
        val zones = files.mapNotNull { zone ->
            val type = runCatching { File(zone, "type").readText().trim() }.getOrNull() ?: return@mapNotNull null
            if (NOT_TEMPERATURE.containsMatchIn(type)) return@mapNotNull null
            // Kapalı bölgeler eski ya da sahte değer gösterir
            if (runCatching { File(zone, "mode").readText().trim() }.getOrNull() == "disabled") return@mapNotNull null
            val raw = runCatching { File(zone, "temp").readText().trim().toDouble() }.getOrNull() ?: return@mapNotNull null
            type to raw
        }
        // Çoğu telefon sıcaklığı mili-derece yazar (42500 = 42,5 °C). Çoğunluk böyleyse küçük ham değerler
        // sıcaklık değildir (yüzde, seviye vb.) ve atlanır.
        val milli = zones.count { abs(it.second) >= 1000 } * 2 > zones.size
        val result = zones.mapNotNull { (type, raw) ->
            val c = when {
                milli -> if (abs(raw) >= 1000) raw / 1000 else return@mapNotNull null
                abs(raw) > 200 -> raw / 10
                else -> raw
            }
            if (c in 5.0..110.0) type to c else null
        }
        return if (sorted) result.sortedByDescending { it.second } else result
    }

    fun thermalStatus(ctx: Context): Pair<String, Level>? {
        if (Build.VERSION.SDK_INT < 29) return null
        return when (ctx.getSystemService(PowerManager::class.java).currentThermalStatus) {
            0 -> L("normal", "normal") to Level.OK
            1 -> L("light", "hafif") to Level.OK
            2 -> L("moderate", "ılık") to Level.WARN
            3 -> L("severe", "sıcak") to Level.CRIT
            else -> L("critical", "kritik") to Level.CRIT
        }
    }

    fun thermal(ctx: Context): List<Section> {
        val zones = thermalZones()
        val status = thermalStatus(ctx)
        val headroom = if (Build.VERSION.SDK_INT >= 30) ctx.getSystemService(PowerManager::class.java).getThermalHeadroom(0).takeIf { !it.isNaN() } else null
        return listOf(
            Section(
                L("Summary", "Özet"),
                listOfNotNull(
                    status?.let { Row(L("Thermal state", "Isınma durumu"), it.first, it.second) },
                    headroom?.let { Row(L("Headroom", "Isınma payı"), "%%%d".format(((1 - it) * 100).toInt().coerceIn(0, 100)), level(it * 100.0, 70.0, 90.0)) },
                    zones.takeIf { it.isNotEmpty() }?.let { z ->
                        Row(L("Max / Min / Avg", "Max / Min / Ort"), "%s / %s / %s".format(tempText(ctx, z.first().second, 1), tempText(ctx, z.last().second, 1), tempText(ctx, z.map { it.second }.average(), 1)), level(z.first().second, 45.0, 55.0))
                    },
                    battery(ctx)?.tempC?.let { Row(L("Battery", "Pil"), tempText(ctx, it, 1), level(it, 40.0, 45.0)) },
                ),
            ),
        )
    }

    // ---- Sensörler ----

    class Sens(val type: String, val name: String, val vendor: String, val detail: String, val rawType: Int = -1, val trigger: Boolean = false)

    private fun sensorType(t: Int) = when (t) {
        Sensor.TYPE_ACCELEROMETER -> "accelerometer"; Sensor.TYPE_GYROSCOPE -> "gyroscope"
        Sensor.TYPE_MAGNETIC_FIELD -> "magnetometer"; Sensor.TYPE_PRESSURE -> "barometer"
        Sensor.TYPE_LIGHT -> "light"; Sensor.TYPE_PROXIMITY -> "proximity"
        Sensor.TYPE_RELATIVE_HUMIDITY -> "humidity"; Sensor.TYPE_AMBIENT_TEMPERATURE -> "ambient temp"
        Sensor.TYPE_GRAVITY -> "gravity"; Sensor.TYPE_ROTATION_VECTOR -> "rotation vector"
        Sensor.TYPE_STEP_COUNTER -> "step counter"; Sensor.TYPE_HEART_RATE -> "heart rate"
        else -> "type $t"
    }

    // Sensör listesi sabit; sayfa her saniye yenilense de bir kez okunur
    @Volatile private var sensorCache: List<Sens>? = null

    fun sensorList(ctx: Context): List<Sens> = sensorCache ?: runCatching {
        ctx.getSystemService(SensorManager::class.java).getSensorList(Sensor.TYPE_ALL).map { s ->
            val hz = s.minDelay.takeIf { it > 0 }?.let { ", %.0f Hz".format(1e6 / it) } ?: ""
            Sens(sensorType(s.type), s.name, s.vendor, "%s, %s, %.2g mA%s".format(s.vendor, "±%.4g".format(s.maximumRange) + ", res %.3g".format(s.resolution), s.power, hz), s.type, s.reportingMode == Sensor.REPORTING_MODE_ONE_SHOT || s.reportingMode == Sensor.REPORTING_MODE_SPECIAL_TRIGGER)
        }
    }.getOrDefault(emptyList()).also { sensorCache = it }

    fun sensors(ctx: Context): List<Section> {
        val all = sensorList(ctx)
        if (all.isEmpty()) return listOf(Section(L("Sensors", "Sensörler"), listOf(Row(L("this device reports no sensors", "bu cihaz sensör bildirmiyor"), ""))))
        return all.groupBy { it.type }.map { (type, list) ->
            Section(type, list.map {
                val live = if (it.trigger) L("trigger", "tetik sensörü") else SensorLive.text(it.rawType, AppPrefs.fahrenheit(ctx))
                Row(it.name, if (live == null) it.detail else "$live · ${it.detail}", tap = { SensorUi.tap(ctx, it) })
            })
        }
    }
}

/** Sensörler sekmesi görünürken dinlenen son değerler; sekme kapanınca dinleyici de kapanır. */
object SensorLive {
    private class Entry(val type: Int, val max: Float, val v: FloatArray)
    private val last = java.util.concurrent.ConcurrentHashMap<Int, Entry>()
    private val hist = HashMap<Int, java.util.ArrayDeque<SensorMath.Sample>>()
    private var sm: SensorManager? = null
    private val listener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            last[e.sensor.type] = Entry(e.sensor.type, e.sensor.maximumRange, e.values.clone())
            synchronized(hist) { SensorMath.push(hist.getOrPut(e.sensor.type) { java.util.ArrayDeque() }, SensorMath.Sample(e.timestamp, e.values.clone())) }
        }
        override fun onAccuracyChanged(s: Sensor, a: Int) {}
    }

    // Tür başına tutulur: wake-up kopyaları ve aynı türün diğer sensörleri de aynı değeri gösterir
    fun text(type: Int, fahrenheit: Boolean = false): String? = if (type < 0) null else last[type]?.let { format(it.type, it.v, it.max, fahrenheit) } ?: "…"

    fun history(type: Int): List<SensorMath.Sample> = synchronized(hist) { hist[type]?.toList() ?: emptyList() }
    fun maxRange(type: Int) = last[type]?.max ?: 0f

    // Kayıt/bırakma ve olaylar ayrı iş parçacığında: ana iş parçacığı sensör akışıyla ve sistem çağrılarıyla kasılmasın.
    // Tek iş parçacığı sırayı korur; sm yalnızca orada okunur/yazılır
    private val handler by lazy { Handler(HandlerThread("sensor-live").apply { start() }.looper) }

    // fast: ayrıntı ekranında grafik akıcı olsun; only: yalnızca bu tür (ayrıntı ekranı)
    fun start(ctx: Context, fast: Boolean = false, only: Int? = null) {
        val app = ctx.applicationContext
        handler.post {
            if (sm != null) return@post
            val m = app.getSystemService(SensorManager::class.java) ?: return@post
            sm = m
            // Türü başına yalnızca ilk sürekli, wake-up olmayan sensör: pil için
            m.getSensorList(Sensor.TYPE_ALL).filter {
                (only == null || it.type == only) && !it.isDynamicSensor && !it.isWakeUpSensor && it.type != Sensor.TYPE_HEART_RATE &&
                    (it.reportingMode == Sensor.REPORTING_MODE_CONTINUOUS || it.reportingMode == Sensor.REPORTING_MODE_ON_CHANGE)
            }.distinctBy { it.type }.forEach { runCatching { m.registerListener(listener, it, if (fast) SensorManager.SENSOR_DELAY_UI else SensorManager.SENSOR_DELAY_NORMAL, handler) } }
        }
    }

    fun stop() {
        handler.post {
            sm?.unregisterListener(listener)
            sm = null
            last.clear()
            synchronized(hist) { hist.clear() }
        }
    }

    fun format(type: Int, v: FloatArray, maxRange: Float, fahrenheit: Boolean = false): String {
        fun f(fmt: String, n: Int) = (0 until minOf(n, v.size)).joinToString(" ") { fmt.format(v[it]) }
        return when (type) {
            Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION -> f("%.1f", 3) + " m/s²"
            Sensor.TYPE_GYROSCOPE -> f("%.2f", 3) + " rad/s"
            Sensor.TYPE_MAGNETIC_FIELD -> f("%.0f", 3) + " µT"
            Sensor.TYPE_LIGHT -> "%.0f lux".format(v[0])
            Sensor.TYPE_PROXIMITY -> when {
                v[0] >= maxRange -> L("far", "uzak")
                v[0] == 0f -> L("near", "yakın")
                else -> "%.1f cm".format(v[0])
            }
            Sensor.TYPE_PRESSURE -> "%.1f hPa, %.0f m".format(v[0], SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, v[0]))
            Sensor.TYPE_RELATIVE_HUMIDITY -> "%.0f %%".format(v[0])
            Sensor.TYPE_AMBIENT_TEMPERATURE -> tempText(fahrenheit, v[0].toDouble(), 1)
            Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GAME_ROTATION_VECTOR -> f("%.2f", 3)
            Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR -> "%.0f steps".format(v[0])
            else -> f("%.2f", 3)
        }
    }
}
