package com.deotron.konsolwidget

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---- Saf mantık ----

data class Check(val name: String, val level: Level, val text: String)

/** Genel sonuç: seviye (OK/WARN/CRIT) ve dikkat isteyen satır sayısı. DIM satırlar etkilemez. */
data class Verdict(val level: Level, val count: Int)

fun verdict(checks: List<Check>): Verdict {
    val bad = checks.filter { it.level == Level.WARN || it.level == Level.CRIT }
    return Verdict(if (bad.any { it.level == Level.CRIT }) Level.CRIT else if (bad.isNotEmpty()) Level.WARN else Level.OK, bad.size)
}

fun storageLevel(usedPercent: Double) = if (usedPercent < 80) Level.OK else if (usedPercent < 92) Level.WARN else Level.CRIT
fun memoryLevel(usedPercent: Double) = if (usedPercent < 85) Level.OK else Level.WARN
fun patchLevel(days: Long) = if (days <= 180) Level.OK else if (days <= 365) Level.WARN else Level.CRIT

/** Isı: pil ve işlemci ayrı eşiklerle değerlendirilir, kötüsü alınır. */
fun heatLevel(batteryC: Double?, cpuC: Double?): Level {
    val b = batteryC?.let { if (it < 40) Level.OK else if (it < 45) Level.WARN else Level.CRIT }
    val c = cpuC?.let { if (it < 70) Level.OK else if (it < 85) Level.WARN else Level.CRIT }
    return listOfNotNull(b, c).maxByOrNull { it.ordinal } ?: Level.DIM // enum sırası: OK < WARN < CRIT
}

/** Okunamayan satır listeye girmez. */
fun easyChecks(ctx: Context): List<Check> {
    fun c(f: () -> Check?) = runCatching(f).getOrNull()
    val battery = runCatching { Info.battery(ctx) }.getOrNull()
    return listOfNotNull(
        c {
            val b = battery!!
            val h = Info.batteryHealth(ctx)
            if (h != null) {
                val lvl = Info.batteryVerdict(h)
                val word = when (lvl) { Level.OK -> L("good", "iyi"); Level.WARN -> L("worn", "yıpranmış"); else -> L("replace soon", "değişim yakın") }
                Check(L("battery", "pil"), lvl, word + L(", $h% of original capacity", ", özgün kapasitenin %$h'i"))
            } else Check(L("battery", "pil"), Level.OK, "${b.percent}%, ${b.status.lowercase()}")
        },
        c {
            val s = Info.storageStats()
            val used = (s.total - s.available) * 100.0 / s.total
            Check(L("storage", "depolama"), storageLevel(used), L("%.0f%% used, %.0f GB free", "%%%.0f dolu, %.0f GB boş").format(used, s.available / 1e9))
        },
        c {
            val m = Info.memory(ctx)
            val used = m.total - m.available
            Check(L("memory", "bellek"), memoryLevel(used * 100.0 / m.total), L("%.0f of %.0f GB in use", "%.0f / %.0f GB kullanımda").format(used / 1e9, m.total / 1e9))
        },
        c {
            val days = Info.patchAgeDays(Build.VERSION.SECURITY_PATCH, java.time.LocalDate.now())!!
            Check(L("updates", "güncelleme"), patchLevel(days), L("security patch is $days days old", "güvenlik yaması $days günlük"))
        },
        c {
            val secure = ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure
            if (secure) Check(L("lock", "kilit"), Level.OK, L("screen lock is on", "ekran kilidi açık"))
            else Check(L("lock", "kilit"), Level.WARN, L("no screen lock", "ekran kilidi yok"))
        },
        c {
            val cpu = Tests.cpuTemp(Info.thermalZones())
            val batt = battery?.tempC
            val parts = listOfNotNull(batt?.let { L("battery ", "pil ") + tempText(ctx, it) }, cpu?.let { L("cpu ", "işlemci ") + tempText(ctx, it) })
            if (parts.isEmpty()) null else Check(L("heat", "ısı"), heatLevel(batt, cpu), parts.joinToString(", "))
        },
        c {
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            when {
                caps == null -> Check(L("network", "ağ"), Level.DIM, L("offline", "çevrimdışı"))
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Check(L("network", "ağ"), Level.OK, L("Wi-Fi connected", "Wi-Fi bağlı"))
                else -> Check(L("network", "ağ"), Level.OK, L("mobile data", "mobil veri"))
            }
        },
    )
}

