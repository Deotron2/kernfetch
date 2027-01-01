package com.deotron.konsolwidget

import android.bluetooth.BluetoothManager
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.os.BatteryManager
import android.provider.MediaStore
import android.telephony.TelephonyManager
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.biometrics.BiometricPrompt
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import android.net.wifi.WifiManager
import android.os.Build
import android.os.CancellationSignal
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.sin

/**
 * Terminaldeki `test` komutunun donanım testleri. Yeni test: ALL'a tek girdi (ad, simge, açıklama) eklemek yeter.
 * Donanım yoksa FAIL değil SKIP (Waydroid, tablet). Sonuçlar yalnızca bellekte.
 */
val NONE_TAG get() = L("[none]", "[yok]")

object Tests {
    enum class Kind { PASS, FAIL, SKIP, TIMEOUT }
    class Result(val kind: Kind, val note: String = "")

    /** Son sonuçlar (bellekte); sekme ve rapor okur. Durum nesnesi: terminalden dönünce sekme kendiliğinden yenilenir. */
    object TestResults {
        class Entry(val result: Result, val time: Long)
        val map = mutableStateMapOf<String, Entry>()
        fun put(name: String, r: Result) { map[name] = Entry(r, System.currentTimeMillis()) }
    }

    /** Testin kullanıcıyla konuşma yolu (terminal ekranı sağlar). */
    interface Io {
        fun print(line: String)
        /** y/n sorusu; ^C beklerken iptal eder. */
        suspend fun ask(question: String): Boolean
        /** Ses tuşu kodları; yalnızca grabKeys(true) iken dolar. */
        val keys: Channel<Int>
        /** Ses tuşlarını yakalar ve tüketir (yoksa sistem sesi değişir). */
        fun grabKeys(on: Boolean)
        /** `test all` satırları arasında ekran sunumu için kısa bekleme (daktilo etkisi); varsayılan yok. */
        suspend fun lineDelay() {}
        /** Tam ekran test katmanını açar; katman kapanınca döner. Not: ölçüm sonucu, atlandıysa null. */
        suspend fun fullscreen(kind: ScreenKind): String?
        /** Dış etkinliği açar; sonuç kodu, başlatılamazsa null. */
        suspend fun launch(intent: Intent): Int?
        /** Canlı blok: ilk çağrıda eklenir, sonrakilerde yerinde değişir; iş bitince kalır. */
        fun live(lines: List<String>)
    }

    class Test(val name: String, val glyph: String, val desc: () -> String, val available: (Context) -> Boolean, val timeoutMs: Long = 15_000, val heavy: Boolean = false, val run: suspend (Context, Io) -> Result)

    /** Son pencere verimi ilk pencereye oranı (%); ilk pencere boşsa kısılma sayılmaz. */
    fun sustainedPercent(first: Long, last: Long): Int = if (first <= 0) 100 else (last * 100 / first).toInt()

    private val CPU_ZONE = Regex("(?i)cpu|soc|pkg|package|tcpu|cluster|big|little|core")
    // "pa" (güç yükselteci) ayrı sözcük olmalı, yoksa "package" da elenir
    private val NOT_CPU_ZONE = Regex("(?i)pci|acpi|iwl|wifi|nvme|ssd|gpu|vram|tgvr|tcvr|battery|charger|skin|ambient|modem|(^|[-_])pa([-_\\d]|$)")

    /** İşlemci sıcaklığı: işlemciyle ilgili ısı bölgelerinin en yükseği; mantıksız (0..110 dışı) okumalar yok sayılır. */
    fun cpuTemp(zones: List<Pair<String, Double>>): Double? =
        zones.filter { CPU_ZONE.containsMatchIn(it.first) && !NOT_CPU_ZONE.containsMatchIn(it.first) && it.second in 0.0..110.0 }.maxOfOrNull { it.second }

    /** Geçici sahte değer testi kesmesin: ardışık iki örnek de sıcaksa durdurulur. */
    fun overheated(prev: Boolean, now: Boolean) = prev && now

