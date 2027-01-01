package com.deotron.konsolwidget

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** Uygulama renk teması. hidden: kabukta gizli bir komutla açılır. */
data class Theme(
    val id: String, val name: String,
    val bg: Long, val surface: Long, val line: Long, val text: Long, val dim: Long,
    val accent: Long, val ok: Long, val warn: Long, val crit: Long,
    val hidden: Boolean = false,
)

object Themes {
    val ALL = listOf(
        Theme("slate", "Slate", 0xFF1B1E20, 0xFF232627, 0xFF3A4044, 0xFFE6EAEC, 0xFF8B969B, 0xFF3DAEE9, 0xFF1CDC9A, 0xFFFDBC4B, 0xFFF25555),
        Theme("violet", "Violet", 0xFF21222C, 0xFF282A36, 0xFF44475A, 0xFFF8F8F2, 0xFF8390B7, 0xFFBD93F9, 0xFF50FA7B, 0xFFF1FA8C, 0xFFFF5555),
        Theme("amber", "Amber", 0xFF1D2021, 0xFF282828, 0xFF504945, 0xFFEBDBB2, 0xFF9A8C7E, 0xFF83A598, 0xFFB8BB26, 0xFFFABD2F, 0xFFFB533F),
        Theme("frost", "Frost", 0xFF242933, 0xFF2E3440, 0xFF4C566A, 0xFFECEFF4, 0xFF919CB1, 0xFF88C0D0, 0xFFA3BE8C, 0xFFEBCB8B, 0xFFCF888F),
        Theme("lilac", "Lilac", 0xFF11111B, 0xFF1E1E2E, 0xFF45475A, 0xFFCDD6F4, 0xFF81869D, 0xFF89B4FA, 0xFFA6E3A1, 0xFFF9E2AF, 0xFFF38BA8),
        Theme("dusk", "Dusk", 0xFF16161E, 0xFF1A1B26, 0xFF3B4261, 0xFFC0CAF5, 0xFF7981AB, 0xFF7AA2F7, 0xFF9ECE6A, 0xFFE0AF68, 0xFFF7768E),
        Theme("phosphor", "Phosphor", 0xFF020A04, 0xFF06140A, 0xFF0F3A1A, 0xFF7CFC7C, 0xFF2E8C57, 0xFF00FF41, 0xFF00FF41, 0xFFADFF2F, 0xFFFF3B3B, hidden = true),
    )

    /** Seçili tema; Compose bunu okuduğu için değişince bütün ekran yeniden çizilir. */
    var current by mutableStateOf(ALL[0])
        private set

    private fun p(ctx: Context) = ctx.getSharedPreferences("tema", Context.MODE_PRIVATE)

    /** Eski adlarla kaydedilmiş seçim ve açılmış gizli temalar yeni adlara çevrilir. */
    private val LEGACY = mapOf("breeze" to "slate", "dracula" to "violet", "gruvbox" to "amber", "nord" to "frost", "catppuccin" to "lilac", "tokyonight" to "dusk", "matrix" to "phosphor")

    private fun unlocked(ctx: Context) = (p(ctx).getStringSet("acik", null) ?: emptySet()).map { LEGACY[it] ?: it }.toSet()

    fun load(ctx: Context) {
        current = ALL.firstOrNull { it.id == p(ctx).getString("id", null)?.let { id -> LEGACY[id] ?: id } && available(ctx, it) } ?: ALL[0]
    }

    fun available(ctx: Context, t: Theme) = !t.hidden || t.id in unlocked(ctx)

    fun list(ctx: Context) = ALL.filter { available(ctx, it) }

    /** Temayı seçer; yoksa ya da kilitliyse false. */
    fun set(ctx: Context, id: String): Boolean {
        val t = ALL.firstOrNull { it.id == id.lowercase() && available(ctx, it) } ?: return false
        current = t
        p(ctx).edit().putString("id", t.id).apply()
        return true
    }

    fun unlock(ctx: Context, id: String) {
        val open = unlocked(ctx) + id
        p(ctx).edit().putStringSet("acik", open).apply()
    }

    fun color(v: Long) = Color(v)
}

/** Sekme rengi: temanın vurgu/ok/uyarı/kritik renklerinden; 4'ten sonrası hue kaydırmayla türer ve zemine karşı ≥3:1 kalır. */
fun tabColor(tab: Tab, t: Theme): Color {
    val i = tab.ordinal
    val base = Color(listOf(t.accent, t.ok, t.warn, t.crit)[i % 4])
    val hsv = hsvOf(base)
    // Phosphor'da vurgu ve ok aynı yeşil: kopya 40 derece kayar
    val h = (hsv[0] + 30f * (i / 4) + if (i % 4 != 0 && base == Color(t.accent)) 40f else 0f) % 360f
    var sat = hsv[1]; var v = hsv[2]
    var c = Color.hsv(h, sat, v)
    // Kaydırılan ton koyu zeminde sönükleşebilir: önce parlaklık, tavanda doygunluk azalarak kontrast ≥3 tutulur
    while (minOf(contrast(c, Color(t.bg)), contrast(c, Color(t.surface))) < 3f && (v < 1f || sat > 0f)) {
        if (v < 1f) v = minOf(1f, v + 0.05f) else sat = maxOf(0f, sat - 0.05f)
        c = Color.hsv(h, sat, v)
    }
    return c
}

fun contrast(a: Color, b: Color): Float {
    val l1 = a.luminance(); val l2 = b.luminance()
    return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
}

private fun hsvOf(c: Color): FloatArray {
    val mx = maxOf(c.red, c.green, c.blue); val d = mx - minOf(c.red, c.green, c.blue)
    val h = when {
        d == 0f -> 0f
        mx == c.red -> 60f * (((c.green - c.blue) / d + 6f) % 6f)
        mx == c.green -> 60f * ((c.blue - c.red) / d + 2f)
        else -> 60f * ((c.red - c.green) / d + 4f)
    }
    return floatArrayOf(h, if (mx == 0f) 0f else d / mx, mx)
}
