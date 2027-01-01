package com.deotron.konsolwidget

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** Sekme açıklamaları (en, tr); palet satırı ve filtre buradan okur. */
private val DESC = mapOf(
    Tab.DASHBOARD to ("overview of everything" to "her şeye genel bakış"),
    Tab.DEVICE to ("model, features, cameras" to "model, özellikler, kameralar"),
    Tab.SYSTEM to ("os, gpu, security" to "sistem, gpu, güvenlik"),
    Tab.CPU to ("cores and clocks" to "çekirdekler ve hızlar"),
    Tab.BATTERY to ("health and power" to "sağlık ve güç"),
    Tab.DISPLAY to ("screen details" to "ekran ayrıntıları"),
    Tab.THERMAL to ("thermal zones" to "ısı bölgeleri"),
    Tab.SENSORS to ("live sensor values" to "canlı sensör değerleri"),
    Tab.NETWORK to ("wifi and mobile" to "wifi ve mobil"),
    Tab.STORAGE to ("memory and disk" to "bellek ve depolama"),
    Tab.TESTS to ("hardware checks" to "donanım testleri"),
    Tab.SECURITY to ("security audit, read-only" to "güvenlik denetimi, yalnızca okur"),
    Tab.APPS to ("app sources and permissions, read-only" to "uygulama kaynağı ve izinleri, yalnızca okur"),
)

private fun Tab.desc() = DESC.getValue(this).let { L(it.first, it.second) }

/** Sorgu küçük harfe çevrilip sekme adı ya da açıklamada aranır; boş sorgu hepsini verir. */
fun filterTabs(tabs: List<Tab>, query: String): List<Tab> {
    val q = query.trim().lowercase()
    return tabs.filter { it.en.contains(q) || it.tr.lowercase().contains(q) || it.desc().lowercase().contains(q) }
}

/** Son girilenler: tekrar girilen başa gelir, en çok 3. */
fun addRecent(list: List<String>, name: String) = (listOf(name) + list.filter { it != name }).take(3)

@Composable
fun CdPalette(tabs: List<Tab>, onBack: () -> Unit, onPick: (Tab) -> Unit) {
    val ctx = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val mono = monoBody
    Column(Modifier.fillMaxSize().background(K.Bg).safeBars().imePadding()) { // imePadding: liste klavyenin altında kalmasın
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L("Back", "Geri"), tint = K.Dim) }
            Text("$ cd ", style = mono.copy(color = K.Ok, fontWeight = FontWeight.Bold))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = mono,
                cursorBrush = SolidColor(K.Text),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                modifier = Modifier.weight(1f).semantics { contentDescription = L("Page name", "Sayfa adı") }.focusRequester(focus),
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            @Composable fun row(t: Tab) = Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { AppPrefs.addRecent(ctx, t.name); onPick(t) }.padding(vertical = 10.dp)) {
                Text(t.label, style = mono.copy(fontWeight = FontWeight.Bold))
                Text(t.desc(), style = mono.copy(color = K.Dim), modifier = Modifier.weight(1f).padding(start = 12.dp), maxLines = 1)
            }
            if (query.isBlank()) {
                val recent = AppPrefs.recent(ctx).mapNotNull { n -> tabs.firstOrNull { it.name == n } }
                if (recent.isNotEmpty()) {
                    GroupHeading(L("recent", "son girilenler"))
                    recent.forEach { row(it) }
                }
                tabs.forEach { row(it) } // sekme çubuğuyla aynı sıra
            } else {
                GroupHeading(L("matches", "eşleşenler"))
                val hits = filterTabs(tabs, query)
                if (hits.isEmpty()) Text(L("no match", "eşleşme yok"), style = mono.copy(color = K.Dim), modifier = Modifier.padding(vertical = 10.dp))
                hits.forEach { row(it) }
            }
        }
    }
}
