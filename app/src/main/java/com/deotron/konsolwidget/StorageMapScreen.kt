package com.deotron.konsolwidget

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.deotron.konsolwidget.Row as DataRow
import com.deotron.konsolwidget.StorageMap.Kind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Depolama sekmesindeki `[ map ]` düğmesi bunu açar; MainActivity kaplamayı çizer. */
object StorageMapUi {
    var open by mutableStateOf(false)
}

private const val PAGE = 30
private const val TIMEOUT_MS = 30_000L

fun openUsageAccess(ctx: android.content.Context) = runCatching { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }

/** Depolama sekmesinin en üstündeki kart: haritaya büyük düğme; kullanım erişimi yoksa yönlendirme. */
@Composable
fun StorageMapCard() {
    val ctx = LocalContext.current
    var access by remember { mutableStateOf(hasUsageAccess(ctx)) }
    LifecycleResumeEffect(Unit) { // Ayarlar'dan dönünce kart yenilensin
        access = hasUsageAccess(ctx)
        onPauseOrDispose {}
    }
    val bounds = remember { BoundsRef() } // kaplama düğmeden büyür
    TitledFrame(K.Accent, K.Surface, title = { Text(L("Storage map", "Depolama haritası"), style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold)) }) {
        Text(L("See which apps and categories take the most space.", "Hangi uygulama ve kategorinin ne kadar yer kapladığını gör."), style = monoBody)
        Box(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).reportBounds(bounds).border(1.dp, K.Accent, K.Shape)
                .clickable(role = Role.Button) { Expand.source = bounds.rect(); StorageMapUi.open = true },
            contentAlignment = Alignment.Center,
        ) { Bracket(L("open map", "haritayı aç"), K.Accent, style = monoBody.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold)) }
        if (!access) {
            Text(L("Usage access is needed to show app sizes (read-only).", "Uygulama boyutlarını göstermek için kullanım erişimi gerekir (yalnızca okur)."), style = monoBody.copy(color = K.Warn))
            Pill(L("grant access", "erişim ver"), K.Warn) { openUsageAccess(ctx) }
        }
    }
}

@Composable
fun StorageMapScreen(close: () -> Unit) {
    val ctx = LocalContext.current
    var access by remember { mutableStateOf(hasUsageAccess(ctx)) }
    LifecycleResumeEffect(Unit) { // Ayarlar'dan dönünce yeniden oku
        access = hasUsageAccess(ctx)
        onPauseOrDispose {}
    }
    var data by remember { mutableStateOf<StorageMap.Data?>(null) }
    var done by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }
    var sel by remember { mutableStateOf<StorageMap.Item?>(null) }
    var shown by remember { mutableIntStateOf(PAGE) }
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    // Ekran kapanınca efekt iptal olur; yükleyici paket döngüsünde durur. 30 sn'de bitmezse hata ve yeniden dene
    LaunchedEffect(access, attempt) {
        data = null; failed = false; done = 0; count = 0; sel = null
        data = runCatching { withTimeoutOrNull(TIMEOUT_MS) { withContext(Dispatchers.IO) { StorageMap.load(ctx, access) { n, t -> done = n; count = t } } } }.getOrNull()
        failed = data == null
    }
    val side = sidePad()
    Column(Modifier.fillMaxSize().background(K.Bg).safeBars()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L("Back", "Geri"), tint = K.Dim) }
            Text(L("storage map", "depolama haritası"), style = monoBody.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold))
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = side, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val d = data
            if (d == null) {
                if (failed) {
                    Text(L("Could not read storage sizes (timed out or the system refused). Some manufacturers do not provide this information.", "Depolama boyutları okunamadı (zaman aşımı ya da sistem vermedi). Bazı üreticiler bu bilgiyi vermeyebilir."), style = monoBody.copy(color = K.Warn))
                    Pill(L("retry", "yeniden dene"), K.Accent) { attempt++ }
                } else LoadingBar(L("measuring", "ölçülüyor") + if (count > 0) " $done/$count" else "")
            } else {
                TitledFrame(K.Line, K.Surface, title = { Text(L("summary", "özet"), style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold)) }) {
                    KvRow(DataRow(L("used", "kullanılan"), "${StorageMap.sizeText(d.used)} / ${StorageMap.sizeText(d.total)}"))
                    KvRow(DataRow(L("free", "boş"), StorageMap.sizeText(d.free)))
                    Text(L("Shows sizes only; your files are not read or changed.", "Yalnızca boyutları gösterir; dosyalarınız okunmaz ya da değiştirilmez."), style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
                }
            }
            if (!access) TitledFrame(K.Warn, K.Surface, title = { Text(L("usage access needed", "kullanım erişimi gerekli"), style = monoBody.copy(color = K.Warn, fontWeight = FontWeight.Bold)) }) {
                Text(L("Other apps' sizes need usage access. Read-only.", "Diğer uygulamaların boyutları için kullanım erişimi gerekir. Yalnızca okur."), style = monoBody)
                Text(L("Without it the map shows only total, free, this app and an unknown block.", "Verilmezse harita yalnızca toplam, boş, bu uygulama ve bilinmeyen bloğu gösterir."), style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
                Pill(L("grant access", "erişim ver"), K.Accent) { openUsageAccess(ctx) }
            }
            if (access && d != null && d.items.count { it.kind == Kind.APP } <= 1) Text(
                L("Usage access is on but no app sizes came back. The manufacturer may not provide this information.", "Kullanım erişimi açık ama uygulama boyutu gelmedi. Üretici bu bilgiyi vermiyor olabilir."), style = monoBody.copy(color = K.Warn))
            if (d != null) {
                Treemap(d.items, sel) { sel = it }
                sel?.let { Detail(it) }
                Column {
                    d.items.take(shown).forEach { row ->
                        Column(Modifier.then(if (row == sel) Modifier.border(1.dp, K.Accent) else Modifier)) {
                            KvRow(DataRow(row.name, StorageMap.sizeText(row.bytes), tap = { sel = row }))
                        }
                    }
                }
                if (d.items.size > shown) Bracket(L("show more", "daha fazla"), K.Accent) { shown += PAGE }
            }
        }
    }
}

