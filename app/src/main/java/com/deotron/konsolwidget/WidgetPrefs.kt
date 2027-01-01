package com.deotron.konsolwidget

import android.content.Context

/** Widget'ta neyin görüneceği. Gizlenen satırlar saklanır; yeni eklenen satırlar varsayılan olarak görünür. */
data class WidgetPrefs(
    val hiddenRows: Set<String> = emptySet(),
    val clock: Boolean = true,
    val history: Boolean = true,
) {
    fun save(ctx: Context) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putStringSet("hiddenRows", hiddenRows)
            .putBoolean("clock", clock)
            .putBoolean("history", history)
            .apply()
    }

    companion object {
        private const val FILE = "widget_ayar"

        /** Satır kodu -> ekranda görünen adın kaynağı. Kodlar kayıtlı tercihlerde kullanılır, değiştirme. */
        val ROWS = listOf(
            "cpu" to R.string.row_cpu,
            "memory" to R.string.row_memory,
            "battery" to R.string.row_battery,
            "network" to R.string.row_network,
            "storage" to R.string.row_storage,
            "apps" to R.string.row_apps,
        )

        fun load(ctx: Context): WidgetPrefs {
            val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            return WidgetPrefs(
                hiddenRows = p.getStringSet("hiddenRows", null)?.toSet() ?: emptySet(),
                clock = p.getBoolean("clock", true),
                history = p.getBoolean("history", true),
            )
        }
    }
}
