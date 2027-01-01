package com.deotron.konsolwidget

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import android.widget.RemoteViews
import kotlin.concurrent.thread
import kotlin.math.roundToInt

const val CLEAN_RAM = 1
const val CLEAN_DISK = 2
const val CLEAN_BOTH = 3 // robota dokununca ikisi birden

/** Çubuk verisi: used 0..1 kullanılan oran; before doluysa temizlik sonrası, öncesindeki oran. */
class Gauge(val used: Double, val label: String, val before: Double? = null)

// Özgün piksel robot (Logo.kt'deki robotun sade hâli); # gövde, O göz
private val ROBOT = listOf(
    "#.........#",
    ".#.......#.",
    "###########",
    "#.........#",
    "#..O...O..#",
    "#.........#",
    "###########",
    "..#.....#..",
    ".##.....##.",
)

/**
 * Temizleyici widget'ının bir karesi. which: 0 boşta, CLEAN_RAM, CLEAN_DISK; frame 0..frames.
 * Süpürme/dağılma yalnızca görsel ilerleme; sayı yalnızca son karede result olarak (ölçülen) yazılır.
 */
fun drawClean(c: WidgetCanvas, which: Int, frame: Int, frames: Int, result: String?, diskResult: String? = result, ram: Gauge = Gauge(0.5, "-"), disk: Gauge = Gauge(0.5, "-")) {
    val g = c.canvas
    val paint = Paint()
    fun rect(l: Float, t: Float, r: Float, b: Float, color: Int, style: Paint.Style = Paint.Style.FILL) {
        paint.style = style
        paint.strokeWidth = c.dp(1.2f)
        paint.color = color
        g.drawRect(l, t, r, b, paint)
    }
    val w = c.width.toFloat()
    val h = c.height.toFloat()
    val pad = c.dp(4f)
    // Robot orta dokunma alanına (70 dp) sığsın
    val px = minOf((h - 2 * pad) / ROBOT.size, c.dp(5.5f)).toInt().coerceAtLeast(1).toFloat()
    val running = which != 0 && frame < frames
    val progress = if (which != 0 && frames > 0) frame.toFloat() / frames else 0f

    // Robot ortada
    val mx = w / 2 - 11 * px / 2
    val my = (h - ROBOT.size * px) / 2
    ROBOT.forEachIndexed { y, row ->
        row.forEachIndexed { x, ch ->
            if (ch != '.') rect(mx + x * px, my + y * px, mx + (x + 1) * px, my + (y + 1) * px, if (ch == 'O') (if (running) c.col.amber else c.col.text) else c.col.green)
        }
    }
    // RAM çalışırken robot süpürür: sap ve kıl, kareyle sallanır
    if (which and CLEAN_RAM != 0 && running) {
        for (y in 2..8) rect(mx + 11 * px, my + y * px, mx + 12 * px, my + (y + 1) * px, c.col.amber)
        val from = if (frame % 2 == 0) 10 else 11
        rect(mx + from * px, my + 8 * px, mx + 12 * px, my + 9 * px, c.col.amber)
    }

    val zone = c.dp(35f)
    val buttons = listOf(
        Triple(CLEAN_RAM, "[ RAM ]", pad to (w / 2 - zone)),
        Triple(CLEAN_DISK, "[ DISK ]", (w / 2 + zone) to (w - pad)),
    )
    for ((id, label, span) in buttons) {
        val (l, r) = span
        val t = pad
        val b = h - pad
        val mine = which and id != 0
        val res = if (id == CLEAN_DISK) diskResult else result
        val done = mine && res != null && frame >= frames
        rect(l, t, r, b, if (done) c.col.green else if (mine) c.col.accent else c.col.line, Paint.Style.STROKE)
        val size = c.fit(label, r - l - c.dp(8f), 11f, bold = true)
        c.text(label, (l + r) / 2 - c.measure(label, size, true) / 2, t + c.dp(14f), size, c.col.text, bold = true)

        val top = t + c.dp(19f)
        val bottom = b - c.dp(5f)
        val inner = c.dp(7f)
        val gauge = if (id == CLEAN_DISK) disk else ram
        // Piksel çubuk: dolu hücreler kullanılan oran, temizlik sonrası boşalan kısım sönük sarı
        val cell = minOf(c.dp(5f), (bottom - top) / 2)
        val gap = c.dp(1.5f)
        val x0 = l + inner
        val count = ((r - l - 2 * inner + gap) / (cell + gap)).toInt().coerceAtLeast(1)
        val level = (gauge.used * count).roundToInt().coerceIn(0, count)
        // Temizlik sürerken çubuk tamamen doludan gerçek seviyeye boşalır (dolduruyor gibi görünmesin)
        val lit = if (mine && running) (count - progress * (count - level)).roundToInt().coerceIn(level, count) else level
        val was = ((gauge.before ?: gauge.used) * count).roundToInt().coerceIn(lit, count)
        val cy = top + (bottom - top - c.dp(12f)) / 2
        for (i in 0 until count) {
            val pulse = mine && running && i == lit - 1 // boşalan çubuğun ucu parlar
            val color = when {
                pulse -> c.col.text
                i < lit -> c.gradient(i.toFloat() / (count - 1).coerceAtLeast(1))
                i < was -> (c.col.amber and 0xFFFFFF) or 0x66000000
                else -> c.col.line
            }
            rect(x0 + i * (cell + gap), cy - cell / 2, x0 + i * (cell + gap) + cell, cy + cell / 2, color)
        }
        val text = if (done) res!! else gauge.label
        val s = c.fit(text, r - l - c.dp(10f), 10f, bold = done)
        c.text(text, (l + r) / 2 - c.measure(text, s, done) / 2, bottom - c.dp(1f), s, if (done) c.col.green else c.col.text, bold = done)
    }
}

