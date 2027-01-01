package com.deotron.konsolwidget

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filter
import android.widget.Toast
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.snap
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import androidx.compose.ui.text.TextStyle
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    // Ayarlardan seçilen dil
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppPrefs.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppPrefs.load(this)
        Themes.load(this)
        AppPrefs.checkWelcome(this)
        // Uygulama hep koyu; telefon açık temada olsa da saat ve bildirim simgeleri açık renkte çizilsin
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        Updater.schedule(this)
        val start = WidgetTap.tabOrDashboard(intent.getStringExtra(EXTRA_TAB)).name // widget dokunuşundan gelen sekme
        setContent { KonsolTheme { App(start) } }
    }
}

const val EXTRA_TAB = "sekme"

enum class Tab(val en: String, val tr: String) {
    DASHBOARD("dashboard", "pano"), DEVICE("device", "cihaz"), SYSTEM("system", "sistem"), CPU("cpu", "işlemci"),
    NETWORK("network", "ağ"), STORAGE("storage", "depolama"), BATTERY("battery", "pil"), DISPLAY("display", "ekran"),
    THERMAL("temp", "sıcaklık"), SENSORS("sensors", "sensörler"), TESTS("tests", "test"),
    SECURITY("security", "güvenlik"), APPS("apps", "uygulamalar");

    val label get() = L(en, tr)
}

/** Sekme grupları: ((en, tr) etiket, sekmeler). Sayfa sırası bu sırayı izler; enum sırası renk için sabit kalır. */
val TAB_GROUPS: List<Pair<Pair<String, String>, List<Tab>>> = listOf(
    ("main" to "ana") to listOf(Tab.DASHBOARD, Tab.DEVICE, Tab.SYSTEM),
    ("hardware" to "donanım") to listOf(Tab.CPU, Tab.DISPLAY, Tab.BATTERY, Tab.THERMAL, Tab.SENSORS),
    ("net+disk" to "ağ+disk") to listOf(Tab.STORAGE, Tab.NETWORK),
    ("security" to "güvenlik") to listOf(Tab.SECURITY, Tab.APPS),
    ("test" to "test") to listOf(Tab.TESTS),
)

/** Sekmenin grup sırası; gruplarda yoksa -1. */
fun groupIndexOf(tab: Tab) = TAB_GROUPS.indexOfFirst { tab in it.second }

/** Grubun ilk sekmesi: grup düğmesi buraya götürür. */
fun groupFirstTab(group: Int) = TAB_GROUPS[group].second.first()

/** Prompt kutusu genişliği sekmeye göre oynamasın diye en uzun etiket (ölçü ondan alınır). */
fun longestTabLabel(labels: List<String>): String = labels.maxBy { it.length }