/** Hızlı kontrolün etkileşimsiz testleri; kullanıcıya hiçbir şey sormazlar. */
private val QUICK = listOf("bluetooth", "sim", "nfc", "wifi", "cellular")

/** Hiçbir şey soran ya da basan olmayan Io: quick check yalnızca sonuç kaydeder. */
private object SilentIo : Tests.Io {
    override fun print(line: String) {}
    override suspend fun ask(question: String) = false
    override val keys = Channel<Int>()
    override fun grabKeys(on: Boolean) {}
    override suspend fun fullscreen(kind: ScreenKind): String? = null
    override suspend fun launch(intent: Intent): Int? = null
    override fun live(lines: List<String>) {}
}

// ---- Ekran ----

@Composable
fun EasyHome(onAdvanced: () -> Unit, onSettings: () -> Unit, onWidgets: () -> Unit) {
    val ctx = LocalContext.current
    var details by rememberSaveable { mutableStateOf(false) }
    if (details) {
        BackHandler { details = false }
        PhoneDetails { details = false }
        return
    }
    var checks by remember { mutableStateOf<List<Check>?>(null) }
    // Ekran açıkken 5 sn'de bir; arka plana gidince durur
    LaunchedEffect(Unit) {
        (ctx as ComponentActivity).lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                checks = withContext(Dispatchers.IO) { easyChecks(ctx) }
                delay(5000)
            }
        }
    }
    var reportDialog by remember { mutableStateOf(false) }
    if (reportDialog) ReportDialog { reportDialog = false }
    var quick by remember { mutableStateOf<List<Pair<String, Tests.Kind>>>(emptyList()) }
    var running by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val dim = monoBody.copy(color = K.Dim)

    Column(Modifier.fillMaxSize().background(K.Bg).safeBars()) {
        HeaderGrid(
            topLeft = { Text("Kernfetch", style = monoBody.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false) },
            topRight = { Pill("advanced", K.Accent, onClick = onAdvanced) },
            bottomLeft = { Text("mode: easy", style = dim.copy(fontSize = 11.sp, lineHeight = 16.sp), maxLines = 1, softWrap = false) },
            bottomRight = { IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = L("Settings", "Ayarlar"), tint = K.Dim) } },
        )
        val side = sidePad()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(side, 8.dp, side, BOTTOM_PAD), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val list = checks
            val v = list?.let { verdict(it) }
            val vColor = v?.level?.color() ?: K.Dim
            TitledFrame(vColor, K.Surface, title = { Text("verdict", style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold)) }) {
                Text(
                    when (v?.level) { null -> "…"; Level.OK -> L("All good", "Her şey yolunda"); Level.WARN -> L("Needs attention", "Dikkat gerekiyor"); else -> L("Problem found", "Sorun var") },
                    style = monoBody.copy(color = vColor, fontSize = 24.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    if (v == null) "…" else if (v.count == 0) L("everything looks fine", "her şey normal görünüyor") else L("${v.count} things to check", "${v.count} şeyi kontrol et"),
                    style = dim,
                )
            }
            TitledFrame(K.Line, K.Surface, gap = 8.dp, title = { Text("checks", style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold)) }) {
                // Yüklenene kadar yedi soluk satır: ilk karede yükseklik zıplamasın
                (list ?: List(7) { Check("…", Level.DIM, "…") }).forEach { ch ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(when (ch.level) { Level.OK -> "✓"; Level.WARN -> "!"; Level.CRIT -> "✕"; else -> "●" }, style = monoBody.copy(fontFamily = K.JetBrains, color = ch.level.color())) // renk tek başına anlam taşımasın
                        Column {
                            Text(ch.name, style = monoBody.copy(fontWeight = FontWeight.Bold))
                            Text(ch.text, style = dim)
                        }
                    }
                }
            }
            TitledFrame(K.Line, K.Surface, gap = 4.dp, title = { Text("do", style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold)) }) {
                Column(horizontalAlignment = Alignment.Start) {
                    Pill(L("quick check", "hızlı kontrol"), K.Text) {
                        if (!running) {
                            running = true
                            scope.launch(Dispatchers.IO) {
                                try {
                                    quick = emptyList()
                                    for (name in QUICK) {
                                        val t = Tests.ALL.first { it.name == name }
                                        val r = Tests.runOne(ctx, t, SilentIo)
                                        Tests.TestResults.put(name, r)
                                        quick = quick + (name to r.kind)
                                    }
                                    withContext(Dispatchers.Main) { if (quick.any { it.second == Tests.Kind.FAIL }) haptics.reject() else haptics.confirm() }
                                } finally { running = false }
                            }
                        }
                    }
                    Pill(L("share report", "raporu paylaş"), K.Text) { reportDialog = true }
                    Pill(L("add widget", "widget ekle"), K.Text, onClick = onWidgets)
                    Pill(L("phone details", "telefon ayrıntıları"), K.Text) { details = true }
                }
                if (running) LoadingBar(L("checking", "kontrol ediliyor"))
                else if (quick.isNotEmpty()) {
                    Text(L("last quick check", "son hızlı kontrol"), style = dim)
                    quick.forEach { (n, k) ->
                        Text("$n $k", style = monoBody.copy(color = when (k) { Tests.Kind.PASS -> K.Ok; Tests.Kind.FAIL -> K.Crit; else -> K.Dim }))
                    }
                }
                Text(L("more tests are in Advanced", "daha fazla test Gelişmiş'te"), style = dim)
            }
            Text(L("sensors, tests and terminal are in advanced", "sensörler, testler ve terminal gelişmiş modda"), style = dim)
        }
    }
}

