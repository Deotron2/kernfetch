package com.deotron.konsolwidget

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Güvenlik sekmesi: özet kutusu, sonra CRIT→OK bulgular; tamamlar daraltılmış. Hiçbir şeyi değiştirmez. */
@Composable
fun AuditPage(open: (Int) -> Unit = {}) {
    val ctx = LocalContext.current
    var found by remember { mutableStateOf<List<Finding>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    // Ayarlardan dönünce yeniden oku
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    LaunchedEffect(tick) {
        found = withContext(Dispatchers.IO) {
            runCatching { audit(AuditInput.read(ctx), LocalDate.now()).also { TrustCache.save(ctx, it) } }.getOrDefault(emptyList())
        }
    }
    val list = found ?: run {
        LoadingBar(modifier = Modifier.padding(16.dp))
        return
    }
    var okOpen by rememberSaveable { mutableStateOf(false) }
    val (oks, rest) = list.partition { it.severity == Severity.OK }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(sidePad(), 16.dp, sidePad(), BOTTOM_PAD), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            val worst = if (list.any { it.severity == Severity.CRIT }) Severity.CRIT else if (list.any { it.severity == Severity.WARN }) Severity.WARN else Severity.OK
            TitledFrame(worst.color(), K.Surface, title = { Text(L("security audit", "güvenlik denetimi"), style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold)) }) {
                Text(auditVerdict(list), style = monoBody.copy(color = worst.color(), fontWeight = FontWeight.Bold))
                Text(auditSummary(list), style = monoBody)
                // İşaret ve kelime renkle birlikte: renk tek başına anlam taşımaz
                val trust = trustVerdict(list)
                val tc = when (trust) { Trust.CONSISTENT -> K.Ok; Trust.UNVERIFIED -> K.Dim; Trust.CONTRADICTION -> K.Crit }
                Text("${trust.mark()} ${trust.word()}", style = monoBody.copy(color = tc, fontWeight = FontWeight.Bold))
                Text(trustWhy(list, trust), style = monoBody.copy(color = K.Dim))
                Text(L("Read-only: nothing on the phone is changed.", "Yalnızca okur: telefonda hiçbir şey değişmez."), style = monoBody.copy(color = K.Dim))
            }
        }
        items(rest, key = { it.id }) { FindingRow(it, open) }
        if (oks.isNotEmpty()) {
            item {
                Text(
                    (if (okOpen) "▾ " else "▸ ") + "✓ ${oks.size} ok",
                    style = monoBody.copy(color = K.Ok),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { okOpen = !okOpen }
                        .semantics { stateDescription = if (okOpen) L("expanded", "açık") else L("collapsed", "kapalı") }.padding(vertical = 12.dp),
                )
            }
            if (okOpen) items(oks, key = { it.id }) { FindingRow(it, open) }
        }
        item { Text(L("worth knowing", "bilmeye değer"), style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 8.dp)) }
        items(knowOrder(list), key = { "know-" + it.first.id }) { (c, mine) ->
            TitledFrame(if (mine) K.Warn else K.Dim, K.Surface, title = { Text(c.title, style = monoBody.copy(color = K.Text, fontWeight = FontWeight.Bold)) }) {
                if (mine) Text("! " + L("on your phone", "senin telefonunda"), style = monoBody.copy(color = K.Warn))
                Text(c.body, style = monoBody.copy(color = K.Dim))
            }
        }
    }
}

@Composable
private fun FindingRow(f: Finding, open: (Int) -> Unit) {
    val ctx = LocalContext.current
    var shown by remember(f.id) { mutableStateOf(false) }
    val c = f.severity.color()
    Column(Modifier.fillMaxWidth().smoothSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { shown = !shown }
                .semantics(mergeDescendants = true) {
                    contentDescription = "${f.severity.word()}: ${f.title}"
                    stateDescription = if (shown) L("expanded", "açık") else L("collapsed", "kapalı")
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(f.severity.mark(), style = monoBody.copy(color = c, fontWeight = FontWeight.Bold), modifier = Modifier.padding(end = 8.dp))
            Text(f.title, style = monoBody.copy(color = if (f.severity == Severity.OK) K.Dim else K.Text))
        }
        if (shown) Column(Modifier.padding(start = 20.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (f.why.isNotEmpty()) Text(f.why, style = monoBody.copy(color = K.Dim))
            if (f.fix.isNotEmpty()) Text(f.fix, style = monoBody)
            if (f.raw != null) Text(f.raw, style = monoBody.copy(color = K.Dim))
            if (f.tab != null) Bracket(L("open ${f.tab.label}", "${f.tab.label} sekmesini aç"), K.Accent) { open(f.tab.ordinal) }
            if (f.settings != null) Bracket(L("open settings", "ayarları aç"), K.Accent) { openSettings(ctx, f.settings) }
        }
    }
}
