package com.deotron.konsolwidget

import android.content.Context

/** Bir widget kopyasının stili. null = bugünkü varsayılan (sabit slate renkler, uygulamadaki yazı tipi). opacity: yüzde 20..100. */
data class WidgetStyle(val themeId: String? = null, val fontId: String? = null, val opacity: Int = DEFAULT_OPACITY, val tap: String = WidgetTap.REFRESH) {
    companion object {
        const val DEFAULT_OPACITY = 80 // eski widget_bg (#CC) ile aynı: mevcut widget'lar değişmesin
    }
}

/** Dokununca eylemi: refresh, app, tab:<ad>, torch, clean_ram. Metin olarak saklanır; bilinmeyen değer refresh sayılır. */
object WidgetTap {
    const val REFRESH = "refresh"
    const val APP = "app"
    const val TORCH = "torch"
    const val CLEAN_RAM = "clean_ram"
    const val ACTION_TORCH = "com.deotron.konsolwidget.FENER"
    val TABS = listOf(Tab.DASHBOARD, Tab.BATTERY, Tab.CPU, Tab.NETWORK, Tab.STORAGE, Tab.THERMAL, Tab.TESTS, Tab.SECURITY)

    fun tab(action: String): Tab? = action.removePrefix("tab:").takeIf { action.startsWith("tab:") }?.let { n -> TABS.firstOrNull { it.name.equals(n, true) } }

    fun parse(s: String?): String =
        if (s == REFRESH || s == APP || s == TORCH || s == CLEAN_RAM || (s != null && tab(s) != null)) s else REFRESH

    /** Açılış intent'indeki sekme adı; geçersizse pano. */
    fun tabOrDashboard(name: String?) = TABS.firstOrNull { it.name.equals(name, true) } ?: Tab.DASHBOARD
}

/** appWidgetId başına stil; "tema|font|opak|dokunma" metni olarak saklanır (boş alan = null; eski 3 alanlı kayıt okunur). */
object WidgetStyles {
    private fun p(ctx: Context) = ctx.getSharedPreferences("widget_stil", Context.MODE_PRIVATE)

    // defaultTap: kayıt yokken widget türünün varsayılan dokunma eylemi
    fun get(ctx: Context, id: Int, defaultTap: String = WidgetTap.REFRESH): WidgetStyle {
        val parts = p(ctx).getString(id.toString(), null)?.split("|") ?: return WidgetStyle(tap = defaultTap)
        if (parts.size != 3 && parts.size != 4) return WidgetStyle(tap = defaultTap)
        return WidgetStyle(
            parts[0].ifEmpty { null }, parts[1].ifEmpty { null },
            (parts[2].toIntOrNull() ?: WidgetStyle.DEFAULT_OPACITY).coerceIn(20, 100),
            WidgetTap.parse(parts.getOrNull(3)),
        )
    }

    fun set(ctx: Context, id: Int, s: WidgetStyle) {
        p(ctx).edit().putString(id.toString(), "${s.themeId ?: ""}|${s.fontId ?: ""}|${s.opacity}|${s.tap}").apply()
    }

    fun remove(ctx: Context, id: Int) { p(ctx).edit().remove(id.toString()).apply() }
}
