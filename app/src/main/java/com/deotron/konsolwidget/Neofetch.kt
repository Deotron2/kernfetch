package com.deotron.konsolwidget

import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 16 renk: üst sıra normal, alt sıra parlak. Eski ekranların test deseni gibi. */
val PALETTE = listOf(
    listOf(0xFF232627, 0xFFED1515, 0xFF11D116, 0xFFF67400, 0xFF1D99F3, 0xFF9B59B6, 0xFF1ABC9C, 0xFFFCFCFC),
    listOf(0xFF7F8C8D, 0xFFC0392B, 0xFF1CDC9A, 0xFFFDBC4B, 0xFF3DAEE9, 0xFF8E44AD, 0xFF16A085, 0xFFFFFFFF),
).map { row -> row.map { Color(it) } }

@Composable
fun PaletteStrip(cell: Int = 22) {
    Column {
        PALETTE.forEach { row ->
            Row { row.forEach { c -> Box(Modifier.size(cell.dp, (cell * 0.6f).dp).background(c)) } }
        }
    }
}

/** kernfetch kartı: yeşil ASCII logo, cihaz bilgileri ve renk paleti. */
@Composable
fun Neofetch() {
    val ctx = LocalContext.current
    val mem = Info.memory(ctx)
    val battery = Info.battery(ctx)
    val up = SystemClock.elapsedRealtime() / 1000
    val name = remember { Brag.marketName(ctx) }
    val logo = remember { brandLogo() }
    val user = name.lowercase().replace(' ', '-')
    val info = listOfNotNull(
        "OS" to "Android ${Build.VERSION.RELEASE} ${Info.androidName()}",
        L("Host", "Cihaz") to name,
        "Kernel" to (System.getProperty("os.version")?.substringBefore('-') ?: "-"),
        "Uptime" to upShort(up),
        ("CPU" to Brag.chip().name).takeIf { Brag.chip().known },
        L("Memory", "Bellek") to "%.1f / %.1f GiB".format((mem.total - mem.available) / 1073741824.0, mem.total / 1073741824.0),
        L("Battery", "Pil") to (battery?.let { "${pctText(it.percent)} ${it.status}" } ?: "-"),
    )
    val small = monoBody.copy(fontSize = 11.sp, lineHeight = 14.sp)
    Column(
        Modifier.fillMaxWidth().border(1.dp, K.Line).background(K.Surface).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = K.Ok)) { append("kern@$user") }
                withStyle(SpanStyle(color = K.Dim)) { append(":~$ ") }
                append("kernfetch")
            },
            style = small,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(logo.lines.joinToString("\n"), style = small.copy(color = Color(logo.color), fontWeight = FontWeight.Bold))
            Column {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = K.Accent, fontWeight = FontWeight.Bold)) { append(user) }
                        append("\n")
                        withStyle(SpanStyle(color = K.Dim)) { append("-".repeat(user.length.coerceAtMost(18))) }
                        info.forEach { (k, v) ->
                            append("\n")
                            withStyle(SpanStyle(color = K.Accent, fontWeight = FontWeight.Bold)) { append("$k: ") }
                            append(v)
                        }
                    },
                    style = small,
                )
            }
        }
        Box(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PaletteStrip()
            Box(Modifier.weight(1f))
            Pill(L("share", "paylaş"), K.Accent) { shareNeofetch(ctx) }
        }
    }
}
