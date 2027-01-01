package com.deotron.konsolwidget

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.TrafficStats
import android.os.Process
import java.io.File

/** Her iznin neden istendiği. Listede olmayan bir izin çıkarsa "açıklanmamış" diye gösterilir. */
private fun reason(permission: String): String = when (permission.substringAfterLast('.')) {
    "ACCESS_NETWORK_STATE" -> L("see connection type (Wi-Fi / mobile) and VPN", "bağlantı türünü (Wi-Fi / mobil) ve VPN'i görmek")
    "ACCESS_WIFI_STATE" -> L("read Wi-Fi signal strength and speed", "Wi-Fi sinyal gücünü ve hızını okumak")
    "INTERNET" -> L("only ping and traceroute in the terminal, and only if Network tools is on in Settings", "yalnızca terminaldeki ping ve traceroute; o da Ayarlar'da Ağ araçları açıksa")
    "PACKAGE_USAGE_STATS" -> L("optional: today's most used apps", "isteğe bağlı: bugün en çok kullanılan uygulamalar")
    "RECEIVE_BOOT_COMPLETED" -> L("restart the 15-minute measurement after reboot", "telefon açılınca 15 dakikalık ölçümü yeniden kurmak")
    "WAKE_LOCK" -> L("keep the phone awake for the moment of a measurement", "ölçüm anında telefonu kısa süre uyanık tutmak")
    "VIBRATE" -> L("terminal hardware test: vibrate the motor briefly", "terminaldeki donanım testi: titreşim motorunu kısaca çalıştırmak")
    "MODIFY_AUDIO_SETTINGS" -> L("terminal hardware test: play a beep through the earpiece", "terminaldeki donanım testi: ahizeden bip çalmak")
    "USE_BIOMETRIC" -> L("terminal hardware test: system fingerprint prompt; the app never sees fingerprint data", "terminaldeki donanım testi: sistemin parmak izi penceresi; uygulama parmak izi verisini görmez")
    "DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" -> L("Android internal: blocks other apps from our messages", "Android iç izni: başka uygulamaların mesajlarımızı almasını engeller")
    else -> L("not explained", "açıklanmamış")
}

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val permissions = remember {
        ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
    }
    val net = AppPrefs.netTools(ctx)
    val uid = Process.myUid()
    val traffic = remember { TrafficStats.getUidTxBytes(uid) to TrafficStats.getUidRxBytes(uid) }
    val files = remember { localFiles(ctx) }
    val small = monoBody.copy(fontSize = 12.sp, lineHeight = 17.sp)

    Column(
        Modifier.fillMaxSize().background(K.Bg).safeBars()
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L("Back", "Geri"), tint = K.Dim) }
            Text(L("privacy", "gizlilik"), style = monoBody.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold))
        }

        // Özet: büyük ve net
        Column(
            Modifier.fillMaxWidth().border(1.dp, if (net) K.Warn else K.Ok, K.Shape).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                if (net) L("Network tools are on: the app connects only to addresses you ping in the terminal.", "Ağ araçları açık: uygulama yalnızca terminalde ping attığın adreslere bağlanır.")
                else L("Network tools are off: the app connects nowhere. Nothing leaves this phone.", "Ağ araçları kapalı: uygulama hiçbir yere bağlanmaz. Hiçbir veri telefondan çıkmaz."),
                style = monoBody.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (net) K.Warn else K.Ok),
            )
            Text(
                L("No accounts, no ads, no analytics. The list below is read live from Android, not written by us.",
                    "Hesap yok, reklam yok, istatistik toplama yok. Aşağıdaki liste bizim yazdığımız değil, Android'den canlı okunur."),
                style = small.copy(color = K.Dim),
            )
        }

        // İzinler: sistemden okunan gerçek liste
        Prompt("dumpsys package ${ctx.packageName} | grep permission")
        Column(Modifier.fillMaxWidth().border(1.dp, K.Line).background(K.Surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            permissions.forEach { p ->
                Column {
                    Text(p.substringAfterLast('.'), style = small.copy(fontWeight = FontWeight.Bold))
                    Text(reason(p), style = small.copy(color = K.Dim))
                }
            }
        }

        // Canlı kanıt: Android'in bu uygulama için saydığı trafik (bizim yazdığımız değil)
        Prompt("ifstat --uid $uid")
        Column(Modifier.fillMaxWidth().border(1.dp, K.Line).background(K.Surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                L("Data this app sent and received since the phone started, counted by Android:", "Telefon açıldığından beri bu uygulamanın gönderdiği ve aldığı veri (Android sayar):"),
                style = small.copy(color = K.Dim),
            )
            val (tx, rx) = traffic
            Text(
                if (tx < 0 || rx < 0) L("not supported on this phone", "bu telefonda desteklenmiyor") else "↑ %,d B   ↓ %,d B".format(tx, rx),
                style = small.copy(color = K.Ok, fontWeight = FontWeight.Bold),
            )
        }

        // Telefonda tutulanlar: uygulamanın kendi klasörü
        Prompt("ls -la ~/")
        Column(Modifier.fillMaxWidth().border(1.dp, K.Line).background(K.Surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                L("Everything the app stores, only inside its own folder on this phone:", "Uygulamanın sakladığı her şey, yalnızca bu telefondaki kendi klasöründe:"),
                style = small.copy(color = K.Dim),
            )
            files.forEach { (name, size) ->
                Row {
                    Text("%6d B".format(size), style = small.copy(color = K.Dim), modifier = Modifier.width(80.dp))
                    Text(name, style = small)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Prompt(command: String) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = K.Ok)) { append("kern@fetch") }
            withStyle(SpanStyle(color = K.Dim)) { append(":~$ ") }
            append(command)
        },
        style = monoBody.copy(fontSize = 12.sp),
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** Uygulamanın kendi klasöründeki dosyalar ve boyutları. */
private fun localFiles(ctx: Context): List<Pair<String, Long>> {
    val root = ctx.filesDir.parentFile ?: return emptyList()
    return listOf("files", "shared_prefs").flatMap { dir ->
        File(root, dir).listFiles().orEmpty().filter { it.isFile }.map { "$dir/${it.name}" to it.length() }
    }.sortedBy { it.first }
}
