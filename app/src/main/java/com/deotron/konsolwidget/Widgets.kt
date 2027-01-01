package com.deotron.konsolwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import kotlin.concurrent.thread

/**
 * Resim olarak çizilen widget'lar (panodaki görünümle aynı). Dokununca yeniden ölçülür.
 * Yeni bir widget: buraya bir sınıf ve çizim fonksiyonu, Widgets.ALL'a bir satır, manifest'e bir receiver, xml/ altına bir dosya.
 */
abstract class TextWidget : AppWidgetProvider() {
    override fun onEnabled(ctx: Context) = Updater.schedule(ctx)

    override fun onDeleted(ctx: Context, ids: IntArray) = ids.forEach { WidgetStyles.remove(ctx, it) }

    // Bu türün son kopyası kaldırıldı: başka widget kalmadıysa ölçüm durur
    override fun onDisabled(ctx: Context) = Updater.schedule(ctx)

    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        Updater.schedule(ctx)
        refresh(ctx)
    }

    // Ana ekranda boyutu değişince yeni boyutta yeniden çizilir
    override fun onAppWidgetOptionsChanged(ctx: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        refresh(ctx)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == KonsolWidget.ACTION_REFRESH) refresh(ctx)
        if (intent.action == WidgetTap.ACTION_TORCH) toggleTorch(ctx)
    }

    // Fener durumu sistemden okunur (kendi bayrağımız dışarıdan değişince şaşar); izin gerekmez
    private fun toggleTorch(ctx: Context) {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = runCatching { Tests.torchId(cm) }.getOrNull() ?: return
        val pending = goAsync()
        cm.registerTorchCallback(object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId != id) return
                cm.unregisterTorchCallback(this)
                runCatching { cm.setTorchMode(id, !enabled) }
                pending.finish()
            }
        }, Handler(Looper.getMainLooper()))
    }

    private fun refresh(ctx: Context) {
        val pending = goAsync()
        thread {
            try { Updater.refresh(ctx.applicationContext) } finally { pending.finish() }
        }
    }
}

class TerminalWidget : TextWidget()
class OverviewWidget : TextWidget()
class ClockWidget : TextWidget()
class RamWidget : TextWidget()
class StorageWidget : TextWidget()
class BatteryWidget : TextWidget()
class NetWidget : TextWidget()
class NeofetchWidget : TextWidget()
class BtopWidget : TextWidget()
class BragWidget : TextWidget()
class HealthWidget : TextWidget()
class HeatWidget : TextWidget()
class TrustWidget : TextWidget()

class BuildWidget : TextWidget() {
    override fun onDeleted(ctx: Context, ids: IntArray) {
        super.onDeleted(ctx, ids)
        ids.forEach { WidgetBlocks.remove(ctx, it) }
    }
}

/** Çizim anındaki ölçümler. read() telefondan okur; testler sahte değerlerle kurabilir. */
data class Snapshot(
    val memory: Info.Memory,
    val storage: Info.Storage,
    val battery: Info.Battery?,
    val cores: List<Info.Core>,
    val zones: List<Pair<String, Double>>,
    val name: String,
    val chip: Brag.Chip,
    val netDown: Double = 0.0, // kbit/s, son ölçümden
    val netUp: Double = 0.0,
    val fahrenheit: Boolean = false,
    val batteryHealth: Int? = null, // %; okunamazsa null
    val trust: TrustCache.Entry? = null, // son güven rozeti; hiç denetim yapılmadıysa null
) {
    companion object {
        fun read(ctx: Context) = Snapshot(
            Info.memory(ctx), Info.storageStats(), Info.battery(ctx), Info.cores(), Info.thermalZones(),
            Brag.marketName(ctx), Brag.chip(),
            Updater.lastState(ctx)?.optJSONObject("net")?.optDouble("down_kbps", 0.0) ?: 0.0,
            Updater.lastState(ctx)?.optJSONObject("net")?.optDouble("up_kbps", 0.0) ?: 0.0,
            AppPrefs.fahrenheit(ctx),
            runCatching { Info.batteryHealth(ctx) }.getOrNull(),
            TrustCache.get(ctx),
        )
    }

    val ramPct get() = (memory.total - memory.available) * 100.0 / memory.total
    val diskPct get() = (storage.total - storage.available) * 100.0 / storage.total
    val cpuTemp get() = zones.filter { it.first.contains("cpu", true) }.maxOfOrNull { it.second }
    val freqPct get() = cpuLoad(cores)
}