@Composable
private fun Detail(item: StorageMap.Item) {
    val ctx = LocalContext.current
    TitledFrame(K.Accent, K.Surface, title = { Text(item.name, style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold)) }) {
        KvRow(DataRow(L("total", "toplam"), StorageMap.sizeText(item.bytes)))
        if (item.kind == Kind.APP && item.app + item.data + item.cache > 0) {
            KvRow(DataRow(L("app", "uygulama"), StorageMap.sizeText(item.app)))
            KvRow(DataRow(L("data", "veri"), StorageMap.sizeText(item.data)))
            KvRow(DataRow(L("cache", "önbellek"), StorageMap.sizeText(item.cache)))
        }
        if (item.pkg != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Bracket(L("app settings", "uygulama ayarları"), K.Accent) {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", item.pkg, null))) }
            }
            Bracket(L("clear cache dialog", "önbellek penceresi"), K.Accent) { Cleaner.openSystemCache(ctx) }
        }
    }
}

/** Blok rengi: uygulamalar vurgu renginin giderek soluklaşan tonları, kategoriler sabit tonlar. */
private fun blockColor(item: StorageMap.Item, appIndex: Int): Color = when (item.kind) {
    Kind.APP -> lerp(K.Accent, K.Bg, (appIndex * 0.06f).coerceAtMost(0.55f))
    Kind.IMAGES -> K.Ok
    Kind.VIDEO -> K.Warn
    Kind.AUDIO -> Frame.Net
    Kind.SYSTEM_OTHER -> lerp(K.Surface, K.Dim, 0.35f)
    Kind.FREE -> K.Bg
}

@Composable
private fun Treemap(items: List<StorageMap.Item>, sel: StorageMap.Item?, onSel: (StorageMap.Item) -> Unit) {
    val blocks = remember(items) { StorageMap.mergeSmall(items) }
    val measurer = rememberTextMeasurer()
    var size by remember { mutableStateOf(IntSize.Zero) }
    val placed = remember(blocks, size) { squarify(blocks.map { it to it.bytes }, size.width.toFloat(), size.height.toFloat()) }
    val reveal = remember(items) { Animatable(0f) }
    val motion = LocalMotion.current
    LaunchedEffect(items, motion) { if (motion) reveal.animateTo(1f, tween(250)) else reveal.snapTo(1f) }
    val line = K.Line
    val text = K.Text
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(4f / 3f).onSizeChanged { size = it }
            .semantics { contentDescription = L("storage map, list of the same data below", "depolama haritası, aynı verinin listesi aşağıda") }
            .pointerInput(placed) { detectTapGestures { o -> placed.firstOrNull { it.second.contains(o) }?.let { onSel(it.first) } } },
    ) {
        val pad = 4.dp.toPx()
        var apps = 0
        placed.forEach { (item, r) ->
            val fill = blockColor(item, apps).also { if (item.kind == Kind.APP) apps++ }
            val a = reveal.value
            drawRect(fill.copy(alpha = a), r.topLeft, r.size)
            drawRect(line, r.topLeft, r.size, style = Stroke(1.dp.toPx()))
            val avail = (r.width - 2 * pad).toInt()
            if (avail <= 0) return@forEach
            val style = monoBody.copy(fontSize = 10.sp, color = StorageMap.onColor(fill).copy(alpha = a))
            // Yazı yalnızca sığıyorsa: önce ad, yer varsa altına boyut
            val l1 = measurer.measure(item.name, style, maxLines = 1, softWrap = false, constraints = Constraints(maxWidth = avail))
            if (l1.hasVisualOverflow || l1.size.height + 2 * pad > r.height) return@forEach
            drawText(l1, topLeft = Offset(r.left + pad, r.top + pad))
            val l2 = measurer.measure(StorageMap.sizeText(item.bytes), style, maxLines = 1, softWrap = false, constraints = Constraints(maxWidth = avail))
            if (!l2.hasVisualOverflow && l1.size.height + l2.size.height + 2 * pad <= r.height) drawText(l2, topLeft = Offset(r.left + pad, r.top + pad + l1.size.height))
        }
        placed.firstOrNull { it.first == sel }?.let { (_, r) -> drawRect(text, r.topLeft, Size(r.width, r.height), style = Stroke(3.dp.toPx())) }
    }
}
