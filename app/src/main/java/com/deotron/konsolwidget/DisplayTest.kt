package com.deotron.konsolwidget

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Display
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

private val COLORS = listOf(Color.Red, Color.Green, Color.Blue, Color.White, Color.Black, Color.Gray)

private tailrec fun Context.activity(): Activity? = this as? Activity ?: (this as? ContextWrapper)?.baseContext?.activity()

enum class ScreenKind { COLORS, WHITE_BALANCE, GRAYSCALE, TOUCH, MULTITOUCH, TOUCHRATE, REFRESH }

private val WB = listOf(Color.White, Color.Black, Color.Gray)
private const val COLS = 6
private const val ROWS = 10

/** Tam ekran test katmanı; yazı yok. [onDone] not ile (ölçüm yoksa null) bir kez çağrılır. */
@Composable
fun DisplayTest(kind: ScreenKind, onDone: (String?) -> Unit) {
    val window = LocalContext.current.activity()?.window
    // Katman nasıl kapanırsa kapansın (^C, ON_STOP) çubuklar geri gelir
    DisposableEffect(window) {
        val c = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        c?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c?.hide(WindowInsetsCompat.Type.systemBars())
        // Çentik bölgesi de test edilsin
        val old = if (window != null && Build.VERSION.SDK_INT >= 28) window.attributes.layoutInDisplayCutoutMode else null
        if (old != null && window != null) window.attributes = window.attributes.also { it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        onDispose {
            c?.show(WindowInsetsCompat.Type.systemBars())
            if (old != null && window != null) window.attributes = window.attributes.also { it.layoutInDisplayCutoutMode = old }
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (kind) {
            ScreenKind.COLORS -> Steps(COLORS, onDone)
            ScreenKind.WHITE_BALANCE -> Steps(WB, onDone)
            ScreenKind.GRAYSCALE -> Row(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDone(null) } }) {
                repeat(32) { Box(Modifier.weight(1f).fillMaxHeight().background(Color(it / 31f, it / 31f, it / 31f))) }
            }
            ScreenKind.TOUCH -> TouchGrid(onDone)
            ScreenKind.MULTITOUCH -> MultiTouch(onDone)
            ScreenKind.TOUCHRATE -> TouchRate(onDone)
            ScreenKind.REFRESH -> RefreshTest(onDone)
        }
        if (kind == ScreenKind.TOUCH || kind == ScreenKind.MULTITOUCH || kind == ScreenKind.TOUCHRATE || kind == ScreenKind.REFRESH) {
            // Geri tuşu/uzun basış yerine sol üstte küçük atlama alanı
            Box(Modifier.size(SKIP_DP.dp).pointerInput(Unit) { detectTapGestures { onDone(null) } }) {
                BasicText("skip", style = TextStyle(color = Color.Gray, fontSize = 12.sp))
            }
        }
    }
}

private const val SKIP_DP = 56

@Composable
private fun Steps(colors: List<Color>, onDone: (String?) -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().background(colors[i]).pointerInput(Unit) {
        detectTapGestures { if (i + 1 < colors.size) i++ else onDone(null) }
    })
}

/** Basılı parmakların konumları; sol üstteki atlama alanı sayılmaz. */
private fun Modifier.fingers(onEvent: (List<androidx.compose.ui.input.pointer.PointerInputChange>) -> Unit) = pointerInput(Unit) {
    val skip = SKIP_DP.dp.toPx()
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent()
            onEvent(e.changes.filter { it.pressed && !(it.position.x < skip && it.position.y < skip) })
        }
    }
}

@Composable
private fun TouchGrid(onDone: (String?) -> Unit) {
    var hit by remember { mutableStateOf(emptySet<Int>()) }
    var size by remember { mutableStateOf(Size.Zero) }
    LaunchedEffect(hit) { if (hit.size == COLS * ROWS) onDone("ok") }
    Canvas(Modifier.fillMaxSize().fingers { cs ->
        for (c in cs) {
            val x = (c.position.x / size.width * COLS).toInt().coerceIn(0, COLS - 1)
            val y = (c.position.y / size.height * ROWS).toInt().coerceIn(0, ROWS - 1)
            hit = hit + (y * COLS + x)
        }
    }) {
        size = this.size
        val w = size.width / COLS
        val h = size.height / ROWS
        for (n in 0 until COLS * ROWS) {
            val o = Offset(n % COLS * w, n / COLS * h)
            drawRect(if (n in hit) Color.Green else Color.DarkGray, o, Size(w - 2, h - 2))
        }
    }
}

