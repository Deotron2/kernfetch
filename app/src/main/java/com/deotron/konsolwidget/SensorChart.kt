package com.deotron.konsolwidget

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/** Saf yardımcılar (sensör tamponu, istatistik, ölçek). */
object SensorMath {
    const val CAP = 150
    class Sample(val t: Long, val v: FloatArray)

    fun <T> push(buf: java.util.ArrayDeque<T>, x: T, cap: Int = CAP) {
        buf.addLast(x)
        while (buf.size > cap) buf.removeFirst()
    }

    /** (min, ort, maks); boşsa null. */
    fun stats(xs: List<Float>): Triple<Float, Float, Float>? =
        if (xs.isEmpty()) null else Triple(xs.min(), xs.average().toFloat(), xs.max())

    /** Dönme vektöründen (azimut, pitch, roll) derece; azimut 0..360. */
    fun orientation(rv: FloatArray): FloatArray {
        val r = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(r, rv)
        val o = FloatArray(3)
        SensorManager.getOrientation(r, o)
        val d = FloatArray(3) { Math.toDegrees(o[it].toDouble()).toFloat() }
        if (d[0] < 0) d[0] += 360f
        return d
    }

    /** Lux 0..100000 → 0..1 (logaritmik). */
    fun logNorm(lux: Float): Float = (log10(1.0 + lux.coerceIn(0f, 100000f)) / 5.0).toFloat()
    fun logInv(n: Float): Float = (10.0.pow(n * 5.0) - 1).toFloat()

    /** Pay bırakılmış (alt, üst); min=maks iken sıfıra bölme olmasın. */
    fun scale(lo: Float, hi: Float): Pair<Float, Float> {
        if (hi - lo < 1e-6f) return (lo - 1f) to (hi + 1f)
        val pad = (hi - lo) * 0.1f
        return (lo - pad) to (hi + pad)
    }

    fun magnitude(v: FloatArray) = sqrt(v.take(3).fold(0f) { a, x -> a + x * x })
}

/** Ayrıntı ekranında açık sensör; tek yerden (liste satırı) açılır. */
object SensorUi {
    var open by mutableStateOf<Info.Sens?>(null)

    fun tap(ctx: Context, s: Info.Sens) {
        // "…" hâlâ değer gelmedi demek (izinsiz adım sayacı vb.)
        if (s.trigger || s.rawType < 0 || SensorLive.history(s.rawType).isEmpty()) {
            Toast.makeText(ctx, L("no live data for this sensor", "bu sensör canlı veri vermiyor"), Toast.LENGTH_SHORT).show()
        } else open = s
    }
}

private class Series(val name: String, val color: Color, val plot: List<Float>, val raw: List<Float>)

private fun axes() = listOf("x" to K.Crit, "y" to K.Ok, "z" to K.Accent)

private fun xyz(h: List<SensorMath.Sample>) = axes().mapIndexed { i, (n, c) ->
    val vs = h.map { it.v.getOrElse(i) { 0f } }
    Series(n, c, vs, vs)
}

/** Türe göre çizgiler, sabit eksen (varsa), basamak mı, ek başlık satırları. */
private class Spec(val series: List<Series>, val fixed: Pair<Float, Float>? = null, val step: Boolean = false, val label: (Float) -> String = { "%.3g".format(it) }, val extra: List<String> = emptyList())

private fun spec(type: Int, h: List<SensorMath.Sample>, fahrenheit: Boolean, maxRange: Float): Spec {
    val last = h.last().v
    val first = h.map { it.v.getOrElse(0) { 0f } }
    return when (type) {
        Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_LINEAR_ACCELERATION, Sensor.TYPE_GRAVITY ->
            Spec(xyz(h), extra = listOf("|a| = %.2f g (m/s²)".format(SensorMath.magnitude(last) / SensorManager.GRAVITY_EARTH)))
        Sensor.TYPE_GYROSCOPE -> Spec(xyz(h))
        Sensor.TYPE_MAGNETIC_FIELD -> Spec(xyz(h), extra = listOf(L("field strength", "alan şiddeti") + " = %.1f µT".format(SensorMath.magnitude(last))))
        Sensor.TYPE_LIGHT -> Spec(listOf(Series("lux", K.Warn, first.map { SensorMath.logNorm(it) }, first)), fixed = 0f to 1f, label = { "%.0f".format(SensorMath.logInv(it)) })
        Sensor.TYPE_PROXIMITY -> Spec(listOf(Series("near/far", K.Accent, first.map { if (it >= maxRange) 1f else 0f }, first)), fixed = -0.1f to 1.1f, step = true, label = { if (it > 0.5f) L("far", "uzak") else if (it > -0.05f && it < 0.05f) L("near", "yakın") else "" })
        Sensor.TYPE_PRESSURE -> Spec(listOf(Series("hPa", K.Accent, first, first)), extra = listOf(L("altitude", "yükseklik") + " = %.0f m".format(SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, last[0]))))
        Sensor.TYPE_AMBIENT_TEMPERATURE -> {
            val t = first.map { if (fahrenheit) it * 9f / 5f + 32f else it }
            Spec(listOf(Series(if (fahrenheit) "°F" else "°C", K.Warn, t, t)))
        }
        Sensor.TYPE_RELATIVE_HUMIDITY -> Spec(listOf(Series("%", K.Accent, first, first)), fixed = 0f to 100f)
        Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GAME_ROTATION_VECTOR -> {
            val o = h.map { SensorMath.orientation(it.v) }
            Spec(listOf("azimuth" to K.Crit, "pitch" to K.Ok, "roll" to K.Accent).mapIndexed { i, (n, c) -> Series(n, c, o.map { it[i] }, o.map { it[i] }) })
        }
        else -> Spec(xyz(h).take(maxOf(1, minOf(3, last.size))))
    }
}

