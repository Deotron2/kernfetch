package com.deotron.konsolwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews
import androidx.core.widget.RemoteViewsCompat
import com.deotron.konsolwidget.WidgetCanvas.Companion.ACCENT
import com.deotron.konsolwidget.WidgetCanvas.Companion.AMBER
import com.deotron.konsolwidget.WidgetCanvas.Companion.DIM
import com.deotron.konsolwidget.WidgetCanvas.Companion.GREEN
import com.deotron.konsolwidget.WidgetCanvas.Companion.RED
import com.deotron.konsolwidget.WidgetCanvas.Companion.batteryColor
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date
import kotlin.concurrent.thread

/**
 * Ana ekran widget'ı: telefonun durumunu terminal görünümünde gösterir.
 * Widget'a dokununca hemen yeniden ölçer; ayrıca Updater ~15 dakikada bir ölçer.
 */
class KonsolWidget : AppWidgetProvider() {
    override fun onEnabled(ctx: Context) = Updater.schedule(ctx)

    // Bu türün son kopyası kaldırıldı: başka widget kalmadıysa ölçüm durur
    override fun onDisabled(ctx: Context) = Updater.schedule(ctx)

    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        Updater.schedule(ctx)
        refreshInBackground(ctx)
    }

    // Widget yeniden boyutlandırılınca kart / kompakt satır seçimi değişir
    override fun onAppWidgetOptionsChanged(ctx: Context, manager: AppWidgetManager, id: Int, options: Bundle) = render(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACTION_REFRESH) refreshInBackground(ctx)
    }

    /** Ölçüm birkaç yüz milisaniye sürebilir; yayın alıcısını bekletmeden arka planda yapılır. */
    private fun refreshInBackground(ctx: Context) {
        val pending = goAsync()
        thread {
            try {
                Updater.refresh(ctx.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.deotron.konsolwidget.YENILE"


        // Widget yüksekliği (dp) bunların altındaysa: kart yerine tek satır / saat gizli
        private const val COMPACT_BELOW_DP = 260
        private const val CLOCK_BELOW_DP = 170

        private const val CARD_ITEM_ID = 1L
        private const val HISTORY_ITEM_ID = 2L
        private const val SPARK = "▁▂▃▄▅▆▇█"
        private const val HISTORY_TEXT_SP = 11f // widget_history.xml ile aynı
        private const val LABEL_CHARS = 5 // "pil  "
        private const val VALUE_CHARS = 6 // " 42°C"

        fun render(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx)
            for (id in manager.getAppWidgetIds(ComponentName(ctx, KonsolWidget::class.java))) {
                // Dikey ekranda widget'ın gerçek boyutu: genişlik MIN_WIDTH, yükseklik MAX_HEIGHT
                val options = manager.getAppWidgetOptions(id)
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
                    .takeIf { it > 0 } ?: options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 400)
                val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
                manager.updateAppWidget(id, views(ctx, id, width, height))
            }
        }

        /** Verilen boyutta (dp) widget görünümü; uygulamadaki galeri de önizleme için bunu kullanır. */
        fun views(ctx: Context, id: Int, width: Int, height: Int): RemoteViews {
            TempHistory.load(ctx)
            val prefs = WidgetPrefs.load(ctx)
            val state = Updater.lastState(ctx)
            val now = System.currentTimeMillis() / 1000

            val refresh = Intent(ctx, KonsolWidget::class.java).setAction(ACTION_REFRESH)
            val refreshTap = PendingIntent.getBroadcast(ctx, 0, refresh, PendingIntent.FLAG_IMMUTABLE)
            // Liste öğeleri bu şablonu doldurur; doldurulabilmesi için değiştirilebilir olmalı
            val refreshTemplate = PendingIntent.getBroadcast(
                ctx, 1, refresh, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val openApp = PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val updated = state?.num("ts")?.let {
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.toLong() * 1000))
            }

            val items = RemoteViewsCompat.RemoteCollectionItems.Builder()
                .setHasStableIds(true)
                .setViewTypeCount(3)
                .apply {
                    if (state != null) {
                        val main = if (height < COMPACT_BELOW_DP) line(ctx, state, prefs) else card(ctx, state, prefs, now)
                        main.setOnClickFillInIntent(R.id.item_root, Intent())
                        addItem(CARD_ITEM_ID, main)
                        if (prefs.history && height >= COMPACT_BELOW_DP) {
                            val history = history(ctx, now, width)
                            history.setOnClickFillInIntent(R.id.item_root, Intent())
                            addItem(HISTORY_ITEM_ID, history)
                        }
                    }
                }
                .build()

            val views = RemoteViews(ctx.packageName, R.layout.widget)
            views.setViewVisibility(R.id.widget_clock, if (!prefs.clock || height < CLOCK_BELOW_DP) View.GONE else View.VISIBLE)
            RemoteViewsCompat.setRemoteAdapter(ctx, views, id, R.id.widget_list, items)
            views.setEmptyView(R.id.widget_list, R.id.widget_empty)
            views.setPendingIntentTemplate(R.id.widget_list, refreshTemplate)
            views.setOnClickPendingIntent(R.id.widget_root, refreshTap)
            views.setTextViewText(
                R.id.widget_footer,
                listOfNotNull(updated?.let { ctx.getString(R.string.updated, it) }, ctx.getString(R.string.open_settings))
                    .joinToString(" · "),
            )
            views.setOnClickPendingIntent(R.id.widget_footer, openApp)
            return views
        }

        /** Konsoldaki kart düzeni: başlık, etiketli satırlar, alt bilgi. */
        private fun card(ctx: Context, s: JSONObject, prefs: WidgetPrefs, now: Long): RemoteViews {
            val title = SpannableStringBuilder().apply {
                bold(s.str("model") ?: "Android", ACCENT)
                if (s.optJSONObject("battery").str("status") == "charging") color("  ⚡", AMBER)
            }
            val rows = rows(ctx, s, prefs.hiddenRows)
            val labelWidth = (rows.maxOfOrNull { it.first.length } ?: 0) + 2
            val body = SpannableStringBuilder()
            rows.forEachIndexed { i, (label, value) ->
                if (i > 0) body.append("\n")
                body.append(label.padEnd(labelWidth))
                body.append(value)
            }
            val footer = listOfNotNull(
                s.str("os_version"),
                s.num("uptime_s")?.let { ctx.getString(R.string.uptime, duration(ctx, it.toLong())) },
            ).joinToString(" · ")

            return RemoteViews(ctx.packageName, R.layout.widget_card).apply {
                setTextViewText(R.id.card_title, title)
                setTextViewText(R.id.card_body, body)
                setTextViewText(R.id.card_footer, footer)
            }
        }

        /** Widget alçakken tek satır: "● Pixel 8  pil %59 · 30°C · RAM %60" */
        private fun line(ctx: Context, s: JSONObject, prefs: WidgetPrefs): RemoteViews {
            val text = SpannableStringBuilder().apply {
                color("● ", GREEN)
                bold((s.str("model") ?: "Android").take(14), ACCENT)
                val battery = s.optJSONObject("battery")
                if ("battery" !in prefs.hiddenRows) battery.num("percent")?.let { p ->
                    color("  ${ctx.getString(R.string.row_battery)} ", DIM)
                    color(pctText(p.toInt()), batteryColor(p))
                    battery.num("temp_c")?.let { append(" "); level(tempText(ctx, it), it, 40.0, 45.0) }
                }
                if ("memory" !in prefs.hiddenRows) s.optJSONObject("ram").num("percent")?.let { p ->
                    color(" · RAM ", DIM)
                    level(pctText(p.toInt()), p, 80.0, 92.0)
                }
            }
            return RemoteViews(ctx.packageName, R.layout.widget_line).apply { setTextViewText(R.id.item_root, text) }
        }

        private fun rows(ctx: Context, s: JSONObject, hidden: Set<String>): List<Pair<String, SpannableStringBuilder>> {
            val rows = mutableListOf<Pair<String, SpannableStringBuilder>>()
            fun row(code: String, label: Int, build: SpannableStringBuilder.() -> Unit) {
                if (code in hidden) return
                val value = SpannableStringBuilder().apply(build)
                if (value.isNotEmpty()) rows += ctx.getString(label) to value
            }
            fun SpannableStringBuilder.sep() { if (isNotEmpty()) color(" · ", DIM) }

            row("cpu", R.string.row_cpu) {
                // Android root olmadan işlemci sıcaklığını vermez; genel ısınma durumunu verir
                s.str("thermal_status")?.let { t ->
                    val name = THERMAL[t]?.let { ctx.getString(it) } ?: t
                    color("${ctx.getString(R.string.thermal)}: $name", if (t == "none" || t == "light") GREEN else if (t == "moderate") AMBER else RED)
                }
            }
            s.optJSONObject("ram")?.let { r ->
                row("memory", R.string.row_memory) {
                    r.num("percent")?.let { level(pctText(it.toInt()), it, 80.0, 92.0) }
                    val used = r.num("used_mb")
                    val total = r.num("total_mb")
                    if (used != null && total != null) { sep(); color("%.1f / %.0f GB".format(used / 1024, total / 1024), DIM) }
                }
            }
            s.optJSONObject("battery")?.let { b ->
                row("battery", R.string.row_battery) {
                    b.num("percent")?.let { color(pctText(it.toInt()), batteryColor(it)) }
                    BATTERY[b.str("status")]?.let { sep(); color(ctx.getString(it), DIM) }
                    b.num("power_w")?.takeIf { it >= 0.1 }?.let { sep(); color("%.1f W".format(it), DIM) }
                    b.num("time_left_min")?.let { sep(); color(duration(ctx, it.toLong() * 60), DIM) }
                    b.num("temp_c")?.let { sep(); level(tempText(ctx, it), it, 40.0, 45.0) }
                }
            }
            s.optJSONObject("net")?.let { n ->
                row("network", R.string.row_network) {
                    append("↓ ${rate(n.num("down_kbps"))}  ↑ ${rate(n.num("up_kbps"))}")
                    n.optJSONArray("ifaces").objects().forEach { i ->
                        val dbm = i.num("signal_dbm")
                        when (i.str("kind")) {
                            "wifi" -> {
                                sep(); color("${ctx.getString(R.string.wifi)} ", DIM)
                                dbm?.let { level("${it.toInt()} dBm", -it, 60.0, 70.0) }
                            }
                            "mobile" -> {
                                sep(); color("${ctx.getString(R.string.mobile)} ", DIM)
                                dbm?.let { level("${it.toInt()} dBm", -it, 95.0, 110.0) }
                                i.str("operator")?.let { color(" $it", DIM) }
                            }
                        }
                    }
                    if (n.optBoolean("vpn")) { sep(); color(ctx.getString(R.string.vpn_on), ACCENT) }
                }
            }
            row("storage", R.string.row_storage) {
                s.optJSONArray("disks").objects().firstOrNull()?.let { d ->
                    d.num("percent")?.let { level(pctText(it.toInt()), it, 80.0, 92.0) }
                    d.num("total_gb")?.let { sep(); color("${it.toInt()} GB", DIM) }
                }
            }
            if ("apps" !in hidden) {
                s.optJSONArray("apps").objects().take(3).forEachIndexed { i, a ->
                    val line = SpannableStringBuilder().apply {
                        append(a.optString("name").take(16))
                        color(" " + duration(ctx, a.optLong("minutes") * 60), DIM)
                    }
                    rows += (if (i == 0) ctx.getString(R.string.row_apps) else "") to line
                }
            }
            return rows
        }

        /**
         * Son 24 saatin pil sıcaklığı, iki satır yüksekliğinde blok karakterlerle (16 kademe).
         * Genişlik widget'a göre hesaplanır; her karakter (24 saat / karakter sayısı) süresinin en yüksek değeri.
         */
        private fun history(ctx: Context, now: Long, widthDp: Int): RemoteViews {
            // Sabit genişlikli yazı tipinde bir karakter yaklaşık 0,6 em; widget'ın iç boşluğu 20 dp
            val charDp = HISTORY_TEXT_SP * ctx.resources.configuration.fontScale * 0.6f
            val chars = ((widthDp - 20) / charDp).toInt()
            val count = (chars - LABEL_CHARS - VALUE_CHARS - 2).coerceIn(12, 90) // 2 karakter pay: satır taşmasın

            val text = SpannableStringBuilder()
            val label = ctx.getString(R.string.history_battery)
            val (warn, crit) = 40.0 to 45.0
            TempHistory.series(TempHistory.PHONE, now, count).forEach { (_, values) ->
                val known = values.filterNotNull()
                val low = known.min()
                val high = maxOf(known.max(), low + 5) // küçük oynamalar dağ gibi görünmesin
                val levels = values.map { v -> v?.let { ((it - low) / (high - low) * 15).toInt().coerceIn(0, 15) } }

                if (text.isNotEmpty()) text.append("\n")
                text.color(label.padEnd(LABEL_CHARS), DIM)
                values.forEachIndexed { j, v ->
                    val level = levels[j]
                    if (v == null || level == null || level < 8) text.append(" ") else text.level(SPARK[level - 8].toString(), v, warn, crit)
                }
                text.append("\n").append(" ".repeat(LABEL_CHARS))
                values.forEachIndexed { j, v ->
                    val level = levels[j]
                    if (v == null || level == null) text.color("·", DIM) else text.level(SPARK[minOf(level, 7)].toString(), v, warn, crit)
                }
                values.lastOrNull { it != null }?.let { text.append(" "); text.level(tempText(ctx, it), it, warn, crit) }
            }

            val out = SpannableStringBuilder()
            out.color(ctx.getString(R.string.history_command) + "\n", GREEN)
            if (text.isEmpty()) {
                out.color(ctx.getString(R.string.collecting), DIM)
            } else {
                out.append(text).append("\n")
                val axis = StringBuilder(" ".repeat(count))
                fun mark(label: String, at: Int) = label.forEachIndexed { k, c -> if (at + k in 0 until count) axis[at + k] = c }
                val nowLabel = ctx.getString(R.string.axis_now)
                mark(ctx.getString(R.string.axis_start), 0)
                mark(ctx.getString(R.string.axis_middle), count / 2 - 2)
                mark(nowLabel, count - nowLabel.length)
                out.color(" ".repeat(LABEL_CHARS) + axis, DIM)
            }
            return RemoteViews(ctx.packageName, R.layout.widget_history).apply { setTextViewText(R.id.item_root, out) }
        }

        private val THERMAL = mapOf(
            "none" to R.string.thermal_none, "light" to R.string.thermal_light, "moderate" to R.string.thermal_moderate,
            "severe" to R.string.thermal_severe, "critical" to R.string.thermal_critical,
            "emergency" to R.string.thermal_emergency, "shutdown" to R.string.thermal_shutdown,
        )
        private val BATTERY = mapOf(
            "charging" to R.string.battery_charging, "discharging" to R.string.battery_discharging,
            "full" to R.string.battery_full, "not_charging" to R.string.battery_not_charging,
        )

        private fun SpannableStringBuilder.color(text: String, color: Int) {
            val start = length
            append(text)
            setSpan(ForegroundColorSpan(color), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        private fun SpannableStringBuilder.bold(text: String, color: Int) {
            val start = length
            append(text)
            setSpan(StyleSpan(Typeface.BOLD), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(color), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        /** Değer eşiklere göre yeşil / sarı / kırmızı yazılır. */
        private fun SpannableStringBuilder.level(text: String, value: Double, warn: Double, crit: Double) =
            color(text, if (value >= crit) RED else if (value >= warn) AMBER else GREEN)
    }
}
