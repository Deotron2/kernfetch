package com.deotron.konsolwidget

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.input.key.Key
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private const val PAGES = 3

/** İlk açılış tanıtımı: 3 sayfa; çerçeve ortadan genişleyerek çizilir (dönme yok). */
@Composable
fun WelcomeScreen() {
    val ctx = LocalContext.current
    val motion = LocalMotion.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState { PAGES }
    val open = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { if (motion) open.animateTo(1f, tween(280)) }
    val line = K.Line
    val surface = K.Surface
    val last = pager.currentPage == PAGES - 1
    val done = { AppPrefs.finishWelcome(ctx) }
    val nextKey = L("n", "i")[0]
    val skipKey = L("s", "a")[0]
    val advance = { if (last) done() else scope.launch { if (motion) pager.animateScrollToPage(pager.currentPage + 1) else pager.scrollToPage(pager.currentPage + 1) }; Unit }
    val keys = listOfNotNull(hotkeyOf(nextKey), Key.Enter, Key.NumPadEnter).associateWith { advance } +
        listOfNotNull(hotkeyOf(skipKey), Key.Escape).associateWith { done }
    Box(Modifier.fillMaxSize().background(K.Bg).hotkeys(keys).safeBars().padding(horizontal = sidePad(560.dp), vertical = 16.dp)) {
        Column(
            Modifier.fillMaxSize()
                .drawWithContent {
                    // Ortadaki ince çizgiden tam kutuya: çerçeve önce yatay sonra dikey açılır gibi, tek ilerlemeyle
                    val full = Rect(Offset.Zero, size)
                    val c = full.center
                    val r = expandRect(Rect(c.x, c.y, c.x, c.y), full, open.value)
                    drawRect(surface, r.topLeft, r.size)
                    drawRect(line, r.topLeft, r.size, style = Stroke(1.dp.toPx()))
                    drawContent()
                }
                .graphicsLayer { alpha = expandContentAlpha(open.value) }
                .padding(16.dp),
        ) {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    when (page) {
                        0 -> PageIntro()
                        1 -> PageMode()
                        else -> PageInfo()
                    }
                }
            }
            Text(
                (0 until PAGES).joinToString(" ") { if (it == pager.currentPage) "●" else "○" },
                style = monoBody.copy(color = K.Dim, fontFamily = K.JetBrains), modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Touch { Pill(L("skip", "atla"), K.Dim, skipKey) { done() } }
                Touch {
                    if (last) Pill(L("start", "başla"), K.Accent) { done() }
                    else Pill(L("next", "ileri"), K.Accent, nextKey) { advance() }
                }
            }
        }
    }
}

/** 48 dp dokunma alanı. */
@Composable
private fun Touch(content: @Composable () -> Unit) =
    Box(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp), contentAlignment = Alignment.Center) { content() }

@Composable
private fun Title(text: String) =
    Text(text, style = monoBody.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = K.Accent), modifier = Modifier.semantics { heading() })

@Composable
private fun Body(text: String) =
    Text(text, style = monoBody.copy(color = K.Dim), modifier = Modifier.padding(top = 12.dp))

@Composable
private fun PageIntro() {
    val logo = remember { brandLogo() }
    Text(logo.lines.joinToString("\n"), style = monoBody.copy(fontSize = 14.sp, lineHeight = 17.sp, color = Color(logo.color), fontWeight = FontWeight.Bold))
    Title("Kernfetch")
    Body(L("Your phone's specs, tests and widgets, in a terminal.", "Telefonunun bilgileri, testleri ve widget'ları; terminal havasında."))
}

@Composable
private fun PageMode() {
    val ctx = LocalContext.current
    Title(L("Pick a mode", "Mod seç"))
    Body(L("Easy: a simple home screen. Advanced: all tabs and the terminal. Change it any time in settings.", "Easy: sade ana ekran. Advanced: bütün sekmeler ve terminal. Ayarlardan istediğin zaman değişir."))
    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Touch { Bracket("Easy", K.Text, on = AppPrefs.easyMode) { AppPrefs.setEasyMode(ctx, true) } }
        Touch { Bracket("Advanced", K.Text, on = !AppPrefs.easyMode) { AppPrefs.setEasyMode(ctx, false) } }
    }
}

@Composable
private fun PageInfo() {
    Title(L("Widgets and tests", "Widget'lar ve testler"))
    Body(L("Add widgets to the home screen from the + widget button. Run hardware tests from the test tab or with the test command in the terminal.", "+ widget düğmesinden ana ekrana widget ekle. Donanım testlerini test sekmesinden ya da terminaldeki test komutuyla çalıştır."))
}
