package com.deotron.konsolwidget

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Pencere genişlik sınıfı (Android resmi eşikleri); karar cihaza değil pencerenin aldığı alana göre. */
enum class WindowWidth { COMPACT, MEDIUM, EXPANDED }

fun windowWidthOf(dp: Int) = if (dp < 600) WindowWidth.COMPACT else if (dp < 840) WindowWidth.MEDIUM else WindowWidth.EXPANDED

/** Kökte bir kez hesaplanır (KonsolTheme); çoklu pencere, katlanma ve dönmede configuration ile yenilenir. */
val LocalWindowWidth = compositionLocalOf { WindowWidth.COMPACT }

/** İçerik en çok [max] genişlikte ortalansın: kaydırma alanı tam genişlikte kalır, fazlası yan dolgu olur. */
@Composable
fun sidePad(max: Dp = 720.dp, min: Dp = 16.dp): Dp = maxOf(min, (LocalConfiguration.current.screenWidthDp.dp - max) / 2)