@Composable
private fun App(startTab: String) {
    // Açılışta bir kez, yaklaşık 1 saniyelik systemd tarzı açılış ekranı (dokununca geçilir)
    var booted by rememberSaveable { mutableStateOf(false) }
    if (!booted) {
        BootScreen(onDone = { booted = true })
        return
    }
    val ctx = LocalContext.current
    var settings by remember { mutableStateOf(false) }
    if (AppPrefs.welcome) {
        WelcomeScreen()
        return
    }
    var widgets by remember { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    var privacy by remember { mutableStateOf(false) }
    var shell by rememberSaveable { mutableStateOf(false) }
    var shellCmd by remember { mutableStateOf<String?>(null) } // açılır açılmaz çalışacak komut; süreç ölüp dönünce test kendiliğinden çalışmasın
    var tab by rememberSaveable { mutableStateOf(startTab) } // terminalden dönünce Test sekmesine inmek için
    if (shell) {
        BackHandler { shell = false }
        Column(Modifier.fillMaxSize().background(K.Bg).safeBars()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { shell = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = L("Back", "Geri"), tint = K.Dim) }
                Text("terminal", style = monoBody.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold))
            }
            ShellPage(onExit = { shell = false }, start = shellCmd)
        }
        return
    }
    if (privacy) {
        BackHandler { privacy = false }
        PrivacyScreen(onBack = { privacy = false })
        return
    }
    if (settings) {
        BackHandler { settings = false }
        SettingsScreen(onBack = { settings = false }, onPrivacy = { privacy = true }, onWidgets = { settings = false; widgets = true })
        return
    }
    if (history) {
        HistoryScreen(onBack = { history = false })
        return
    }
    if (widgets) {
        BackHandler { widgets = false }
        WidgetsScreen(onBack = { widgets = false })
        return
    }
    if (AppPrefs.easyMode) {
        EasyHome(onAdvanced = { AppPrefs.setEasyMode(ctx, false) }, onSettings = { settings = true }, onWidgets = { widgets = true })
        return
    }
    val tabs = remember { TAB_GROUPS.flatMap { it.second } }
    val pager = rememberPagerState(tabs.indexOf(Tab.valueOf(tab)).coerceAtLeast(0)) { tabs.size }
    val scope = rememberCoroutineScope()
    val motion = rememberMotionEnabled()
    // Seçili sekmenin rengi: tek animasyon, okumalar çizim aşamasında
    val tabTint = animateColorAsState(tabColor(tabs[pager.currentPage], Themes.current), if (motion) tween(150) else snap(), label = "sekmeRengi")
    // Kararlı lambda: BtopDashboard her kompozisyonda yeni lambda yüzünden yeniden çalışmasın
    val motionNow = rememberUpdatedState(motion)
    val goTo: (Int) -> Unit = remember(pager, scope) { { i -> scope.launch { if (motionNow.value) pager.animateScrollToPage(i) else pager.scrollToPage(i) }; Unit } }
    val openTab: (Int) -> Unit = remember(tabs, goTo) { { n -> tabs.indexOf(Tab.entries[n]).let { if (it >= 0) goTo(it) } } }
    var palette by rememberSaveable { mutableStateOf(false) }
    if (palette) {
        BackHandler { palette = false }
        CdPalette(tabs, onBack = { palette = false }) { t ->
            palette = false
            tabs.indexOf(t).let { if (it >= 0) goTo(it) }
        }
        return
    }
    // Sensör listesi ilk açılışta arka planda okunur (ana iş parçacığını kasıyordu); hazır olana dek yükleme çubuğu
    var sensorsReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!AppPrefs.cdTipShown(ctx)) {
            AppPrefs.setCdTipShown(ctx)
            Toast.makeText(ctx, L("tip: tap the prompt to jump to any page", "ipucu: prompta dokun, herhangi bir sayfaya git"), Toast.LENGTH_LONG).show()
        }
    }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    // Hareket kapalıysa menü animasyonsuz açılıp kapanır
    val openMenu: () -> Unit = { scope.launch { if (motion) drawer.open() else drawer.snapTo(DrawerValue.Open) } }
    val closeMenu: () -> Unit = { scope.launch { if (motion) drawer.close() else drawer.snapTo(DrawerValue.Closed) } }
    BackHandler(drawer.isOpen) { closeMenu() }
    // Kenar kaydırması kapalı: sistem geri hareketiyle çakışır
    ModalNavigationDrawer(
        drawerContent = {
            MenuSheet(
                tabs[pager.currentPage],
                onTab = { closeMenu(); goTo(tabs.indexOf(it)) },
                onWidgets = { closeMenu(); widgets = true },
                onSettings = { closeMenu(); settings = true },
                onPrivacy = { closeMenu(); privacy = true },
            )
        },
        gesturesEnabled = false, drawerState = drawer,
    ) {
    Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().background(K.Bg).safeBars()) {
        Column(Modifier.fillMaxSize()) {
            HeaderGrid(
                topLeft = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).semantics { contentDescription = L("menu", "menü") }, contentAlignment = Alignment.CenterStart) {
                            Bracket("☰", K.Accent, style = monoBody.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold)) { openMenu() }
                        }
                        Text(stringResource(R.string.app_name), style = monoBody.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                },
                topRight = {
                    TerminalButton(Modifier.padding(start = 6.dp, end = 12.dp)) { shellCmd = null; shell = true }
                },
                bottomLeft = {
                    Row(
                        Modifier
                            .drawBehind {
                                drawRect(tabTint.value, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
                            }
                            .semantics { contentDescription = L("Jump to page", "Sayfaya git") }.clickable(role = Role.Button) { palette = true }.padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val promptStyle = monoBody.copy(fontSize = 12.sp, lineHeight = 16.sp)
                        // Görünmez en uzun etiket kutuyu sabit genişlikte tutar; yazı tipi ve dil ölçüyü kendiliğinden izler
                        Box {
                            Text(
                                "kern@fetch:~$ " + longestTabLabel(Tab.entries.map { it.label }) + "█",
                                style = promptStyle, maxLines = 1, softWrap = false, modifier = Modifier.alpha(0f),
                            )
                            PromptText(tabs[pager.currentPage].label, tabColor(tabs[pager.currentPage], Themes.current), motion, promptStyle)
                        }
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = L("Jump to page", "Sayfaya git"), tint = K.Accent)
                    }
                },
                bottomRight = {
                    IconButton(onClick = { settings = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = L("Settings", "Ayarlar"), tint = K.Dim)
                    }
                },
            )
            // Sensör dinleyicisi yalnızca sekme görünürken ve uygulama öndeyken açık
            // Kayıt, kaydırma bitince başlar: sayfalar arasında geçerken dinleyici açılıp kapanmasın
            var settled by remember { mutableIntStateOf(pager.currentPage) }
            // Sayfa ve kaydırma durumu birlikte izlenir: anında geçişte (animasyon kapalı) kaydırma bayrağı hiç true olmaz
            LaunchedEffect(pager) { snapshotFlow { pager.currentPage to pager.isScrollInProgress }.filter { !it.second }.collect { settled = it.first } }
            val onSensors = tabs[settled] == Tab.SENSORS
            // Ayrıntı kaplaması açıkken sekme dinleyicisi kapalı: ayrıntı kendi hızlı dinleyicisini açar
            val listen = onSensors && sensorsReady && SensorUi.open == null
            DisposableEffect(listen) {
                val lc = (ctx as ComponentActivity).lifecycle
                val obs = LifecycleEventObserver { _, e ->
                    if (e == Lifecycle.Event.ON_START) SensorLive.start(ctx) else if (e == Lifecycle.Event.ON_STOP) SensorLive.stop()
                }
                if (listen) lc.addObserver(obs)
                onDispose { lc.removeObserver(obs); SensorLive.stop() }
            }
            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 0) { page ->
                CompositionLocalProvider(LocalTabColor provides tabColor(tabs[page], Themes.current)) {
                when (tabs[page]) {
                    Tab.DASHBOARD -> BtopDashboard(open = openTab)
                    Tab.DEVICE -> SectionsPage(header = { Neofetch() }) { Info.device(it) }
                    Tab.SYSTEM -> SectionsPage(header = { SystemHero() }) { Info.system(it) }
                    Tab.CPU -> SectionsPage(header = { CpuHero() }) { Info.cpu() }
                    Tab.NETWORK -> SectionsPage(header = { NetworkHero() }) { Info.network(it) }
                    Tab.STORAGE -> SectionsPage(header = { StorageHero() }) { Info.storage(it) }
                    Tab.BATTERY -> BatteryPage()
                    Tab.DISPLAY -> SectionsPage(header = { DisplayHero() }) { Info.display(it) }
                    Tab.THERMAL -> SectionsPage(header = { TempHero() }) { Info.thermal(it) }
                    Tab.SENSORS -> {
                        LaunchedEffect(Unit) { if (!sensorsReady) { withContext(Dispatchers.Default) { Info.sensorList(ctx) }; sensorsReady = true } }
                        // Kaydırma bitmeden sayfa kurulmaz: geçiş akıcı kalır, bu sürede yükleme görünür
                        if (sensorsReady && settled == page) SectionsPage(share = Info.sensorList(ctx).isNotEmpty()) { Info.sensors(it) } // liste artık önbellekte
                        else LoadingBar(L("loading sensors", "sensörler yükleniyor"), Modifier.padding(16.dp))
                    }
                    Tab.SECURITY -> AuditPage(open = openTab)
                    Tab.APPS -> AppsPage()
                    Tab.TESTS -> TestsPage(onHistory = { history = true }) { shellCmd = it; tab = Tab.TESTS.name; shell = true }
                }
                }
            }
        }
    }
    SensorUi.open?.let { s -> ExpandFrom(Expand.source, onDismiss = { SensorUi.open = null }) { close -> SensorDetail(s, close) } }
    if (StorageMapUi.open) ExpandFrom(Expand.source, onDismiss = { StorageMapUi.open = false }) { close -> StorageMapScreen(close) }
    }
    }
}