    /** Değerleri lo..hi aralığında ▁..█ karakterlerine çevirir; NaN atlanır, aralık boşsa ortadaki ▄. */
    fun spark(values: List<Double>, lo: Double, hi: Double): String = values.filter { !it.isNaN() }.map {
        if (hi > lo) "▁▂▃▄▅▆▇█"[((it - lo) / (hi - lo) * 7).coerceIn(0.0, 7.0).toInt()] else '▄'
    }.joinToString("")

    private const val STRESS_BATTERY_MAX = 45.0 // °C
    private const val STRESS_CPU_MAX = 90.0 // °C

    private fun pass(note: String = "") = Result(Kind.PASS, note)
    private fun fail(note: String = "") = Result(Kind.FAIL, note)
    private fun skip(note: String) = Result(Kind.SKIP, note)
    private fun yn(ok: Boolean) = if (ok) pass() else fail(L("you said no", "hayır dedin"))

    private fun sensor(ctx: Context, type: Int) = ctx.getSystemService(SensorManager::class.java)?.getDefaultSensor(type)

    /** Sensör değerleri akışı; toplayan bitince dinleyici kapanır. */
    private fun values(ctx: Context, s: Sensor) = callbackFlow {
        val sm = ctx.getSystemService(SensorManager::class.java)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { trySend(e.values[0]) }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        sm.registerListener(l, s, SensorManager.SENSOR_DELAY_NORMAL)
        awaitClose { sm.unregisterListener(l) }
    }

    /** Takılı → çıkarıldı → takıldı döngüsünü bekler (zaman aşımını çağıran uygular). */
    private suspend fun replug(io: Io, isIn: () -> Boolean, plugMsg: String, unplugMsg: String) {
        if (isIn()) {
            io.print(unplugMsg)
            while (isIn()) delay(500)
        }
        io.print(plugMsg)
        while (!isIn()) delay(500)
    }

    private fun plugged(ctx: Context) =
        ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0

    private val HEADSET_TYPES = buildMap {
        put(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, "wired headphones")
        put(AudioDeviceInfo.TYPE_WIRED_HEADSET, "wired headset")
        put(AudioDeviceInfo.TYPE_USB_HEADSET, "USB headset")
        put(AudioDeviceInfo.TYPE_USB_DEVICE, "USB audio")
        put(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Bluetooth A2DP")
        if (Build.VERSION.SDK_INT >= 31) put(AudioDeviceInfo.TYPE_BLE_HEADSET, "BLE headset")
    }

    private fun headset(ctx: Context) =
        ctx.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in HEADSET_TYPES }

    /** Sistem uygulamasını açar (izin istemeden); açılamazsa SKIP, iptal edilirse SKIP. */
    private suspend fun external(io: Io, intent: Intent, done: String): Result =
        when (io.launch(intent)) {
            null -> skip(L("no app for this", "bunun için uygulama yok"))
            Activity.RESULT_OK -> pass(done)
            else -> skip(L("cancelled", "iptal edildi"))
        }

    fun torchId(cm: CameraManager) = cm.cameraIdList.firstOrNull {
        cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
    }

    /** 440 Hz tonu ~1 sn yalnızca bir kanaldan çalar (stereo PCM; öbür kanal sessiz). */
    private suspend fun playOneChannel(left: Boolean) {
        val rate = 16000
        val pcm = ShortArray(rate * 2) { if ((it % 2 == 0) == left) (sin(2 * Math.PI * 440 * (it / 2) / rate) * 12000).toInt().toShort() else 0 }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(pcm.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            delay(1200)
        } finally {
            track.release()
        }
    }

