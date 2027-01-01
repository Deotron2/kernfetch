package com.deotron.konsolwidget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Telefonu ölçer, sonucu saklar ve widget'ı yeniden çizer. Sürekli açık bir servis yok:
 * WorkManager ~15 dakikada bir (Android'in izin verdiği en sık aralık) ve widget'a dokunulunca çalışır.
 */
object Updater {
    private const val STATE = "son_olcum"
    private const val WORK = "olcum"

    @Synchronized
    fun refresh(ctx: Context) {
        TempHistory.load(ctx)
        val state = PhoneCollector(ctx).collect()
        ctx.getSharedPreferences(STATE, Context.MODE_PRIVATE).edit().putString("state", state.toString()).apply()
        TempHistory.record(TempHistory.PHONE, state)
        TempHistory.saveIfDue(ctx)
        KonsolWidget.render(ctx)
        Widgets.renderAll(ctx)
    }

    /** Son ölçüm (henüz ölçüm yoksa null). */
    fun lastState(ctx: Context): JSONObject? =
        ctx.getSharedPreferences(STATE, Context.MODE_PRIVATE).getString("state", null)
            ?.let { runCatching { JSONObject(it) }.getOrNull() }

    /** replace: ayarlardan aralık değişince mevcut zamanlama güncellensin. */
    /** Ana ekranda widget'ımızdan en az biri varsa ölçüm işini kurar, hiç yoksa iptal eder (boşuna pil harcanmasın). */
    fun schedule(ctx: Context, replace: Boolean = false) {
        val manager = AppWidgetManager.getInstance(ctx)
        val providers = Widgets.ALL.map { it.provider } + KonsolWidget::class.java
        if (providers.none { manager.getAppWidgetIds(ComponentName(ctx, it)).isNotEmpty() }) {
            cancel(ctx)
            return
        }
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            WORK,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<Worker>(AppPrefs.widgetMinutes(ctx), TimeUnit.MINUTES).build(),
        )
    }

    fun cancel(ctx: Context) = WorkManager.getInstance(ctx).cancelUniqueWork(WORK)

    class Worker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
        override suspend fun doWork(): Result {
            // Güven widget'ı yoksa anahtar üretilmez; goAsync yolundan (dokunma) çağrılmaz, 10 sn sınırı var
            val manager = AppWidgetManager.getInstance(applicationContext)
            if (manager.getAppWidgetIds(ComponentName(applicationContext, TrustWidget::class.java)).isNotEmpty()) runCatching { TrustCache.refreshIfDue(applicationContext) }
            refresh(applicationContext)
            return Result.success()
        }
    }
}
