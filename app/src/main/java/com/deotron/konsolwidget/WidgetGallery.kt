package com.deotron.konsolwidget

import androidx.compose.ui.semantics.Role
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.MotionEvent
import android.widget.RemoteViews
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Widget galerisi: her widget gerçek verilerle, ekranda göründüğü boyutta çizilir (yan çevrilince esnemesin diye).
 * Geniş ekranda iki sütun. Konsol widget'ının satır/bölüm ayarları kendi kartında.
 */
@Composable
fun WidgetsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var prefs by remember { mutableStateOf(WidgetPrefs.load(ctx)) }
    var stamp by remember { mutableLongStateOf(0L) } // yeni ölçümde önizlemeler yeniden çizilir
    var busy by remember { mutableStateOf(false) }
    val snap = remember(stamp) { Snapshot.read(ctx) }
    fun refresh() {
        if (busy) return
        busy = true
        scope.launch {
            withContext(Dispatchers.IO) { Updater.refresh(ctx.applicationContext) }
            stamp = System.currentTimeMillis()
            busy = false
        }
    }
    LaunchedEffect(Unit) { if (Updater.lastState(ctx) == null) refresh() } // hiç ölçüm yoksa Konsol önizlemesi boş kalmasın

    Column(Modifier.fillMaxSize().background(K.Bg).safeBars()) {
        Row(Modifier.padding(start = 4.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L("Back", "Geri"), tint = K.Dim) }
            Text("widget", style = monoBody.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
            Pill(if (busy) L("measuring…", "ölçülüyor…") else L("↻ refresh", "↻ yenile"), K.Ok) { refresh() }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Her satırda iki widget: önizlemeler 90 dp'lik hücrelerle gerçek boyutta çizilir, kartın genişliğine küçültülür
            val cols = 2
            val colW = (maxWidth - 32.dp - 12.dp * (cols - 1)) / cols
            val cell = 90.dp
            val scale = ((colW - 24.dp) / (cell * 4)).coerceAtMost(1f)
            val kernCell = min(maxWidth - 72.dp, 360.dp) / 4
            val entries: List<Any> = Widgets.ALL + CleanWidget::class.java
            LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Text(stringResource(R.string.refresh_info), style = monoBody.copy(color = K.Dim, fontSize = 12.sp)) }
                // Konsol (liste widget'ı) ayar satırları yüzünden tam genişlikte
                item { KonsolCard(kernCell, stamp, prefs) { prefs = it; it.save(ctx); KonsolWidget.render(ctx) } }
                items(entries.chunked(cols)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { spec ->
                            Box(Modifier.width(colW)) {
                                if (spec is Widgets.Spec) SpecCard(spec, cell, stamp, snap, scale)
                                else CleanCard(cell, stamp, scale)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpecCard(spec: Widgets.Spec, cell: Dp, stamp: Long, snap: Snapshot, scale: Float) {
    val ctx = LocalContext.current
    val (w, h) = spec.size.first().digitToInt() to spec.size.last().digitToInt()
    // "monitor: işlemci, bellek…" gibi açıklamalarda baştaki ad başlıkta zaten yazıyor; sade olanlar başlığı tekrar eder
    val desc = stringResource(spec.desc).let { if (": " in it) it.substringAfter(": ") else null }
    WidgetCard(spec.title(), desc, spec.size, onAdd = { pinWidget(ctx, spec.provider) }, provider = spec.provider) {
        RemotePreview(cell * w, cell * h, stamp, scale) { wDp, hDp -> Widgets.views(ctx, spec, snap, wDp, hDp) }
    }
}

@Composable
private fun CleanCard(cell: Dp, stamp: Long, scale: Float) {
    val ctx = LocalContext.current
    WidgetCard(L("Cleaner", "Temizleyici"), stringResource(R.string.desc_clean).substringAfter(": "), "4 x 1", onAdd = { pinWidget(ctx, CleanWidget::class.java) }, provider = CleanWidget::class.java) {
        RemotePreview(cell * 4, cell, stamp, scale) { wDp, hDp -> CleanWidget.views(ctx, wDp, hDp) }
    }
}

@Composable
private fun KonsolCard(cell: Dp, stamp: Long, prefs: WidgetPrefs, change: (WidgetPrefs) -> Unit) {
    val ctx = LocalContext.current
    var usageAccess by remember { mutableStateOf(hasUsageAccess(ctx)) }
    LifecycleResumeEffect(Unit) {
        usageAccess = hasUsageAccess(ctx)
        onPauseOrDispose {}
    }
    WidgetCard(
        "Kern", stringResource(R.string.widget_description), "4 x 4",
        onAdd = { pinWidget(ctx, KonsolWidget::class.java) },
        settings = {
            Label(stringResource(R.string.section_rows))
            WidgetPrefs.ROWS.forEach { (code, label) ->
                SwitchRow(stringResource(label), code !in prefs.hiddenRows) { on ->
                    change(prefs.copy(hiddenRows = if (on) prefs.hiddenRows - code else prefs.hiddenRows + code))
                }
            }
            Label(stringResource(R.string.section_sections))
            SwitchRow(stringResource(R.string.show_clock), prefs.clock) { change(prefs.copy(clock = it)) }
            SwitchRow(stringResource(R.string.show_history), prefs.history) { change(prefs.copy(history = it)) }
            if (!usageAccess) {
                Label(stringResource(R.string.usage_title))
                Text(stringResource(R.string.usage_text), style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
                Pill(stringResource(R.string.usage_button), K.Accent) { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            }
        },
    ) {
        // Liste widget'ı uygulama içinde yalnızca Android 12L+ çizilebiliyor (RemoteViewsCompat eski sürümde servis kullanıyor)
        if (Build.VERSION.SDK_INT > 31) {
            RemotePreview(cell * 4, cell * 4, stamp to prefs, 0.6f) { wDp, hDp -> KonsolWidget.views(ctx, 0, wDp, hDp) }
        } else {
            Text(L("Preview needs Android 12L+", "Önizleme Android 12L+ ister"), style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
        }
    }
}

/** Kart: başlık, açıklama, boyut; ana ekranı andıran zeminde önizleme; ekle düğmesi ve (varsa) açılır ayarlar. */
@Composable
private fun WidgetCard(
    title: String, desc: String?, size: String, onAdd: () -> Unit,
    provider: Class<*>? = null, // ekli kopyaların stilini düzenlemek için
    settings: (@Composable ColumnScope.() -> Unit)? = null,
    preview: @Composable () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().smoothSize().background(K.Surface, K.Shape).border(1.dp, K.Line, K.Shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = monoBody.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                desc?.let { Text(it, style = monoBody.copy(color = K.Dim, fontSize = 12.sp)) }
            }
            Text(
                size.replace(" ", ""),
                style = monoBody.copy(color = K.Dim, fontSize = 11.sp),
                modifier = Modifier.border(1.dp, K.Line, K.Shape).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        // Ana ekranı andıran zemin: widget'ın yarı saydam arka planı da görünsün
        Box(
            Modifier.fillMaxWidth().clip(K.Shape)
                .background(Brush.linearGradient(listOf(K.Accent.copy(alpha = 0.22f), K.Bg, K.Ok.copy(alpha = 0.14f))))
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) { preview() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (settings != null) {
                    Text(
                        (if (open) "▾ " else "▸ ") + L("settings", "ayarlar"),
                        style = monoBody.copy(color = K.Dim, fontSize = 13.sp),
                        modifier = Modifier.clip(K.Shape).clickable(role = Role.Button) { open = !open }.padding(vertical = 6.dp, horizontal = 4.dp),
                    )
                }
            }
            Pill("+ " + L("add", "ekle"), K.Accent, onClick = onAdd)
        }
        if (open && settings != null) Column { settings() }
        // Başlatıcı yeniden yapılandırmayı sunmasa da (Waydroid gibi) ekli kopyanın stili buradan düzenlenir
        val ctx = LocalContext.current
        val ids = provider?.let { AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, it)).toList() }.orEmpty()
        ids.forEachIndexed { i, id ->
            Text(
                "✎ " + L("edit style", "stili düzenle") + if (ids.size > 1) " #${i + 1}" else "",
                style = monoBody.copy(color = K.Accent, fontSize = 13.sp),
                modifier = Modifier.clip(K.Shape).clickable(role = Role.Button) {
                    ctx.startActivity(Intent(ctx, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                }.padding(vertical = 6.dp, horizontal = 4.dp),
            )
        }
    }
}

/**
 * RemoteViews'ı tam verilen boyutta çizer; key değişince yeniden kurar. Kap AppWidgetHostView olmalı:
 * Android liste (koleksiyon) widget'larını başka bir kabın içine çizmiyor.
 */
@Composable
fun RemotePreview(width: Dp, height: Dp, key: Any, scale: Float = 1f, build: (Int, Int) -> RemoteViews) {
    val ctx = LocalContext.current
    key(key, width, height) {
        Box(Modifier.size(width * scale, height * scale)) { AndroidView(
            // Önizleme dokunma almaz: sayfa üstünden kaydırılabilsin, widget'ın tıklamaları (uygulamayı yeniden açma) çalışmasın
            factory = { object : AppWidgetHostView(it) { override fun dispatchTouchEvent(ev: MotionEvent) = false } },
            update = { frame ->
                frame.removeAllViews()
                runCatching { build(width.value.toInt(), height.value.toInt()).apply(ctx, frame) }.onSuccess { frame.addView(it) }
            },
            // Gerçek boyutta çizilir, küçük gösterilir (requiredSize kutuda ortalanır, ölçek de merkezden)
            modifier = Modifier.requiredSize(width, height).graphicsLayer(scaleX = scale, scaleY = scale),
        ) }
    }
}

@Composable
fun Label(text: String) {
    Text(text, style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp), modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = monoBody.copy(fontSize = 13.sp), modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = K.Accent, checkedThumbColor = K.Bg),
        )
    }
}

/** Widget'ı tek dokunuşla ana ekrana ekletir; başlatıcı desteklemiyorsa elle nasıl ekleneceğini söyler. */
private fun pinWidget(ctx: Context, provider: Class<*>) {
    val manager = ctx.getSystemService(AppWidgetManager::class.java)
    // Başlatıcı ekleyince bu yayını gönderir: kullanıcıya eklendiğini söyleriz
    val done = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, WidgetPinnedReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
    val ok = manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(ComponentName(ctx, provider), null, done)
    if (!ok) Toast.makeText(ctx, R.string.add_widget_hint, Toast.LENGTH_LONG).show()
}

class WidgetPinnedReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Toast.makeText(ctx, L("Widget added to your home screen", "Widget ana ekrana eklendi"), Toast.LENGTH_LONG).show()
    }
}