@Composable
fun SensorDetail(s: Info.Sens, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val f = AppPrefs.fahrenheit(ctx)
    // Sekmenin dinleyicisi bu ekran açılırken kapanır; burada hızlı olanı açılır
    DisposableEffect(Unit) {
        val lc = (ctx as ComponentActivity).lifecycle
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START) SensorLive.start(ctx, true, s.rawType) else if (e == Lifecycle.Event.ON_STOP) SensorLive.stop()
        }
        lc.addObserver(obs)
        onDispose { lc.removeObserver(obs); SensorLive.stop() }
    }
    var data by remember { mutableStateOf(emptyList<SensorMath.Sample>()) }
    LaunchedEffect(Unit) { while (true) { data = SensorLive.history(s.rawType); delay(80) } }
    Column(Modifier.fillMaxSize().background(K.Bg).safeBars()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L("Back", "Geri"), tint = K.Dim) }
            Text(s.name, style = monoBody.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 2)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(SensorLive.text(s.rawType, f) ?: "…", style = monoBody.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = K.Accent))
            if (data.size >= 2) {
                val sp = spec(s.rawType, data, f, SensorLive.maxRange(s.rawType))
                sp.extra.forEach { Text(it, style = monoBody.copy(color = K.Dim)) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    sp.series.forEach { Text("— ${it.name}", style = monoBody.copy(color = it.color, fontSize = 12.sp)) }
                }
                Chart(sp)
                Column(Modifier.fillMaxWidth().border(1.dp, K.Line).background(K.Surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("min / " + L("avg", "ort") + " / max", style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold))
                    sp.series.forEach { se ->
                        SensorMath.stats(se.raw)?.let { (a, m, b) -> Text("${se.name}: ${num(a)} / ${num(m)} / ${num(b)}", style = monoBody.copy(color = se.color)) }
                    }
                }
            } else Text(L("waiting for data…", "veri bekleniyor…"), style = monoBody.copy(color = K.Dim))
            Column(Modifier.fillMaxWidth().border(1.dp, K.Line).background(K.Surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(L("properties", "özellikler"), style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold))
                // detail: üretici, menzil, çözünürlük, güç, (varsa) hız
                Text(s.detail, style = monoBody.copy(color = K.Dim))
            }
        }
    }
}

private fun num(x: Float) = if (abs(x) >= 100) "%.0f".format(x) else "%.2f".format(x)

@Composable
private fun Chart(sp: Spec) {
    val all = sp.series.flatMap { it.plot }
    val (lo, hi) = sp.fixed ?: SensorMath.scale(all.min(), all.max())
    Row(Modifier.fillMaxWidth().height(180.dp)) {
        Column(Modifier.fillMaxHeight().padding(end = 6.dp), verticalArrangement = Arrangement.SpaceBetween) {
            listOf(hi, (hi + lo) / 2, lo).forEach { Text(sp.label(it), style = monoBody.copy(fontSize = 9.sp, color = K.Dim)) }
        }
        val grid = K.Line
        Canvas(Modifier.weight(1f).fillMaxHeight().background(K.Surface, K.Shape)) {
            for (i in 0..4) drawLine(grid, Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4), 1f)
            for (i in 0..4) drawLine(grid, Offset(size.width * i / 4, 0f), Offset(size.width * i / 4, size.height), 1f)
            sp.series.forEach { se ->
                val n = se.plot.size
                val path = Path()
                se.plot.forEachIndexed { i, v ->
                    val x = size.width * i / (n - 1)
                    val y = size.height * (1 - (v - lo) / (hi - lo))
                    if (i == 0) path.moveTo(x, y) else {
                        if (sp.step) path.lineTo(x, size.height * (1 - (se.plot[i - 1] - lo) / (hi - lo)))
                        path.lineTo(x, y)
                    }
                }
                drawPath(path, se.color, style = Stroke(2.dp.toPx()))
            }
        }
    }
}
