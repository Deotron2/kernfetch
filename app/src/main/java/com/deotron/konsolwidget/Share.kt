package com.deotron.konsolwidget

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** kernfetch kartını resim olarak çizip paylaşma menüsünü açar. İnternet izni gerekmez: dosyayı seçilen uygulama gönderir. */
fun shareNeofetch(ctx: Context) {
    val density = ctx.resources.displayMetrics.density
    val canvas = WidgetCanvas(ctx, (400 * density).toInt(), (220 * density).toInt())
    canvas.canvas.drawColor(WidgetCanvas.BG)
    Widgets.neofetch(canvas, Snapshot.read(ctx))
    val dir = File(ctx.cacheDir, "paylas").apply { mkdirs() }
    val file = File(dir, "kernfetch.png")
    file.outputStream().use { canvas.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.paylas", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "kernfetch").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Bölümün düz metni: başlık ve "etiket: değer" satırları. */
fun sectionText(s: Section) = (listOf(s.title).filter { it.isNotEmpty() } + s.rows.map { "${it.label}: ${it.value}" }).joinToString("\n")

/** Sayfa raporu: ilk satır marka, sürüm ve model; sonra bölümler boş satırla ayrılır. */
fun reportText(header: String, sections: List<Section>) =
    (listOf(header) + sections.filter { it.rows.isNotEmpty() }.map { sectionText(it) }).joinToString("\n\n")

/** Sayfayı düz metin olarak paylaşma menüsüne verir; izin ya da dosya gerekmez. */
fun shareReport(ctx: Context, sections: List<Section>) {
    val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, reportText("Kernfetch $version — ${Brag.marketName(ctx)}", sections))
    ctx.startActivity(Intent.createChooser(send, "kernfetch").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Düz metni paylaşma menüsüne verir. */
fun shareText(ctx: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    ctx.startActivity(Intent.createChooser(send, "kernfetch").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Çeviriciyi *#06# ile açar (IMEI uygulamalara gösterilmez); izin gerekmez. Çevirici yoksa false. */
fun openImeiDialer(ctx: Context): Boolean = try {
    ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode("*#06#"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) { false }

/** PDF dosyasını paylaşma menüsüne verir (FileProvider, salt okunur izin). */
fun sharePdf(ctx: Context, file: File) {
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.paylas", file)
    val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "kernfetch").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
