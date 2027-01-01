package com.deotron.konsolwidget

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.storage.StorageManager
import android.provider.Settings
import java.io.File

/** Temizleyici: yalnızca ölçülen farkı bildirir; sahte sayı yok. */
object Cleaner {
    private const val MB = 1L shl 20

    class Result(val before: Long, val after: Long) {
        val freed get() = (after - before).coerceAtLeast(0)
    }

    /** Arka plan uygulamalarını kapatıp kullanılabilir RAM farkını ölçer. Ana iş parçacığında çağrılmaz (600 ms bekler). */
    fun cleanRam(ctx: Context): Result {
        val before = Info.memory(ctx).available
        val am = ctx.getSystemService(ActivityManager::class.java)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        ctx.packageManager.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName }.distinct().filter { it != ctx.packageName }
            .forEach { runCatching { am.killBackgroundProcesses(it) } }
        Thread.sleep(600) // sistemin süreçleri bırakması için
        return Result(before, Info.memory(ctx).available)
    }

    /** Kendi önbelleğimizi (geçici PDF ve paylaşım resimleri dahil) siler; reports.json filesDir'de, dokunulmaz. */
    fun cleanOwnCache(ctx: Context): Long =
        listOfNotNull(ctx.cacheDir, ctx.externalCacheDir).sumOf { dir ->
            dir.listFiles().orEmpty().sumOf { f -> size(f).also { f.deleteRecursively() } }
        }

    private fun size(f: File): Long = if (f.isDirectory) f.listFiles().orEmpty().sumOf(::size) else f.length()

    /** Sistemin "önbelleği temizle" penceresi; yoksa depolama ayarları. */
    fun systemCacheIntent(): Intent =
        Intent(StorageManager.ACTION_CLEAR_APP_CACHE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openSystemCache(ctx: Context) {
        try { ctx.startActivity(systemCacheIntent()) }
        catch (e: Exception) { // pencere yok ya da izin verilmedi
            runCatching { ctx.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    /** Ölçülen byte'tan kısa metin; 1 MB altı "temiz" sayılır. */
    fun freedText(bytes: Long, own: Boolean = false): String = when {
        bytes < MB -> L("already clean", "zaten temiz")
        own -> L("our cache ", "kendi önbelleğimiz ") + "${bytes / MB} MB"
        else -> L("freed ", "temizlendi ") + "${bytes / MB} MB"
    }
}