/** İmleç kendi kapsamında yanıp söner: yalnızca bu küçük yazı yeniden kompoze olur, bütün ekran değil. */
@Composable
private fun PromptText(label: String, cursorColor: Color, motion: Boolean, style: TextStyle) {
    // Yarım saniye yanık, yarım saniye sönük; hareket kapalıysa sabit blok
    var on by remember { mutableStateOf(true) }
    if (motion) LaunchedEffect(Unit) { while (true) { delay(500); on = !on } }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = K.Ok)) { append("kern@fetch") }
            withStyle(SpanStyle(color = K.Dim)) { append(":~$ ") }
            append(label)
            withStyle(SpanStyle(color = cursorColor.copy(alpha = if (!motion || on) 1f else 0f))) { append("█") }
        },
        style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
    )
}

/** Kaydırılan sayfaların alt boşluğu. */
val BOTTOM_PAD = 16.dp

/** Menü satırı: grup başlığı (tab null) ya da ağaç dalıyla bir sekme. */
data class MenuRow(val text: String, val tab: Tab? = null, val branch: String = "")

/** Menü ağacı: grup etiketi, altında sekmeler; son sekme `└`, öbürleri `├`. */
fun menuRows(): List<MenuRow> = TAB_GROUPS.flatMap { (label, group) ->
    listOf(MenuRow(L(label.first, label.second))) + group.mapIndexed { i, t -> MenuRow(t.label, t, if (i == group.lastIndex) "└" else "├") }
}

