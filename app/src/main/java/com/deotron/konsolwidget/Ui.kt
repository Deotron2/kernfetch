package com.deotron.konsolwidget

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import java.util.Locale

// Renkler seçili temadan gelir (Themes). Vurgu rengi tek; yeşil/sarı/kırmızı yalnızca değer seviyeleri için.
object K {
    val Bg get() = Color(Themes.current.bg)
    val Surface get() = Color(Themes.current.surface)
    val Line get() = Color(Themes.current.line)
    val Text get() = Color(Themes.current.text)
    val Dim get() = Color(Themes.current.dim)
    val Accent get() = Color(Themes.current.accent)
    val Ok get() = Color(Themes.current.ok)
    val Warn get() = Color(Themes.current.warn)
    val Crit get() = Color(Themes.current.crit)
    val Shape = RectangleShape // dik köşe: terminal havası
    // JetBrains Mono (SIL OFL 1.1); blok/ok/simge karakterleri için her seçimde yedek
    val JetBrains = FontFamily(Font(R.font.jetbrains_mono_regular), Font(R.font.jetbrains_mono_bold, FontWeight.Bold))
    // VT323'te kalın yok: yalnızca normal kaydedilir ki Compose sentetik kalın uygulasın
    private val Vt323 = FontFamily(Font(R.font.vt323_regular))
    // Seçim durum nesnesi olduğundan değişince bütün ekran yeniden çizilir
    val Mono get() = when (AppPrefs.fontChoice) {
        Fonts.VT323 -> Vt323
        Fonts.SYSTEM -> FontFamily.Monospace
        else -> JetBrains
    }
}

/** Yazı tipi kimlikleri ve ölçek çarpanları: VT323 küçük göründüğünden büyütülür. */
object Fonts {
    const val VT323 = "vt323"
    const val JETBRAINS = "jetbrains"
    const val SYSTEM = "system"
    val SCALE = mapOf(VT323 to 1.35f, JETBRAINS to 1f, SYSTEM to 1f)
    fun scale(id: String) = SCALE[id] ?: 1f
}

/** VT323'te olmayan ok, kutu, blok ve simge aralıkları (2190–21FF, 2500–27BF). */
fun isFallbackGlyph(c: Char) = c.code in 0x2190..0x21FF || c.code in 0x2500..0x27BF

/** Bu karakterleri JetBrains Mono ile çizer; sistem yazı tipine düşüp hizayı bozmasınlar. */
fun glyphSafe(text: AnnotatedString): AnnotatedString = buildAnnotatedString {
    append(text)
    var i = 0
    while (i < text.length) {
        if (!isFallbackGlyph(text[i])) { i++; continue }
        val start = i
        while (i < text.length && isFallbackGlyph(text[i])) i++
        addStyle(SpanStyle(fontFamily = K.JetBrains), start, i)
    }
}

fun glyphSafe(text: String) = glyphSafe(AnnotatedString(text))

/** Kısa çeviri: uygulama metinleri Türkçe ve İngilizce. */
fun L(en: String, tr: String) = if (Locale.getDefault().language == "tr") tr else en

enum class Level { NONE, OK, WARN, CRIT, DIM }

fun Level.color(): Color = when (this) {
    Level.OK -> K.Ok
    Level.WARN -> K.Warn
    Level.CRIT -> K.Crit
    Level.DIM -> K.Dim
    Level.NONE -> K.Text
}

fun level(value: Double?, warn: Double, crit: Double) = when {
    value == null -> Level.NONE
    value >= crit -> Level.CRIT
    value >= warn -> Level.WARN
    else -> Level.OK
}

// Değişmez işaretli: liste/kart parametreleri aynıysa yeniden kompoze edilmesin
@Immutable
data class Row(val label: String, val value: String, val level: Level = Level.NONE, val tap: (() -> Unit)? = null)
@Immutable
data class Section(val title: String, val rows: List<Row>)

