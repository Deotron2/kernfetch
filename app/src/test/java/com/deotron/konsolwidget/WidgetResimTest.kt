package com.deotron.konsolwidget

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.util.ReflectionHelpers
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Her widget'ı tipik boyutlarında gerçek Android çizim motoruyla çizer ve build/widget-resimleri/ altına PNG yazar.
 * Görünümü telefona kurmadan kontrol etmek için: ./gradlew :app:testReleaseUnitTest
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "xxhdpi")
class WidgetResimTest {
    private val snap = Snapshot(
        memory = Info.Memory(total = 11_570_000_000, available = 4_200_000_000, swapTotal = 12_884_901_888, swapFree = 10_600_000_000, cached = 3_300_000_000),
        storage = Info.Storage(total = 245_870_000_000, available = 201_200_000_000),
        battery = Info.Battery(51, "Pilde", null, 3.88, 29.5, 1.1, -280, emptyMin = 360),
        cores = (0..7).map { Info.Core(it, if (it < 6) 787 else 2880, if (it < 6) 3628 else 4608) },
        zones = listOf("cpu-1-1-0" to 41.1, "gpuss-0" to 39.3, "batt_temp" to 33.0),
        name = "POCO F9 Ultra",
        chip = Brag.Chip("Qualcomm", "Snapdragon 8 Elite Gen 5", Color(0xFFE2231A)),
        netDown = 12_400.0,
        netUp = 850.0,
    )

