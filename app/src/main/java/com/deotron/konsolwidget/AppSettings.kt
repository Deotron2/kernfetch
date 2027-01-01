package com.deotron.konsolwidget

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import java.util.Locale

enum class WelcomeAction { SHOW, MARK, NONE }

/** Saf karar: gösterilmişse hiçbir şey; ilk kurulumsa göster; sonradan güncellenmişse (mevcut kullanıcı) sessizce gösterilmiş say. */
fun welcomeAction(shown: Boolean, firstInstall: Long, lastUpdate: Long) =
    if (shown) WelcomeAction.NONE else if (firstInstall == lastUpdate) WelcomeAction.SHOW else WelcomeAction.MARK

/** Uygulama ayarları: dil ve yenileme aralıkları. */
object AppPrefs {
    private fun p(ctx: Context) = ctx.getSharedPreferences("uygulama", Context.MODE_PRIVATE)

    /** "auto", "tr" ya da "en". */
    fun language(ctx: Context) = p(ctx).getString("lang", "auto") ?: "auto"
    fun setLanguage(ctx: Context, v: String) = p(ctx).edit().putString("lang", v).apply()

    /** Uygulama açıkken ekranların yenilenme aralığı (ms). */
    var liveMs = 1000L
        private set
    fun load(ctx: Context) { liveMs = p(ctx).getLong("live", 1000); easyMode = p(ctx).getBoolean("kolay", false); fontChoice = fontId(ctx); animations = animationsOn(ctx); haptics = hapticsOn(ctx); glow = p(ctx).getBoolean("parilti", false) }
    fun setLive(ctx: Context, ms: Long) { liveMs = ms; p(ctx).edit().putLong("live", ms).apply() }

    /** Kolay mod yalnızca sade ana ekranı gösterir (varsayılan kapalı = Gelişmiş); durum nesnesi: ayardan dönünce ana ekran kendiliğinden değişir. */
    var easyMode by mutableStateOf(false)
        private set
    fun setEasyMode(ctx: Context, on: Boolean) { easyMode = on; p(ctx).edit().putBoolean("kolay", on).apply() }

    /** Yazı tipi (Fonts kimliği, varsayılan VT323); durum nesnesi: seçince uygulama anında yeniden çizilir. */
    var fontChoice by mutableStateOf(Fonts.VT323)
        private set
    fun fontId(ctx: Context) = p(ctx).getString("yazitipi", Fonts.VT323)?.takeIf { it in Fonts.SCALE } ?: Fonts.VT323
    fun setFontChoice(ctx: Context, id: String) { fontChoice = id; p(ctx).edit().putString("yazitipi", id).apply() }

    /** Animasyonlar (varsayılan açık); durum nesnesi. Sistem "animasyonları kaldır" açıksa anahtardan bağımsız kapalı sayılır (Motion). */
    var animations by mutableStateOf(true)
        private set
    fun animationsOn(ctx: Context) = p(ctx).getBoolean("animasyon", true)
    fun setAnimations(ctx: Context, on: Boolean) { animations = on; p(ctx).edit().putBoolean("animasyon", on).apply() }


    /** Parıltı (varsayılan kapalı): başlık metinlerinde ve çerçevelerde statik yumuşak ışıma; durum nesnesi. */
    var glow by mutableStateOf(false)
        private set
    fun setGlow(ctx: Context, on: Boolean) { glow = on; p(ctx).edit().putBoolean("parilti", on).apply() }

    /** Dokunsal geri bildirim (varsayılan açık); Animasyonlar'dan bağımsız, sistem ayarı kapalıysa zaten sessiz. */
    var haptics by mutableStateOf(true)
        private set
    fun hapticsOn(ctx: Context) = p(ctx).getBoolean("haptik", true)
    fun setHaptics(ctx: Context, on: Boolean) { haptics = on; p(ctx).edit().putBoolean("haptik", on).apply() }