/** Soldan açılan menü içeriği: sekme ağacı, ayraç, eylemler. */
@Composable
private fun MenuSheet(current: Tab, onTab: (Tab) -> Unit, onWidgets: () -> Unit, onSettings: () -> Unit, onPrivacy: () -> Unit) {
    ModalDrawerSheet(Modifier.width(260.dp), drawerShape = RectangleShape, drawerContainerColor = K.Surface) {
        Column(Modifier.fillMaxSize().border(1.dp, K.Line).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            menuRows().forEach { r ->
                val t = r.tab
                if (t == null) {
                    Text(r.text, style = monoBody.copy(color = K.Dim), modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
                } else {
                    val sel = t == current
                    val c = tabColor(t, Themes.current)
                    // Seçili: renk + `›` + soluk dolgu; renk tek başına anlam taşımasın
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).background(if (sel) c.copy(alpha = 0.18f) else Color.Transparent)
                            .selectable(sel, role = Role.Tab) { onTab(t) }.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(r.branch + (if (sel) " › " else "   ") + r.text, style = monoBody.copy(color = if (sel) c else K.Text, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal))
                    }
                }
            }
            Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(1.dp).background(K.Line))
            Column(Modifier.padding(horizontal = 16.dp)) {
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { Pill("+ widget", K.Accent, onClick = onWidgets) }
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { Pill("settings", K.Dim, onClick = onSettings) }
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { Pill("privacy", K.Dim, onClick = onPrivacy) }
            }
        }
    }
}

/** Test sekmesi: satıra dokununca terminal açılır ve komut orada çalışır. */
@Composable
private fun TestsPage(onHistory: () -> Unit, run: (String) -> Unit) {
    val ctx = LocalContext.current
    var reportDialog by remember { mutableStateOf(false) }
    if (reportDialog) ReportDialog { reportDialog = false }
    val side = sidePad()
    LazyColumn(contentPadding = PaddingValues(side, 16.dp, side, BOTTOM_PAD), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { Text(L("results show in the terminal and here", "sonuçlar terminalde ve burada görünür"), style = monoBody.copy(color = K.Dim)) }
        items(Tests.rows(ctx)) { (cmd, text) ->
            val off = text.endsWith(NONE_TAG)
            val all = cmd == "test all"
            val report = cmd == "report"
            val imei = cmd == "imei"
            val hist = cmd == "history"
            val last = Tests.TestResults.map[cmd.removePrefix("test ")]?.result?.kind
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp).border(1.dp, if (all) K.Accent else K.Line, K.Shape).background(K.Surface, K.Shape)
                    .clickable(role = Role.Button) {
                        if (report) reportDialog = true
                        else if (hist) onHistory()
                        else if (imei) { if (!openImeiDialer(ctx)) Toast.makeText(ctx, L("no dialer on this device", "bu cihazda çevirici yok"), Toast.LENGTH_SHORT).show() }
                        else run(cmd)
                    }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Çekirdek Icons'ta karşılığı olmadığından tek renkli glif
                // Sabit genişlikli kutu: yazılar her satırda aynı x'ten başlasın
                Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                    Text(if (all) "▶" else if (report) "≡" else if (imei) "#" else if (hist) "◷" else Tests.ALL.first { "test ${it.name}" == cmd }.glyph, style = monoBody.copy(fontFamily = K.JetBrains, color = if (off) K.Dim else K.Accent, fontSize = 22.sp))
                }
                Column(Modifier.weight(1f)) {
                    Text("$ $cmd", style = monoBody.copy(color = if (off) K.Dim else K.Ok, fontWeight = FontWeight.Bold))
                    Text(text.removePrefix(cmd.removePrefix("test ").padEnd(12)).trim(), style = monoBody.copy(color = K.Dim))
                }
                if (all || report || imei || hist) Text(if (all) "▶" else "›", style = monoBody.copy(color = K.Dim))
                else when (last) {
                    null -> Text("›", style = monoBody.copy(color = K.Dim))
                    Tests.Kind.PASS -> Text("PASS", style = monoBody.copy(color = K.Ok))
                    Tests.Kind.FAIL -> Text("FAIL", style = monoBody.copy(color = K.Crit))
                    else -> Text(last.name, style = monoBody.copy(color = K.Dim))
                }
            }
        }
    }
}

