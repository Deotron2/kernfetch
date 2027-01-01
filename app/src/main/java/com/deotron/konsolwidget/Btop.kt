package com.deotron.konsolwidget

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import android.content.Context
import android.net.TrafficStats
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Başlıklı çerçeveli pano: başlıklı çerçeveli kutular, yeşilden kırmızıya renk geçişli çubuklar, grafikler.

object Frame {
    val Cpu = Color(0xFF4E9A62)
    val Mem = Color(0xFF9A8A4E)
    val Disk = Color(0xFF4E7F9A)
    val Net = Color(0xFF7A6AB0)
    val Temp = Color(0xFFA0614E)
    val Number = Color(0xFFE05A5A)
}

/** Başlığı çerçeve çizgisinin üstüne oturan kutu: başlığın arkası zeminle kapatılıp çizgi kesilir. Panel ve SectionCard ortak kullanır. */
@Composable
fun TitledFrame(
    color: Color, fill: Color, modifier: Modifier = Modifier, right: String = "", gap: Dp = 3.dp,
    title: (@Composable () -> Unit)? = null, content: @Composable () -> Unit,
) {
    // Parıltı açıkken ışıma sayfanın sekme renginde
    val tabColor = if (AppPrefs.glow) LocalTabColor.current else Color.Unspecified
    val glowColor = tabColor.takeOrElse { color }
    Box(modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(top = 8.dp).fillMaxWidth().background(fill).border(1.dp, color).glowFrame(glowColor).padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) { content() }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
            if (title != null) Box(Modifier.background(fill).padding(horizontal = 4.dp).semantics { heading() }) {
                // Başlık metinlerine parıltı; renk sekme rengi
                if (AppPrefs.glow) ProvideTextStyle(TextStyle(shadow = Shadow(tabColor.takeOrElse { K.Accent }.copy(alpha = 0.45f), blurRadius = 6f))) { title() } else title()
            }
            Spacer(Modifier.weight(1f))
            if (right.isNotEmpty()) {
                Text(right, style = monoBody.copy(color = K.Dim, fontSize = 12.sp), modifier = Modifier.background(fill).padding(horizontal = 4.dp))
            }
        }
    }
}

/** Başlığı çerçeveye oturan çerçeve: başlık çerçevenin üst çizgisinin üstüne oturur ("¹cpu"). */
@Composable
fun Panel(number: Int, title: String, color: Color, right: String = "", onClick: () -> Unit, content: @Composable () -> Unit) {
    TitledFrame(color, K.Bg, Modifier.clickable(role = Role.Button, onClick = onClick), right, title = {
        Text(
            buildAnnotatedString {
                // Üst simge karakterleri (⁵ gibi) her yazı tipinde yok; küçük, yukarı kaydırılmış rakam kullanılır
                withStyle(SpanStyle(color = Frame.Number, fontSize = 9.sp, baselineShift = BaselineShift.Superscript)) { append("$number") }
                withStyle(SpanStyle(color = K.Text, fontWeight = FontWeight.Bold)) { append(title) }
            },
            style = monoBody,
        )
    }, content = content)
}

/** Renk geçişli çubuk: dolu hücreler soldan sağa yeşil, sarı, kırmızı; boşlar soluk. */
@Composable
fun GradientBar(percent: Double, cells: Int = 22) {
    val anim = smoothFloat((percent.coerceIn(0.0, 100.0) / 100).toFloat())
    val ok = K.Ok; val warn = K.Warn; val crit = K.Crit
    CellBar(cells, "■", "■", monoBody.copy(fontSize = 12.sp, letterSpacing = 0.sp), anim, K.Line) { i, n ->
        val pos = if (n > 1) i.toFloat() / (n - 1) else 0f
        if (pos < 0.5f) lerp(ok, warn, pos * 2) else lerp(warn, crit, (pos - 0.5f) * 2)
    }
}

@Composable
fun LabeledBar(label: String, percent: Double, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = monoBody.copy(color = K.Dim), maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 72.dp))
        Box(Modifier.weight(1f)) { GradientBar(percent) }
        Text(value, style = monoBody, modifier = Modifier.padding(start = 6.dp))
    }
}

@Immutable
data class Live(
    val cores: List<Info.Core>,
    val memory: Info.Memory,
    val storage: Info.Storage,
    val battery: Info.Battery?,
    val zones: List<Pair<String, Double>>,
    val rxRate: Double,
    val txRate: Double,
    val fixedZones: List<Pair<String, Double>> = zones, // thermal_zoneN sırası; satırlar titremesin
)

/** Saniyede bir yenilenen ölçümler ve son 36 saniyenin geçmişi (grafikler için). */
class LiveState {
    var live by mutableStateOf<Live?>(null)
    val cpuHistory = mutableStateListOf<Double>()
    val rxHistory = mutableStateListOf<Double>()
    val txHistory = mutableStateListOf<Double>()
}