    /** Widget'ların arka planda ölçüm aralığı (dakika; Android en az 15'e izin verir). */
    fun widgetMinutes(ctx: Context) = p(ctx).getLong("widget", 15)
    /** Terminaldeki ağ araçları (ping, traceroute). Kapalıyken (varsayılan) uygulama hiçbir yere bağlanmaz. */
    fun netTools(ctx: Context) = p(ctx).getBoolean("ag", false)
    fun setNetTools(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("ag", on).apply()

    /** Sıcaklık gösterimi; ölçümler ve eşikler hep °C kalır. */
    fun fahrenheit(ctx: Context) = p(ctx).getBoolean("fahrenheit", false)
    fun setFahrenheit(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("fahrenheit", on).apply()

    /** Paletten son gidilen sayfalar (en çok 3, ad listesi); ilk açılış ipucu bayrağı. */
    fun recent(ctx: Context) = p(ctx).getString("cd_son", "").orEmpty().split(",").filter { it.isNotEmpty() }
    fun addRecent(ctx: Context, name: String) = p(ctx).edit().putString("cd_son", addRecent(recent(ctx), name).joinToString(",")).apply()
    fun cdTipShown(ctx: Context) = p(ctx).getBoolean("cd_ipucu", false)
    fun setCdTipShown(ctx: Context) = p(ctx).edit().putBoolean("cd_ipucu", true).apply()

    /** İlk açılış karşılaması; durum nesnesi `welcome` ekranı açar. Güncellemeyle gelen mevcut kullanıcıya gösterilmez. */
    var welcome by mutableStateOf(false)
        private set
    fun welcomeShown(ctx: Context) = p(ctx).getBoolean("karsilama", false)
    fun checkWelcome(ctx: Context) {
        val (first, last) = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).let { it.firstInstallTime to it.lastUpdateTime } }.getOrDefault(0L to 1L)
        when (welcomeAction(welcomeShown(ctx), first, last)) {
            WelcomeAction.SHOW -> welcome = true
            WelcomeAction.MARK -> finishWelcome(ctx)
            WelcomeAction.NONE -> {}
        }
    }
    fun showWelcome() { welcome = true }
    fun finishWelcome(ctx: Context) { welcome = false; p(ctx).edit().putBoolean("karsilama", true).apply() }

    fun setWidgetMinutes(ctx: Context, min: Long) { p(ctx).edit().putLong("widget", min).apply(); Updater.schedule(ctx, replace = true) }

    /** Seçilen dili uygular (Activity.attachBaseContext içinde çağrılır). "auto" ise telefonun dili. */
    fun wrap(base: Context): Context {
        val lang = language(base)
        if (lang == "auto") {
            Locale.setDefault(base.resources.configuration.locales[0]) // önceden seçilmiş dilden telefonun diline dönülsün
            return base
        }
        val locale = Locale.forLanguageTag(lang)
        Locale.setDefault(locale) // L() de bu dili kullansın
        val config = Configuration(base.resources.configuration).apply { setLocale(locale) }
        return base.createConfigurationContext(config)
    }
}

/** Listede `from` öğesini `to` sırasına taşır; sınır dışıysa liste aynen kalır. */
fun <T> moveItem(list: List<T>, from: Int, to: Int): List<T> =
    if (from !in list.indices || to !in list.indices) list else list.toMutableList().apply { add(to, removeAt(from)) }

/** Sürüklenen satırın bırakılacağı sıra: `dy` piksel kaydı, `pitch` satır adımı (yükseklik + aralık). */
fun dragTarget(from: Int, dy: Float, pitch: Float, size: Int) =
    if (pitch <= 0f) from else (from + Math.round(dy / pitch)).coerceIn(0, size - 1)