@Composable
fun KonsolTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = K.Bg, surface = K.Bg, onBackground = K.Text, onSurface = K.Text,
            primary = K.Accent, onPrimary = K.Bg, surfaceVariant = K.Surface, onSurfaceVariant = K.Dim,
            outline = K.Line,
        ),
        content = {
            // Yazı tipine göre ölçek: bütün sp boyutları (satır yüksekliği dahil) birlikte büyür
            val d = LocalDensity.current
            // 48 dp dokunma alanı tek yerden: Compose hit-test'te alanı yerleşimi değiştirmeden büyütür
            // (varsayılan zaten 48 dp; sabitlendi ki sürüm değişse de görsel boyut kaymadan korunsun).
            // Yan yana düğmelerde alan çakışırsa Compose parmağa en yakın düğmeyi seçer.
            val vc = LocalViewConfiguration.current
            val touch = remember(vc) { object : ViewConfiguration by vc { override val minimumTouchTargetSize = DpSize(48.dp, 48.dp) } }
            CompositionLocalProvider(
                LocalDensity provides Density(d.density, d.fontScale * Fonts.scale(AppPrefs.fontChoice)),
                LocalViewConfiguration provides touch,
                LocalMotion provides rememberMotionEnabled(),
                LocalWindowWidth provides windowWidthOf(LocalConfiguration.current.screenWidthDp),
                content = content,
            )
        },
    )
}

val monoBody get() = TextStyle(fontFamily = K.Mono, fontSize = 13.sp, color = K.Text)

/** Sayfanın sekme rengi; Parıltı açıkken kart başlığı ve çerçeve ışıması bunu kullanır (Unspecified: vurgu/çerçeve rengi). */
val LocalTabColor = androidx.compose.runtime.compositionLocalOf { Color.Unspecified }

/** Parıltı açıkken metnin kendi renginden yumuşak gölge (statik); kapalıyken stil aynen kalır. */
fun TextStyle.glow(): TextStyle = if (AppPrefs.glow) copy(shadow = Shadow(color.copy(alpha = 0.45f), blurRadius = 6f)) else this

/** Parıltı açıkken çerçevenin dışına yarı saydam kalın ikinci çizgi; blur yok, kaydırmayı yavaşlatmaz. */
fun Modifier.glowFrame(color: Color): Modifier =
    if (!AppPrefs.glow) this else drawBehind { drawRect(color.copy(alpha = 0.2f), Offset(-1.dp.toPx(), -1.dp.toPx()), Size(size.width + 2.dp.toPx(), size.height + 2.dp.toPx()), style = Stroke(3.dp.toPx())) }

/** Kenardan kenara: sistem çubukları ve yatayda çentik/kesim kadar iç boşluk (klavye dahil değil). */
@Composable
fun Modifier.safeBars(): Modifier = windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))

/** Harf kısayolunun tuşu (a-z); öbürleri için null. */
fun hotkeyOf(c: Char): Key? = if (c.lowercaseChar() in 'a'..'z') Key(android.view.KeyEvent.KEYCODE_A + (c.lowercaseChar() - 'a')) else null

/** Basılan tuşun eylemi, yoksa null. */
fun matchHotkey(key: Key, map: Map<Key, () -> Unit>): (() -> Unit)? = map[key]

/** Donanım klavyesi kısayolları: ekran odaktayken tuş eşleşirse eylem çalışır. [ctrl]: metin kutusu olan ekranda yazmayı bozmasın diye Ctrl+tuş. */
@Composable
fun Modifier.hotkeys(map: Map<Key, () -> Unit>, ctrl: Boolean = false): Modifier {
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    return focusRequester(fr).onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown || e.isCtrlPressed != ctrl || e.isAltPressed || e.isMetaPressed) false
        else matchHotkey(e.key, map)?.let { it(); true } ?: false
    }.focusable()
}

/** Panoya kopyalar (izin gerekmez) ve kısa bir bildirim gösterir. */
fun copyText(ctx: Context, text: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("kernfetch", text))
    Toast.makeText(ctx, L("Copied", "Kopyalandı"), Toast.LENGTH_SHORT).show()
}