    @Test
    fun markaLogolari() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val out = File("build/widget-resimleri").apply { mkdirs() }
        for (brand in listOf("POCO", "Xiaomi", "samsung", "google", "OnePlus")) {
            ReflectionHelpers.setStaticField(android.os.Build::class.java, "BRAND", brand)
            val canvas = WidgetCanvas(ctx, 360 * 3, 180 * 3)
            canvas.canvas.drawColor(0xF0232627.toInt())
            Widgets.neofetch(canvas, snap)
            File(out, "logo-$brand.png").outputStream().use { canvas.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun temizleyici() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val out = File("build/widget-resimleri").apply { mkdirs() }
        val n = CleanWidget.FRAMES
        for (which in listOf(CLEAN_RAM, CLEAN_DISK, CLEAN_BOTH)) for (f in listOf(0, n / 2, n)) {
            val canvas = WidgetCanvas(ctx, 360 * 3, 70 * 3)
            canvas.canvas.drawColor(0xF0232627.toInt())
            val blank = canvas.bitmap.copy(Bitmap.Config.ARGB_8888, false)
            val done = f == n
            drawClean(canvas, which, f, n, if (done) "freed 412 MB" else null, if (done) "our cache 3 MB" else null,
                Gauge(if (done) 0.55 else 0.72, "4.0/7.2G  72%", if (done) 0.72 else null), Gauge(0.4, "50/128G  40%"))
            assertTrue(!canvas.bitmap.sameAs(blank))
            File(out, "temizle-$which-$f.png").outputStream().use { canvas.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        // sonuç metni son karede çiziliyor: aynı kare sonuçsuz çizilenden farklı
        fun last(r: String?) = WidgetCanvas(ctx, 360 * 3, 70 * 3).also { drawClean(it, CLEAN_RAM, n, n, r) }.bitmap
        assertTrue(!last("freed 412 MB").sameAs(last(null)))
        assertTrue(Cleaner.freedText(412L shl 20).contains("412 MB"))
        assertTrue(Shell.run(ctx, "clean").joinToString { it.text }.contains("clean ram"))
        assertTrue(Cleaner.cleanOwnCache(ctx) >= 0)
        CleanWidget.views(ctx, 300, 70)
    }

    @Test
    fun sensorKameraGrafik() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        // Robolectric'te veri olmayabilir; çökmemesi yeterli
        Info.sensors(ctx)
        assertTrue(Info.device(ctx).size >= 2)
        assertTrue(Info.system(ctx).any { it.title.startsWith("Graphics") || it.title.startsWith("Grafik") })
        Info.batterySections(ctx)
        // yeni GPU/kamera ayrıntı/Wi-Fi yetenek okumaları çökmemeli
        assertTrue(Info.network(ctx).any { it.title.startsWith("Wi-Fi cap") || it.title.startsWith("Wi-Fi yet") })
        val out = Shell.run(ctx, "sensors").joinToString("\n") { it.text }
        assertTrue(out.isNotBlank())
        assertTrue(Shell.run(ctx, "report").joinToString("\n") { it.text }.contains("# tests"))
    }

    @Test
    fun kabuk() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        fun run(cmd: String) = Shell.run(ctx, cmd).joinToString("\n") { it.text }
        assertTrue(run("sudo ls").contains("not in the sudoers file"))
        assertEquals("sh: foo: command not found", run("foo"))
        assertTrue(run("free -h").lines()[1].startsWith("Mem:"))
        assertTrue(run("df -h").contains("/data"))
        assertEquals("a  b", run("echo a  b"))
        // notlar ve yapılacaklar kalıcı
        run("note add süt al")
        assertTrue(run("note").contains("süt al"))
        assertEquals("no such number", run("note rm 99"))
        // TAB tamamlama; listedeki her komut gerçekten var (clear/exit/watch ekranda ele alınıyor)
        assertEquals("kernfetch " to emptyList<String>(), Shell.complete("kern"))
        assertEquals("t" to listOf("theme", "todo", "top", "traceroute", "test"), Shell.complete("t"))
        Shell.COMMANDS.filter { it !in setOf("clear", "exit", "watch") }.forEach { assertTrue(it, !run(it).contains("command not found")) }
        run("todo add derle")
        run("todo done 1")
        assertTrue(run("todo").contains("[x] derle"))
        // boru, takma ad, geçmiş, man, export json
        assertEquals("1", run("ls | grep Doc | wc -l"))
        assertEquals("Mem:", run("free -h | tail -n 2 | head -n 1").take(4))
        assertTrue(run("ls | cat2").contains("pipe: "))
        assertTrue(run("ping x | head").contains("(ping)"))
        run("alias hi=echo merhaba")
        assertEquals("merhaba dünya", run("hi dünya"))
        run("unalias hi")
        assertTrue(run("hi").contains("command not found"))
        run("alias loop=loop")
        assertTrue(run("loop").contains("command not found"))
        Shell.savePast(ctx, listOf("ls", "pwd"))
        assertEquals("  2  pwd", run("history").lines()[1])
        run("history -c")
        assertEquals("", run("history"))
        assertTrue(run("man ls").startsWith("ls: "))
        assertEquals("No manual entry for zzz", run("help zzz"))
        assertTrue(run("export json").contains("\"ram\""))
        // gizli tema: önce kilitli, sandviçten sonra açık
        assertTrue(run("theme set phosphor").contains("not found") || run("theme set phosphor").contains("bulunamadı"))
        run("sudo make me a sandwich")
        run("theme set phosphor")
        assertEquals("phosphor", Themes.current.id)
        // prompt
        run("export PS1=\"\\u> \"")
        assertTrue(Shell.prompt(ctx).endsWith("> "))
        // başarımlar: sudo ve sandwich bulundu
        assertTrue(Shell.found(ctx).containsAll(listOf("sudo", "sandwich")))
    }

    @Test
    fun widgetResimleri() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val out = File("build/widget-resimleri").apply { mkdirs() }
        Widgets.ALL.forEachIndexed { i, spec ->
            val (w, h) = when (spec.size) {
                "2 x 1" -> 180 to 90
                "4 x 1" -> 360 to 90
                else -> 360 to 180
            }
            val canvas = WidgetCanvas(ctx, (w * 3), (if (spec.clock) h - 70 else h) * 3)
            // Arka plan: widget_bg ile aynı renk (önizlemede yazılar görünsün)
            canvas.canvas.drawColor(0xF0232627.toInt())
            spec.draw(canvas, snap)
            File(out, "%02d-%s.png".format(i, spec.provider.simpleName)).outputStream().use {
                canvas.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    /** Widget başına stil: kayıt gidiş-dönüş ve stilin resmi gerçekten değiştirmesi. */
    @Test
    fun widgetStili() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val out = File("build/widget-resimleri").apply { mkdirs() }
        assertEquals(WidgetStyle(), WidgetStyles.get(ctx, 7))
        val st = WidgetStyle("frost", Fonts.JETBRAINS, 50)
        WidgetStyles.set(ctx, 7, st)
        assertEquals(st, WidgetStyles.get(ctx, 7))
        WidgetStyles.set(ctx, 8, WidgetStyle(null, null, 30))
        assertEquals(WidgetStyle(null, null, 30), WidgetStyles.get(ctx, 8))
        WidgetStyles.remove(ctx, 7)
        assertEquals(WidgetStyle(), WidgetStyles.get(ctx, 7))
        fun draw(style: WidgetStyle) = WidgetCanvas(ctx, 360 * 3, 180 * 3, style).also { Widgets.btop(it, snap) }.bitmap
        val plain = draw(WidgetStyle())
        val styled = draw(st)
        assertTrue(!plain.sameAs(styled))
        // varsayılan stil eski görünümle aynı: %80 (0xCC) alfa; renk önceden çarpıldığı için ±1 sapabilir
        assertEquals(0xCC, plain.getPixel(0, 0) ushr 24)
        assertEquals(0x23, (plain.getPixel(0, 0) shr 16) and 0xFF)
        File(out, "stil-varsayilan.png").outputStream().use { plain.compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(out, "stil-frost-jetbrains-50.png").outputStream().use { styled.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Widgets.ALL.first { it.clock }.let { Widgets.views(ctx, it, snap, 360, 180, st) }
        CleanWidget.views(ctx, 300, 70, style = st)
    }

    /** Galerideki Konsol önizlemesi: liste widget'ı uygulama içinde gerçekten çiziliyor mu. */
    @Test
    fun konsolOnizleme() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Updater.refresh(ctx)
        val frame = android.appwidget.AppWidgetHostView(ctx)
        val view = KonsolWidget.views(ctx, 0, 360, 360).apply(ctx, frame)
        val px = 360 * 3
        view.measure(android.view.View.MeasureSpec.makeMeasureSpec(px, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(px, android.view.View.MeasureSpec.EXACTLY))
        view.layout(0, 0, px, px)
        val list = view.findViewById<android.widget.ListView>(R.id.widget_list)
        assertTrue("liste boş", (list.adapter?.count ?: 0) > 0)
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/widget-resimleri/konsol.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Sıcaklık olmayan (gerilim), kapalı ve mili-derece olmayan bölgeler elenir; 100°C hatası bir daha olmasın. */
    @Test
    fun sicaklikSensorleri() {
        val dir = kotlin.io.path.createTempDirectory("thermal").toFile()
        fun zone(i: Int, type: String, temp: String, mode: String? = null) = File(dir, "thermal_zone$i").apply {
            mkdirs(); File(this, "type").writeText(type); File(this, "temp").writeText(temp); mode?.let { File(this, "mode").writeText(it) }
        }
        zone(0, "battery", "35000")
        zone(1, "gpu", "45500")
        zone(2, "vbat", "4000")
        zone(3, "cpu-0", "99000", mode = "disabled")
        zone(4, "xo-therm", "30") // çoğunluk mili-derece: küçük ham değer sıcaklık değil
        assertEquals(listOf("gpu" to 45.5, "battery" to 35.0), Info.thermalZones(dir))
        // Sabit sıra: sıcaklıklar değişse de thermal_zoneN sırası korunur
        assertEquals(listOf("battery" to 35.0, "gpu" to 45.5), Info.thermalZones(dir, sorted = false))
        zone(0, "battery", "50000")
        assertEquals(listOf("battery" to 50.0, "gpu" to 45.5), Info.thermalZones(dir, sorted = false))
    }

    /** Ağ araçları: kullanıcıdan gelen adres süzülür, traceroute çıktısı doğru okunur, kapalıyken hiçbir şey çalışmaz. */
    @Test
    fun agAraclari() {
        assertEquals(null to "1.1.1.1", NetTools.pingArgs(listOf("ping", "1.1.1.1")))
        assertEquals(10 to "example.com", NetTools.pingArgs(listOf("ping", "-c", "10", "example.com")))
        assertEquals(null, NetTools.pingArgs(listOf("ping", "-c", "0", "example.com")))
        assertEquals(null, NetTools.pingArgs(listOf("ping", "-f")))
        assertEquals(null, NetTools.pingArgs(listOf("ping", "a;reboot")))
        assertEquals("192.168.1.1", NetTools.hop("From 192.168.1.1 icmp_seq=1 Time to live exceeded", "8.8.8.8"))
        assertEquals("10.0.0.1", NetTools.hop("From 10.0.0.1: icmp_seq=1 Time to live exceeded", "8.8.8.8"))
        assertEquals("8.8.8.8", NetTools.hop("64 bytes from 8.8.8.8: icmp_seq=1 ttl=117 time=12.1 ms", "8.8.8.8"))
        assertEquals(null, NetTools.hop("1 packets transmitted, 0 received, 100% packet loss", "8.8.8.8"))
        val reply = NetTools.fit("64 bytes from tzmila-ae-in-f14.1e100.net (142.251.209.46): icmp_seq=1 ttl=117 time=49.1 ms")
        assertEquals(listOf("142.251.209.46: seq=1 ttl=117 time=49.1 ms"), reply)
        val stats = NetTools.fit("4 packets transmitted, 4 received, 0% packet loss, time 3004ms")
        assertEquals(listOf("4 packets transmitted, 4 received", "0% packet loss, time 3004ms"), stats)
        assertTrue(NetTools.fit("PING google.com (142.251.209.46) 56(84) bytes of data.").all { it.length <= 46 })
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        AppPrefs.setNetTools(ctx, false)
        assertEquals(null, Shell.net(ctx, "ping 1.1.1.1"))
        assertTrue(Shell.run(ctx, "ping 1.1.1.1").joinToString { it.text }.contains("network tools are off"))
        AppPrefs.setNetTools(ctx, true)
        assertTrue(Shell.net(ctx, "traceroute 1.1.1.1") != null)
        assertEquals(null, Shell.net(ctx, "traceroute -I 1.1.1.1"))
    }

    @Test
    fun donanimTestleri() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val lines = mutableListOf<String>()
        val io = object : Tests.Io {
            override fun print(line: String) { lines += line }
            override suspend fun ask(question: String) = true
            override suspend fun fullscreen(kind: ScreenKind): String? = null
            override val keys = kotlinx.coroutines.channels.Channel<Int>()
            override fun grabKeys(on: Boolean) {}
            override suspend fun launch(intent: android.content.Intent): Int? = null
            override fun live(lines: List<String>) {}
        }
        // Robolectric'te yakınlık sensörü yok: FAIL değil SKIP
        kotlinx.coroutines.runBlocking { Tests.execute(ctx, Shell.tests("test proximity")!!, io) }
        assertTrue(lines.single().contains("SKIP"))
        assertEquals(null, Shell.tests("test nope"))
        assertTrue(Shell.run(ctx, "test nope").single().text.contains("unknown test"))
        assertTrue(Shell.run(ctx, "test").joinToString { it.text }.contains("flashlight"))
        assertTrue(Shell.run(ctx, "test").joinToString { it.text }.contains("display"))
        val rows = Tests.rows(ctx)
        assertEquals("test all", rows.first().first)
        for (t in Tests.ALL) assertTrue(rows.any { it.first == "test ${t.name}" })
        for (n in listOf("whitebalance", "grayscale", "touch", "multitouch", "touchrate", "refresh", "charger", "sim", "nfc", "headphones", "camera", "microphone")) {
            val t = Tests.ALL.single { it.name == n }
            assertTrue(t.desc().isNotBlank() && t.glyph.length == 1)
        }
        for (n in listOf("speakers", "wifi", "cellular")) {
            val t = Tests.ALL.single { it.name == n }
            assertTrue(t.desc().isNotBlank() && t.glyph.length == 1)
        }
        assertTrue(Shell.run(ctx, "imei").joinToString { it.text }.contains("*#06#"))
        assertTrue(rows.any { it.first == "imei" })
        for (n in listOf("wifi", "cellular")) {
            lines.clear()
            kotlinx.coroutines.runBlocking { Tests.execute(ctx, Shell.tests("test $n")!!, io) }
            assertTrue(lines.single().startsWith(n))
        }
        val ms = 1_000_000L
        val even = refreshStats((0..100).map { it * 1_000_000_000L / 200 }, 200f)
        assertEquals(200f, even.avg, 0.5f)
        assertEquals(0, even.drops)
        val slow = refreshStats(listOf(0L, 5 * ms, 10 * ms, 30 * ms, 35 * ms), 200f)
        assertEquals(1, slow.drops)
        assertEquals(50f, slow.min, 0.5f)
        assertEquals(0f, refreshStats(emptyList(), 60f).avg, 0f)
        assertEquals(0f, refreshStats(listOf(1L), 60f).avg, 0f)
        assertEquals(5.4, 1e3 / refreshStats((0..10).map { it * 5_405_405L }, 185f).avg, 0.1)
        val ms2 = listOf(ModeInfo(1, 1080, 2400, 60f), ModeInfo(2, 1080, 2400, 120f), ModeInfo(3, 720, 1600, 185f))
        assertEquals(3, pickRefreshMode(ms2, 1080, 2400)!!.first.modeId)
        assertEquals(true, pickRefreshMode(ms2, 1080, 2400)!!.second)
        assertEquals(2 to false, pickRefreshMode(ms2.take(2), 1080, 2400)!!.let { it.first.modeId to it.second })
        assertEquals(2, pickRefreshMode(ms2.take(2) + ModeInfo(4, 720, 1600, 120.5f), 1080, 2400)!!.first.modeId)
        assertEquals(null, pickRefreshMode(emptyList(), 1080, 2400))
        assertEquals("60/120/720p:185", refreshModeList(ms2, 1080, 2400))
        assertTrue(refreshDiag(185, 120).isNotBlank() && refreshDiag(185, 120) != refreshDiag(185, 185))
        assertEquals(100, Tests.sustainedPercent(500, 500))
        assertEquals(50, Tests.sustainedPercent(500, 250))
        assertEquals(100, Tests.sustainedPercent(0, 123))
        assertEquals("▁▄█", Tests.spark(listOf(0.0, 50.0, 100.0), 0.0, 100.0))
        assertEquals("▄▄", Tests.spark(listOf(1.0, Double.NaN, 2.0), 5.0, 5.0))
        assertEquals(62.0, Tests.cpuTemp(listOf("battery" to 30.0, "cpu-1-0" to 62.0, "cpu-0" to 55.0)))
        assertEquals(null, Tests.cpuTemp(listOf("battery" to 30.0, "skin" to 35.0)))
        assertEquals(60.0, Tests.cpuTemp(listOf("cpu-0" to 120.0, "cpu-1" to -5.0, "cpu-2" to 60.0)))
        assertEquals(null, Tests.cpuTemp(listOf("gpu-cpu" to 80.0, "iwlwifi" to 70.0, "acpitz" to 90.0, "nvme" to 60.0, "pa-therm" to 50.0)))
        assertEquals(48.0, Tests.cpuTemp(listOf("package-0" to 48.0)))
        assertEquals(false, Tests.overheated(false, true))
        assertEquals(true, Tests.overheated(true, true))
        // Ağır test yalnızca adıyla çalışır, `test all` listesinde yok
        assertTrue(Shell.tests("test all")!!.none { it.heavy })
        assertEquals(listOf("stress"), Shell.tests("test stress")!!.map { it.name })
        lines.clear()
        kotlinx.coroutines.runBlocking { Tests.execute(ctx, Shell.tests("test vibration")!!, io) }
        assertTrue(lines.single().startsWith("vibration"))
        // Donanımsız ortamda çökmeden tek satır dönmeli
        for (n in listOf("charger", "sim", "nfc")) {
            lines.clear()
            kotlinx.coroutines.runBlocking { Tests.execute(ctx, Shell.tests("test $n")!!, io) }
            assertTrue(lines.single().startsWith(n))
        }
    }

    @Test
    fun sensorBicimi() {
        val F = { t: Int, v: FloatArray, m: Float -> SensorLive.format(t, v, m) }
        assertEquals("0.1 -0.2 9.8 m/s²", F(android.hardware.Sensor.TYPE_ACCELEROMETER, floatArrayOf(0.1f, -0.2f, 9.81f), 40f))
        assertEquals("120 lux", F(android.hardware.Sensor.TYPE_LIGHT, floatArrayOf(120f), 1000f))
        assertEquals("5.0 cm", F(android.hardware.Sensor.TYPE_PROXIMITY, floatArrayOf(5f), 8f))
        val near = F(android.hardware.Sensor.TYPE_PROXIMITY, floatArrayOf(0f), 5f)
        val far = F(android.hardware.Sensor.TYPE_PROXIMITY, floatArrayOf(5f), 5f)
        assertTrue(near != far)
        assertTrue(F(android.hardware.Sensor.TYPE_PRESSURE, floatArrayOf(1013.2f), 1100f).startsWith("1013.2 hPa"))
        assertEquals("1.00 2.00 3.00", F(9999, floatArrayOf(1f, 2f, 3f, 4f), 1f))
    }

    @Test
    fun sensorYoksaBosSayfaOlmaz() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val s = Info.sensors(ctx)
        assertEquals(1, s.size)
        assertEquals(1, s.single().rows.size)
        assertEquals("Sensors", s.single().title)
    }

    @Test
    fun yerelBicimler() {
        assertEquals("85%", pctText(85))
        assertEquals("1h 36m", upShort(5760))
        assertEquals("[none]", NONE_TAG)
        assertTrue(!Brag.Chip("SoC", "UNKNOWN", androidx.compose.ui.graphics.Color.Red).known)
    }

    @Test
    fun sensorDegeriTureGoreOrtak() {
        assertEquals("…", SensorLive.text(android.hardware.Sensor.TYPE_LIGHT))
        assertEquals(null, SensorLive.text(-1))
    }

    @Test
    fun guvenlikBolumuCokmez() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals("Security and lock", Info.securityLock(ctx).title)
        Info.batterySections(ctx)
    }

    /**
     * Widget seçici önizlemeleri: app/build/widget-resimleri/onizleme-<ad>.png. Tasarım değişirse yeniden üret:
     *   for f in app/build/widget-resimleri/onizleme-*.png; do cp $f app/src/main/res/drawable-nodpi/widget_onizleme_$(basename $f .png | cut -d- -f2).png; done
     */
    @Test
    fun onizlemeUret() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val out = File("build/widget-resimleri").apply { mkdirs() }
        fun save(ad: String, big: Bitmap) {
            val bmp = Bitmap.createScaledBitmap(big, big.width / 3, big.height / 3, true)
            val f = File(out, "onizleme-$ad.png")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue("$ad ${f.length()} bayt", f.length() <= 40_000)
        }
        val full = snap.copy(batteryHealth = 87, battery = snap.battery!!.copy(plugged = "USB"), trust = TrustCache.Entry(Trust.CONSISTENT, L("claims match the hardware and kernel checks", "beyanlar donanım ve kernel kontrolleriyle uyumlu"), 0))
        Widgets.ALL.forEach { spec ->
            val (w, h) = when (spec.size) { "2 x 1" -> 180 to 90; "4 x 1" -> 360 to 90; else -> 360 to 180 }
            val canvas = WidgetCanvas(ctx, w * 3, (if (spec.clock) h - 70 else h) * 3)
            spec.draw(canvas, full)
            save(spec.provider.simpleName.removeSuffix("Widget").lowercase(), canvas.bitmap)
        }
        val clean = WidgetCanvas(ctx, 360 * 3, 70 * 3)
        drawClean(clean, 0, 0, CleanWidget.FRAMES, null, null, Gauge(0.4, "4.6/11.5G  40%"), Gauge(0.18, "44/246G  18%"))
        save("clean", clean.bitmap)
    }

    @Test
    fun saglikIsiWidgetlari() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        fun draw(spec: Class<*>, s: Snapshot) = WidgetCanvas(ctx, 180 * 3, 90 * 3).also { c -> Widgets.ALL.first { it.provider == spec }.draw(c, s) }.bitmap
        val empty = WidgetCanvas(ctx, 180 * 3, 90 * 3).bitmap
        val hot = snap.copy(zones = listOf("cpu-1-1-0" to 90.0), battery = snap.battery!!.copy(tempC = 46.0))
        for (s in listOf(snap, snap.copy(batteryHealth = 87), snap.copy(batteryHealth = 65, battery = snap.battery!!.copy(plugged = "USB")), hot, snap.copy(battery = null, zones = emptyList()))) {
            assertTrue(!draw(HealthWidget::class.java, s).sameAs(empty))
            assertTrue(!draw(HeatWidget::class.java, s).sameAs(empty))
        }
        // eşik aşılınca görünüm değişir (renk ve kelime)
        assertTrue(!draw(HeatWidget::class.java, snap).sameAs(draw(HeatWidget::class.java, hot)))
        assertTrue(!draw(HealthWidget::class.java, snap.copy(batteryHealth = 87)).sameAs(draw(HealthWidget::class.java, snap.copy(batteryHealth = 65))))
    }