object Widgets {
    data class Spec(
        val provider: Class<out AppWidgetProvider>,
        val title: () -> String,
        val size: String,
        val desc: Int, // açıklama metni (widget seçicisindekiyle aynı)
        val clock: Boolean = false,
        val blocks: Boolean = false, // Kendin kur: kopyanın blokları WidgetBlocks'tan okunur
        val tap: String = WidgetTap.REFRESH, // yeni kopyanın varsayılan dokunma eylemi
        val draw: (WidgetCanvas, Snapshot) -> Unit,
    )

    val ALL = listOf(
        Spec(NeofetchWidget::class.java, { "kernfetch" }, "4 x 2", R.string.desc_neofetch, draw = ::neofetch),
        Spec(BtopWidget::class.java, { "monitor" }, "4 x 2", R.string.desc_btop, draw = ::btop),
        Spec(BragWidget::class.java, { L("Device card", "Cihaz kartı") }, "4 x 2", R.string.desc_brag, draw = ::brag),
        Spec(TerminalWidget::class.java, { "Terminal" }, "4 x 2", R.string.desc_terminal, draw = ::terminal),
        Spec(OverviewWidget::class.java, { L("Overview", "Özet") }, "4 x 1", R.string.desc_overview, draw = ::overview),
        Spec(ClockWidget::class.java, { L("Clock and overview", "Saat ve özet") }, "4 x 2", R.string.desc_clock, clock = true, draw = ::overview),
        Spec(RamWidget::class.java, { "RAM" }, "2 x 1", R.string.desc_ram) { c, s -> single(c, 2, "mem", c.col.mem, s.ramPct, c.level(s.ramPct, 80.0, 92.0), gib(s.memory.total - s.memory.available) + "/" + gib(s.memory.total)) },
        Spec(StorageWidget::class.java, { L("Storage", "Depolama") }, "2 x 1", R.string.desc_storage) { c, s -> single(c, 3, "disk", c.col.disk, s.diskPct, c.level(s.diskPct, 80.0, 92.0), L("free ", "boş ") + "%.0fG".format(s.storage.available / 1e9)) },
        Spec(BatteryWidget::class.java, { L("Battery", "Pil") }, "2 x 1", R.string.desc_battery) { c, s ->
            val p = s.battery?.percent?.toDouble() ?: 0.0
            single(c, 4, L("bat", "pil"), c.col.bat, p, c.batteryColor(p), listOfNotNull(eta(s.battery), s.battery?.tempC?.let { tempText(s.fahrenheit, it) }, s.battery?.powerW?.let { "%.1fW".format(it) }).joinToString(" "))
        },
        Spec(NetWidget::class.java, { L("Network", "Ağ") }, "2 x 1", R.string.desc_net, draw = ::net),
        Spec(HealthWidget::class.java, { L("Battery health", "Pil sağlığı") }, "2 x 1", R.string.desc_health, draw = ::health),
        Spec(HeatWidget::class.java, { L("Heat", "Isı") }, "2 x 1", R.string.desc_heat, draw = ::heat),
        Spec(TrustWidget::class.java, { L("Trust", "Güven") }, "2 x 1", R.string.desc_trust, tap = "tab:security", draw = ::trust),
        Spec(BuildWidget::class.java, { L("Build your own", "Kendin kur") }, "4 x 2", R.string.desc_build, blocks = true) { c, s -> Blocks.drawAll(c, s, WidgetBlocks.DEFAULT) },
    )

