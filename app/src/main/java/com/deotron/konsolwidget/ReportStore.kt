package com.deotron.konsolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Kalıcı rapor geçmişi: yalnızca uygulamanın özel klasöründe `reports.json`; ağ ve kopya yok. */
object ReportStore {
    data class Rec(val id: Long, val label: String, val model: String, val summary: String, val text: String)

    const val MAX = 50
    private const val MAX_LABEL = 40

    /** Etiket: kontrol karakterleri (satır sonu dahil) boşluk olur, kırpılır, 40 karakterde kesilir. */
    fun cleanLabel(s: String) = s.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(MAX_LABEL).trim()

    /** Raporun test özet satırı ("7 passed, 1 failed, ..."); yoksa boş. */
    fun summaryOf(text: String) = text.lineSequence().firstOrNull { Regex("^\\d+ passed, .*").matches(it) } ?: ""

    private fun file(ctx: Context) = File(ctx.filesDir, "reports.json")

    @Synchronized
    fun list(ctx: Context): List<Rec> = try {
        val arr = JSONArray(file(ctx).readText())
        (0 until arr.length()).map { i ->
            arr.getJSONObject(i).let { Rec(it.getLong("id"), it.getString("label"), it.getString("model"), it.getString("summary"), it.getString("text")) }
        }.sortedByDescending { it.id }
    } catch (e: Exception) { emptyList() } // dosya yok ya da bozuk

    @Synchronized
    fun save(ctx: Context, label: String, text: String): Rec {
        val all = list(ctx)
        // Aynı milisaniyede iki kayıt aynı numarayı almasın
        val id = maxOf(System.currentTimeMillis(), (all.firstOrNull()?.id ?: 0) + 1)
        val rec = Rec(id, cleanLabel(label), Brag.marketName(ctx), summaryOf(text), text)
        write(ctx, (listOf(rec) + all).take(MAX))
        return rec
    }

    fun get(ctx: Context, id: Long) = list(ctx).firstOrNull { it.id == id }

    @Synchronized
    fun delete(ctx: Context, id: Long) = write(ctx, list(ctx).filter { it.id != id })

    private fun write(ctx: Context, recs: List<Rec>) {
        val arr = JSONArray()
        recs.forEach { arr.put(JSONObject().put("id", it.id).put("label", it.label).put("model", it.model).put("summary", it.summary).put("text", it.text)) }
        val tmp = File(ctx.filesDir, "reports.json.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(file(ctx))) { file(ctx).delete(); tmp.renameTo(file(ctx)) }
    }
}
