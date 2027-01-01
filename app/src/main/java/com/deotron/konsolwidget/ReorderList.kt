package com.deotron.konsolwidget

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Uzun basıp sürükleyerek sıralanan liste (sekme yöneticisi ve widget blokları ortak kullanır).
 * `move(hedef)` ▲▼ düğmeleri içindir: sürüklemeyenler ve ekran okuyucu için.
 */
@Composable
fun <T> ReorderList(items: List<T>, id: (T) -> String, onChange: (List<T>) -> Unit, row: @Composable RowScope.(item: T, index: Int, move: (Int) -> Unit) -> Unit) {
    val haptics = rememberHaptics()
    val motion = LocalMotion.current
    val current by rememberUpdatedState(items) // pointerInput eski listeyi tutmasın
    var rowH by remember { mutableIntStateOf(0) } // satır yüksekliği sabit; ilk satırdan ölçülür
    var lift by remember { mutableStateOf<String?>(null) } // sürüklenen satır
    var from by remember { mutableIntStateOf(0) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val gapPx = with(LocalDensity.current) { 10.dp.toPx() }
    val pitch = rowH + gapPx // satır + aralık
    // Hedef sıra yalnızca değişince okuyanlar yeniden çizilir; kayma her karede graphicsLayer'da
    val to by remember(pitch) { derivedStateOf { dragTarget(from, dragY, pitch, items.size) } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEachIndexed { i, item -> key(id(item)) {
            val key = id(item)
            val lifted = lift == key
            val shift by animateFloatAsState(
                if (lift == null || lifted) 0f else dragShift(i, from, to, pitch),
                if (lift != null && motion) tween(150) else snap(), label = "sıra",
            )
            Row(
                Modifier.fillMaxWidth().zIndex(if (lifted) 1f else 0f)
                    .onSizeChanged { if (i == 0) rowH = it.height }
                    .graphicsLayer { translationY = if (lifted) dragY else shift }
                    .then(if (lifted) Modifier.background(K.Surface).border(1.dp, K.Accent) else Modifier)
                    .pointerInput(key) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { from = current.indexOfFirst { id(it) == key }; dragY = 0f; lift = key; haptics.longPress() },
                            onDrag = { c, d -> c.consume(); dragY += d.y },
                            onDragEnd = {
                                val t = dragTarget(from, dragY, rowH + gapPx, current.size) // pointerInput eski pitch'i tutar; güncel rowH okunur
                                lift = null; dragY = 0f
                                if (t != from) onChange(moveItem(current, from, t))
                                haptics.confirm()
                            },
                            onDragCancel = { lift = null; dragY = 0f },
                        )
                    },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) { row(item, i) { t -> onChange(moveItem(items, i, t)) } }
        } }
    }
}
