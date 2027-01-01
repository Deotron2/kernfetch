package com.deotron.konsolwidget

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deotron.konsolwidget.Apps.label
import com.deotron.konsolwidget.Apps.note
import com.deotron.konsolwidget.Row as DataRow
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Uygulamalar sekmesi: ana ekranda simgesi olan uygulamaların kaynağı ve izinleri. Hiçbir şeyi değiştirmez. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppsPage() {
    val ctx = LocalContext.current
    var access by remember { mutableStateOf(hasUsageAccess(ctx)) }
    LifecycleResumeEffect(Unit) { // Ayarlar'dan dönünce yeniden tara
        access = hasUsageAccess(ctx)
        onPauseOrDispose {}
    }
    var list by remember { mutableStateOf<List<Apps.App>?>(null) }
    var done by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }
    // Sekme kapanınca efekt iptal olur; tarama döngüsü durur
    LaunchedEffect(access) { list = withContext(Dispatchers.IO) { runCatching { Apps.scan(ctx) { n, t -> done = n; count = t } }.getOrDefault(emptyList()) } }
    var filter by rememberSaveable { mutableStateOf(Apps.Filter.USER) }
    var sort by rememberSaveable { mutableStateOf(Apps.Sort.NAME) }
    val all = list ?: run {
        LoadingBar(L("scanning", "taranıyor") + if (count > 0) " $done/$count" else "", Modifier.padding(16.dp))
        return
    }
    val shown = remember(all, filter, sort) { Apps.sort(Apps.filter(all, filter), sort) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(sidePad(), 16.dp, sidePad(), BOTTOM_PAD), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            TitledFrame(K.Line, K.Surface, title = { Text(L("app inventory", "uygulama envanteri"), style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold), modifier = Modifier.semantics { heading() }) }) {
                Text(Apps.summary(all), style = monoBody)
                Text(L("Only apps with a launcher icon are visible; others cannot be listed without a broad permission. Read-only.", "Yalnızca ana ekranda simgesi olan uygulamalar görünür; diğerleri geniş bir izin olmadan listelenemez. Yalnızca okur."), style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
                if (all.none { it.size != null }) Text(L("sizes: n/a (needs usage access, see storage map)", "boyutlar: yok (kullanım erişimi gerekir, depolama haritasına bak)"), style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
                if (all.none { it.size != null }) Pill(L("grant access", "erişim ver"), K.Accent) { openUsageAccess(ctx) }
            }
        }
        item {
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Apps.Filter.entries.forEach { f -> Opt(filterLabel(f), filter == f) { filter = f } }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Apps.Sort.entries.forEach { s -> Opt(sortLabel(s), sort == s) { sort = s } }
                }
            }
        }
        if (shown.isEmpty()) item { Text(L("nothing here", "burada bir şey yok"), style = monoBody.copy(color = K.Dim)) }
        items(shown, key = { it.pkg }) { AppRow(it) }
    }
}

/** 48 dp dokunma alanı olan seçenek. */
@Composable
private fun Opt(text: String, on: Boolean, pick: () -> Unit) =
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Bracket(text, K.Accent, on, onClick = pick) }

private fun filterLabel(f: Apps.Filter) = when (f) {
    Apps.Filter.ALL -> L("all", "hepsi"); Apps.Filter.USER -> L("user", "kullanıcı")
    Apps.Filter.SIDELOAD -> L("outside store", "mağaza dışı"); Apps.Filter.HIGH -> L("high risk", "yüksek risk")
}

private fun sortLabel(s: Apps.Sort) = when (s) {
    Apps.Sort.NAME -> L("name", "ad"); Apps.Sort.SIZE -> L("size", "boyut"); Apps.Sort.RISK -> L("risk", "risk"); Apps.Sort.UPDATED -> L("updated", "güncelleme")
}

@Composable
private fun AppRow(a: Apps.App) {
    val ctx = LocalContext.current
    var open by remember(a.pkg) { mutableStateOf(false) }
    val sev = a.severity
    val risk = Apps.riskWord(sev)
    // Satırlar birbirinden ayrışsın: çerçeveli kart + risk renginde sol şerit (renk tek başına değil, yanında işaret ve yazı da var)
    val bar = sev.color()
    Column(
        Modifier.fillMaxWidth().smoothSize().background(K.Surface).border(1.dp, K.Line)
            .drawBehind { drawRect(bar, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
            .padding(start = 11.dp, end = 8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { open = !open }
                .semantics(mergeDescendants = true) {
                    contentDescription = "${a.name}, ${a.source.label()}, ${L("risk", "risk")} $risk"
                    stateDescription = if (open) L("expanded", "açık") else L("collapsed", "kapalı")
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(sev.mark(), style = monoBody.copy(color = sev.color(), fontWeight = FontWeight.Bold), modifier = Modifier.padding(end = 8.dp))
            Column(Modifier.weight(1f)) {
                // Sistem uygulamaları daha soluk
                Text(a.name, style = monoBody.copy(color = if (a.system) K.Dim else K.Text), maxLines = 1)
                Text("${a.source.label()} · $risk", style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
            }
            Text(a.size?.let { StorageMap.sizeText(it) } ?: "n/a", style = monoBody.copy(color = K.Dim), modifier = Modifier.padding(start = 8.dp))
        }
        if (open) Column(Modifier.padding(start = 20.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            KvRow(DataRow(L("package", "paket"), a.pkg))
            KvRow(DataRow(L("version", "sürüm"), "${a.version} (${a.code})"))
            KvRow(DataRow(L("target SDK", "hedef SDK"), "${a.target}"))
            KvRow(DataRow(L("installed", "kuruldu"), Apps.date(a.installed)))
            KvRow(DataRow(L("updated", "güncellendi"), Apps.date(a.updated)))
            a.source.note().takeIf { it.isNotEmpty() }?.let { Text(it, style = monoBody.copy(color = K.Dim)) }
            if (a.flags.isNotEmpty()) Text(L("granted: ", "verilmiş: ") + a.flags.joinToString(", ") { it.label }, style = monoBody.copy(color = sev.color()))
            if (a.asked.isNotEmpty()) Text(L("requested, not granted: ", "istenmiş, verilmemiş: ") + a.asked.joinToString(", ") { it.label }, style = monoBody.copy(color = K.Dim))
            Apps.notes(a).forEach { (s, t) -> Text("${s.mark()} $t", style = monoBody.copy(color = s.color())) }
            Bracket(L("app settings", "uygulama ayarları"), K.Accent) {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }
}