@Composable
private fun MultiTouch(onDone: (String?) -> Unit) {
    var pts by remember { mutableStateOf(emptyList<Offset>()) }
    var max by remember { mutableIntStateOf(0) }
    // En az bir dokunuştan sonra 2 sn boşta kalınca kapanır
    LaunchedEffect(pts.isEmpty(), max) { if (max > 0 && pts.isEmpty()) { delay(2000); onDone("$max") } }
    Canvas(Modifier.fillMaxSize().fingers { cs -> pts = cs.map { it.position }; max = maxOf(max, cs.size) }) {
        pts.forEach { drawCircle(Color.Green, 60.dp.toPx(), it) }
    }
    BasicText("${pts.size} points", Modifier.padding(top = 24.dp).fillMaxWidth(), TextStyle(color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center))
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class) // historical örnekler
@Composable
private fun TouchRate(onDone: (String?) -> Unit) {
    var pt by remember { mutableStateOf<Offset?>(null) }
    var first = 0L
    var samples = 0
    var done = false
    Canvas(Modifier.fillMaxSize().fingers { cs ->
        val c = cs.firstOrNull()
        pt = c?.position
        if (c != null && !done) {
            val ts = c.historical.map { it.uptimeMillis } + c.uptimeMillis
            if (samples == 0) first = ts.first()
            samples += ts.size
            val span = ts.last() - first
            // Birkaç sn sürükleyince ortalama hız
            if (span >= 3000) { done = true; onDone("${(samples - 1) * 1000L / span}") }
        }
    }) { pt?.let { drawCircle(Color.Green, 40.dp.toPx(), it) } }
}

class RefreshStats(val avg: Float, val min: Float, val max: Float, val low1: Float, val drops: Int)

private fun hz(intervalNs: Double) = (1e9 / intervalNs).toFloat()

/** Kare zaman damgalarından (ns) Hz istatistiği; 2'den az kare sıfır döner. Atlanan: aralık > 1.5 × hedef aralık. */
fun refreshStats(framesNs: List<Long>, targetHz: Float): RefreshStats {
    if (framesNs.size < 2 || targetHz <= 0f) return RefreshStats(0f, 0f, 0f, 0f, 0)
    val d = framesNs.zipWithNext { a, b -> (b - a).toDouble() }.filter { it > 0 }
    if (d.isEmpty()) return RefreshStats(0f, 0f, 0f, 0f, 0)
    val worst = d.sortedDescending().take(maxOf(1, d.size / 100))
    return RefreshStats(
        hz(d.average()), hz(d.max()), hz(d.min()), hz(worst.average()),
        d.count { it > 1.5 * 1e9 / targetHz }
    )
}

// Mod geçişi birkaç yüz ms sürebilir: ilk 1,5 sn ölçüme girmez (kare sayısı değil süre; 185 Hz'de 20 kare ~0,1 sn eder)
private const val REFRESH_WARMUP_NS = 1_500_000_000L
private const val REFRESH_NS = 8_000_000_000L

class ModeInfo(val modeId: Int, val w: Int, val h: Int, val hz: Float)

/** İstenecek mod: en yüksek Hz'li olan. Bayrak true ise o mod başka çözünürlükte (>1 Hz farkla daha yüksek). Boş listede null. */
fun pickRefreshMode(modes: List<ModeInfo>, currentW: Int, currentH: Int): Pair<ModeInfo, Boolean>? {
    val absMax = modes.maxByOrNull { it.hz } ?: return null
    val sameRes = modes.filter { it.w == currentW && it.h == currentH }.maxByOrNull { it.hz } ?: return absMax to false
    return if (absMax.hz > sameRes.hz + 1) absMax to true else sameRes to false
}

/** "60/90/120/185 Hz"; mevcut çözünürlükten farklı olan "1080p:185" yazılır. */
fun refreshModeList(modes: List<ModeInfo>, currentW: Int, currentH: Int): String =
    modes.sortedBy { it.hz }.joinToString("/") { (if (it.w == currentW && it.h == currentH) "" else "${it.w}p:") + it.hz.toInt() }

/** Başarısızlık ipucu; verilen mod istenenden düşükse sistem kısmış, eşitse kareler yetişmiyor. */
fun refreshDiag(req: Int, granted: Int): String =
    if (granted < req) L("the system capped the rate: check Settings > Display > Refresh rate (set to highest) and battery saver", "sistem hızı kısıtladı: Ayarlar > Ekran > Yenileme hızı (en yüksek) ve pil tasarrufunu kontrol et")
    else L("mode granted but frames arrive slower: the system or this device limits normal apps to this rate", "mod verildi ama kareler yavaş geliyor: sistem sıradan uygulamaları sınırlıyor olabilir")

/** Pencereye (ve API'ye göre görünüm/yüzeye) güçlü hız isteği; [mode] null ise hepsi varsayılana döner. */
private fun applyRefresh(window: android.view.Window, mode: Display.Mode?) {
    val hz = mode?.refreshRate ?: 0f
    runCatching {
        window.attributes = window.attributes.also {
            it.preferredDisplayModeId = mode?.modeId ?: 0
            it.preferredRefreshRate = hz
        }
    }
    if (Build.VERSION.SDK_INT >= 35) runCatching {
        window.decorView.requestedFrameRate = if (mode == null) View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT else hz
    }
}

