package com.deotron.konsolwidget

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.text.DateFormat
import java.util.Date

private const val PDF_W = 595
private const val PDF_H = 842
private const val MARGIN = 36
private const val LINE_H = 12f
private const val WRAP = 88

/** Satırları sözcük sınırında böler; genişliği aşan sözcüğü kırar. Boş satırlar korunur. */
fun wrapLines(text: String, width: Int): List<String> = text.lines().flatMap { line ->
    val out = mutableListOf<String>()
    var cur = ""
    for (word in line.split(' ')) {
        var w = word
        while (w.length > width) { // uzun sözcük
            if (cur.isNotEmpty()) { out += cur; cur = "" }
            out += w.take(width); w = w.drop(width)
        }
        cur = if (cur.isEmpty()) w else if (cur.length + 1 + w.length <= width) "$cur $w" else { out += cur; w }
    }
    out += cur
    out
}

/** Satırları sayfalara böler; boş metin de bir (boş) sayfa verir. */
fun paginate(lines: List<String>, perPage: Int): List<List<String>> = lines.chunked(perPage).ifEmpty { listOf(emptyList()) }

/** Raporu A4 PDF olarak `cacheDir/reports/<id>.pdf` dosyasına yazar; 1 saatten eski PDF'leri siler. */
fun writePdf(ctx: Context, rec: ReportStore.Rec): File {
    val dir = File(ctx.cacheDir, "reports").apply { mkdirs() }
    dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3_600_000) it.delete() }
    val head = listOf("Kernfetch phone check") + listOfNotNull(rec.label.ifEmpty { null }) + DateFormat.getDateTimeInstance().format(Date(rec.id)) + ""
    val perPage = ((PDF_H - 2 * MARGIN) / LINE_H).toInt() - 1 // alt bilgiye bir satır
    val pages = paginate(head + wrapLines(rec.text, WRAP), perPage)
    val paint = Paint().apply { typeface = Typeface.MONOSPACE; textSize = 9f; isAntiAlias = true }
    val doc = PdfDocument()
    try {
        pages.forEachIndexed { i, lines ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(PDF_W, PDF_H, i + 1).create())
            lines.forEachIndexed { n, l -> page.canvas.drawText(l, MARGIN.toFloat(), MARGIN + LINE_H * (n + 1), paint) }
            page.canvas.drawText("page ${i + 1}/${pages.size}", MARGIN.toFloat(), (PDF_H - MARGIN).toFloat(), paint)
            doc.finishPage(page)
        }
        val file = File(dir, "${rec.id}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        return file
    } finally { doc.close() }
}
