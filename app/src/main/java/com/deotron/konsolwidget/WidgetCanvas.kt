package com.deotron.konsolwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat

/**
 * Widget'ları panodaki görünümle birebir çizmek için: başlığı çerçeveye oturan çerçeveler (başlık çerçeveye oturur),
 * yeşilden kırmızıya kare çubuklar, JetBrains Mono yazı. RemoteViews bunları kendisi çizemediği için
 * widget bir resim olarak, ana ekrandaki gerçek boyutunda ve piksel yoğunluğunda üretilir.
 */
class WidgetCanvas(ctx: Context, val width: Int, val height: Int, val style: WidgetStyle = WidgetStyle()) {
    val density = ctx.resources.displayMetrics.density
    val bitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    // Stilde yazı tipi yoksa widget çizildiği anda uygulamada seçili olan
    private val fontId = style.fontId?.takeIf { it in Fonts.SCALE } ?: AppPrefs.fontId(ctx)
    val col = WidgetColors.of(ctx, style.themeId)
    // Arka plan layout'ta değil resmin kendisinde: tema rengi ve saydamlık stilden
    val bgArgb = (col.bg and 0xFFFFFF) or ((style.opacity.coerceIn(20, 100) * 255 / 100) shl 24)
    init { canvas.drawColor(bgArgb) }
    private val jbRegular = ResourcesCompat.getFont(ctx, R.font.jetbrains_mono_regular) ?: Typeface.MONOSPACE
    private val jbBold = ResourcesCompat.getFont(ctx, R.font.jetbrains_mono_bold) ?: Typeface.MONOSPACE
    private val vt = ResourcesCompat.getFont(ctx, R.font.vt323_regular) ?: Typeface.MONOSPACE
    private val scale = Fonts.scale(fontId)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun dp(v: Float) = v * density

    private fun font(s: String, sizeDp: Float, bold: Boolean): Paint = paint.apply {
        style = Paint.Style.FILL
        // VT323'te kalın ve blok/simge karakterleri yok: kalın sentetik, simgeler JetBrains'ten
        val jb = fontId == Fonts.JETBRAINS || s.any(::isFallbackGlyph)
        typeface = when {
            jb -> if (bold) jbBold else jbRegular
            fontId == Fonts.VT323 -> vt
            else -> if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
        }
        isFakeBoldText = bold && !jb && fontId == Fonts.VT323
        textSize = dp(sizeDp) * scale
    }

    fun measure(s: String, sizeDp: Float, bold: Boolean = false) = font(s, sizeDp, bold).measureText(s)

    /** Yazar ve yazının bittiği x'i döndürür (arka arkaya renkli parçalar için). */
    fun text(s: String, x: Float, baseline: Float, sizeDp: Float, color: Int, bold: Boolean = false): Float {
        val p = font(s, sizeDp, bold)
        p.color = color
        canvas.drawText(s, x, baseline, p)
        return x + p.measureText(s)
    }

    /** Verilen genişliğe sığacak en büyük yazı boyutu (en fazla maxDp). */
    fun fit(s: String, widthPx: Float, maxDp: Float, bold: Boolean = false): Float {
        val w = measure(s, maxDp, bold)
        return if (w <= widthPx) maxDp else maxDp * widthPx / w
    }