@Composable
fun rememberLive(): LiveState {
    val ctx = LocalContext.current
    val state = remember { LiveState() }
    LaunchedEffect(Unit) {
        var lastRx = TrafficStats.getTotalRxBytes()
        var lastTx = TrafficStats.getTotalTxBytes()
        var lastT = SystemClock.elapsedRealtime()
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            val secs = ((now - lastT) / 1000.0).coerceAtLeast(0.5)
            val l = withContext(Dispatchers.IO) {
                val fixed = Info.thermalZones(sorted = false)
                Live(Info.cores(), Info.memory(ctx), Info.storageStats(), Info.battery(ctx), fixed.sortedByDescending { it.second },
                    (rx - lastRx) / secs, (tx - lastTx) / secs, fixed)
            }
            lastRx = rx; lastTx = tx; lastT = now
            state.live = l
            fun MutableList<Double>.push(v: Double) { add(v); if (size > 36) removeAt(0) }
            state.cpuHistory.push(cpuLoad(l.cores))
            state.rxHistory.push(l.rxRate)
            state.txHistory.push(l.txRate)
            delay(AppPrefs.liveMs)
        }
    }
    return state
}

@Composable
fun BtopDashboard(open: (Int) -> Unit) {
    val state = rememberLive()
    val clock = remember(state.live) { SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date()) }
    val l = state.live ?: run { LoadingBar(modifier = Modifier.padding(16.dp)); return }

    val expanded = LocalWindowWidth.current == WindowWidth.EXPANDED
    val side = sidePad(if (expanded) 1100.dp else 720.dp, 12.dp)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = side, end = side, top = 8.dp, bottom = BOTTOM_PAD),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Üst satır: açık kalma süresi, saat, pil
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("up " + upTime(), style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
            Spacer(Modifier.weight(1f))
            Text(clock, style = monoBody.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.weight(1f))
            l.battery?.let { b ->
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = K.Dim)) { append("BAT ") }
                        withStyle(SpanStyle(color = if (b.percent < 20) K.Crit else if (b.percent < 40) K.Warn else K.Ok)) { append(pctText(b.percent)) }
                        b.powerW?.let { withStyle(SpanStyle(color = K.Dim)) { append(" %.1fW".format(it)) } }
                    },
                    style = monoBody.copy(fontSize = 12.sp),
                )
            }
        }

        // Gösteriş kartı: satış adı, işlemci, kutudaki RAM/depolama, ekran, kamera
        BragCard(l.memory.total, l.storage.total, onClick = { open(1) })

        CpuPanel(l, state.cpuHistory) { open(3) }
        // Geniş ekranda cpu tam satır, diğerleri ikişer ikişer yan yana
        val mem: @Composable () -> Unit = { MemPanel(l) { open(5) } }
        val disk: @Composable () -> Unit = { DiskPanel(l) { open(5) } }
        val net: @Composable () -> Unit = { NetPanel(l, state.rxHistory, state.txHistory) { open(4) } }
        val temp: @Composable () -> Unit = { TempPanel(l, limit = 6) { open(8) } }
        if (expanded) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Box(Modifier.weight(1f)) { mem() }; Box(Modifier.weight(1f)) { disk() } }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Box(Modifier.weight(1f)) { net() }; Box(Modifier.weight(1f)) { temp() } }
        } else { mem(); disk(); net(); temp() }
        Text(
            "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
            style = monoBody.copy(color = K.Dim, fontSize = 11.sp),
            modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
        )
    }
}

/** Android işlemci kullanımını vermez; çekirdeklerin anlık / en yüksek frekans oranı yük göstergesi olarak kullanılır. */
fun cpuLoad(cores: List<Info.Core>): Double {
    val known = cores.filter { it.currentMhz != null && it.maxMhz != null && it.maxMhz > 0 }
    return if (known.isEmpty()) 0.0 else known.map { it.currentMhz!! * 100.0 / it.maxMhz!! }.average()
}

private fun upTime(): String {
    val s = SystemClock.elapsedRealtime() / 1000
    return "%02d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60)
}

fun gib(bytes: Long) = "%.2f GiB".format(bytes / 1073741824.0)
fun mib(bytes: Long) = "%.0f MiB".format(bytes / 1048576.0)
fun speed(bytesPerSec: Double) = when {
    bytesPerSec >= 1_048_576 -> "%.1f MiB/s".format(bytesPerSec / 1048576)
    bytesPerSec >= 1024 -> "%.0f KiB/s".format(bytesPerSec / 1024)
    else -> "%.0f B/s".format(bytesPerSec)
}

