package com.deotron.konsolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Son 24 saatin pil sıcaklığı (Konsol widget'ındaki mini grafik için). Her ölçümde kaydedilir ve
 * uygulama süreci kapanıp açılınca geçmiş kaybolmasın diye dosyaya yazılır.
 */
object TempHistory {
    const val PHONE = "telefon"
    const val WINDOW_S = 24 * 3600L // ölçümler ~15 dk'da bir geldiği için son 24 saat
    private const val MIN_GAP_S = 60L // daha sık gelen ölçümler aynı noktada en yüksek değer olarak toplanır
    private const val FILE = "sicaklik-gecmisi.json"

    // cihaz -> ölçüm ("CPU", "GPU", "pil") -> (zaman, °C) noktaları
    private val data = mutableMapOf<String, MutableMap<String, ArrayDeque<Pair<Long, Double>>>>()
    private var loaded = false

    @Synchronized
    fun record(deviceId: String, state: JSONObject) {
        val ts = state.num("ts")?.toLong() ?: return
        // İşlemci sıcaklığı her telefonda izinsiz okunamıyor; pil sıcaklığı her yerde var
        val value = state.optJSONObject("battery").num("temp_c") ?: return
        val points = data.getOrPut(deviceId) { mutableMapOf() }.getOrPut("pil") { ArrayDeque() }
        val last = points.lastOrNull()
        if (last != null && ts - last.first < MIN_GAP_S) {
            if (value > last.second) points[points.lastIndex] = last.first to value
        } else {
            points.addLast(ts to value)
        }
        while (points.isNotEmpty() && points.first().first < ts - WINDOW_S) points.removeFirst()
    }

    /** Cihazın ölçümleri; her biri count dilime bölünmüş (dilimdeki en yüksek değer, veri yoksa null). */
    @Synchronized
    fun series(deviceId: String, now: Long, count: Int): List<Pair<String, List<Double?>>> {
        val start = now - WINDOW_S
        return data[deviceId].orEmpty().mapNotNull { (name, points) ->
            val buckets = MutableList<Double?>(count) { null }
            for ((ts, value) in points) {
                val i = ((ts - start) * count / WINDOW_S).toInt()
                if (i in 0 until count) buckets[i] = maxOf(buckets[i] ?: value, value)
            }
            if (buckets.all { it == null }) null else name to buckets
        }
    }

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val text = runCatching { File(ctx.filesDir, FILE).readText() }.getOrNull() ?: return
        runCatching {
            val root = JSONObject(text)
            for (device in root.keys()) {
                val metrics = root.getJSONObject(device)
                for (name in metrics.keys()) {
                    val arr = metrics.getJSONArray(name)
                    val points = ArrayDeque<Pair<Long, Double>>()
                    for (i in 0 until arr.length()) arr.getJSONArray(i).let { points.addLast(it.getLong(0) to it.getDouble(1)) }
                    data.getOrPut(device) { mutableMapOf() }[name] = points
                }
            }
        }
    }

    /** Dosyaya yazar (ölçümler seyrek olduğu için her seferinde). */
    @Synchronized
    fun saveIfDue(ctx: Context) {
        val root = JSONObject()
        data.forEach { (device, metrics) ->
            root.put(device, JSONObject().apply {
                metrics.forEach { (name, points) ->
                    put(name, JSONArray().apply { points.forEach { put(JSONArray().put(it.first).put(it.second)) } })
                }
            })
        }
        runCatching { File(ctx.filesDir, FILE).writeText(root.toString()) }
    }
}