/** Kart: başlık ve "etiket  değer" satırları. Satır aralarında çizgi yok, gruplar boşlukla ayrılır. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SectionCard(section: Section) {
    if (section.rows.isEmpty()) return
    val ctx = LocalContext.current
    // Büyük bölüm (sensörler) tek karede kurulursa sayfa takılır: satırlar kare kare eklenir
    var shown by remember { mutableIntStateOf(minOf(section.rows.size, FIRST_ROWS)) }
    LaunchedEffect(section.rows.size) { while (shown < section.rows.size) { withFrameNanos { }; shown = minOf(shown + ROWS_PER_FRAME, section.rows.size) } }
    TitledFrame(
        K.Line, K.Surface, gap = 6.dp,
        title = section.title.takeIf { it.isNotEmpty() }?.let { t ->
            {
                // Başlığa uzun basınca bölümün tüm satırları kopyalanır
                Text(
                    t, style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold),
                    modifier = Modifier.combinedClickable(onClick = {}, onLongClick = { copyText(ctx, sectionText(section)) }),
                )
            }
        },
    ) { section.rows.take(shown).forEach { KvRow(it) } }
}

private const val FIRST_ROWS = 12
private const val ROWS_PER_FRAME = 10

private const val WAVE_MS = 220
private const val WAVE_CELLS = 9 // dikey şerit sayısı; ilerleme barCells ile tam şeride oturur

/** Köşeli parantezli yazı düğmesi/seçeneği: `[ save ]`. Seçili ya da basılıyken ters renk bloğu. */
@Composable
fun Bracket(text: String, fg: Color = K.Text, on: Boolean = false, style: TextStyle = monoBody, asTab: Boolean = false, hotkey: Char? = null, onClick: (() -> Unit)? = null) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val inv = on || pressed
    val solid = if (on && !asTab) K.Accent else fg // sekmede ters blok kendi renginde
    val motion = LocalMotion.current
    // Yalnızca sekmelerde renk 120 ms solar; öbürlerinde düz renk (animasyon durumu hiç kurulmaz)
    val spec = if (motion) tween<Color>(120) else snap()
    val bgTarget = if (inv) solid else solid.copy(alpha = 0f)
    val bgAnim = if (asTab) animateColorAsState(bgTarget, spec, label = "dolgu") else null
    // Piksel dalgası: yalnızca kullanıcı seçince (false -> true); ilk çizimde dolu başlar. Boştayken Animatable/efekt yok
    val prevOn = remember { booleanArrayOf(on) }
    val wave = remember(on) { if (on && !prevOn[0] && motion && !asTab) Animatable(0f) else null }
    SideEffect { prevOn[0] = on }
    if (wave != null) LaunchedEffect(wave) { wave.animateTo(1f, tween(WAVE_MS, easing = LinearEasing)) }
    val waving = wave?.let { w -> remember(w) { derivedStateOf { w.value < 1f } } }?.value == true
    val showWave = waving && on && !pressed && !asTab
    // Dalga sürerken yazı ters renge geçmez: dolgu henüz arkasında değil
    val txtTarget = if (inv && !showWave) K.Bg else fg
    val txt = if (asTab) animateColorAsState(txtTarget, spec, label = "yazi").value else txtTarget
    // Kısayol harfi altı çizili; etikette yoksa (başka dil) çizilmez
    val at = hotkey?.let { text.indexOf(it, ignoreCase = true) } ?: -1
    Text(
        if (at < 0) AnnotatedString("[ $text ]") else buildAnnotatedString {
            append("[ ${text.substring(0, at)}")
            withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append(text[at]) }
            append("${text.substring(at + 1)} ]")
        },
        // Sabit satır yüksekliği: seçili/değil ve yazı tipi değişince düğme boyu oynamasın
        style = style.copy(color = txt, fontWeight = if (on) FontWeight.Bold else style.fontWeight, lineHeight = style.fontSize * 1.3f),
        maxLines = 1, softWrap = false,
        modifier = Modifier.drawBehind { // çizimde okunur: kare başına yeniden düzen yok
            if (showWave && wave != null) {
                val n = barCells(wave.value.toDouble(), WAVE_CELLS)
                drawRect(solid, size = Size(size.width * n / WAVE_CELLS, size.height))
            } else drawRect(bgAnim?.value ?: bgTarget)
        }
            // Okuyucu "[ easy ]" yerine "easy" söyler
            .semantics { contentDescription = text; if (asTab) { role = Role.Tab; selected = on } }
            .let { if (onClick != null) it.clickable(src, LocalIndication.current, role = if (asTab) Role.Tab else Role.Button, onClick = onClick) else it }
            .padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