@Composable
fun CpuPanel(l: Live, history: List<Double>, onClick: () -> Unit = {}) {
    // ¹cpu: genel yük grafiği ve çekirdekler
    val load = cpuLoad(l.cores)
    val cpuTemp = l.zones.filter { it.first.contains("cpu", true) }.maxOfOrNull { it.second }
    Panel(1, "cpu", Frame.Cpu, right = Brag.chip().name.take(26).takeIf { Brag.chip().known }.orEmpty(), onClick = onClick) {
        // Android 8+ uygulamalara gerçek işlemci kullanımını vermez; çubuklar anlık / en yüksek frekanstır
        Text(L("frequency, not usage", "frekans (kullanım değil)"), style = monoBody.copy(color = K.Dim, fontSize = 11.sp))
        Spark(history, { level(it, 70.0, 90.0) }, minRange = 20.0, label = L("CPU frequency history", "CPU frekans geçmişi"))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("FRQ ", style = monoBody.copy(fontWeight = FontWeight.Bold))
            Box(Modifier.weight(1f)) { GradientBar(load) }
            Text(" ${pctText(smoothPercent(load.toInt().coerceIn(0, 100)))}".padStart(5), style = monoBody)
            cpuTemp?.let { Text("  " + tempText(LocalContext.current, it), style = monoBody.copy(color = level(it, 60.0, 80.0).color())) }
        }
        l.cores.chunked(2).forEach { pair ->
            Row {
                pair.forEach { c ->
                    val pct = if (c.currentMhz != null && c.maxMhz != null) c.currentMhz * 100.0 / c.maxMhz else 0.0
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text("C${c.index}", style = monoBody.copy(color = K.Dim, fontSize = 12.sp), maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 26.dp))
                        GradientBar(pct, cells = 8)
                        Text(
                            c.currentMhz?.let { " %.1fG".format(it / 1000.0) } ?: " -",
                            style = monoBody.copy(fontSize = 12.sp, color = level(pct, 70.0, 95.0).color()),
                        )
                    }
                }
            }
        }
    }

}

@Composable
fun MemPanel(l: Live, onClick: () -> Unit = {}) {
    // ²mem
    val m = l.memory
    val used = m.total - m.available
    Panel(2, "mem", Frame.Mem, right = "%.1f GiB".format(m.total / 1073741824.0), onClick = onClick) {
        LabeledBar(L("Used", "Kull."), used * 100.0 / m.total, gib(used))
        LabeledBar(L("Avail", "Boş"), m.available * 100.0 / m.total, gib(m.available))
        LabeledBar(L("Cached", "Önbel."), m.cached * 100.0 / m.total, gib(m.cached))
        if (m.swapTotal > 0) LabeledBar("Swap", (m.swapTotal - m.swapFree) * 100.0 / m.swapTotal, gib(m.swapTotal - m.swapFree))
    }

}

@Composable
fun DiskPanel(l: Live, onClick: () -> Unit = {}) {
    // ³disk
    val s = l.storage
    Panel(3, "disk", Frame.Disk, right = "%.0f GB".format(s.total / 1e9), onClick = onClick) {
        LabeledBar("data", (s.total - s.available) * 100.0 / s.total, "%.1f GB".format((s.total - s.available) / 1e9))
        Text(L("free ", "boş ") + "%.1f GB".format(s.available / 1e9), style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
    }

}

@Composable
fun NetPanel(l: Live, rx: List<Double>, tx: List<Double>, onClick: () -> Unit = {}) {
    // ⁴net: indirme ve yükleme grafikleri
    Panel(4, "net", Frame.Net, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("▼ ", style = monoBody.copy(color = K.Ok))
            Text(speed(l.rxRate), style = monoBody.copy(fontWeight = FontWeight.Bold), modifier = Modifier.width(110.dp))
            Text(L("total ", "toplam ") + mib(TrafficStats.getTotalRxBytes()), style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
        }
        Spark(rx, { Level.OK }, minRange = 50_000.0, label = L("download history", "indirme geçmişi"))
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("▲ ", style = monoBody.copy(color = K.Accent))
            Text(speed(l.txRate), style = monoBody.copy(fontWeight = FontWeight.Bold), modifier = Modifier.width(110.dp))
            Text(L("total ", "toplam ") + mib(TrafficStats.getTotalTxBytes()), style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
        }
        Spark(tx, { Level.NONE }, minRange = 50_000.0, label = L("upload history", "yükleme geçmişi"))
    }

}

/** En sıcak N bölge seçilir ama thermal_zoneN sırasıyla gösterilir. */
fun fixedTop(l: Live, limit: Int): List<Pair<String, Double>> {
    val cut = l.zones.take(limit).lastOrNull()?.second ?: return emptyList()
    return l.fixedZones.filter { it.second >= cut }.take(limit)
}

@Composable
fun TempPanel(l: Live, limit: Int = 6, onClick: () -> Unit = {}) {
    // ⁵temp: en sıcak 6 sensör
    if (l.zones.isNotEmpty() || l.battery?.tempC != null) {
        Panel(5, L("temp", "sıcaklık"), Frame.Temp, onClick = onClick) {
            val rows = (listOfNotNull(l.battery?.tempC?.let { L("battery", "pil") to it }) + fixedTop(l, limit))
            rows.forEach { (name, c) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name.take(14), style = monoBody.copy(color = K.Dim, fontSize = 12.sp), maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 118.dp))
                    Box(Modifier.weight(1f)) { GradientBar(c, cells = 14) }
                    Text(" " + tempText(LocalContext.current, c), style = monoBody.copy(color = level(c, 45.0, 55.0).color()))
                }
            }
        }
    }
}
