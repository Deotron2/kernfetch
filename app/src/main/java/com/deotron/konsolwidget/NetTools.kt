package com.deotron.konsolwidget

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.net.Inet4Address
import java.net.InetAddress

/**
 * Terminaldeki ağ araçları: Android'in kendi ping komutunu çalıştırır (root gerekmez). Android'de traceroute
 * olmadığı için o da TTL'si 1'den başlayıp artan tek ping'lerle yapılır.
 * Adres kullanıcıdan gelir: yalnızca ad/IP karakterleri kabul edilir ve ayrı argüman verilir (kabuk yok, "-" ile başlayamaz).
 */
object NetTools {
    private val HOST = Regex("[A-Za-z0-9][A-Za-z0-9.:-]*")
    private const val MAX_HOPS = 30

    fun validHost(s: String) = HOST.matches(s)

    /** "ping adres" ya da "ping -c N adres" → (sayı, adres); sayı null: sınırsız. Geçersizse null. */
    fun pingArgs(args: List<String>): Pair<Int?, String>? {
        val (count, host) = when {
            args.size == 2 -> null to args[1]
            args.size == 4 && args[1] == "-c" -> (args[2].toIntOrNull()?.takeIf { it in 1..100 } ?: return null) to args[3]
            else -> return null
        }
        return if (validHost(host)) count to host else null
    }

    fun ping(count: Int?, host: String): Flow<String> = flow {
        val process = runCatching { ProcessBuilder(listOf(cmd(host)) + (count?.let { listOf("-c", "$it") } ?: emptyList()) + host).redirectErrorStream(true).start() }
            .getOrElse { emit("ping: ${it.message}"); return@flow }
        try {
            process.inputStream.bufferedReader().useLines { lines -> lines.forEach { l -> fit(l).forEach { emit(it) } } }
        } finally {
            process.destroy() // yeni komut yazılınca durur
        }
    }.flowOn(Dispatchers.IO)

    private const val WIDTH = 44
    private val REPLY = Regex("64 bytes from (?:\\S+ \\()?([^\\s()]+)\\)?: icmp_seq=(\\d+) ttl=(\\d+) time=(.+)")

    /** Terminal satırı sarmadığı için ping satırlarını ekrana sığdırır: yanıt satırı kısalır, uzun olanlar virgül/boşlukta bölünür. */
    fun fit(line: String): List<String> {
        REPLY.matchEntire(line)?.groupValues?.let { return listOf("${it[1]}: seq=${it[2]} ttl=${it[3]} time=${it[4]}") }
        return pack(line.split(", "), ", ").flatMap { if (it.length > WIDTH) pack(it.split(" "), " ") else listOf(it) }
    }

    fun pack(parts: List<String>, sep: String, width: Int = WIDTH): List<String> {
        val out = mutableListOf<String>()
        for (p in parts) {
            if (out.isNotEmpty() && out.last().length + sep.length + p.length <= width) out[out.lastIndex] += sep + p
            else out += p
        }
        return out
    }

    fun traceroute(host: String): Flow<String> = flow {
        val ip = runCatching { InetAddress.getAllByName(host).let { all -> all.firstOrNull { it is Inet4Address } ?: all.first() }.hostAddress!! }
            .getOrElse { emit("traceroute: $host: " + L("unknown host", "bilinmeyen adres")); return@flow }
        emit("traceroute to $host ($ip), $MAX_HOPS hops max")
        for (ttl in 1..MAX_HOPS) {
            val start = SystemClock.elapsedRealtime()
            val out = runCatching {
                val p = ProcessBuilder(cmd(ip), "-n", "-c", "1", "-W", "1", "-t", "$ttl", ip).redirectErrorStream(true).start()
                try { p.inputStream.bufferedReader().readText() } finally { p.destroy() }
            }.getOrElse { emit("traceroute: ${it.message}"); return@flow }
            // shortcut: ara duraklarda süre, ping'i başlatmayı da içerir (birkaç ms fazla); doğru ölçüm root ister
            val ms = Regex("time=([0-9.]+)").find(out)?.groupValues?.get(1) ?: "${SystemClock.elapsedRealtime() - start}"
            val hop = hop(out, ip)
            emit("%2d  %s".format(ttl, hop?.let { "$it  $ms ms" } ?: "*"))
            if (hop == ip) return@flow
        }
    }.flowOn(Dispatchers.IO)

    /** Tek ping çıktısında yanıt veren: hedefse hedef, ara duraksa "From x" adresi, yanıt yoksa null. */
    fun hop(out: String, target: String): String? =
        if ("bytes from" in out) target else Regex("From (\\S+)").find(out)?.groupValues?.get(1)?.trimEnd(':')

    private fun cmd(host: String) = if (':' in host) "ping6" else "ping"
}