    @Test
    fun guvenWidgetiCokmez() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        fun draw(s: Snapshot) = WidgetCanvas(ctx, 180 * 3, 90 * 3).also { c -> Widgets.ALL.first { it.provider == TrustWidget::class.java }.draw(c, s) }.bitmap
        val empty = WidgetCanvas(ctx, 180 * 3, 90 * 3).bitmap
        val none = draw(snap)
        assertTrue(!none.sameAs(empty)) // önbellek yok: "open app to check"
        for (t in Trust.values()) assertTrue(!draw(snap.copy(trust = TrustCache.Entry(t, "neden", 0))).sameAs(none))
    }

    @Test
    fun blokDuzeni() {
        for (n in 1..6) for ((w, h) in listOf(300f to 150f, 300f to 70f, 110f to 50f, 150f to 300f, 400f to 400f)) {
            val cells = layoutBlocks(n, w, h, 10f)
            assertEquals(n, cells.size)
            cells.forEach { assertTrue("$n $w $h $it", it.l >= 0f && it.t >= 0f && it.r <= w + 0.01f && it.b <= h + 0.01f && it.r > it.l && it.b > it.t) }
            for (i in cells.indices) for (j in i + 1 until cells.size) {
                val a = cells[i]; val b = cells[j]
                assertTrue("örtüşme $n $w $h $a $b", a.r <= b.l + 0.01f || b.r <= a.l + 0.01f || a.b <= b.t + 0.01f || b.b <= a.t + 0.01f)
            }
        }
        assertEquals(2, layoutBlocks(2, 300f, 150f).count { it.t == 0f }) // geniş: yan yana
        assertEquals(1, layoutBlocks(2, 150f, 300f).count { it.t == 0f }) // yüksek: üst üste
        assertEquals(6, layoutBlocks(9, 300f, 150f).size) // 6'dan fazlası kırpılır
    }

    @Test
    fun blokSaklama() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals(WidgetBlocks.DEFAULT, WidgetBlocks.parse(null))
        assertEquals(WidgetBlocks.DEFAULT, WidgetBlocks.parse(""))
        assertEquals(WidgetBlocks.DEFAULT, WidgetBlocks.parse("saçma,,x"))
        assertEquals(listOf("ram", "clock"), WidgetBlocks.parse("ram,x,clock,ram"))
        assertEquals(listOf("ram", "disk", "battery", "cpu", "heat", "net"), WidgetBlocks.parse("ram,disk,battery,cpu,heat,net,health,clock"))
        assertEquals(WidgetBlocks.DEFAULT, WidgetBlocks.get(ctx, 7))
        WidgetBlocks.set(ctx, 7, listOf("clock", "device", "ram"))
        assertEquals(listOf("clock", "device", "ram"), WidgetBlocks.get(ctx, 7))
        WidgetBlocks.set(ctx, 8, emptyList())
        assertEquals(WidgetBlocks.DEFAULT, WidgetBlocks.get(ctx, 8))
        WidgetBlocks.remove(ctx, 7)
        assertEquals(WidgetBlocks.DEFAULT, WidgetBlocks.get(ctx, 7))
    }

    @Test
    fun blokCizimi() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val out = File("build/widget-resimleri").apply { mkdirs() }
        val empty = WidgetCanvas(ctx, 360 * 3, 180 * 3).bitmap
        for ((n, ids) in listOf(1 to listOf("ram"), 2 to listOf("heat", "clock"), 4 to WidgetBlocks.DEFAULT, 6 to Blocks.IDS.take(6))) {
            val canvas = WidgetCanvas(ctx, 360 * 3, 180 * 3)
            Blocks.drawAll(canvas, snap.copy(batteryHealth = 87), ids)
            assertTrue("$n blok boş", !canvas.bitmap.sameAs(empty))
            File(out, "blok-$n.png").outputStream().use { canvas.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        // her blok tek başına ve küçük hücrede çizilir
        for (b in Blocks.ALL) {
            val canvas = WidgetCanvas(ctx, 180 * 3, 90 * 3)
            Blocks.drawAll(canvas, snap.copy(batteryHealth = 87), listOf(b.id))
            assertTrue(b.id, !canvas.bitmap.sameAs(WidgetCanvas(ctx, 180 * 3, 90 * 3).bitmap))
        }
    }

    @Test
    fun dokunmaEylemi() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals("refresh", WidgetTap.parse(null))
        assertEquals("refresh", WidgetTap.parse("saçma"))
        assertEquals("refresh", WidgetTap.parse("tab:display")) // listede olmayan sekme
        assertEquals("tab:battery", WidgetTap.parse("tab:battery"))
        assertEquals(Tab.TESTS, WidgetTap.tab("tab:tests"))
        assertEquals(null, WidgetTap.tab("app"))
        assertEquals(Tab.DASHBOARD, WidgetTap.tabOrDashboard("yok"))
        assertEquals(Tab.THERMAL, WidgetTap.tabOrDashboard("THERMAL"))
        for (a in listOf("app", "torch", "clean_ram", "tab:cpu")) {
            WidgetStyles.set(ctx, 21, WidgetStyle("frost", null, 60, a))
            assertEquals(WidgetStyle("frost", null, 60, a), WidgetStyles.get(ctx, 21))
        }
        // eski 3 alanlı kayıt: eylem varsayılan
        ctx.getSharedPreferences("widget_stil", android.content.Context.MODE_PRIVATE).edit().putString("22", "frost||50").commit()
        assertEquals(WidgetStyle("frost", null, 50), WidgetStyles.get(ctx, 22))
        WidgetStyles.set(ctx, 23, WidgetStyle(tap = "bozuk"))
        assertEquals("refresh", WidgetStyles.get(ctx, 23).tap)
    }
}