    /** Çerçeve: yuvarlatılmış kenar, sol üstte çerçeveye oturan "¹cpu" başlığı, isteğe bağlı sağ başlık. */
    fun panel(l: Float, t: Float, r: Float, b: Float, number: Int, title: String, color: Int, right: String? = null) {
        val titleSize = 10f
        val numW = measure("$number", 7f)
        val titleW = numW + measure(title, titleSize, true) + dp(6f)
        val tx = l + dp(8f)
        val rightW = right?.let { measure(it, 9f) + dp(6f) } ?: 0f
        canvas.save()
        canvas.clipOutRect(tx, t - dp(6f), tx + titleW, t + dp(6f))
        if (right != null) canvas.clipOutRect(r - dp(8f) - rightW, t - dp(6f), r - dp(8f), t + dp(6f))
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.2f)
        paint.color = color
        canvas.drawRect(RectF(l, t, r, b), paint)
        canvas.restore()
        val base = t + dp(3.5f)
        var x = text("$number", tx + dp(3f), base - dp(3f), 7f, col.red)
        text(title, x, base, titleSize, col.text, bold = true)
        if (right != null) text(right, r - dp(8f) - rightW + dp(3f), base, 9f, col.dim)
    }

    /** Kare hücreli çubuk: dolu hücreler soldan sağa yeşil, sarı, kırmızı; boşlar soluk. */
    fun bar(x: Float, centerY: Float, widthPx: Float, percent: Double, cellDp: Float = 6f) {
        val cell = dp(cellDp)
        val gap = dp(1.5f)
        val count = ((widthPx + gap) / (cell + gap)).toInt().coerceAtLeast(1)
        val filled = (percent.coerceIn(0.0, 100.0) / 100 * count).toInt()
        paint.style = Paint.Style.FILL
        for (i in 0 until count) {
            val pos = if (count == 1) 0f else i.toFloat() / (count - 1)
            paint.color = if (i < filled) gradient(pos) else col.line
            val cx = x + i * (cell + gap)
            canvas.drawRect(RectF(cx, centerY - cell / 2, cx + cell, centerY + cell / 2), paint)
        }
    }

    /** Markanın renginde çip simgesi (resmi logo değil, bizim çizimimiz). */
    fun chip(cx: Float, cy: Float, size: Float, color: Int) {
        val body = size * 0.62f
        val l = cx - body / 2
        val t = cy - body / 2
        val pin = size * 0.12f
        paint.color = color
        paint.strokeWidth = size * 0.05f
        for (i in 0 until 4) {
            val p = body * (0.2f + i * 0.2f)
            canvas.drawLine(l + p, t - pin, l + p, t, paint)
            canvas.drawLine(l + p, t + body, l + p, t + body + pin, paint)
            canvas.drawLine(l - pin, t + p, l, t + p, paint)
            canvas.drawLine(l + body, t + p, l + body + pin, t + p, paint)
        }
        paint.style = Paint.Style.FILL
        canvas.drawRect(RectF(l, t, l + body, t + body), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = size * 0.04f
        paint.color = col.bg
        canvas.drawRect(RectF(l + body * 0.22f, t + body * 0.22f, l + body * 0.78f, t + body * 0.78f), paint)
    }

    /** 16 renk, iki sıra. */
    fun palette(x: Float, y: Float, cellW: Float, cellH: Float) {
        paint.style = Paint.Style.FILL
        PALETTE_INT.forEachIndexed { row, colors ->
            colors.forEachIndexed { i, c ->
                paint.color = c
                canvas.drawRect(x + i * cellW, y + row * cellH, x + (i + 1) * cellW, y + (row + 1) * cellH, paint)
            }
        }
    }

    // Stile göre renkli çubuk/seviye renkleri
    fun gradient(pos: Float) = gradient(pos, col)
    fun level(value: Double?, warn: Double, crit: Double) = level(value, warn, crit, col)
    fun batteryColor(p: Double) = batteryColor(p, col)

    companion object {
        const val BG = 0xFF232627.toInt()
        const val TEXT = 0xFFE6EAEC.toInt()
        const val DIM = 0xFF8B969B.toInt()
        const val LINE = 0xFF3A4044.toInt()
        const val ACCENT = 0xFF3DAEE9.toInt()
        const val GREEN = 0xFF1CDC9A.toInt()
        const val AMBER = 0xFFFDBC4B.toInt()
        const val RED = 0xFFED1515.toInt()
        const val CPU = 0xFF4E9A62.toInt()
        const val MEM = 0xFF9A8A4E.toInt()
        const val DISK = 0xFF4E7F9A.toInt()
        const val NET = 0xFF7A6AB0.toInt()
        const val BAT = 0xFFA0614E.toInt()

        val PALETTE_INT = listOf(
            listOf(0xFF232627, 0xFFED1515, 0xFF11D116, 0xFFF67400, 0xFF1D99F3, 0xFF9B59B6, 0xFF1ABC9C, 0xFFFCFCFC),
            listOf(0xFF7F8C8D, 0xFFC0392B, 0xFF1CDC9A, 0xFFFDBC4B, 0xFF3DAEE9, 0xFF8E44AD, 0xFF16A085, 0xFFFFFFFF),
        ).map { row -> row.map { it.toInt() } }

        fun gradient(pos: Float, c: WidgetColors = WidgetColors.DEFAULT): Int =
            if (pos < 0.5f) lerp(c.green, c.amber, pos * 2) else lerp(c.amber, c.red, (pos - 0.5f) * 2)

        fun level(value: Double?, warn: Double, crit: Double, c: WidgetColors = WidgetColors.DEFAULT) = when {
            value == null -> c.dim
            value >= crit -> c.red
            value >= warn -> c.amber
            else -> c.green
        }

        fun batteryColor(p: Double, c: WidgetColors = WidgetColors.DEFAULT) = if (p < 20) c.red else if (p < 40) c.amber else c.green

        private fun lerp(a: Int, b: Int, f: Float): Int {
            fun ch(c: Int, s: Int) = (c shr s) and 0xFF
            fun mix(s: Int) = (ch(a, s) + (ch(b, s) - ch(a, s)) * f).toInt()
            return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
        }
    }
}

/** Widget paleti: tema renklerinden; durum ve kaynak renkleri (cpu/mem/...) temadan bağımsız sabit. */
class WidgetColors(
    val bg: Int, val text: Int, val dim: Int, val line: Int, val accent: Int, val green: Int, val amber: Int, val red: Int,
    val cpu: Int = WidgetCanvas.CPU, val mem: Int = WidgetCanvas.MEM, val disk: Int = WidgetCanvas.DISK,
    val net: Int = WidgetCanvas.NET, val bat: Int = WidgetCanvas.BAT,
) {
    companion object {
        // slate: bugünkü sabit renklerle aynı (bg olarak temanın yüzey rengi kullanılır)
        val DEFAULT = of(Themes.ALL[0])

        private fun of(t: Theme) = WidgetColors(t.surface.toInt(), t.text.toInt(), t.dim.toInt(), t.line.toInt(), t.accent.toInt(), t.ok.toInt(), t.warn.toInt(), t.crit.toInt())

        /** Tema yok ya da kilitliyse (gizli tema kapanmışsa) varsayılan. */
        fun of(ctx: Context, themeId: String?) = Themes.list(ctx).firstOrNull { it.id == themeId }?.let { of(it) } ?: DEFAULT
    }
}
