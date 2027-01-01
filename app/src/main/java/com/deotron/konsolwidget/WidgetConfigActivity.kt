package com.deotron.konsolwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.input.key.Key
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** Widget eklenirken (ve sonradan "yeniden yapılandır" ile) tema, yazı tipi ve saydamlığı seçtirir. Geri = iptal, widget eklenmez. */
class WidgetConfigActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppPrefs.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.className
        val spec = Widgets.ALL.firstOrNull { it.provider.name == provider }
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID || (spec == null && provider != CleanWidget::class.java.name)) { finish(); return }
        AppPrefs.load(this)
        Themes.load(this)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            KonsolTheme {
                ConfigScreen(spec, id, onSave = { style, blocks ->
                    WidgetStyles.set(this, id, style)
                    if (spec?.blocks == true) WidgetBlocks.set(this, id, blocks)
                    if (spec != null) Widgets.renderAll(this) else CleanWidget.render(this)
                    setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                    finish()
                }, onCancel = { finish() })
            }
        }
    }
}

/** spec == null: temizleyici widget'ı. */
@Composable
private fun ConfigScreen(spec: Widgets.Spec?, id: Int, onSave: (WidgetStyle, List<String>) -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    var style by remember { mutableStateOf(WidgetStyles.get(ctx, id, spec?.tap ?: WidgetTap.REFRESH)) }
    var blocks by remember { mutableStateOf(WidgetBlocks.get(ctx, id)) }
    val snap = remember { Snapshot.read(ctx) }
    val cell = 80 // dp
    val w = cell * 4
    val h = cell * (spec?.size?.last()?.digitToInt() ?: 1)
    val dim = monoBody.copy(color = K.Dim, fontSize = 12.sp)
    val default = "" to L("default", "varsayılan")
    val saveKey = L("s", "k")[0]
    val keys = listOfNotNull(hotkeyOf(saveKey), Key.Enter, Key.NumPadEnter).associateWith { { onSave(style, blocks) } } + (Key.Escape to onCancel)
    Column(
        Modifier.fillMaxSize().background(K.Bg).hotkeys(keys).safeBars().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            RemotePreview(w.dp, h.dp, style to blocks) { wDp, hDp ->
                if (spec != null) Widgets.views(ctx, spec, snap, wDp, hDp, style, blocks.takeIf { spec.blocks }) else CleanWidget.views(ctx, wDp, hDp, style = style)
            }
        }
        if (spec?.blocks == true) BlocksEditor(blocks) { blocks = it }
        Label(L("Theme", "Tema"))
        Choices(listOf(default) + Themes.list(ctx).map { it.id to it.name }, style.themeId ?: "") { style = style.copy(themeId = it.ifEmpty { null }) }
        Label(L("Font", "Yazı tipi"))
        Choices(listOf(default, Fonts.VT323 to "VT323", Fonts.JETBRAINS to "JetBrains Mono", Fonts.SYSTEM to "System"), style.fontId ?: "") { style = style.copy(fontId = it.ifEmpty { null }) }
        // Temizleyici widget'ının kendi düğmeleri var: dokunma eylemi yalnızca öbürlerinde
        if (spec != null) {
            Label(L("On tap", "Dokununca"))
            val taps = listOf(WidgetTap.REFRESH to L("refresh", "yenile"), WidgetTap.APP to L("open app", "uygulamayı aç")) +
                WidgetTap.TABS.map { "tab:" + it.name.lowercase() to L("open ", "aç: ") + it.label } +
                listOf(WidgetTap.TORCH to L("flashlight", "fener"), WidgetTap.CLEAN_RAM to L("clean RAM", "RAM temizle"))
            Choices(taps, style.tap) { style = style.copy(tap = it) }
        }
        Label(L("Background opacity", "Arka plan saydamlığı") + " ${style.opacity}%")
        Slider(
            value = style.opacity.toFloat(), onValueChange = { style = style.copy(opacity = it.roundToInt()) }, valueRange = 20f..100f,
            colors = SliderDefaults.colors(thumbColor = K.Accent, activeTrackColor = K.Accent, inactiveTrackColor = K.Line),
        )
        Text(L("Default theme keeps the classic colors.", "Varsayılan tema klasik renkleri korur."), style = dim)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Bracket(L("save", "kaydet"), K.Accent, hotkey = saveKey) { onSave(style, blocks) }
            Bracket(L("cancel", "iptal"), K.Dim, onClick = onCancel)
        }
    }
}

/** Kendin kur: seçili bloklar sıralı listede (sürükle ya da ▲▼), kalanlar altta eklenir. 1-6 blok. */
@Composable
private fun BlocksEditor(blocks: List<String>, onChange: (List<String>) -> Unit) {
    val btn = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold)
    val titles = Blocks.ALL.associate { it.id to it.title() }
    Label(L("Blocks", "Bloklar") + " ${blocks.size}/${Blocks.MAX}")
    Text(L("Long-press a row to drag. 1 to ${Blocks.MAX} blocks.", "Satıra uzun basıp sürükle. 1 ile ${Blocks.MAX} blok."), style = monoBody.copy(color = K.Dim, fontSize = 12.sp))
    ReorderList(blocks, { it }, onChange) { id, i, move ->
        Text(titles[id] ?: id, style = monoBody, modifier = Modifier.weight(1f))
        Text("✕", style = btn.copy(color = if (blocks.size > 1) K.Accent else K.Dim),
            modifier = Modifier.semantics { contentDescription = L("remove", "çıkar") }.clickable(enabled = blocks.size > 1, role = Role.Button) { onChange(blocks - id) }.padding(6.dp))
        // Ekran okuyucu ve sürükleyemeyenler için kalır
        Text("▲", style = btn.copy(fontSize = 11.sp), modifier = Modifier.semantics { contentDescription = L("move up", "yukarı taşı") }.clickable(role = Role.Button) { move(i - 1) }.padding(6.dp))
        Text("▼", style = btn.copy(fontSize = 11.sp), modifier = Modifier.semantics { contentDescription = L("move down", "aşağı taşı") }.clickable(role = Role.Button) { move(i + 1) }.padding(6.dp))
    }
    val rest = Blocks.ALL.filter { it.id !in blocks }
    if (blocks.size < Blocks.MAX && rest.isNotEmpty()) Choices(rest.map { it.id to "+ " + it.title() }, "") { onChange(blocks + it) }
}
