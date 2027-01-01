package com.deotron.konsolwidget

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Kendin kur widget'ının yapı taşı: verilen dikdörtgene (piksel) çizilen bir kutu. */
class Block(val id: String, val title: () -> String, val draw: (WidgetCanvas, Float, Float, Float, Float, Snapshot) -> Unit)

/** Bir bloğun yeri (layoutBlocks'un birimiyle). */
data class Cell(val l: Float, val t: Float, val r: Float, val b: Float)

object Blocks {
    const val MAX = 6

    val ALL = listOf(
        Block("ram", { "RAM" }) { c, l, t, r, b, s -> Widgets.miniPanel(c, l, t, r, b, 2, "mem", c.col.mem, s.ramPct, c.level(s.ramPct, 80.0, 92.0), Widgets.gib(s.memory.total - s.memory.available) + "/" + Widgets.gib(s.memory.total)) },
        Block("disk", { L("Storage", "Depolama") }) { c, l, t, r, b, s -> Widgets.miniPanel(c, l, t, r, b, 3, "disk", c.col.disk, s.diskPct, c.level(s.diskPct, 80.0, 92.0), L("free ", "boş ") + "%.0fG".format(s.storage.available / 1e9)) },
        Block("battery", { L("Battery", "Pil") }) { c, l, t, r, b, s ->
            val p = s.battery?.percent?.toDouble() ?: 0.0
            Widgets.miniPanel(c, l, t, r, b, 4, L("bat", "pil"), c.col.bat, p, c.batteryColor(p), listOfNotNull(s.battery?.tempC?.let { tempText(s.fahrenheit, it) }, s.battery?.powerW?.let { "%.1fW".format(it) }).joinToString(" "))
        },
        Block("cpu", { "CPU" }) { c, l, t, r, b, s ->
            Widgets.miniPanel(c, l, t, r, b, 1, "cpu", c.col.cpu, s.freqPct, c.level(s.cpuTemp, 60.0, 80.0), s.cpuTemp?.let { tempText(s.fahrenheit, it) } ?: "")
        },
        Block("heat", { L("Heat", "Isı") }) { c, l, t, r, b, s -> Widgets.heatIn(c, s, l, t, r, b, stack = r - l < c.dp(150f)) },
        Block("net", { L("Network", "Ağ") }) { c, l, t, r, b, s -> Widgets.netIn(c, s, l, t, r, b) },
        Block("health", { L("Battery health", "Pil sağlığı") }) { c, l, t, r, b, s -> Widgets.healthIn(c, s, l, t, r, b) },
        Block("clock", { L("Clock", "Saat") }) { c, l, t, r, b, _ -> clock(c, l, t, r, b) },
        Block("device", { L("Device", "Cihaz") }) { c, l, t, r, b, s -> device(c, l, t, r, b, s) },
    )

    val IDS = ALL.map { it.id }

    /** Saat bitmap içinde çizilir (ayrı saat satırı kullanılamaz: blok herhangi bir yerde olabilir). */
    private fun clock(c: WidgetCanvas, l: Float, t: Float, r: Float, b: Float) {
        c.panel(l, t, r, b, 5, L("clock", "saat"), c.col.accent)
        val now = Date()
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        val date = SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(now)
        val room = r - l - c.dp(16f)
        val ts = c.fit(time, room, ((b - t) / c.density * 0.45f).coerceIn(12f, 40f), bold = true)
        val ds = c.fit(date, room, 11f)
        val mid = (t + b) / 2
        c.text(time, l + (r - l - c.measure(time, ts, true)) / 2, mid + c.dp(ts) * 0.2f, ts, c.col.text, bold = true)
        c.text(date, l + (r - l - c.measure(date, ds)) / 2, mid + c.dp(ts) * 0.2f + c.dp(ds) + c.dp(4f), ds, c.col.dim)
    }

    private fun device(c: WidgetCanvas, l: Float, t: Float, r: Float, b: Float, s: Snapshot) {
        c.panel(l, t, r, b, 1, L("device", "cihaz"), c.col.accent)
        val room = r - l - c.dp(16f)
        val x = l + c.dp(8f)
        val ns = c.fit(s.name, room, ((b - t) / c.density * 0.28f).coerceIn(10f, 18f), bold = true)
        val base = t + c.dp(10f) + c.dp(ns)
        c.text(s.name, x, base, ns, c.col.text, bold = true)
        if (s.chip.known && base + c.dp(14f) < b) {
            c.text(s.chip.name, x, base + c.dp(14f), c.fit(s.chip.name, room, 10f, bold = true), s.chip.color.toArgb(), bold = true)
        }
    }

    fun drawAll(c: WidgetCanvas, s: Snapshot, ids: List<String>) {
        val pad = c.dp(8f)
        val l = pad
        val t = pad + c.dp(6f)
        val blocks = ids.mapNotNull { id -> ALL.firstOrNull { it.id == id } }
        val cells = layoutBlocks(blocks.size, c.width - 2 * pad, c.height - pad - t, c.dp(10f))
        blocks.zip(cells).forEach { (blk, cell) ->
            blk.draw(c, l + cell.l, t + cell.t, l + cell.r, t + cell.b, s)
        }
    }
}

/**
 * Blok düzeni: n kutuyu w x h alana yerleştirir (hücreler arası gap; birim çağıranın). Saf fonksiyon.
 * 1 tam; 2 yan yana (yükseklik > genişlikse üst üste); 3 üstte geniş biri + altta ikisi (çok yatay şeritte 3 sütun);
 * 4 2x2; 5 üstte 3 + altta 2; 6 3x2.
 */
fun layoutBlocks(n: Int, w: Float, h: Float, gap: Float = 0f): List<Cell> {
    fun row(top: Float, rowH: Float, k: Int): List<Cell> {
        val cw = (w - gap * (k - 1)) / k
        return List(k) { Cell(it * (cw + gap), top, it * (cw + gap) + cw, top + rowH) }
    }
    fun rows(counts: List<Int>): List<Cell> {
        val rh = (h - gap * (counts.size - 1)) / counts.size
        return counts.flatMapIndexed { i, k -> row(i * (rh + gap), rh, k) }
    }
    return when (n.coerceIn(1, Blocks.MAX)) {
        1 -> rows(listOf(1))
        2 -> if (h > w) rows(listOf(1, 1)) else rows(listOf(2))
        3 -> if (w >= 2.2f * h) rows(listOf(3)) else rows(listOf(1, 2))
        4 -> rows(listOf(2, 2))
        5 -> rows(listOf(3, 2))
        else -> rows(listOf(3, 3))
    }
}

/** appWidgetId başına blok listesi; "ram,battery,clock" metni olarak saklanır. */
object WidgetBlocks {
    val DEFAULT = listOf("ram", "battery", "clock", "net")

    private fun p(ctx: Context) = ctx.getSharedPreferences("widget_bloklar", Context.MODE_PRIVATE)

    /** Bilinmeyen ve tekrar eden id'ler atılır, en fazla 6 tutulur; boş kalırsa varsayılan. */
    fun parse(saved: String?): List<String> =
        saved.orEmpty().split(",").filter { it in Blocks.IDS }.distinct().take(Blocks.MAX).ifEmpty { DEFAULT }

    fun get(ctx: Context, id: Int) = parse(p(ctx).getString(id.toString(), null))

    fun set(ctx: Context, id: Int, blocks: List<String>) { p(ctx).edit().putString(id.toString(), parse(blocks.joinToString(",")).joinToString(",")).apply() }

    fun remove(ctx: Context, id: Int) { p(ctx).edit().remove(id.toString()).apply() }
}