/** Saniyede bir yeniden okunan kart listesi. */
@Composable
private fun SectionsPage(header: (@Composable () -> Unit)? = null, share: Boolean = true, read: (Context) -> List<Section>) {
    val ctx = LocalContext.current
    var sections by remember { mutableStateOf<List<Section>?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            // Ayrıntı kaplaması açıkken alttaki sayfa okumasın
            if (SensorUi.open != null || StorageMapUi.open) { delay(250); continue }
            sections = withContext(Dispatchers.IO) { runCatching { read(ctx) }.getOrDefault(emptyList()) }
            delay(AppPrefs.liveMs)
        }
    }
    val list = sections?.ifEmpty { listOf(Section(L("No data", "Veri yok"), listOf(Row(L("nothing to show", "gösterilecek veri yok"), "")))) }
    if (list == null) {
        LoadingBar(modifier = Modifier.padding(16.dp))
        return
    }
    val shareItem: @Composable () -> Unit = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Pill(L("share", "paylaş"), K.Text) { shareReport(ctx, list) } } }
    Box(Modifier.fillMaxSize()) {
        if (LocalWindowWidth.current == WindowWidth.EXPANDED) {
            // Geniş ekranda iki sütun; başlık ve paylaş düğmesi tam satır
            val side = sidePad(1100.dp)
            LazyVerticalStaggeredGrid(
                StaggeredGridCells.Fixed(2), contentPadding = PaddingValues(side, 16.dp, side, BOTTOM_PAD),
                verticalItemSpacing = 12.dp, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                header?.let { item(span = StaggeredGridItemSpan.FullLine) { it() } }
                items(list) { SectionCard(it) }
                if (share) item(span = StaggeredGridItemSpan.FullLine) { shareItem() }
            }
        } else {
            val side = sidePad()
            LazyColumn(contentPadding = PaddingValues(side, 16.dp, side, BOTTOM_PAD), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                header?.let { item { it() } }
                items(list) { SectionCard(it) }
                // Yüzen düğme kartları kapatıyordu: listenin sonunda
                if (share) item { shareItem() }
            }
        }
    }
}

private fun batteryLevel(percent: Int) = when {
    percent < 20 -> Level.CRIT
    percent < 40 -> Level.WARN
    else -> Level.OK
}

@Composable
private fun Tile(modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().border(1.dp, K.Line).background(K.Surface).clickable(role = Role.Button, onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) { content() }
}

// ---- Pil ----------------------------------------------------------------------------------------

/** Pil sekmesi: büyük yüzde, son 1 dakikanın güç grafiği ve ayrıntılar. */
@Composable
private fun BatteryPage() {
    val ctx = LocalContext.current
    var battery by remember { mutableStateOf<Info.Battery?>(null) }
    var sections by remember { mutableStateOf<List<Section>>(emptyList()) }
    val power = remember { mutableStateListOf<Double>() }
    LaunchedEffect(Unit) {
        while (true) {
            withContext(Dispatchers.IO) {
                battery = Info.battery(ctx)
                sections = Info.batterySections(ctx)
            }
            battery?.powerW?.let { power += it; if (power.size > 40) power.removeAt(0) }
            delay(AppPrefs.liveMs)
        }
    }
    val b = battery ?: return
    // fillMaxSize: kısa içerik pager sayfasında dikey ortalanmasın
    val side = sidePad()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(side, 16.dp, side, BOTTOM_PAD), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { BatteryHero(b, power) }
        items(sections) { SectionCard(it) }
    }
}
