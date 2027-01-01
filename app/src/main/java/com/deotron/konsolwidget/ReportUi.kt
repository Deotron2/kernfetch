package com.deotron.konsolwidget

import androidx.compose.ui.semantics.Role
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.text.DateFormat
import java.util.Date

private fun stamp(id: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(id))

private fun toast(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()

/** PDF üretip paylaşır; kayıtlı olması gerekmez. Başarısızlıkta toast. */
private fun pdfShare(ctx: Context, rec: ReportStore.Rec) {
    try { sharePdf(ctx, writePdf(ctx, rec)) } catch (e: Exception) { toast(ctx, L("could not make the pdf", "pdf oluşturulamadı")) }
}

/** Yazı düğmeleri: [ save ] biçimi. */
@Composable
private fun Buttons(vararg b: Pair<String, () -> Unit>) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { b.forEach { (t, f) -> Pill(t, K.Text, onClick = f) } }

/** `report` kartı: etiket yazılır; kaydet, metin ya da PDF olarak paylaş. */
@Composable
fun ReportDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var label by rememberSaveable { mutableStateOf("") }
    val haptics = rememberHaptics()
    val save = { ReportStore.save(ctx, label, phoneReport(ctx)); haptics.confirm(); toast(ctx, L("saved", "kaydedildi")); onDismiss() }
    val share = { shareText(ctx, phoneReport(ctx)); onDismiss() }
    val saveKey = L("s", "k")[0]
    val shareKey = 't'
    // Ctrl+harf: etiket kutusuna yazmayı bozmasın
    val keys = listOfNotNull(hotkeyOf(saveKey)?.let { it to save }, hotkeyOf(shareKey)?.let { it to share }).toMap()
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().hotkeys(keys, ctrl = true).border(1.dp, K.Line, K.Shape).background(K.Surface, K.Shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("$ report", style = monoBody.copy(color = K.Ok, fontWeight = FontWeight.Bold))
            Column(Modifier.fillMaxWidth().border(1.dp, K.Line, K.Shape).padding(8.dp)) {
                if (label.isEmpty()) Text(L("label (optional)", "etiket (isteğe bağlı)"), style = monoBody.copy(color = K.Dim))
                BasicTextField(label, { label = it.take(40) }, singleLine = true, textStyle = monoBody, cursorBrush = SolidColor(K.Text), modifier = Modifier.fillMaxWidth())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(L("save", "kaydet"), K.Text, saveKey, save)
                Pill(L("share text", "metin paylaş"), K.Text, shareKey, share)
            }
            Buttons(
                L("share pdf", "pdf paylaş") to {
                    pdfShare(ctx, ReportStore.Rec(System.currentTimeMillis(), ReportStore.cleanLabel(label), Brag.marketName(ctx), "", phoneReport(ctx))); onDismiss()
                },
                L("cancel", "vazgeç") to onDismiss,
            )
        }
    }
}

/** Tam ekran geçmiş: liste, satıra dokununca ayrıntı. */
@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    var tick by remember { mutableStateOf(0) } // silince liste yeniden okunsun
    val recs = remember(tick) { ReportStore.list(ctx) }
    val open = openId?.let { id -> recs.firstOrNull { it.id == id } }
    var confirm by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    val back = { if (open != null) openId = null else onBack() }
    androidx.activity.compose.BackHandler { back() }
    Column(Modifier.fillMaxSize().background(K.Bg).safeBars()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L("Back", "Geri"), tint = K.Dim) }
            Text("history", style = monoBody.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold))
        }
        if (open == null) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = sidePad(), vertical = 8.dp)) {
                if (recs.isEmpty()) Text(L("no saved reports yet", "henüz kayıtlı rapor yok"), style = monoBody.copy(color = K.Dim))
                recs.forEach { r ->
                    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { openId = r.id }.padding(vertical = 10.dp)) {
                        Text(r.label.ifEmpty { r.model }, style = monoBody.copy(fontWeight = FontWeight.Bold))
                        Text(stamp(r.id), style = monoBody.copy(color = K.Dim))
                        if (r.summary.isNotEmpty()) Text(r.summary, style = monoBody.copy(color = K.Dim))
                    }
                }
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = sidePad(), vertical = 8.dp)) {
                Text(wrapLines(open.text, 40).joinToString("\n"), style = monoBody) // dar ekran: yatay taşma yok
            }
            Row(Modifier.padding(16.dp)) {
                Buttons(
                    L("share text", "metin paylaş") to { shareText(ctx, open.text) },
                    L("share pdf", "pdf paylaş") to { pdfShare(ctx, open) },
                    L("delete", "sil") to { confirm = true },
                )
            }
        }
    }
    if (confirm && open != null) Dialog(onDismissRequest = { confirm = false }) {
        Column(Modifier.fillMaxWidth().border(1.dp, K.Line, K.Shape).background(K.Surface, K.Shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(L("delete this report?", "bu rapor silinsin mi?"), style = monoBody)
            Buttons(
                L("delete", "sil") to { ReportStore.delete(ctx, open.id); haptics.confirm(); confirm = false; openId = null; tick++ },
                L("cancel", "vazgeç") to { confirm = false },
            )
        }
    }
}
