package com.deotron.konsolwidget

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.storage.StorageManager
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Depolama haritası verisi. Dosya gezgini değil: izin yok, yalnızca StorageStatsManager boyutları.
 * Başka uygulamaların boyutu için kullanım erişimi gerekir; yoksa o kalemler hiç gelmez.
 */
object StorageMap {
    enum class Kind { APP, IMAGES, VIDEO, AUDIO, SYSTEM_OTHER, FREE }

    /** app/data/cache yalnızca uygulama kalemlerinde dolu; data önbellek hariç. */
    data class Item(val name: String, val pkg: String?, val kind: Kind, val bytes: Long, val app: Long = 0, val data: Long = 0, val cache: Long = 0)

    data class Data(val items: List<Item>, val total: Long, val used: Long, val free: Long)

    private const val TTL_MS = 5 * 60_000L
    private const val SMALL = 0.015

    // Erişim durumu anahtarda: izin verilince eski (eksik) sonuç gösterilmesin
    @Volatile private var cache: Triple<Long, Boolean, Data>? = null

    /** Kategori toplamlarından "sistem ve diğer"i (kullanılan − bilinen, en az 0) çıkarıp büyükten küçüğe sıralar. */
    fun assemble(total: Long, free: Long, apps: List<Item>, images: Long?, video: Long?, audio: Long?): Data {
        val used = (total - free).coerceAtLeast(0)
        val cats = listOf(
            Item(L("images", "resimler"), null, Kind.IMAGES, images ?: 0),
            Item(L("video", "video"), null, Kind.VIDEO, video ?: 0),
            Item(L("audio", "ses"), null, Kind.AUDIO, audio ?: 0),
        )
        val known = apps.sumOf { it.bytes } + cats.sumOf { it.bytes }
        val other = Item(L("system and other", "sistem ve diğer"), null, Kind.SYSTEM_OTHER, (used - known).coerceAtLeast(0))
        val all = (apps + cats + other + Item(L("free", "boş"), null, Kind.FREE, free.coerceAtLeast(0))).filter { it.bytes > 0 }
        return Data(all.sortedByDescending { it.bytes }, total, used, free)
    }

    /** Toplamın %1.5'inden küçük uygulamalar tek "diğer (n)" bloğunda toplanır (tek küçük kalem yerinde kalır). */
    fun mergeSmall(items: List<Item>): List<Item> {
        val limit = items.sumOf { it.bytes } * SMALL
        val small = items.filter { it.kind == Kind.APP && it.bytes < limit }
        if (small.size < 2) return items
        val merged = Item(L("other (${small.size})", "diğer (${small.size})"), null, Kind.APP, small.sumOf { it.bytes }, small.sumOf { it.app }, small.sumOf { it.data }, small.sumOf { it.cache })
        return (items - small.toSet() + merged).sortedByDescending { it.bytes }
    }

