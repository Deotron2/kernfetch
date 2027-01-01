package com.deotron.konsolwidget

import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Sekmelerin üstündeki görsel bölümler; ayrıntı listeleri altta kalır. Panodaki kutular tekrar kullanılır.

private val big get() = monoBody.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)

@Composable
fun SystemHero() {
    val state = rememberLive() // saniyede bir yeniden çizilsin (açık kalma süresi)
    state.live
    val patch = remember { runCatching { LocalDate.parse(Build.VERSION.SECURITY_PATCH) }.getOrNull() }
    val days = patch?.let { ChronoUnit.DAYS.between(it, LocalDate.now()) }
    Panel(1, "android", Frame.Cpu, right = "API ${Build.VERSION.SDK_INT}", onClick = {}) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Android ${Build.VERSION.RELEASE}", style = big)
            Text("  ${Info.androidName()}", style = monoBody.copy(color = K.Dim), modifier = Modifier.padding(bottom = 4.dp))
        }
        days?.let {
            // Yama güncelliği: 90 gün iyi, 180 güne kadar idare eder, sonrası eski
            val lvl = if (it < 90) Level.OK else if (it < 180) Level.WARN else Level.CRIT
            Text(L("security patch", "güvenlik yaması") + "  ${Build.VERSION.SECURITY_PATCH}", style = monoBody.copy(color = K.Dim))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BarText((1 - it / 365.0).coerceIn(0.05, 1.0), lvl, 20)
                Text("  " + L("$it days ago", "$it gün önce"), style = monoBody.copy(color = lvl.color()))
            }
        }
        val up = SystemClock.elapsedRealtime() / 1000
        Text("up %dg %02d:%02d:%02d".format(up / 86400, up % 86400 / 3600, up % 3600 / 60, up % 60), style = monoBody.copy(fontSize = 18.sp, color = K.Ok))
    }
}

@Composable
fun CpuHero() {
    val state = rememberLive()
    val chip = remember { Brag.chip() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().border(1.dp, chip.color.copy(alpha = 0.6f), K.Shape).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (chip.known) ChipIcon(chip.color, Modifier.size(52.dp))
            Column(Modifier.padding(start = if (chip.known) 12.dp else 0.dp)) {
                if (chip.known) {
                    Text(chip.brand.uppercase(), style = monoBody.copy(color = chip.color, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
                    Text(chip.name, style = monoBody.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                }
                Text("${state.live?.cores?.size ?: "-"} " + L("cores", "çekirdek") + "  ${Build.SUPPORTED_ABIS.firstOrNull() ?: ""}", style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
            }
        }
        state.live?.let { CpuPanel(it, state.cpuHistory) }
    }
}

@Composable
fun NetworkHero() {
    val ctx = LocalContext.current
    val state = rememberLive()
    val l = state.live ?: run { LoadingBar(); return }
    val (wifi, mobile) = remember(l) { Info.signals(ctx) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        NetPanel(l, state.rxHistory, state.txHistory)
        if (wifi != null || mobile != null) {
            Panel(2, L("signal", "sinyal"), Frame.Net, onClick = {}) {
                // -100 dBm boş, -50 dBm ve üstü dolu
                listOfNotNull(wifi?.let { Triple("Wi-Fi", it, level(-it.toDouble(), 60.0, 70.0)) }, mobile?.let { Triple(L("Mobile", "Mobil"), it, level(-it.toDouble(), 95.0, 110.0)) })
                    .forEach { (name, dbm, lvl) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, style = monoBody.copy(color = K.Dim), maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 72.dp))
                            Box(Modifier.weight(1f)) { BarText(((dbm + 100) / 50.0).coerceIn(0.0, 1.0), lvl, 16) }
                            Text(" $dbm dBm", style = monoBody.copy(color = lvl.color()))
                        }
                    }
            }
        }
    }
}

@Composable
fun StorageHero() {
    val l = rememberLive().live
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StorageMapCard()
        if (l == null) LoadingBar() else {
            MemPanel(l)
            DiskPanel(l)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DisplayHero() {
    val ctx = LocalContext.current
    val sc = remember { Info.screen(ctx) }
    Panel(1, L("display", "ekran"), Frame.Net, right = "%.2f\"".format(sc.inches), onClick = {}) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Ekranın gerçek en-boy oranında telefon çizimi
            Box(
                Modifier.width(64.dp).aspectRatio(sc.width.toFloat() / sc.height).border(2.dp, K.Accent, K.Shape),
                contentAlignment = Alignment.Center,
            ) { Text("%.2f\"".format(sc.inches), style = monoBody.copy(fontSize = 11.sp, color = K.Accent), textAlign = TextAlign.Center) }
            Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${sc.height} x ${sc.width}", style = monoBody.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold))
                Text("${sc.current} Hz " + L("now", "şu an"), style = monoBody.copy(color = K.Ok))
            }
        }
        Text(L("refresh rates", "yenileme hızları"), style = monoBody.copy(color = K.Dim, fontSize = 12.sp), modifier = Modifier.padding(top = 6.dp))
        Chips(sc.rates.map { "$it Hz" }, selected = "${sc.current} Hz")
        if (sc.hdr.isNotEmpty()) {
            Text("HDR", style = monoBody.copy(color = K.Dim, fontSize = 12.sp), modifier = Modifier.padding(top = 4.dp))
            Chips(sc.hdr, selected = null)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(items: List<String>, selected: String?) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach {
            Bracket(it, K.Text, on = it == selected, style = monoBody.copy(fontSize = 12.sp))
        }
    }
}

@Composable
fun TempHero() {
    val l = rememberLive().live ?: run { LoadingBar(); return }
    val hottest = l.zones.firstOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        hottest?.let { (name, c) ->
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(tempText(LocalContext.current, c), style = big.copy(fontSize = 40.sp, color = level(c, 45.0, 55.0).color()))
                Text("  " + L("hottest: ", "en sıcak: ") + name, style = monoBody.copy(color = K.Dim), modifier = Modifier.padding(bottom = 8.dp))
            }
        }
        TempPanel(l, limit = l.zones.size)
    }
}

/** Pil sekmesinin üstü: büyük yüzde, sıcaklık çubuğu ve son 1 dakikanın güç grafiği. */
@Composable
fun BatteryHero(b: Info.Battery, power: List<Double>) {
    val lvl = if (b.percent < 20) Level.CRIT else if (b.percent < 40) Level.WARN else Level.OK
    Panel(1, L("bat", "pil"), Frame.Temp, right = b.status, onClick = {}) {
        Text(pctText(smoothPercent(b.percent.coerceIn(0, 100))), style = big.copy(fontSize = 40.sp, color = lvl.color()))
        BarText(b.percent / 100.0, lvl, 26)
        b.tempC?.let { t ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Text(L("temp", "sıcaklık"), style = monoBody.copy(color = K.Dim), maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 80.dp))
                Box(Modifier.weight(1f)) { GradientBar(t / 60 * 100, cells = 16) }
                Text(" " + tempText(LocalContext.current, t, 1), style = monoBody.copy(color = level(t, 40.0, 45.0).color()))
            }
        }
        Text(L("power, last minute", "güç, son 1 dakika") + (b.powerW?.let { "   %.2f W".format(it) } ?: ""), style = monoBody.copy(color = K.Dim), modifier = Modifier.padding(top = 6.dp))
        Spark(power, { Level.OK }, minRange = 1.0, label = L("power history, last minute", "güç geçmişi, son 1 dakika"))
    }
}