/** Sade telefon bilgisi: pano, sekme ve sensör yok. */
@Composable
private fun PhoneDetails(onBack: () -> Unit) {
    val ctx = LocalContext.current
    fun kv(label: String, value: String) = com.deotron.konsolwidget.Row(label, value) // Compose Row ile ad çakışması
    val rows = remember {
        fun gb(b: Long) = "%.1f GB".format(b / 1e9)
        listOfNotNull(
            runCatching { kv(L("model", "model"), Brag.marketName(ctx)) }.getOrNull(),
            kv("Android", "${Build.VERSION.RELEASE}, " + L("patch ", "yama ") + Build.VERSION.SECURITY_PATCH),
            runCatching { Brag.chip().takeIf { it.known }?.let { kv(L("processor", "işlemci"), it.name) } }.getOrNull(),
            runCatching { kv("RAM", gb(Info.memory(ctx).total)) }.getOrNull(),
            runCatching { Info.storageStats().let { kv(L("storage", "depolama"), L("${gb(it.total)}, ${gb(it.available)} free", "${gb(it.total)}, ${gb(it.available)} boş")) } }.getOrNull(),
            runCatching { Info.screen(ctx).let { kv(L("screen", "ekran"), "%.1f\" %d×%d".format(it.inches, it.width, it.height)) } }.getOrNull(),
            runCatching { kv(L("refresh rate", "yenileme hızı"), "${Info.screen(ctx).current} Hz") }.getOrNull(),
            runCatching { Info.batteryHealth(ctx)?.let { kv(L("battery health", "pil sağlığı"), "$it%") } }.getOrNull(),
        )
    }
    Column(Modifier.fillMaxSize().background(K.Bg).safeBars()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L("Back", "Geri"), tint = K.Dim) }
            Text(L("phone details", "telefon ayrıntıları"), style = monoBody.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold))
        }
        val side = sidePad()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(side, 8.dp, side, BOTTOM_PAD), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(Section(L("phone", "telefon"), rows))
            Text(L("sensors, tests, terminal and more are in Advanced", "sensörler, testler, terminal ve fazlası Gelişmiş'te"), style = monoBody.copy(color = K.Dim))
        }
    }
}
