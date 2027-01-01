package com.deotron.konsolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// Widget ve uygulama ekranının ortak biçimlendirme yardımcıları.

fun rate(kbps: Double?) = when {
    kbps == null -> "—"
    kbps >= 1000 -> "%.1f Mbps".format(kbps / 1000)
    else -> "${kbps.toInt()} Kbps"
}

/** Sıcaklık metni: iç değer hep °C, yalnızca görünen metin birime göre. */
fun tempText(fahrenheit: Boolean, c: Double, decimals: Int = 0): String =
    "%.${decimals}f°%s".format(if (fahrenheit) c * 9 / 5 + 32 else c, if (fahrenheit) "F" else "C")

fun tempText(ctx: Context, c: Double, decimals: Int = 0) = tempText(AppPrefs.fahrenheit(ctx), c, decimals)

/** "3g 4sa" / "3d 4h" gibi, telefonun diline göre kısa süre. */
fun duration(ctx: Context, seconds: Long): String {
    val minutes = seconds / 60
    val days = minutes / 1440
    val hours = minutes % 1440 / 60
    return when {
        days > 0 -> ctx.getString(R.string.unit_days_hours, days.toInt(), hours.toInt())
        hours > 0 -> ctx.getString(R.string.unit_hours_minutes, hours.toInt(), (minutes % 60).toInt())
        else -> ctx.getString(R.string.unit_minutes, minutes.toInt())
    }
}

/** JSON'daki sayı; alan yoksa ya da null ise null. */
fun JSONObject?.num(key: String): Double? =
    if (this == null || isNull(key)) null else optDouble(key).takeUnless { it.isNaN() }

fun JSONObject?.str(key: String): String? =
    if (this == null || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** Yüzde: İngilizce "85%", Türkçe "%85". */
fun pctText(v: Int) = L("$v%", "%$v")

/** Neofetch tarzı kısa açık kalma: "1h 36m" / "1sa 36dk". */
fun upShort(seconds: Long) = L("%dh %dm", "%dsa %ddk").format(seconds / 3600, seconds % 3600 / 60)
