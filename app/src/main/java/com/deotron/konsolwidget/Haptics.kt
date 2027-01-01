package com.deotron.konsolwidget

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** Dokunsal geri bildirim: yalnızca anlamlı olaylarda (test sonucu, kayıt, sürükleme, ayar). İzin gerekmez; sistem ayarı kapalıysa View zaten susar. */
class Haptics(private val view: View) {
    enum class Kind { CONFIRM, REJECT, TICK, LONG_PRESS }

    fun confirm() = fire(Kind.CONFIRM)
    fun reject() = fire(Kind.REJECT)
    fun tick() = fire(Kind.TICK)
    fun longPress() = fire(Kind.LONG_PRESS)

    private fun fire(kind: Kind) { if (AppPrefs.haptics) view.performHapticFeedback(constant(kind, Build.VERSION.SDK_INT)) }

    companion object {
        /** Sabit API'ye göre seçilir (CONFIRM/REJECT 30+); eski sürümde en yakın eski sabite düşer. */
        fun constant(kind: Kind, sdk: Int) = when (kind) {
            Kind.CONFIRM -> if (sdk >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            Kind.REJECT -> if (sdk >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            Kind.TICK -> HapticFeedbackConstants.CONTEXT_CLICK // 23+, minSdk 26
            Kind.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
        }
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}