    /** Bütün widget'ları yeniden çizer (ölçümler bir kez alınır). */
    fun renderAll(ctx: Context) {
        val manager = AppWidgetManager.getInstance(ctx)
        val active = ALL.filter { manager.getAppWidgetIds(ComponentName(ctx, it.provider)).isNotEmpty() }
        if (active.isEmpty()) return
        val snap = Snapshot.read(ctx)
        active.forEach { render(ctx, it, snap) }
    }

    private fun render(ctx: Context, spec: Spec, snap: Snapshot) {
        val manager = AppWidgetManager.getInstance(ctx)
        for (id in manager.getAppWidgetIds(ComponentName(ctx, spec.provider))) {
            // Dikey ekranda widget'ın gerçek boyutu: genişlik MIN_WIDTH, yükseklik MAX_HEIGHT
            val o = manager.getAppWidgetOptions(id)
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).takeIf { it > 0 } ?: 300
            val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).takeIf { it > 0 } ?: 150
            val style = WidgetStyles.get(ctx, id, spec.tap)
            val views = views(ctx, spec, snap, w, h, style, if (spec.blocks) WidgetBlocks.get(ctx, id) else null)
            views.setOnClickPendingIntent(R.id.widget_root, tapIntent(ctx, spec, id, style.tap))
            manager.updateAppWidget(id, views)
        }
    }

    // requestCode widget id'si: aynı eylemli kopyaların PendingIntent'leri karışmasın; UPDATE_CURRENT eylem değişince sekme ekstrasını yeniler
    private fun tapIntent(ctx: Context, spec: Spec, id: Int, tap: String): PendingIntent {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return when {
            tap == WidgetTap.APP -> PendingIntent.getActivity(ctx, id, open, flags)
            WidgetTap.tab(tap) != null -> PendingIntent.getActivity(ctx, id, open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra(EXTRA_TAB, WidgetTap.tab(tap)!!.name), flags)
            tap == WidgetTap.TORCH -> PendingIntent.getBroadcast(ctx, id, Intent(ctx, spec.provider).setAction(WidgetTap.ACTION_TORCH), flags)
            tap == WidgetTap.CLEAN_RAM -> PendingIntent.getBroadcast(ctx, id, Intent(ctx, CleanWidget::class.java).setAction(CleanWidget.ACTION_CLEAN_RAM), flags)
            else -> PendingIntent.getBroadcast(ctx, id, Intent(ctx, spec.provider).setAction(KonsolWidget.ACTION_REFRESH), flags)
        }
    }

    /** Verilen boyutta (dp) widget görünümü; uygulamadaki galeri de önizleme için bunu kullanır. */
    fun views(ctx: Context, spec: Spec, snap: Snapshot, widthDp: Int, heightDp: Int, style: WidgetStyle = WidgetStyle(), blocks: List<String>? = null): RemoteViews {
        val density = ctx.resources.displayMetrics.density
        val imageHeightDp = if (spec.clock) heightDp - 70 else heightDp // saat satırının yeri
        val canvas = WidgetCanvas(ctx, (widthDp * density).toInt().coerceAtLeast(1), (imageHeightDp.coerceAtLeast(40) * density).toInt(), style)
        runCatching { if (blocks != null) Blocks.drawAll(canvas, snap, blocks) else spec.draw(canvas, snap) }
        return RemoteViews(ctx.packageName, if (spec.clock) R.layout.widget_clock_image else R.layout.widget_image).apply {
            setImageViewBitmap(R.id.widget_image, canvas.bitmap)
            if (spec.clock) {
                // Saat satırı bitmap dışında: arka plan ve yazı renkleri stilden
                setInt(R.id.clock_row, "setBackgroundColor", canvas.bgArgb)
                setTextColor(R.id.clock_time, canvas.col.text)
                setTextColor(R.id.clock_date, canvas.col.dim)
            }
        }
    }

    // ---- Çizimler -------------------------------------------------------------------------------

    // Tahmin yoksa (akım okunamadı) satır gösterilmez
    internal fun eta(b: Info.Battery?): String? {
        fun t(m: Int) = if (m < 90) "$m " + L("min", "dk") else "${(m + 30) / 60} " + L("h", "sa")
        return b?.fullMin?.let { L("full in ~", "dolmaya ~") + t(it) } ?: b?.emptyMin?.let { L("left ~", "bitmeye ~") + t(it) }
    }

    internal fun speed(kbps: Double) = if (kbps >= 1000) "%.1f Mb/s".format(kbps / 1000) else "%.0f kb/s".format(kbps)

    /** Ağ: iniş ve çıkış hızı, logaritmik çubuk (tam dolu = 100 Mb/s). */
    private fun net(c: WidgetCanvas, s: Snapshot) {
        val pad = c.dp(8f)
        netIn(c, s, pad, pad + c.dp(6f), c.width - pad, c.height - pad)
    }

    internal fun netIn(c: WidgetCanvas, s: Snapshot, l: Float, t: Float, r: Float, b: Float) {
        c.panel(l, t, r, b, 5, "net", c.col.net)
        val inner = l + c.dp(8f)
        val rowH = (b - t - c.dp(12f)) / 2
        listOf("↓" to s.netDown, "↑" to s.netUp).forEachIndexed { i, (arrow, kbps) ->
            val y = t + c.dp(12f) + rowH * (i + 0.5f)
            var x = c.text("$arrow ", inner, y + c.dp(3f), 10f, c.col.text, bold = true)
            val v = speed(kbps)
            val vw = c.measure(v, 10f)
            c.bar(x, y, r - c.dp(8f) - vw - c.dp(6f) - x, Math.log10(1 + kbps) / 5 * 100, 4.5f)
            c.text(v, r - c.dp(8f) - vw, y + c.dp(3f), 10f, c.col.dim)
        }
    }

    internal fun gib(bytes: Long) = "%.1fG".format(bytes / 1073741824.0)

    /** kernfetch: yeşil ASCII logo, cihaz bilgileri ve renk paleti. */
    fun neofetch(c: WidgetCanvas, s: Snapshot) {
        val logo = brandLogo()
        val robot = logo.lines
        val user = s.name.lowercase().replace(' ', '-')
        val up = SystemClock.elapsedRealtime() / 1000
        val info = listOfNotNull(
            "OS" to "Android ${Build.VERSION.RELEASE} ${Info.androidName()}",
            L("Host", "Cihaz") to s.name,
            "Kernel" to (System.getProperty("os.version")?.substringBefore('-') ?: "-"),
            "Uptime" to upShort(up),
            ("CPU" to s.chip.name).takeIf { s.chip.known },
            L("Memory", "Bellek") to "%.1f / %.1f GiB".format((s.memory.total - s.memory.available) / 1073741824.0, s.memory.total / 1073741824.0),
            L("Battery", "Pil") to (s.battery?.let { "${pctText(it.percent)} ${it.status}" } ?: "-"),
        )
        val pad = c.dp(10f)
        val availW = c.width - 2 * pad
        val availH = c.height - 2 * pad
        // Satır sayısı: komut + 9 bilgi satırı + palet; genişlik: robot + boşluk + en uzun bilgi
        val longest = info.maxOf { it.first.length + 2 + it.second.length }.coerceAtLeast(user.length)
        val fsPx = minOf(availH / 16.5f, availW / (0.6f * (robot[0].length + 2 + longest)))
        val fs = (fsPx / c.density).coerceAtMost(12f)
        val line = c.dp(fs) * 1.3f
        var y = pad + c.dp(fs)
        var x = c.text("kern@$user", pad, y, fs, c.col.green)
        x = c.text(":~$ ", x, y, fs, c.col.dim)
        c.text("kernfetch", x, y, fs, c.col.text)
        y += line * 1.3f
        val top = y
        robot.forEachIndexed { i, r -> c.text(r, pad, top + i * line, fs, logo.color, bold = true) }
        val ix = pad + c.measure(robot[0] + "  ", fs)
        c.text(user, ix, top, fs, c.col.accent, bold = true)
        c.text("-".repeat(user.length.coerceAtMost(20)), ix, top + line, fs, c.col.dim)
        info.forEachIndexed { i, (k, v) ->
            val ly = top + (i + 2) * line
            val after = c.text("$k: ", ix, ly, fs, c.col.accent, bold = true)
            val room = ((c.width - pad - after) / c.measure("x", fs)).toInt()
            c.text(if (v.length > room) v.take((room - 1).coerceAtLeast(1)) + "…" else v, after, ly, fs, c.col.text)
        }
        val py = top + 8.6f * line
        val cell = minOf(c.dp(14f), availW / 8)
        c.palette(pad, py, cell, minOf(c.dp(8f), (c.height - pad - py) / 2))
    }

    /** monitor mini: üst satır, cpu kutusu (çekirdek frekansları), mem ve disk kutuları. */
    fun btop(c: WidgetCanvas, s: Snapshot) {
        val pad = c.dp(8f)
        val w = c.width.toFloat()
        val h = c.height.toFloat()
        var y = pad + c.dp(9f)
        val up = SystemClock.elapsedRealtime() / 1000
        c.text("up %02d:%02d".format(up / 3600, up % 3600 / 60), pad, y, 9f, c.col.dim)
        val nameSize = c.fit(s.name, w * 0.5f, 10f, bold = true)
        c.text(s.name, (w - c.measure(s.name, nameSize, true)) / 2, y, nameSize, c.col.text, bold = true)
        s.battery?.let { b ->
            val t = "BAT ${pctText(b.percent)}"
            val bx = w - pad - c.measure(t, 9f)
            val x = c.text("BAT ", bx, y, 9f, c.col.dim)
            c.text(pctText(b.percent), x, y, 9f, c.batteryColor(b.percent.toDouble()))
        }
        y += c.dp(10f)

        // ¹cpu
        val cpuBottom = y + (h - y - pad) * 0.6f
        c.panel(pad, y, w - pad, cpuBottom, 1, "cpu", c.col.cpu, right = s.chip.name.take(24).takeIf { s.chip.known })
        val inner = pad + c.dp(8f)
        val rows = (s.cores.size + 1) / 2 + 1
        val rowH = (cpuBottom - y - c.dp(10f)) / rows
        var ry = y + c.dp(6f) + rowH / 2
        var x = c.text("FRQ ", inner, ry + c.dp(3f), 9f, c.col.text, bold = true)
        val tail = " " + pctText(s.freqPct.toInt()) + (s.cpuTemp?.let { " " + tempText(s.fahrenheit, it) } ?: "")
        val tailW = c.measure(tail, 9f)
        c.bar(x, ry, w - pad - c.dp(8f) - tailW - x, s.freqPct, 5f)
        c.text(tail, w - pad - c.dp(8f) - tailW, ry + c.dp(3f), 9f, c.level(s.cpuTemp, 60.0, 80.0))
        val colW = (w - 2 * pad - c.dp(16f)) / 2
        s.cores.chunked(2).forEach { pair ->
            ry += rowH
            pair.forEachIndexed { i, core ->
                val cx = inner + i * (colW + c.dp(4f))
                val pct = if (core.currentMhz != null && (core.maxMhz ?: 0) > 0) core.currentMhz * 100.0 / core.maxMhz!! else 0.0
                val label = "C${core.index}"
                val ghz = core.currentMhz?.let { " %.1fG".format(it / 1000.0) } ?: " -"
                val lx = c.text(label, cx, ry + c.dp(3f), 8f, c.col.dim)
                val gw = c.measure(ghz, 8f)
                c.bar(lx + c.dp(3f), ry, colW - (lx - cx) - gw - c.dp(6f), pct, 4.5f)
                c.text(ghz, cx + colW - gw, ry + c.dp(3f), 8f, c.level(pct, 70.0, 95.0))
            }
        }

        // ²mem ³disk yan yana
        val top = cpuBottom + c.dp(10f)
        val mid = w / 2
        miniPanel(c, pad, top, mid - c.dp(3f), h - pad, 2, "mem", c.col.mem, s.ramPct, c.level(s.ramPct, 80.0, 92.0), gib(s.memory.total - s.memory.available))
        miniPanel(c, mid + c.dp(3f), top, w - pad, h - pad, 3, "disk", c.col.disk, s.diskPct, c.level(s.diskPct, 80.0, 92.0), "%.0fG".format((s.storage.total - s.storage.available) / 1e9))
    }

    /** Küçük kutu: büyük yüzde, yanında ayrıntı, altında çubuk. */
    internal fun miniPanel(c: WidgetCanvas, l: Float, t: Float, r: Float, b: Float, n: Int, title: String, frame: Int, pct: Double, color: Int, detail: String, big: String = pctText(pct.toInt())) {
        c.panel(l, t, r, b, n, title, frame)
        val inner = l + c.dp(8f)
        val bigSize = ((b - t) / c.density * 0.38f).coerceIn(10f, 22f)
        val base = t + c.dp(6f) + c.dp(bigSize)
        val x = c.text(big, inner, base, bigSize, color, bold = true)
        val ds = c.fit(detail, r - c.dp(8f) - x - c.dp(6f), 10f).coerceAtLeast(4f) // dar hücrede eksiye düşmesin
        c.text(detail, x + c.dp(6f), base, ds, c.col.dim)
        c.bar(inner, (base + b) / 2 + c.dp(1f), r - inner - c.dp(8f), pct, 5f)
    }

    /** Cihaz kartı: marka, satış adı, işlemci çipi, kutudaki RAM/depolama. */
    private fun brag(c: WidgetCanvas, s: Snapshot) {
        val pad = c.dp(12f)
        val w = c.width.toFloat()
        val h = c.height.toFloat()
        val brand = Build.BRAND.uppercase().toCharArray().joinToString(" ")
        var y = pad + c.dp(9f)
        c.text(brand, pad, y, 9f, c.col.dim)
        val model = s.name.removePrefix(Build.BRAND.replaceFirstChar { it.uppercase() }).removePrefix(Build.BRAND).trim().ifEmpty { s.name }
        val ms = c.fit(model, w - 2 * pad, ((h / c.density) * 0.16f).coerceIn(14f, 26f), bold = true)
        y += c.dp(ms) + c.dp(4f)
        c.text(model, pad, y, ms, c.col.text, bold = true)

        if (s.chip.known) {
            val chipColor = s.chip.color.toArgb()
            val boxTop = y + c.dp(10f)
            val boxBottom = h - pad - c.dp(18f)
            val boxH = boxBottom - boxTop
            // çip kutusu: ince renkli çerçeve, solda çip simgesi
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE; strokeWidth = c.dp(1.2f); color = chipColor; alpha = 160
            }
            c.canvas.drawRect(android.graphics.RectF(pad, boxTop, w - pad, boxBottom), p)
            val icon = boxH * 0.75f
            c.chip(pad + c.dp(8f) + icon / 2, (boxTop + boxBottom) / 2, icon, chipColor)
            val tx = pad + c.dp(16f) + icon
            c.text(s.chip.brand.uppercase(), tx, boxTop + boxH * 0.42f, 9f, chipColor, bold = true)
            val cs = c.fit(s.chip.name, w - pad - c.dp(8f) - tx, 14f, bold = true)
            c.text(s.chip.name, tx, boxTop + boxH * 0.42f + c.dp(cs) + c.dp(3f), cs, c.col.text, bold = true)
        }

        val specs = "${Brag.marketedGb(s.memory.total, Brag.RAM_SIZES)} GB RAM  ${Brag.marketedGb(s.storage.total, Brag.STORAGE_SIZES)} GB  Android ${Build.VERSION.RELEASE}"
        c.text(specs, pad, h - pad, c.fit(specs, w - 2 * pad, 10f, bold = true), c.col.accent, bold = true)
    }

    /** device_info.sh: üç renkli nokta, cihaz bilgileri, komut satırı. */
    private fun terminal(c: WidgetCanvas, s: Snapshot) {
        val lines = listOfNotNull(
            L("Device", "Cihaz") to s.name,
            L("System", "Sistem") to "Android ${Build.VERSION.RELEASE} ${Info.androidName()} (API ${Build.VERSION.SDK_INT})",
            ("SoC" to s.chip.name).takeIf { s.chip.known },
            L("Battery", "Pil") to (s.battery?.let { b -> pctText(b.percent) + " " + (b.tempC?.let { tempText(s.fahrenheit, it) + " " } ?: "") + b.status } ?: "-"),
            // "%" işareti biçim metnine konmaz ("%62" biçim kodu sanılır)
            L("Memory", "Bellek") to pctText(s.ramPct.toInt()) + " %.1f / %.1f GB".format((s.memory.total - s.memory.available) / 1e9, s.memory.total / 1e9),
            "Disk" to "%.1f / %.0f GB".format((s.storage.total - s.storage.available) / 1e9, s.storage.total / 1e9),
        )
        val pad = c.dp(12f)
        val fs = ((c.height - 2 * pad) / c.density / 10.5f).coerceAtMost(12f)
        val line = c.dp(fs) * 1.35f
        var y = pad + c.dp(fs)
        var x = c.text("● ", pad, y, fs, c.col.red)
        x = c.text("● ", x, y, fs, c.col.amber)
        x = c.text("●", x, y, fs, c.col.green)
        c.text("device_info.sh", (c.width - c.measure("device_info.sh", fs)) / 2, y, fs, c.col.dim)
        y += line * 1.4f
        val room = ((c.width - 2 * pad) / c.measure("x", fs)).toInt() - 10
        lines.forEach { (k, v) ->
            val after = c.text(k.padEnd(7) + ": ", pad, y, fs, c.col.dim)
            c.text(if (v.length > room) v.take(room - 1) + "…" else v, after, y, fs, c.col.text)
            y += line
        }
        y += line * 0.4f
        x = c.text("kern@fetch", pad, y, fs, c.col.green)
        x = c.text(":~$ ", x, y, fs, c.col.dim)
        c.text("█", x, y, fs, c.col.text)
    }

    /** Üç kutu yan yana: mem, disk, pil. */
    private fun overview(c: WidgetCanvas, s: Snapshot) {
        val pad = c.dp(8f)
        val gap = c.dp(6f)
        val w = (c.width - 2 * pad - 2 * gap) / 3
        val t = pad + c.dp(6f)
        val b = c.height - pad
        val bp = s.battery?.percent?.toDouble() ?: 0.0
        miniPanel(c, pad, t, pad + w, b, 2, "mem", c.col.mem, s.ramPct, c.level(s.ramPct, 80.0, 92.0), gib(s.memory.total - s.memory.available))
        miniPanel(c, pad + w + gap, t, pad + 2 * w + gap, b, 3, "disk", c.col.disk, s.diskPct, c.level(s.diskPct, 80.0, 92.0), "%.0fG".format((s.storage.total - s.storage.available) / 1e9))
        miniPanel(c, pad + 2 * (w + gap), t, c.width - pad, b, 4, L("bat", "pil"), c.col.bat, bp, c.batteryColor(bp), s.battery?.tempC?.let { tempText(s.fahrenheit, it) } ?: "")
    }

    /** Pil sağlığı: yüzde, durum kelimesi ve şarj hızı; renk yanında kelime de var (renk-tek olmasın). */
    private fun health(c: WidgetCanvas, s: Snapshot) {
        val pad = c.dp(8f)
        healthIn(c, s, pad, pad + c.dp(6f), c.width - pad, c.height - pad)
    }

    internal fun healthIn(c: WidgetCanvas, s: Snapshot, l: Float, t: Float, r: Float, b: Float) {
        val h = s.batteryHealth
        val lvl = h?.let { Info.batteryVerdict(it) }
        val color = when (lvl) { Level.OK -> c.col.green; Level.WARN -> c.col.amber; Level.CRIT -> c.col.red; else -> c.col.dim }
        val word = when (lvl) { Level.OK -> L("good", "iyi"); Level.WARN -> L("fair", "orta"); Level.CRIT -> L("poor", "zayıf"); else -> "n/a" }
        // Şarj hızı yalnızca prize takılıyken anlamlı
        val watts = s.battery?.takeIf { it.plugged != null }?.powerW?.let { "%.1fW".format(it) }
        miniPanel(c, l, t, r, b, 4, L("health", "sağlık"), c.col.bat, h?.toDouble() ?: 0.0, color, listOfNotNull(word, watts).joinToString(" "), h?.let { pctText(it) } ?: "n/a")
    }

    /** Isı: en sıcak CPU bölgesi ve pil yan yana; eşik aşılınca renk ve OK/WARM/HOT kelimesi birlikte. */
    private fun heat(c: WidgetCanvas, s: Snapshot) {
        val pad = c.dp(8f)
        heatIn(c, s, pad, pad + c.dp(6f), c.width - pad, c.height - pad)
    }

    /** stack: dar hücrede kutular üst üste (blok için); widget'ın kendisi hep yan yana. */
    internal fun heatIn(c: WidgetCanvas, s: Snapshot, l: Float, t: Float, r: Float, b: Float, stack: Boolean = false) {
        val gap = c.dp(6f)
        val w = if (stack) r - l else (r - l - gap) / 2
        val h = if (stack) (b - t - gap) / 2 else b - t
        fun box(i: Int, n: Int, title: String, frame: Int, v: Double?, warn: Double, crit: Double) {
            val bl = if (stack) l else l + i * (w + gap)
            val bt = if (stack) t + i * (h + gap) else t
            val word = when { v == null -> "-"; v >= crit -> "HOT"; v >= warn -> "WARM"; else -> "OK" }
            miniPanel(c, bl, bt, bl + w, bt + h, n, title, frame, (v ?: 0.0) / crit * 100, c.level(v, warn, crit), word, v?.let { tempText(s.fahrenheit, it) } ?: "n/a")
        }
        box(0, 1, "cpu", c.col.cpu, s.cpuTemp, 70.0, 85.0)
        box(1, 4, L("bat", "pil"), c.col.bat, s.battery?.tempC, 40.0, 45.0)
    }

    /** Güven rozeti: işaret ve kelime renkle birlikte, altında tek satır neden. Önbellek yoksa uygulamaya yönlendirir. */
    private fun trust(c: WidgetCanvas, s: Snapshot) {
        val pad = c.dp(8f)
        val l = pad
        val r = c.width - pad
        val t = pad + c.dp(6f)
        val e = s.trust
        val color = when (e?.trust) { Trust.CONSISTENT -> c.col.green; Trust.CONTRADICTION -> c.col.red; Trust.UNVERIFIED -> c.col.amber; null -> c.col.dim }
        c.panel(l, t, r, c.height - pad, 5, L("trust", "güven"), color)
        val inner = l + c.dp(8f)
        val room = r - c.dp(8f) - inner
        val badge = e?.let { it.trust.mark() + " " + it.trust.word() } ?: "?"
        val why = e?.why ?: L("open app to check", "kontrol için uygulamayı aç")
        val bs = c.fit(badge, room, 16f, bold = true)
        val by = t + c.dp(12f) + c.dp(bs)
        c.text(badge, inner, by, bs, color, bold = true)
        c.text(why, inner, by + c.dp(14f), c.fit(why, room, 10f), c.col.dim)
    }

    /** Tek kutu (2 x 1 widget'lar). */
    internal fun single(c: WidgetCanvas, n: Int, title: String, frame: Int, pct: Double, color: Int, detail: String) {
        val pad = c.dp(8f)
        miniPanel(c, pad, pad + c.dp(6f), c.width - pad, c.height - pad, n, title, frame, pct, color, detail)
    }
}