/** 4x1 temizleyici: [ RAM ] ve [ DISK ] düğmeleri. RAM yayınla, DISK CleanActivity ile çalışır (arka plandan Activity açılamaz). */
class CleanWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) = render(ctx)

    override fun onDeleted(ctx: Context, ids: IntArray) = ids.forEach { WidgetStyles.remove(ctx, it) }

    override fun onAppWidgetOptionsChanged(ctx: Context, manager: AppWidgetManager, id: Int, options: Bundle) = render(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        when (intent.action) {
            ACTION_CLEAN_RAM -> play(ctx, CLEAN_RAM) { Cleaner.freedText(Cleaner.cleanRam(ctx).freed).let { it to it } }
            ACTION_CLEAN_DISK -> { val bytes = intent.getLongExtra("bytes", 0); play(ctx, CLEAN_DISK) { Cleaner.freedText(bytes, own = true).let { it to it } } }
            ACTION_CLEAN_BOTH -> { val bytes = intent.getLongExtra("bytes", 0); play(ctx, CLEAN_BOTH) { Cleaner.freedText(Cleaner.cleanRam(ctx).freed) to Cleaner.freedText(bytes, own = true) } }
        }
    }

    /** Gerçek temizlik animasyonla paralel; son karede ölçülen sonuç, 3 sn sonra eski görünüm. goAsync sınırı (10 sn) içinde kalır. */
    private fun play(ctx: Context, which: Int, work: () -> Pair<String, String>) {
        val app = ctx.applicationContext
        // Art arda basışlar birikmesin: iş sürerken ve bitişten 10 sn sonrasına kadar yeni temizlik başlamaz
        if (busy(which)) {
            Toast.makeText(app, L("Already cleaned, wait a few seconds", "Zaten temizlendi, birkaç saniye bekle"), Toast.LENGTH_SHORT).show()
            return
        }
        animating = true
        val pending = goAsync()
        thread {
            try {
                var text = "—" to "—"
                val job = thread { text = runCatching(work).getOrDefault("—" to "—") }
                val before = gauges(app)
                // Hareket kapalıysa kareler atlanır; iş yine bitene kadar beklenir
                if (Motion.enabled(app)) for (f in 0 until FRAMES) { render(app, which, f, g = before); Thread.sleep(120) }
                job.join()
                val now = gauges(app)
                // Boşalan kısım: öncesi ile şimdiki oran arası (yalnızca basılan düğmede)
                val after = Gauge(now.first.used, now.first.label, if (which and CLEAN_RAM != 0) before.first.used else null) to
                    Gauge(now.second.used, now.second.label, if (which and CLEAN_DISK != 0) before.second.used else null)
                render(app, which, FRAMES, text.first, text.second, after)
                // Widget küçük kalır: sonucu bildirim izni istemeden Toast ile de göster
                Handler(Looper.getMainLooper()).post { Toast.makeText(app, when (which) {
                    CLEAN_RAM -> "RAM: " + text.first
                    CLEAN_DISK -> L("Storage: ", "Depolama: ") + text.second
                    else -> "RAM: ${text.first} · " + L("Storage: ", "Depolama: ") + text.second
                }, Toast.LENGTH_LONG).show() }
                Thread.sleep(3000)
            } finally {
                animating = false
                val until = System.currentTimeMillis() + 10_000
                if (which and CLEAN_RAM != 0) ramUntil = until
                if (which and CLEAN_DISK != 0) diskUntil = until
                render(app)
                pending.finish()
            }
        }
    }

    companion object {
        /** Anlık doluluk: RAM ve depolama çubukları. */
        fun gauges(ctx: Context): Pair<Gauge, Gauge> {
            fun g(total: Long, free: Long): Gauge {
                val used = (total - free).coerceAtLeast(0)
                val frac = if (total > 0) used.toDouble() / total else 0.0
                return Gauge(frac, "%.1f/%.1fG  %d%%".format(used / 1e9, total / 1e9, (frac * 100).roundToInt()))
            }
            val m = Info.memory(ctx)
            val st = Info.storageStats()
            return g(m.total, m.available) to g(st.total, st.available)
        }

        // Animasyon tek widget'ı çizdiği için sürerken hiçbiri çalışmaz; bekleme süreleri düğmeye göre ayrı
        @Volatile private var animating = false
        @Volatile private var ramUntil = 0L
        @Volatile private var diskUntil = 0L
        fun busy(which: Int): Boolean {
            val now = System.currentTimeMillis()
            return animating || (which and CLEAN_RAM != 0 && now < ramUntil) || (which and CLEAN_DISK != 0 && now < diskUntil)
        }
        const val ACTION_CLEAN_RAM = "com.deotron.konsolwidget.TEMIZLE_RAM"
        const val ACTION_CLEAN_DISK = "com.deotron.konsolwidget.TEMIZLE_DISK"
        const val ACTION_CLEAN_BOTH = "com.deotron.konsolwidget.TEMIZLE_IKISI"
        const val FRAMES = 14

        fun render(ctx: Context, which: Int = 0, frame: Int = 0, result: String? = null, diskResult: String? = result, g: Pair<Gauge, Gauge> = gauges(ctx)) {
            val manager = AppWidgetManager.getInstance(ctx)
            for (id in manager.getAppWidgetIds(ComponentName(ctx, CleanWidget::class.java))) {
                val o = manager.getAppWidgetOptions(id)
                val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).takeIf { it > 0 } ?: 300
                val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).takeIf { it > 0 } ?: 70
                manager.updateAppWidget(id, views(ctx, w, h, which, frame, result, diskResult, g, WidgetStyles.get(ctx, id)))
            }
        }

        /** Verilen boyutta (dp) görünüm; galeri önizlemesi de bunu kullanır. */
        fun views(ctx: Context, widthDp: Int, heightDp: Int, which: Int = 0, frame: Int = 0, result: String? = null, diskResult: String? = result, g: Pair<Gauge, Gauge> = gauges(ctx), style: WidgetStyle = WidgetStyle()): RemoteViews {
            val d = ctx.resources.displayMetrics.density
            val canvas = WidgetCanvas(ctx, (widthDp * d).toInt().coerceAtLeast(1), (heightDp.coerceAtLeast(40) * d).toInt(), style)
            runCatching { drawClean(canvas, which, frame, FRAMES, result, diskResult, g.first, g.second) }
            val ram = PendingIntent.getBroadcast(ctx, 10, Intent(ctx, CleanWidget::class.java).setAction(ACTION_CLEAN_RAM), PendingIntent.FLAG_IMMUTABLE)
            val disk = PendingIntent.getActivity(ctx, 11, Intent(ctx, CleanActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            val both = PendingIntent.getActivity(ctx, 12, Intent(ctx, CleanActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("both", true), PendingIntent.FLAG_IMMUTABLE)
            return RemoteViews(ctx.packageName, R.layout.widget_clean).apply {
                setOnClickPendingIntent(R.id.clean_both, both)
                setImageViewBitmap(R.id.widget_image, canvas.bitmap)
                setOnClickPendingIntent(R.id.clean_ram, ram)
                setOnClickPendingIntent(R.id.clean_disk, disk)
            }
        }
    }
}

/** DISK düğmesi: önce kendi önbelleğimizi siler, sistem penceresini açar, sonucu widget'a yollar; saydam, hemen kapanır. */
class CleanActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val both = intent.getBooleanExtra("both", false)
        if (CleanWidget.busy(if (both) CLEAN_BOTH else CLEAN_DISK)) { finish(); return } // çalışıyor ya da bekleme süresinde
        val bytes = Cleaner.cleanOwnCache(this)
        val action = if (both) CleanWidget.ACTION_CLEAN_BOTH else CleanWidget.ACTION_CLEAN_DISK
        sendBroadcast(Intent(this, CleanWidget::class.java).setAction(action).putExtra("bytes", bytes))
        Cleaner.openSystemCache(this)
        finish()
    }
}