/** Sürükleme sürerken `i` sıradaki (sürüklenmeyen) satırın yer açma kayması: aradakiler bir adım kayar. */
fun dragShift(i: Int, from: Int, to: Int, pitch: Float) = when {
    i in (from + 1)..to -> -pitch
    i in to until from -> pitch
    else -> 0f
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Choices(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val haptics = rememberHaptics()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (value, label) ->
            Bracket(label, K.Text, on = value == selected) { haptics.tick(); onSelect(value) }
        }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onPrivacy: () -> Unit, onWidgets: () -> Unit) {
    val ctx = LocalContext.current
    var lang by remember { mutableStateOf(AppPrefs.language(ctx)) }
    var live by remember { mutableStateOf(AppPrefs.liveMs) }
    var widget by remember { mutableStateOf(AppPrefs.widgetMinutes(ctx)) }
    var net by remember { mutableStateOf(AppPrefs.netTools(ctx)) }
    var fahrenheit by remember { mutableStateOf(AppPrefs.fahrenheit(ctx)) }
    val dim = monoBody.copy(color = K.Dim, fontSize = 12.sp)

    Column(
        Modifier.fillMaxSize().background(K.Bg).safeBars().imePadding().verticalScroll(rememberScrollState()).smoothSize().padding(horizontal = sidePad(560.dp), vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L("Back", "Geri"), tint = K.Dim) }
            Text(L("settings", "ayarlar"), style = monoBody.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), modifier = Modifier.semantics { heading() })
        }

        GroupHeading(L("appearance", "görünüm"))
        SettingHeading(L("Language", "Dil"))
        Choices(listOf("auto" to L("phone", "telefon"), "tr" to "Türkçe", "en" to "English"), lang) {
            lang = it
            AppPrefs.setLanguage(ctx, it)
            (ctx as? Activity)?.recreate()
        }

        SettingHeading(L("Mode", "Mod"))
        Choices(listOf("easy" to "Easy", "adv" to "Advanced"), if (AppPrefs.easyMode) "easy" else "adv") { AppPrefs.setEasyMode(ctx, it == "easy") }

        OutlinedButton(onClick = onWidgets) { Text(L("Widget gallery", "Widget galerisi"), style = monoBody.copy(color = K.Ok)) }

        SettingHeading(L("Theme", "Tema"))
        Choices(Themes.list(ctx).map { it.id to it.name }, Themes.current.id) { Themes.set(ctx, it) }
        if (Themes.ALL.any { it.hidden && !Themes.available(ctx, it) }) {
            Text(L("Some themes are hidden in the terminal.", "Bazı temalar terminalde gizli."), style = dim)
        }

        SettingHeading(L("Font", "Yazı tipi"))
        Choices(listOf(Fonts.VT323 to "VT323", Fonts.JETBRAINS to "JetBrains Mono", Fonts.SYSTEM to "System"), AppPrefs.fontChoice) { AppPrefs.setFontChoice(ctx, it) }

        SettingHeading(L("Glow", "Parıltı"))
        Choices(listOf("off" to L("off", "kapalı"), "on" to L("on", "açık")), if (AppPrefs.glow) "on" else "off") { AppPrefs.setGlow(ctx, it == "on") }

        SettingHeading(L("Temperature unit", "Sıcaklık birimi"))
        Choices(listOf("c" to "°C", "f" to "°F"), if (fahrenheit) "f" else "c") {
            fahrenheit = it == "f"
            AppPrefs.setFahrenheit(ctx, fahrenheit)
        }

        SettingHeading(L("Animations", "Animasyonlar"))
        Text(L("Also off when the system \"remove animations\" setting is on.", "Sistem \"animasyonları kaldır\" ayarı açıksa da kapanır."), style = dim)
        Choices(listOf("on" to L("on", "açık"), "off" to L("off", "kapalı")), if (AppPrefs.animations) "on" else "off") { AppPrefs.setAnimations(ctx, it == "on") }

        SettingHeading(L("Haptic feedback", "Dokunsal geri bildirim"))
        Text(L("Short vibration on test results, saves and drags. Also follows the system touch feedback setting.", "Test sonucu, kayıt ve sürüklemede kısa titreşim. Sistemin dokunma geri bildirimi ayarına da uyar."), style = dim)
        Choices(listOf("on" to L("on", "açık"), "off" to L("off", "kapalı")), if (AppPrefs.haptics) "on" else "off") { AppPrefs.setHaptics(ctx, it == "on") }

        SettingHeading(L("Welcome", "Karşılama"))
        OutlinedButton(onClick = { AppPrefs.showWelcome(); onBack() }) { Text(L("Show welcome again", "Karşılamayı tekrar göster"), style = monoBody.copy(color = K.Ok)) }

        GroupHeading(L("measurement", "ölçüm"))

        SettingHeading(L("Screen refresh", "Ekran yenileme"))
        Text(L("How often values update while the app is open.", "Uygulama açıkken değerlerin ne sıklıkla yenileneceği."), style = dim)
        Choices(listOf(1000L, 2000L, 5000L).map { "$it" to L("${it / 1000} s", "${it / 1000} sn") }, "$live") {
            live = it.toLong()
            AppPrefs.setLive(ctx, live)
        }

        SettingHeading(L("Widget refresh", "Widget yenileme"))
        Text(L("Background measurements for widgets. Tapping a widget always refreshes it.", "Widget'lar için arka plan ölçümü. Widget'a dokununca her zaman hemen yenilenir."), style = dim)
        Choices(listOf(15L, 30L, 60L).map { "$it" to L("$it min", "$it dk") }, "$widget") {
            widget = it.toLong()
            AppPrefs.setWidgetMinutes(ctx, widget)
        }

        GroupHeading("terminal")
        SettingHeading(L("Network tools", "Ağ araçları"))
        Text(
            L("ping and traceroute in the terminal. Off: the app connects nowhere. On: it connects only to the address you type, only while the command runs.",
                "Terminalde ping ve traceroute. Kapalıyken uygulama hiçbir yere bağlanmaz. Açıkken yalnızca komut çalışırken, yazdığın adrese bağlanır."),
            style = dim,
        )
        Choices(listOf("off" to L("off", "kapalı"), "on" to L("on", "açık")), if (net) "on" else "off") {
            net = it == "on"
            AppPrefs.setNetTools(ctx, net)
        }

        GroupHeading(L("privacy & about", "gizlilik ve hakkında"))
        SettingHeading(stringResource(R.string.privacy_title))
        Text(stringResource(R.string.privacy_text), style = monoBody.copy(color = K.Dim))
        OutlinedButton(onClick = onPrivacy) { Text(L("See the proof", "Kanıtları gör"), style = monoBody.copy(color = K.Ok)) }

        SettingHeading(L("About", "Hakkında"))
        Text(
            stringResource(R.string.version, ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""),
            style = dim,
        )
        Text(L("Fonts: VT323, JetBrains Mono (SIL Open Font License 1.1)", "Yazı tipleri: VT323, JetBrains Mono (SIL Open Font License 1.1)"), style = dim)
        var licenses by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { licenses = !licenses }) { Text(L("Open source licenses", "Açık kaynak lisansları"), style = monoBody.copy(color = K.Ok)) }
        if (licenses) {
            Text("AndroidX, Jetpack Compose, Kotlin coroutines, WorkManager — Apache License 2.0\nhttps://www.apache.org/licenses/LICENSE-2.0", style = dim)
            Text(remember { ctx.resources.openRawResource(R.raw.jetbrainsmono_ofl).bufferedReader().use { it.readText() } }, style = dim)
            Text("VT323 — SIL Open Font License 1.1", style = dim.copy(fontWeight = FontWeight.Bold))
            Text(remember { ctx.resources.openRawResource(R.raw.vt323_ofl).bufferedReader().use { it.readText() } }, style = dim)
        }
        PaletteStrip()
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun SettingHeading(text: String) {
    Text(text, style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold).glow(), modifier = Modifier.padding(top = 12.dp).semantics { heading() })
}

/** Ayar grubu başlığı: terminal yorum satırı ve ince ayırıcı. */
@Composable
fun GroupHeading(text: String) {
    Column(Modifier.padding(top = 20.dp)) {
        Text("# $text", style = monoBody.copy(color = K.Dim, fontWeight = FontWeight.Bold), modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(4.dp))
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(K.Dim))
    }
}