/** En yüksek yenileme modunu ister, ~8 sn kare süresi ölçer. Sonuç: "avg=;req=;low=;drop=;granted=;id=;list=;res=". */
@Composable
private fun RefreshTest(onDone: (String?) -> Unit) {
    val window = LocalContext.current.activity()?.window
    @Suppress("DEPRECATION")
    val display = window?.windowManager?.defaultDisplay
    val cur = display?.mode
    val all = display?.supportedModes.orEmpty()
    val infos = all.map { ModeInfo(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
    val pick = cur?.let { pickRefreshMode(infos, it.physicalWidth, it.physicalHeight) }
    val best = pick?.let { p -> all.first { it.modeId == p.first.modeId } }
    val otherRes = pick?.second == true
    val req = best?.refreshRate ?: cur?.refreshRate ?: 60f
    DisposableEffect(window) {
        if (window != null && best != null) applyRefresh(window, best)
        onDispose { if (window != null) applyRefresh(window, null) }
    }
    // Yüzeye kare hızı ipucu (API 30+); 1x1 görünmez yüzey yeter
    if (Build.VERSION.SDK_INT >= 30 && best != null) AndroidView(factory = { c ->
        SurfaceView(c).apply {
            holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(h: SurfaceHolder) {
                    runCatching {
                        if (Build.VERSION.SDK_INT >= 31) h.surface.setFrameRate(best.refreshRate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT, Surface.CHANGE_FRAME_RATE_ALWAYS)
                        else h.surface.setFrameRate(best.refreshRate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                    }
                }
                override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {}
                override fun surfaceDestroyed(h: SurfaceHolder) {}
            })
        }
    }, Modifier.size(1.dp))
    val frames = remember { ArrayList<Long>() }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        var t0 = 0L
        while (true) {
            val t = withFrameNanos { it }
            if (t0 == 0L) t0 = t
            if (t - t0 >= REFRESH_WARMUP_NS) frames.add(t)
            tick++
            if (frames.size > 1 && t - frames[0] >= REFRESH_NS) break
        }
        val st = refreshStats(frames, req)
        val granted = display?.mode?.refreshRate ?: 0f
        onDone(if (frames.size < 2) null else "avg=${st.avg.toInt()};req=${req.toInt()};low=${st.low1.toInt()};drop=${st.drops};granted=${granted.toInt()};id=${best?.modeId ?: 0};was=${cur?.refreshRate?.toInt() ?: 0};list=${cur?.let { refreshModeList(infos, it.physicalWidth, it.physicalHeight) } ?: ""};res=${if (otherRes) "${best?.physicalWidth}x${best?.physicalHeight}" else ""}")
    }
    val tgt = 1e9f / req
    Canvas(Modifier.fillMaxSize()) {
        tick // her karede yeniden çiz
        // Kare başına sabit kayan dikey çubuklar: gözle akıcılık kontrolü
        val bar = 24.dp.toPx()
        val off = (tick * 6.dp.toPx()) % (bar * 2)
        var x = -bar * 2 + off
        while (x < size.width) { drawRect(Color.DarkGray, Offset(x, size.height * 0.5f), Size(bar, size.height * 0.5f)); x += bar * 2 }
        // Son 120 karenin süre grafiği; hedef çizgisi ortada
        val gh = 80.dp.toPx()
        val gy = 150.dp.toPx()
        drawLine(Color.Gray, Offset(0f, gy + gh / 2), Offset(size.width, gy + gh / 2))
        val last = frames.takeLast(121)
        if (last.size > 1) {
            val path = Path()
            last.zipWithNext { a, b -> b - a }.forEachIndexed { i, d ->
                val px = i * size.width / 120
                val py = gy + gh - (d / tgt / 2f).coerceIn(0f, 1f) * gh
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(path, Color.Green, style = Stroke(1.dp.toPx()))
        }
    }
    tick // yazılar da her karede yenilensin
    val rec = frames.takeLast(31)
    val live = if (rec.size > 1) refreshStats(rec, req).avg else 0f
    val st = refreshStats(frames, req)
    val mono = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
    Box(Modifier.fillMaxWidth().padding(top = 40.dp)) {
        if (otherRes) BasicText(L("${req.toInt()} Hz mode is at a different resolution (${best?.physicalWidth}x${best?.physicalHeight})", "${req.toInt()} Hz modu başka çözünürlükte (${best?.physicalWidth}x${best?.physicalHeight})"), Modifier.fillMaxWidth().offset(y = (-28).dp), mono.copy(color = Color.Yellow, fontSize = 12.sp, textAlign = TextAlign.Center))
        BasicText("%.0f Hz".format(live), Modifier.fillMaxWidth(), mono.copy(fontSize = 40.sp, textAlign = TextAlign.Center))
        BasicText(
            "req %.0f Hz\navg %.0f / min %.0f / max %.0f Hz\n1%% low %.0f Hz   dropped ${st.drops}".format(req, st.avg, st.min, st.max, st.low1),
            Modifier.fillMaxWidth().padding(top = 52.dp), mono.copy(textAlign = TextAlign.Center)
        )
    }
}