/** Üst başlık 2x2 sabit ızgara: sağ sütun içeriği kadar, sol sütun kalan yer; hücreler birbirini büyütmez. */
@Composable
fun HeaderGrid(
    topLeft: @Composable () -> Unit, topRight: @Composable () -> Unit,
    bottomLeft: @Composable () -> Unit, bottomRight: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { topLeft() }
            Row(verticalAlignment = Alignment.CenterVertically) { topRight() }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { bottomLeft() }
            // Dişli IconButton 48dp: alt satır yüksekliğini o belirler
            Row(verticalAlignment = Alignment.CenterVertically) { bottomRight() }
        }
    }
}

/** Yazı düğmesi: `[ save ]`, vurgu rengi metinde. */
@Composable
fun Pill(text: String, fg: Color, hotkey: Char? = null, onClick: () -> Unit) =
    Bracket(text, fg, style = monoBody.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), hotkey = hotkey, onClick = onClick)

/** Etiket ile değer arası soluk nokta dizisi; değer 2+ satıra sarınca etiket üstte, değer altta (dolgu yok). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KvRow(row: Row) {
    val ctx = LocalContext.current
    // Yalnızca true olur; değer her saniye değişse de sıfırlanmaz (sıfırlanınca iki kez ölçülüp titriyordu), yalnızca etiket değişince
    var stacked by remember(row.label) { mutableStateOf(false) }
    var baseline by remember { mutableFloatStateOf(0f) }
    val bounds = remember { BoundsRef() } // kaplama bu satırdan büyür; sınır dokunuşta hesaplanır
    val dots = K.Line
    val label = monoBody.copy(color = K.Dim)
    val value = monoBody.copy(color = row.level.color())
    Column(
        Modifier.fillMaxWidth().then(if (row.tap != null) Modifier.reportBounds(bounds) else Modifier)
            .combinedClickable(onClick = { Expand.source = bounds.rect(); row.tap?.invoke() }, onLongClick = { copyText(ctx, "${row.label}: ${row.value}") })
            .semantics(mergeDescendants = true) { contentDescription = "${row.label}: ${row.value}" },
    ) {
        if (stacked) {
            Text(row.label, style = label)
            Text(row.value, style = value)
        } else Row(Modifier.fillMaxWidth()) {
            Text(row.label, style = label, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(max = 150.dp), onTextLayout = { baseline = it.firstBaseline; if (it.hasVisualOverflow) stacked = true })
            Box(
                Modifier.weight(1f).clearAndSetSemantics {}.drawBehind { // yükseklik 0: noktalar baseline'a göre taşarak çizilir (içsel ölçü yok)
                    val step = 4.dp.toPx(); val r = 0.75.dp.toPx()
                    var x = step
                    while (x < size.width - step) { drawRect(dots, Offset(x, baseline - 2 * r), Size(2 * r, 2 * r)); x += step }
                },
            )
            Text(row.value, style = value, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 24.dp), onTextLayout = { if (it.lineCount > 1) stacked = true })
        }
    }
}

/** Terminal tarzı çubuk: ████████░░░░ */
fun bar(fraction: Double, width: Int = 20): Pair<String, String> {
    val filled = barCells(fraction, width)
    return "█".repeat(filled) to "░".repeat(width - filled)
}

/**
 * Hücreli çubuk: tek kutu, hücreler çizimde basılır (hücre başına yazı öğesi ve kompozisyon yok).
 * Hücre ölçüsü yazı tipi/ölçek değişince bir kez ölçülür; genişlik fitCells ile ölçü aşamasında belirlenir.
 */