    /** Arka thread'de çağrılır; iptalde (ekran kapanınca) paket döngüsü durur. Hiçbir okuma hatası çökertmez. */
    suspend fun load(ctx: Context, access: Boolean, onProgress: (Int, Int) -> Unit): Data {
        cache?.let { (at, a, d) -> if (a == access && System.currentTimeMillis() - at < TTL_MS) return d }
        val st = Info.storageStats()
        val ssm = runCatching { ctx.getSystemService(StorageStatsManager::class.java) }.getOrNull()
        val user = Process.myUserHandle()
        val pm = ctx.packageManager
        val pkgs = if (access) {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.distinct()
        } else listOf(ctx.packageName) // izinsiz yalnızca kendi paketimiz okunur
        val apps = ArrayList<Item>()
        pkgs.forEachIndexed { i, pkg ->
            currentCoroutineContext().ensureActive()
            runCatching {
                val s = ssm!!.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, user)
                val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                apps += Item(label, pkg, Kind.APP, s.appBytes + s.dataBytes, s.appBytes, (s.dataBytes - s.cacheBytes).coerceAtLeast(0), s.cacheBytes)
            }
            onProgress(i + 1, pkgs.size)
        }
        // appBytes alınmaz: uygulama kalemleriyle çift sayılır
        val ext = if (access) runCatching { ssm!!.queryExternalStatsForUser(StorageManager.UUID_DEFAULT, user) }.getOrNull() else null
        return assemble(st.total, st.available, apps, ext?.imageBytes, ext?.videoBytes, ext?.audioBytes)
            .also { cache = Triple(System.currentTimeMillis(), access, it) }
    }

    /** Okunabilir boyut (ondalık, Info.gb ile aynı birim). */
    fun sizeText(b: Long) = if (b >= 1_000_000_000) "%.1f GB".format(b / 1e9) else if (b >= 1_000_000) "%.0f MB".format(b / 1e6) else "%.0f KB".format(b / 1e3)

    /** `du` çıktısı: en büyük 15 kalem (boş hariç), boyut sağa dayalı; erişim yoksa dürüst not. */
    fun duLines(d: Data, access: Boolean): List<String> =
        d.items.filter { it.kind != Kind.FREE }.take(15).map { "%7s  %s".format(sizeText(it.bytes), it.name.take(30)) } +
            when {
                !access -> L("note: usage access is off, other apps are not listed", "not: kullanım erişimi kapalı, diğer uygulamalar listelenmedi").chunked(40)
                d.items.count { it.kind == Kind.APP } <= 1 -> L("note: no app sizes returned, the manufacturer may not provide them", "not: uygulama boyutu gelmedi, üretici bu bilgiyi vermiyor olabilir").chunked(40)
                else -> emptyList()
            }

    /** Blok üstü yazı rengi: siyah ya da beyazdan zemine göre kontrastlısı (en kötü durumda bile ≥4.5). */
    fun onColor(bg: Color): Color = if (bg.luminance() > 0.179f) Color.Black else Color.White
}

/** Squarified treemap (Bruls vd.): sıfır/negatif bayt atlanır, büyükten küçüğe sıralı, toplam alan w*h'ye dağıtılır. */
fun <T> squarify(items: List<Pair<T, Long>>, w: Float, h: Float): List<Pair<T, Rect>> {
    val sorted = items.filter { it.second > 0 }.sortedByDescending { it.second }
    if (sorted.isEmpty() || w <= 0f || h <= 0f) return emptyList()
    val k = w.toDouble() * h / sorted.sumOf { it.second }
    val out = ArrayList<Pair<T, Rect>>()
    var x = 0.0; var y = 0.0; var rw = w.toDouble(); var rh = h.toDouble()
    var i = 0
    while (i < sorted.size) {
        val side = minOf(rw, rh)
        val big = sorted[i].second * k
        var j = i; var sum = 0.0; var worst = Double.MAX_VALUE
        while (j < sorted.size) {
            val a = sorted[j].second * k
            val s = sum + a
            val ratio = maxOf(side * side * big / (s * s), s * s / (side * side * a))
            if (j > i && ratio > worst) break // oran kötüleşti: satırı kapat
            worst = ratio; sum = s; j++
        }
        if (rw >= rh) { // dar kenar yükseklik: satır sol sütun
            val cw = sum / rh; var yy = y
            for (n in i until j) { val hh = sorted[n].second * k / cw; out += sorted[n].first to Rect(x.toFloat(), yy.toFloat(), (x + cw).toFloat(), (yy + hh).toFloat()); yy += hh }
            x += cw; rw -= cw
        } else { // satır üst şerit
            val ch = sum / rw; var xx = x
            for (n in i until j) { val ww = sorted[n].second * k / ch; out += sorted[n].first to Rect(xx.toFloat(), y.toFloat(), (xx + ww).toFloat(), (y + ch).toFloat()); xx += ww }
            y += ch; rh -= ch
        }
        i = j
    }
    return out
}