    val ALL = listOf(
        // y/n sorulan testlerde cevap süresi de sayılır
        Test("flashlight", "☼", { L("torch blinks 3 s", "fener 3 sn yanar") }, { it.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH) }, 60_000) { ctx, io ->
            val cm = ctx.getSystemService(CameraManager::class.java)
            val id = torchId(cm)
            if (id == null) skip(L("no flash", "flaş yok")) else try {
                cm.setTorchMode(id, true)
                io.print(L("flashlight on for 3 s", "fener 3 sn yanacak"))
                delay(3000)
                cm.setTorchMode(id, false)
                yn(io.ask(L("did the flashlight turn on?", "fener yandı mı?")))
            } catch (e: CameraAccessException) {
                skip(L("camera busy or unavailable", "kamera meşgul ya da yok"))
            } finally {
                runCatching { cm.setTorchMode(id, false) }
            }
        },
        Test("loudspeaker", "♪", { L("plays a tone", "ses çalar") }, { true }, 60_000) { ctx, io ->
            // Sistem sesine dokunulmaz: kapalıysa yalnızca uyarılır
            if (ctx.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
                skip(L("media volume is off", "ses kapalı"))
            else {
                val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80) }.getOrNull()
                if (tone == null) skip(L("no audio output", "ses çıkışı yok")) else try {
                    tone.startTone(ToneGenerator.TONE_DTMF_5, 1500)
                    delay(1600)
                    yn(io.ask(L("did you hear a beep?", "bip sesi duydun mu?")))
                } finally {
                    tone.release()
                }
            }
        },
        Test("speakers", "⇆", { L("tone left, then right", "ses önce solda, sonra sağda") }, { true }, 90_000) { ctx, io ->
            // Sistem sesine dokunulmaz: kapalıysa yalnızca uyarılır
            if (ctx.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC) == 0) skip(L("media volume is off", "ses kapalı"))
            else {
                io.print(L("a tone plays on the left side only", "ses yalnızca sol taraftan çalacak"))
                playOneChannel(true)
                if (!io.ask(L("did you hear it from the left?", "sol taraftan mı duydun?"))) fail("left")
                else {
                    io.print(L("now the right side only", "şimdi yalnızca sağ taraftan"))
                    playOneChannel(false)
                    if (io.ask(L("did you hear it from the right?", "sağ taraftan mı duydun?"))) pass() else fail("right")
                }
            }
        },
        Test("proximity", "◉", { L("cover the sensor", "sensörü kapat") }, { sensor(it, Sensor.TYPE_PROXIMITY) != null }) { ctx, io ->
            val s = sensor(ctx, Sensor.TYPE_PROXIMITY)!!
            io.print(L("cover the proximity sensor, then uncover it", "yakınlık sensörünü kapat, sonra aç"))
            var near = false
            values(ctx, s).first { v -> if (v < s.maximumRange) near = true; near && v >= s.maximumRange }
            pass()
        },
        Test("light", "☉", { L("light sensor reacts", "ışık sensörü tepki verir") }, { sensor(it, Sensor.TYPE_LIGHT) != null }) { ctx, io ->
            val s = sensor(ctx, Sensor.TYPE_LIGHT)!!
            io.print(L("cover the light sensor or shine a light on it", "ışık sensörünü kapat ya da ışık tut"))
            var base: Float? = null
            values(ctx, s).first { v -> val b = base ?: v.also { base = v }; abs(v - b) > maxOf(10f, b * 0.5f) }
            pass()
        },
        Test("volume", "⇅", { L("press volume keys", "ses tuşlarına bas") }, { true }) { _, io ->
            io.print(L("press volume up and down", "ses tuşlarına yukarı ve aşağı bas"))
            io.grabKeys(true)
            try {
                var up = false
                var down = false
                for (k in io.keys) {
                    if (k == KeyEvent.KEYCODE_VOLUME_UP) up = true else down = true
                    if (up && down) break
                }
                pass()
            } finally {
                io.grabKeys(false)
            }
        },
        // Renkleri dokunuşla gezmek 15 sn'den uzun sürebilir
        Test("display", "▣", { L("full-screen colors", "tam ekran renkler") }, { true }, 180_000) { _, io ->
            io.fullscreen(ScreenKind.COLORS)
            yn(io.ask(L("dead pixels or stains? (y = none)", "ölü piksel ya da leke var mı? (y = yok)")))
        },
        Test("whitebalance", "◐", { L("white, black, gray", "beyaz, siyah, gri") }, { true }, 180_000) { _, io ->
            io.fullscreen(ScreenKind.WHITE_BALANCE)
            yn(io.ask(L("tones consistent? (y = yes)", "tonlar tutarlı mı? (y = evet)")))
        },
        Test("grayscale", "▤", { L("32 gray steps", "32 kademe gri") }, { true }, 180_000) { _, io ->
            io.fullscreen(ScreenKind.GRAYSCALE)
            yn(io.ask(L("all steps distinguishable? (y = yes)", "tüm kademeler ayırt ediliyor mu? (y = evet)")))
        },
        Test("touch", "▦", { L("touch every cell", "her hücreye dokun") }, { true }, 180_000) { _, io ->
            if (io.fullscreen(ScreenKind.TOUCH) != null) pass() else fail("incomplete")
        },
        Test("multitouch", "⁙", { L("simultaneous fingers", "eşzamanlı parmak") }, { true }, 180_000) { _, io ->
            io.fullscreen(ScreenKind.MULTITOUCH)?.let { pass("max $it points") } ?: skip(L("no touch", "dokunuş yok"))
        },
        Test("touchrate", "∿", { L("touch sampling rate", "dokunma örnekleme hızı") }, { true }, 180_000) { _, io ->
            io.fullscreen(ScreenKind.TOUCHRATE)?.let { pass("~$it Hz") } ?: skip(L("no samples", "örnek yok"))
        },
        Test("refresh", "⟳", { L("measure the real display refresh rate", "gerçek ekran yenileme hızını ölç") }, { true }, 60_000) { _, io ->
            val m = io.fullscreen(ScreenKind.REFRESH)?.split(";")?.mapNotNull { it.split("=").takeIf { p -> p.size == 2 }?.let { p -> p[0] to p[1] } }?.toMap()
            val avg = m?.get("avg")?.toIntOrNull()
            val req = m?.get("req")?.toIntOrNull()
            val granted = m?.get("granted")?.toIntOrNull() ?: 0
            if (m == null || avg == null || req == null || avg <= 0) skip(L("no frames", "kare ölçülemedi")) else {
                m["res"]?.takeIf { it.isNotEmpty() }?.let { io.print(L("$req Hz mode is at a different resolution ($it)", "$req Hz modu başka çözünürlükte ($it)")) }
                io.print("modes: ${m["list"]} Hz")
                io.print("mode ${m["was"]} -> $granted Hz (id ${m["id"]}), 1% low ${m["low"]} Hz, ${m["drop"]} dropped")
                val note = "avg $avg of $req Hz; granted $granted"
                if (avg >= req * 0.9) pass(note) else {
                    io.print(refreshDiag(req, granted))
                    fail(note)
                }
            }
        },
        // Yalnızca adaptör var mı: BLUETOOTH_CONNECT izni istenmez
        Test("bluetooth", "ᛒ", { L("adapter on and visible", "adaptör açık mı") }, { it.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH) }) { ctx, io ->
            val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
            if (adapter == null) skip(L("no adapter", "adaptör yok")) else {
                val on = runCatching { adapter.isEnabled }.getOrNull()
                io.print(L("adapter present, ", "adaptör var, ") + when (on) { true -> L("on", "açık"); false -> L("off", "kapalı"); null -> L("state unknown", "durum bilinmiyor") })
                pass()
            }
        },
        Test("vibration", "≋", { L("motor buzzes", "titreşim motoru") }, { it.getSystemService(Vibrator::class.java)?.hasVibrator() == true }, 60_000) { ctx, io ->
            val v = ctx.getSystemService(Vibrator::class.java)
            try {
                v.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
                delay(600)
                yn(io.ask(L("did the phone vibrate?", "telefon titredi mi?")))
            } finally {
                v.cancel()
            }
        },
        Test("earpiece", "✆", { L("tone in the earpiece", "ahizeden ses") }, { true }, 60_000) { ctx, io ->
            val am = ctx.getSystemService(AudioManager::class.java)
            val ear = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            val vol = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            io.print(L("call vol $vol/${am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)}, earpiece ${if (ear == null) "no" else "yes"}",
                "arama sesi $vol/${am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)}, ahize ${if (ear == null) "yok" else "var"}"))
            // Sistem sesine dokunulmaz: kapalıysa yalnızca uyarılır
            if (ear == null) skip(L("no earpiece", "ahize yok"))
            else if (vol == 0) skip(L("turn the call volume up", "arama sesini aç"))
            else {
                val oldMode = am.mode
                var track: AudioTrack? = null
                try {
                    io.print(L("keep the phone away from your ear", "telefonu kulağına yaklaştırma"))
                    am.mode = AudioManager.MODE_IN_COMMUNICATION
                    am.isSpeakerphoneOn = false
                    if (Build.VERSION.SDK_INT >= 31 && !am.setCommunicationDevice(ear)) io.print(L("earpiece route refused", "ahize yönlendirmesi reddedildi"))
                    val rate = 16000
                    val pcm = ShortArray(rate) { (sin(2 * Math.PI * 440 * it / rate) * 12000).toInt().toShort() }
                    track = AudioTrack.Builder()
                        .setAudioAttributes(AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(pcm.size * 2)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build()
                    track.write(pcm, 0, pcm.size)
                    track.setPreferredDevice(ear)
                    track.play()
                    delay(1200)
                    yn(io.ask(L("did you hear a beep from the earpiece?", "ahizeden bip sesi duydun mu?")))
                } finally {
                    track?.release()
                    if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
                    am.mode = oldMode
                }
            }
        },
        // Parmak izi verisi uygulamaya gelmez; yalnızca sistem penceresi sonucu bildirir
        Test("fingerprint", "◎", { L("sensor scan", "parmak izi okuma") }, { Build.VERSION.SDK_INT >= 28 && it.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) }) { ctx, io ->
            if (Build.VERSION.SDK_INT < 28) skip(L("needs Android 9", "Android 9 gerekir")) else {
                val cancel = CancellationSignal()
                try {
                    io.print(L("touch the fingerprint sensor", "parmak izi sensörüne dokun"))
                    suspendCancellableCoroutine { cont ->
                        val exec = ctx.mainExecutor
                        BiometricPrompt.Builder(ctx)
                            .setTitle(ctx.getString(R.string.app_name))
                            .setNegativeButton(L("cancel", "iptal"), exec) { _, _ -> if (cont.isActive) cont.resume(fail(L("cancelled", "iptal edildi"))) {} }
                            .build()
                            .authenticate(cancel, exec, object : BiometricPrompt.AuthenticationCallback() {
                                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) {
                                    if (cont.isActive) cont.resume(pass()) {}
                                }
                                override fun onAuthenticationError(code: Int, msg: CharSequence?) {
                                    // 11 = kayıtlı parmak izi yok
                                    if (cont.isActive) cont.resume(if (code == 11) skip(L("no fingerprint enrolled", "kayıtlı parmak izi yok")) else fail(msg?.toString() ?: "")) {}
                                }
                            })
                    }
                } finally {
                    cancel.cancel()
                }
            }
        },
        // Anlık yoklama: yapışkan yayın izin istemez, alıcı sızıntısı da olmaz
        Test("charger", "ϟ", { L("plug in the charger", "şarj kablosunu tak") }, { it.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) != null }, 60_000) { ctx, io ->
            replug(io, { plugged(ctx) != 0 },
                L("plug in the charger", "şarj kablosunu tak"),
                L("unplug the charger, then plug it back in", "kabloyu çıkar, sonra tekrar tak"))
            delay(1000) // akım otursun
            val bm = ctx.getSystemService(BatteryManager::class.java)
            val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val src = when (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
                BatteryManager.BATTERY_PLUGGED_AC -> "AC"
                BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
                else -> "?"
            }
            val ma = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) / 1000
            val v = (i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000.0
            pass("$src, $ma mA, ${"%.2f".format(v)} V")
        },
        Test("sim", "▭", { L("SIM card state", "SIM kart durumu") }, { it.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) }) { ctx, _ ->
            when (ctx.getSystemService(TelephonyManager::class.java).simState) {
                TelephonyManager.SIM_STATE_READY -> pass("ready")
                TelephonyManager.SIM_STATE_ABSENT -> fail("no SIM")
                TelephonyManager.SIM_STATE_PIN_REQUIRED, TelephonyManager.SIM_STATE_PUK_REQUIRED -> pass("locked")
                TelephonyManager.SIM_STATE_NOT_READY -> skip(L("SIM not ready", "SIM hazır değil"))
                else -> skip(L("SIM state unknown", "SIM durumu bilinmiyor"))
            }
        },
        // SSID okunmaz: konum izni gerekir
        @Suppress("DEPRECATION")
        Test("wifi", "≈", { L("signal, band and speed", "sinyal, bant ve hız") }, { it.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI) }) { ctx, _ ->
            val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
            val rssi = if (wm == null || !wm.isWifiEnabled) null else Info.signals(ctx).first
            if (wm == null || !wm.isWifiEnabled) skip(L("Wi-Fi is off", "Wi-Fi kapalı"))
            else if (rssi == null) skip("not connected")
            else {
                val info = wm.connectionInfo
                val band = when { info.frequency < 3000 -> "2.4"; info.frequency < 5925 -> "5"; else -> "6" }
                val std = if (Build.VERSION.SDK_INT >= 30) when (info.wifiStandard) { 4 -> ", Wi-Fi 4"; 5 -> ", Wi-Fi 5"; 6 -> ", Wi-Fi 6"; 8 -> ", Wi-Fi 7"; else -> "" } else ""
                pass("$rssi dBm, $band GHz, ${info.linkSpeed} Mbps$std" + if (rssi >= -75) "" else ", weak")
            }
        },
        // Info.signals izinsiz okur; operatör adı da izinsiz
        Test("cellular", "▂", { L("mobile signal strength", "mobil sinyal gücü") }, { it.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) }) { ctx, _ ->
            val tm = ctx.getSystemService(TelephonyManager::class.java)
            if (tm.simState != TelephonyManager.SIM_STATE_READY) skip(L("no SIM", "SIM yok"))
            else Info.signals(ctx).second?.let { pass("$it dBm, " + tm.networkOperatorName.orEmpty().ifBlank { "?" }) } ?: skip("signal not readable")
        },
        // Yalnızca adaptör var mı: etiket okunmaz
        Test("nfc", "⌁", { L("adapter on or off", "adaptör açık mı") }, { it.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC) }) { ctx, io ->
            val adapter = runCatching { NfcAdapter.getDefaultAdapter(ctx) }.getOrNull()
            if (adapter == null) skip(L("no adapter", "adaptör yok")) else {
                val on = adapter.isEnabled
                io.print(L("adapter present, ", "adaptör var, ") + if (on) L("on", "açık") else L("off", "kapalı"))
                pass(if (on) "present, on" else "present, off")
            }
        },
        Test("headphones", "∩", { L("plug in headphones", "kulaklığı tak") }, { true }, 60_000) { ctx, io ->
            replug(io, { headset(ctx) != null },
                L("plug in headphones", "kulaklığı tak"),
                L("unplug the headphones, then plug them back in", "kulaklığı çıkar, sonra tekrar tak"))
            pass(HEADSET_TYPES[headset(ctx)?.type] ?: "")
        },
        // Dış etkinlik: izin gerekmez, kayıt/fotoğraf uygulamaya gelmez (dönen küçük resim/Uri yok sayılır)
        Test("camera", "◘", { L("take a photo with the system camera", "sistem kamerasıyla fotoğraf çek") }, { it.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }, 120_000) { _, io ->
            io.print(L("opening the camera, take a photo", "kamera açılıyor, fotoğraf çek"))
            external(io, Intent(MediaStore.ACTION_IMAGE_CAPTURE), "photo taken")
        },
        Test("microphone", "♫", { L("record with the system recorder", "sistem kaydedicisiyle kayıt yap") }, { it.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE) }, 120_000) { _, io ->
            io.print(L("opening the recorder, record a few seconds", "kaydedici açılıyor, birkaç sn kayıt yap"))
            external(io, Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION), "recorded")
        },
        // Ağır test: `test all` çalıştırmaz. Pil 45 °C ya da işlemci 90 °C olursa kendiliğinden durur
        Test("stress", "▲", { L("heavy CPU load, checks throttling (heavy)", "ağır CPU yükü, kısılmayı ölçer (ağır)") }, { true }, 90_000, heavy = true) { ctx, io ->
            io.print(L("heavy test: phone heats up, stops at 45 °C or ^C", "ağır test: telefon ısınır, 45 °C'de ya da ^C ile durur"))
            val fahrenheit = AppPrefs.fahrenheit(ctx)
            // İşlemci sıcaklığı hızlı değişir; okunamazsa pil sıcaklığına düşülür
            fun temps() = Info.battery(ctx)?.tempC to Tests.cpuTemp(Info.thermalZones())
            val (bat0, cpu0) = temps()
            val startTemp = cpu0 ?: bat0
            val freqs = mutableListOf<Double>()
            val tempHist = mutableListOf<Double>()
            val perfs = mutableListOf<Double>()
            var freqTop = 0.0
            val ops = AtomicLong()
            var first = 0L
            var last = 0L
            var prev = 0L
            var endTemp = startTemp
            var hot = false
            var prevHot = false
            // coroutineScope iptalde (^C, zaman aşımı) tüm işçileri de iptal eder
            run {
                coroutineScope {
                    repeat(Runtime.getRuntime().availableProcessors()) {
                        launch(Dispatchers.Default) {
                            // Arayüz iş parçacığı aç kalmasın: işçiler arka plan önceliğinde
                            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                            var x = 1L
                            while (true) {
                                repeat(100_000) { x = x * 6364136223846793005L + 1442695040888963407L }
                                if (x == 0L) ops.incrementAndGet() // sonucu kullan ki döngü derleyicice silinmesin
                                ops.addAndGet(100_000)
                                ensureActive()
                            }
                        }
                    }
                    for (w in 1..15) {
                        delay(3000)
                        val n = ops.get()
                        last = n - prev
                        prev = n
                        if (w == 1) first = last
                        val (bat, cpu) = temps()
                        val c = cpu ?: bat
                        if (c != null) endTemp = c
                        val cores = Info.cores()
                        val mhz = cores.mapNotNull { it.currentMhz }.maxOrNull()
                        val pctNow = sustainedPercent(first, last)
                        if (mhz != null) { freqs += mhz.toDouble(); if (w == 1) freqTop = mhz.toDouble() }
                        if (c != null) tempHist += c
                        perfs += pctNow.toDouble()
                        val summary = "${w * 3}s " + (cpu?.let { "cpu " + tempText(ctx, it) + " " } ?: "") + (bat?.let { "bat " + tempText(ctx, it) + " " } ?: "") +
                            (mhz?.let { "%.1fG ".format(it / 1000.0) } ?: "") + "$pctNow%"
                        val perCore = cores.filter { it.currentMhz != null && it.maxMhz != null }.take(32).map { it.currentMhz!!.toDouble() / it.maxMhz!! }
                        io.live(listOfNotNull(
                            if (freqs.isNotEmpty()) "freq " + spark(freqs, 0.0, freqTop) else null,
                            if (startTemp != null) "temp " + spark(tempHist, startTemp, startTemp + 40) else null,
                            "perf " + spark(perfs, 0.0, 100.0),
                            summary.take(40),
                            if (perCore.isNotEmpty()) ("cores " + spark(perCore, 0.0, 1.0)).take(40) else null,
                        ))
                        val nowHot = (bat != null && bat >= STRESS_BATTERY_MAX) || (cpu != null && cpu >= STRESS_CPU_MAX)
                        if (overheated(prevHot, nowHot)) { hot = true; break }
                        prevHot = nowHot
                    }
                    coroutineContext.cancelChildren()
                }
            }
            val pct = sustainedPercent(first, last)
            val rise = if (startTemp != null && endTemp != null) (endTemp!! - startTemp).let { if (fahrenheit) it * 9 / 5 else it } else null
            if (hot) skip(L("stopped: too hot", "durdu: çok sıcak"))
            else if (pct >= 80) pass("$pct% sustained" + (rise?.let { ", %+.1f°%s".format(it, if (fahrenheit) "F" else "C") } ?: ""))
            else fail("throttled to $pct%")
        },
    )

    private fun available(ctx: Context, t: Test) = runCatching { t.available(ctx) }.getOrDefault(false)

    /** `test` listesi: komut adı ve cihazda olmayanlar için [yok]/[none]. */
    fun listing(ctx: Context) = listOf("usage: test <name> | test all") + ALL.map { it.name.padEnd(13) + if (available(ctx, it)) "" else NONE_TAG }

    /** Test sayfasının satırları: komut ve görünen metin; en üstte `test all`. */
    fun rows(ctx: Context) = listOf("test all" to L("run every test", "hepsini çalıştır"), "report" to L("save or share the phone check report", "telefon kontrol raporunu kaydet ya da paylaş"), "imei" to L("open the dialer with *#06#", "çeviriciyi *#06# ile aç"),
        "history" to L("saved phone check reports", "kayıtlı telefon kontrol raporları")) +
        ALL.map { "test ${it.name}" to it.name.padEnd(12) + it.desc() + if (available(ctx, it)) "" else "  $NONE_TAG" }

    suspend fun runOne(ctx: Context, t: Test, io: Io): Result =
        if (!available(ctx, t)) skip(L("not on this device", "bu cihazda yok"))
        else try {
            withTimeoutOrNull(t.timeoutMs) { t.run(ctx, io) } ?: Result(Kind.TIMEOUT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(e.javaClass.simpleName) // donanım beklenmedik hata verirse terminali düşürmesin
        }

    /** Testleri sırayla çalıştırır; birden çoksa sonda özet basar. ^C ile iptal olursa özete ^C yazılır. */
    suspend fun execute(ctx: Context, tests: List<Test>, io: Io) {
        val counts = linkedMapOf<String, Int>()
        // `test all` ağır testleri atlar; kullanıcıya nasıl çalışacağı söylenir
        if (tests.size > 1) ALL.filter { it.heavy && it !in tests }.forEach { io.print("${it.name}: " + L("run `test ${it.name}` separately", "ayrı çalıştır `test ${it.name}`")) }
        try {
            for (t in tests) {
                val r = runOne(ctx, t, io)
                TestResults.put(t.name, r) // iptalde buraya gelinmez, kaydedilmez
                io.print(t.name.padEnd(13) + r.kind + if (r.note.isEmpty()) "" else " (${r.note})")
                if (tests.size > 1) io.lineDelay()
                counts.merge(r.kind.name, 1, Int::plus)
            }
        } catch (e: CancellationException) {
            counts["^C"] = 1
            throw e
        } finally {
            if (tests.size > 1) io.print(Kind.entries.map { it.name } .plus("^C").joinToString("  ") { "$it: ${counts[it] ?: 0}" })
        }
    }
}