@Composable
internal fun CellBar(max: Int, glyph: String, emptyGlyph: String, style: TextStyle, anim: androidx.compose.runtime.State<Float>, emptyColor: Color, fill: (Int, Int) -> Color) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val d = LocalDensity.current
    val full = remember(glyph, style, d) { measurer.measure(glyph, style, maxLines = 1, softWrap = false) }
    val empty = remember(emptyGlyph, style, d) { measurer.measure(emptyGlyph, style, maxLines = 1, softWrap = false) }
    val cell = full.size.width.toFloat()
    Box(
        Modifier.clearAndSetSemantics {} // değer yanındaki metinde yazıyor; çift okunmasın
            .layout { m, c ->
                val w = kotlin.math.ceil(fitCells(c.maxWidth.toFloat(), cell, max) * cell).toInt()
                val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(w, full.size.height))
                layout(w, p.height) { p.place(0, 0) }
            }
            .drawBehind {
                val n = fitCells(size.width, cell, max)
                val filled = barCells(anim.value.toDouble(), n) // animasyon değeri yalnızca çizimde okunur
                for (i in 0 until n) {
                    val x = i * cell
                    if (i < filled) drawText(full, fill(i, n), Offset(x, 0f)) else drawText(empty, emptyColor, Offset(x, 0f))
                }
            },
    ) {}
}

@Composable
fun BarText(fraction: Double, lvl: Level, width: Int = 20) {
    val anim = smoothFloat(fraction.coerceIn(0.0, 1.0).toFloat())
    val c = lvl.color()
    CellBar(width, "█", "░", monoBody.copy(fontFamily = K.JetBrains), anim, K.Line) { _, _ -> c }
}

/** İlk ölçüm gelmeden grafik boş kalırsa veri gelince satır büyür; boşken de düz taban çizgisi çizilir. */
fun sparkValues(values: List<Double>) = if (values.size < 2) listOf(0.0, 0.0) else values

/** İki satır yüksekliğinde blok grafik (widget'takiyle aynı yaklaşım). */
@Composable
fun Spark(data: List<Double>, lvl: (Double) -> Level, minRange: Double = 5.0, label: String = "") {
    val values = sparkValues(data)
    val chars = "▁▂▃▄▅▆▇█"
    val low = values.min()
    val high = maxOf(values.max(), low + minRange)
    val steps = values.map { ((it - low) / (high - low) * 15).toInt().coerceIn(0, 15) }
    Text(
        modifier = Modifier.clearAndSetSemantics { if (label.isNotEmpty()) contentDescription = label }, // blok karakterler okunmasın
        text = buildAnnotatedString {
            values.forEachIndexed { i, v -> withStyle(SpanStyle(color = lvl(v).color())) { append(if (steps[i] < 8) " " else chars[steps[i] - 8].toString()) } }
            append("\n")
            values.forEachIndexed { i, v -> withStyle(SpanStyle(color = lvl(v).color())) { append(chars[minOf(steps[i], 7)].toString()) } }
        },
        style = monoBody.copy(fontFamily = K.JetBrains, fontSize = 12.sp, lineHeight = 13.sp),
    )
}

/** Terminal tarzı bekleme göstergesi: yanıp sönen `█▒░ loading…`; hareket kapalıysa sabit. */
@Composable
fun LoadingBar(label: String = L("loading", "yükleniyor"), modifier: Modifier = Modifier) {
    // İki durumlu yanıp sönme: her vsync'te kare istemez (yüksek tazelemede pil/CPU); alpha çizimde okunur
    val blink = remember { mutableFloatStateOf(1f) }
    if (LocalMotion.current) LaunchedEffect(Unit) { while (true) { delay(500); blink.floatValue = if (blink.floatValue == 1f) 0.3f else 1f } }
    Text(
        "█▒░ $label…",
        style = monoBody.copy(fontFamily = K.JetBrains, color = K.Dim),
        modifier = modifier.graphicsLayer { alpha = blink.floatValue }, // çizimde okunur: yeniden düzen yok
    )
}
