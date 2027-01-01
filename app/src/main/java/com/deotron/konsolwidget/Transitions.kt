package com.deotron.konsolwidget

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp

/** Çerçevenin kaynak dikdörtgenden tam ekrana ara değeri; p 0..1 dışına taşmaz. */
fun expandRect(from: Rect, full: Rect, p: Float): Rect = lerp(from, full, p.coerceIn(0f, 1f))

/** İçerik yarıdan sonra belirir: küçük boyutta ezilmiş içerik görünmesin. */
fun expandContentAlpha(p: Float): Float = ((p - 0.4f) / 0.6f).coerceIn(0f, 1f)

/** Dokunulan satırın ekran sınırı; kaplama açılırken büyümenin başlangıcı. */
object Expand {
    var source: Rect? = null
}

/** Yerleşim bilgisini düz tutucuda saklar: kaydırmada durum yazılıp yeniden kompozisyon çıkmasın; sınır dokunuşta hesaplanır. */
class BoundsRef {
    var coords: LayoutCoordinates? = null
    fun rect(): Rect? = coords?.takeIf { it.isAttached }?.boundsInRoot()
}

fun Modifier.reportBounds(ref: BoundsRef): Modifier = onGloballyPositioned { ref.coords = it }

/**
 * Kaplamayı `from` dikdörtgeninden tam ekrana büyütür; geri tuşu ve [close] ters yönde küçültüp [onDismiss] çağırır.
 * Hareket kapalıysa ya da kaynak yoksa anında açılır/kapanır. Hareketli değerler yalnızca çizim aşamasında okunur.
 */
@Composable
fun ExpandFrom(from: Rect?, onDismiss: () -> Unit, content: @Composable (close: () -> Unit) -> Unit) {
    val animate = LocalMotion.current && from != null
    val p = remember { Animatable(if (animate) 0f else 1f) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (animate) p.animateTo(1f, tween(260)) }
    LaunchedEffect(closing) {
        if (closing) {
            if (animate) p.animateTo(0f, tween(220))
            onDismiss()
        }
    }
    val close = { closing = true } // ikinci çağrı aynı değeri yazar: çift dokunuş zararsız
    BackHandler { close() }
    val line = K.Line
    val surface = K.Surface
    val scrim = K.Bg
    fun frame(size: Size): Rect = if (from == null) Rect(Offset.Zero, size) else expandRect(from, Rect(Offset.Zero, size), p.value)
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { } } // alttaki sayfaya dokunuş geçmesin
            .drawWithContent {
                if (p.value < 1f) {
                    drawRect(scrim.copy(alpha = 0.5f * p.value))
                    val r = frame(size)
                    drawRect(surface, r.topLeft, r.size)
                    drawRect(line, r.topLeft, r.size, style = Stroke(1.dp.toPx()))
                }
                val r = frame(size)
                clipRect(r.left, r.top, r.right, r.bottom) { this@drawWithContent.drawContent() }
            }
            .graphicsLayer { alpha = expandContentAlpha(p.value) },
    ) { content(close) }
}
