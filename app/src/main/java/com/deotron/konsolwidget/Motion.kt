package com.deotron.konsolwidget

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Modifier
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** "Hareketi azalt": uygulama anahtarı ve sistemin "animasyonları kaldır" ayarı birlikte; biri kapalıysa animasyon yok. */
object Motion {
    /** Saf kural (birim testi için): anahtar açık ve sistem animasyon ölçeği 0 değil. */
    fun enabled(pref: Boolean, systemScale: Float) = pref && systemScale != 0f

    fun systemScale(ctx: Context) = Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

    /** Widget alıcısı gibi Compose dışı yerler için: ayarı doğrudan diskten okur. */
    fun enabled(ctx: Context) = enabled(AppPrefs.animationsOn(ctx), systemScale(ctx))
}

/** Anahtar (durum nesnesi) ve sistem ayarı değişince yenilenir. */
@Composable
fun rememberMotionEnabled(): Boolean {
    val ctx = LocalContext.current
    var scale by remember { mutableStateOf(Motion.systemScale(ctx)) }
    DisposableEffect(ctx) {
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { scale = Motion.systemScale(ctx) }
        }
        ctx.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, obs)
        onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
    }
    return Motion.enabled(AppPrefs.animations, scale)
}

/** Tek yerde okunan hareket ayarı (KonsolTheme sağlar); her çubuk kendi gözlemcisini kaydetmesin. */
val LocalMotion = compositionLocalOf { true }

/** Saniyelik güncellemede küçük değişim 120 ms (titreme olmasın), büyük sıçrama 250 ms. Kesirler 0..1. */
fun smoothMs(from: Float, to: Float) = if (kotlin.math.abs(to - from) > 0.2f) 250 else 120

/** Çubuk dolu hücre sayısı; ara kareler hep tam hücre. */
fun barCells(fraction: Double, cells: Int) = (fraction.coerceIn(0.0, 1.0) * cells + 1e-4).toInt().coerceAtMost(cells) // 1e-4: float yuvarlamasıyla tam sınırda hücre kaçmasın

/** Çubuğa sığan hücre sayısı: genişlik ÷ hücre genişliği, en çok `max`; telefonda sabit sayı ikinci satıra taşıyordu. */
fun fitCells(widthPx: Float, cellPx: Float, max: Int) = if (cellPx <= 0f || widthPx <= 0f) 0 else (widthPx / cellPx).toInt().coerceIn(0, max)

/** Hedefe yumuşak kayan değer; hareket kapalıysa anında. Durum nesnesi döner: çizim/derived içinde oku. */
@Composable
fun smoothFloat(target: Float): State<Float> {
    val on = LocalMotion.current
    val prev = remember { floatArrayOf(target) }
    val ms = smoothMs(prev[0], target)
    SideEffect { prev[0] = target }
    return animateFloatAsState(target, if (on) tween(ms) else snap(), label = "kayma")
}

/** 0..100 tam sayı yüzde, yumuşak kayar; yalnızca tam sayı değişince yeniden çizilir. */
@Composable
fun smoothPercent(target: Int): Int {
    val a = smoothFloat(target / 100f)
    val v by remember { derivedStateOf { Math.round(a.value * 100) } }
    return v
}

/** Boyut değişimini kaydırır (açılır bölümler); hareket kapalıysa hiçbir şey eklemez. */
@Composable
fun Modifier.smoothSize(): Modifier = if (LocalMotion.current) animateContentSize(tween(200)) else this
