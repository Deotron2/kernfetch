package com.deotron.konsolwidget

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.focusable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import java.util.Date
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Mini kabuk: gerçek bir kabuk değil; komutlar uygulamanın okuduğu verilerle cevap verir.
 * Telefonda hiçbir şeyi değiştiremez (yalnızca okur).
 */
object Shell {
    private fun user(ctx: Context) = Brag.marketName(ctx).lowercase().replace(' ', '-')
    private fun p(ctx: Context) = ctx.getSharedPreferences("kabuk", Context.MODE_PRIVATE)

    /** Komut satırı başı. Kullanıcı `export PS1="..."` ile değiştirebilir: \u kullanıcı, \h makine, \w klasör. */
    fun prompt(ctx: Context): String = (p(ctx).getString("ps1", null) ?: "\\u@\\h:\\w$ ")
        .replace("\\u", user(ctx)).replace("\\h", "kern").replace("\\w", "~")

    val QUICK = listOf("help", "kernfetch", "watch top", "free -h", "df -h", "sensors", "battery", "note", "todo", "theme")

    /** Gizli komutlar: bulununca başarım sayılır. Anahtar, run() içindeki adla eşleşir. */
    val SECRETS = listOf("sudo", "rm -rf", "vim", "hack", "cat .secrets", "ping", "moo", "choo", "rain", "quote", "42", "sandwich")

    /** Eski adlarla kaydedilmiş başarımlar yeni adlara çevrilir, kayıp olmasın. */
    private val LEGACY_SECRETS = mapOf("cowsay" to "moo", "sl" to "choo", "cmatrix" to "rain", "fortune" to "quote")

    fun found(ctx: Context): Set<String> = (p(ctx).getStringSet("bulunan", null) ?: emptySet()).map { LEGACY_SECRETS[it] ?: it }.toSet()

    /** Gizli komut bulunduysa kaydeder; ilk kez bulunduysa tebrik satırı döner. */
    fun discover(ctx: Context, key: String): List<AnnotatedString> {
        val old = found(ctx)
        if (key in old) return emptyList()
        p(ctx).edit().putStringSet("bulunan", old + key).apply()
        return listOf(AnnotatedString("★ " + L("achievement unlocked", "başarım açıldı") + " (${old.size + 1}/${SECRETS.size})", SpanStyle(color = K.Warn)))
    }

    private fun list(ctx: Context, key: String): MutableList<String> =
        p(ctx).getString(key, null)?.split('\n')?.filter { it.isNotEmpty() }?.toMutableList() ?: mutableListOf()

    /** "note rm 2" gibi komutlardaki numaranın listedeki sırası (0'dan); yoksa ya da aralık dışındaysa null. */
    private fun pick(args: List<String>, items: List<String>) = args.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1..items.size }?.minus(1)

    private fun noSuch() = listOf(AnnotatedString(L("no such number", "böyle bir numara yok")))

    /** TAB ile tamamlanan komutlar (gizli komutlar bilerek yok: bulmak oyunun parçası). */
    val COMMANDS = listOf(
        "achievements", "battery", "clear", "date", "df", "echo", "exit", "export", "free", "help", "hostname", "kernfetch", "ls",
        "note", "ping", "pwd", "sensors", "theme", "todo", "top", "traceroute", "uname", "uptime", "watch", "whoami",
        "alias", "unalias", "history", "man", "test", "report", "reports", "imei", "clean", "audit", "du", "apps",
    )

    /** man/help <komut>: tek satırlık açıklamalar (yeni komut eklenince buraya da). */
    private val MAN get() = mapOf(
        "achievements" to L("list hidden commands found so far", "bulunan gizli komutları listeler"),
        "apps" to L("apps: apps with a launcher icon (read-only); apps sideload: outside a store; apps <name>: details", "apps: ana ekranda simgesi olan uygulamalar (yalnızca okur); apps sideload: mağaza dışı; apps <ad>: ayrıntı"),
        "audit" to L("audit [-v]: security audit (read-only); lists findings as [CRIT] [WARN] [INFO] [OK]; -v adds raw values", "audit [-v]: güvenlik denetimi (yalnızca okur); bulguları [CRIT] [WARN] [INFO] [OK] olarak listeler; -v ham değerleri de yazar"),
        "alias" to L("alias name=command: define a shortcut; alone: list", "alias ad=komut: kısayol tanımlar; çıplak: listeler"),
        "battery" to L("battery level, power and temperature", "pil seviyesi, güç ve sıcaklık"),
        "clear" to L("clear the screen", "ekranı temizler"),
        "clean" to L("clean ram: closes background apps, prints the measured gain; clean cache: clears our cache and opens the system cache window", "clean ram: arka plan uygulamalarını kapatır, ölçülen kazancı yazar; clean cache: kendi önbelleğimizi siler, sistem önbellek penceresini açar"),
        "date" to L("current date and time", "şimdiki tarih ve saat"),
        "df" to L("storage usage", "depolama kullanımı"),
        "du" to L("du: the 15 biggest storage users (app sizes only, never reads your files; other apps need usage access)", "du: depolamayı en çok kullanan 15 kalem (yalnızca uygulama boyutları, dosyalarınızı okumaz; diğer uygulamalar için kullanım erişimi gerekir)"),
        "echo" to L("print the text", "metni yazdırır"),
        "exit" to L("close the terminal", "terminali kapatır"),
        "export" to L("export PS1=... changes the prompt; export json prints the readings as JSON", "export PS1=... promptu değiştirir; export json ölçümleri JSON basar"),
        "free" to L("memory usage", "bellek kullanımı"),
        "help" to L("list commands; help <command> for details", "komutları listeler; help <komut> ayrıntı verir"),
        "history" to L("numbered command history; history -c clears it", "numaralı komut geçmişi; history -c siler"),
        "hostname" to L("machine name", "makine adı"),
        "kernfetch" to L("device summary with logo (alias: fetch)", "logolu cihaz özeti (takma ad: fetch)"),
        "ls" to L("list files", "dosyaları listeler"),
        "man" to L("man <command>: one-line manual", "man <komut>: tek satırlık kılavuz"),
                "note" to L("notes: note add <text>, note rm <n>, note clear", "notlar: note add <metin>, note rm <n>, note clear"),
        "ping" to L("ping [-c N] <host>: runs until ^C unless -c is given; needs Settings → Network tools", "ping [-c N] <host>: -c verilmezse ^C'ye kadar sürer; Ayarlar → Ağ araçları gerekir"),
        "pwd" to L("current directory", "bulunulan klasör"),
        "sensors" to L("temperature zones and hardware sensors", "ısı bölgeleri ve donanım sensörleri"),
        "theme" to L("list themes; theme set <name> changes it", "temaları listeler; theme set <ad> değiştirir"),
        "report" to L("report: print the phone check report; report share sends it to the share menu; report save <label> keeps it", "report: telefon kontrol raporunu basar; report share paylaşma menüsüne gönderir; report save <etiket> saklar"),
        "reports" to L("reports: list saved reports; reports rm <n> deletes one", "reports: kayıtlı raporları listeler; reports rm <n> birini siler"),
        "imei" to L("imei: opens the dialer with *#06# (Android hides the IMEI from apps)", "imei: çeviriciyi *#06# ile açar (Android IMEI'yi uygulamalara göstermez)"),
        "test" to L("test: list hardware tests; test <name> runs one, test all runs all", "test: donanım testlerini listeler; test <ad> birini, test all hepsini çalıştırır"),
        "todo" to L("to-do list: todo add <text>, todo done <n>, todo rm <n>", "yapılacaklar: todo add <metin>, todo done <n>, todo rm <n>"),
        "top" to L("CPU cores and memory", "çekirdekler ve bellek"),
        "traceroute" to L("traceroute <host>: needs Settings → Network tools", "traceroute <host>: Ayarlar → Ağ araçları gerekir"),
        "unalias" to L("unalias name: remove a shortcut", "unalias ad: kısayolu siler"),
        "uname" to L("system name; uname -a for details", "sistem adı; uname -a ayrıntı verir"),
        "uptime" to L("time since boot", "açılıştan beri geçen süre"),
        "watch" to L("watch top: live top (any command stops it)", "watch top: canlı top (herhangi bir komut durdurur)"),
        "whoami" to L("user name", "kullanıcı adı"),
    )

    /** TAB: tek aday varsa tamamlar; birden çoksa ortak başlangıcı tamamlar ve adayları da döndürür. */
    fun complete(input: String): Pair<String, List<String>> {
        if (' ' in input) return input to emptyList()
        val found = COMMANDS.filter { it.startsWith(input) }
        return when (found.size) {
            0 -> input to emptyList()
            1 -> "${found[0]} " to emptyList()
            else -> found.reduce { a, b -> a.commonPrefixWith(b) } to found
        }
    }

    /** Önceki komutlar (↑/↓ ile), bash geçmişi gibi kalıcı; son 50. */
    fun past(ctx: Context) = list(ctx, "gecmis")
    fun savePast(ctx: Context, past: List<String>) = save(ctx, "gecmis", past.takeLast(50))

    /** Terminal yazı boyutu (iki parmakla değişir). */
    fun fontSize(ctx: Context) = p(ctx).getFloat("yazi", 12f)
    fun setFontSize(ctx: Context, sp: Float) = p(ctx).edit().putFloat("yazi", sp).apply()

    private fun save(ctx: Context, key: String, items: List<String>) = p(ctx).edit().putString(key, items.joinToString("\n")).apply()

    /** Ağ araçları açıksa ve komut geçerliyse canlı çıktı (ping, traceroute); değilse null (run() açıklar). */
    fun net(ctx: Context, input: String): Flow<String>? {
        if (!AppPrefs.netTools(ctx) || '|' in input) return null // boru canlı komutta yok; run() uyarır
        val args = input.trim().split(Regex("\\s+"))
        return when (args[0]) {
            "ping" -> NetTools.pingArgs(args)?.let { (count, host) -> NetTools.ping(count, host) }
            "traceroute" -> args.getOrNull(1)?.takeIf { args.size == 2 && NetTools.validHost(it) }?.let { NetTools.traceroute(it) }
            else -> null
        }
    }

    /** Takma ad: ilk kelime tanımlıysa değeriyle değişir (tek seviye, döngü olmaz). */
    private fun expand(ctx: Context, input: String): String {
        val first = input.trim().substringBefore(' ')
        val value = list(ctx, "alias").firstOrNull { it.substringBefore('=') == first }?.substringAfter('=') ?: return input
        return value + input.trim().removePrefix(first)
    }

    private val LIVE = setOf("watch", "choo", "rain", "ping", "traceroute", "test", "clean", "du", "apps")

    /** test <ad> / test all ise çalıştırılacak testler; değilse null (run() listeler ya da hata verir). */
    fun tests(input: String): List<Tests.Test>? {
        val args = input.trim().split(Regex("\\s+"))
        if (args[0] != "test" || args.size != 2 || '|' in input) return null
        return if (args[1] == "all") Tests.ALL.filter { !it.heavy } else Tests.ALL.firstOrNull { it.name == args[1] }?.let { listOf(it) }
    }

    /** Borudan sonraki komut (grep, head, tail, wc -l) satırları düz metin üzerinden süzer; geçersizse null. */
    private fun pipe(lines: List<AnnotatedString>, cmd: String): List<AnnotatedString>? {
        val a = cmd.trim().split(Regex("\\s+"))
        val n = if (a.size == 1) 10 else if (a.size == 3 && a[1] == "-n") a[2].toIntOrNull()?.takeIf { it >= 0 } else null
        return when (a[0]) {
            "grep" -> cmd.trim().substringAfter(' ', "").trim('"', '\'').takeIf { it.isNotEmpty() }?.let { pat -> lines.filter { pat in it.text } }
            "head" -> n?.let { lines.take(it) }
            "tail" -> n?.let { lines.takeLast(it) }
            "wc" -> if (a.drop(1) == listOf("-l")) listOf(AnnotatedString("${lines.size}")) else null
            else -> null
        }
    }

    /** Komutu çalıştırır, çıktı satırlarını döndürür. clear, exit ve canlı komutlar (watch, choo, rain) çağıran tarafından ele alınır. */
    fun run(ctx: Context, input: String): List<AnnotatedString> {
        // shortcut: '|' tırnak içinde de bölünür (echo "a|b"), gerekirse tırnak ayrıştırıcı yazılır
        val parts = expand(ctx, input).split('|')
        val first = parts[0].trim().substringBefore(' ')
        if (parts.size > 1 && first in LIVE) return listOf(AnnotatedString(L("pipes do not work with live commands ($first)", "boru canlı komutlarla çalışmaz ($first)"), SpanStyle(color = K.Warn)))
        return parts.drop(1).fold(exec(ctx, parts[0])) { acc, cmd ->
            pipe(acc, cmd) ?: return listOf(AnnotatedString("pipe: " + L("bad command", "geçersiz komut") + " '${cmd.trim()}' (grep <text>, head [-n N], tail [-n N], wc -l)", SpanStyle(color = K.Warn)))
        }
    }

    private fun exec(ctx: Context, input: String): List<AnnotatedString> {
        val args = input.trim().split(Regex("\\s+"))
        val rest = input.trim().substringAfter(' ', "")
        val plain: (String) -> List<AnnotatedString> = { text -> text.lines().map { AnnotatedString(it) } }
        return when (args[0]) {
            "" -> emptyList()
            "help", "man" -> if (args.size > 1) plain(MAN[args[1]]?.let { "${args[1]}: $it" } ?: "No manual entry for ${args[1]}")
            else if (args[0] == "man") plain(L("usage: man <command>", "kullanım: man <komut>"))
            else plain(
                L("commands", "komutlar") + ":\n" +
                    "  kernfetch  free -h  df -h  top  watch top  sensors\n" +
                    "  battery  uptime  uname -a  whoami  date  echo\n" +
                    "  ping  traceroute" + (if (AppPrefs.netTools(ctx)) "" else L("  (off: Settings → Network tools)", "  (kapalı: Ayarlar → Ağ araçları)")) + "\n" +
                    "  note  todo  theme  export PS1=  export json  achievements\n" +
                    "  clean ram  clean cache  du  apps\n" +
                    "  test  (test <name> | test all)  report  (report share | report save <label>)  reports  imei  audit\n" +
                    "  alias  unalias  history  man  (cmd | grep x | head -n 5 | tail | wc -l)\n" +
                    "  clear  exit\n" +
                    L("Some commands are hidden. Find them.", "Bazı komutlar gizli. Bul onları."),
            )
            "audit" -> {
                val found = audit(AuditInput.read(ctx), java.time.LocalDate.now()).also { TrustCache.save(ctx, it) }
                // Renk ve etiket birlikte; dar ekran için 40 karakterde böl
                fun wrap(s: String, c: androidx.compose.ui.graphics.Color? = null) = s.chunked(40).map { AnnotatedString(it, c?.let { col -> SpanStyle(color = col) } ?: SpanStyle()) }
                listOf(AnnotatedString(auditSummary(found))) + found.flatMap { f ->
                    wrap("[${f.severity.word()}] ${f.title}", f.severity.color()) +
                        (if (f.severity == Severity.OK) emptyList() else (if (f.why.isEmpty()) emptyList() else wrap("  " + f.why)) + (if (f.fix.isEmpty()) emptyList() else wrap("  -> " + f.fix))) +
                        (if ("-v" in args && f.raw != null) wrap("  = " + f.raw) else emptyList())
                }.filter { it.isNotEmpty() }
            }
            "reports" -> {
                val recs = ReportStore.list(ctx)
                if (args.getOrNull(1) == "rm") {
                    val r = args.getOrNull(2)?.toIntOrNull()?.let { recs.getOrNull(it - 1) }
                    if (r == null) noSuch() else { ReportStore.delete(ctx, r.id); plain("reports: " + L("deleted", "silindi")) }
                } else if (recs.isEmpty()) plain(L("no saved reports yet", "henüz kayıtlı rapor yok"))
                else recs.mapIndexed { i, r ->
                    val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(r.id))
                    AnnotatedString("${i + 1}  ${r.label.ifEmpty { r.model }}  $stamp  ${r.summary}".take(40))
                }
            }
            "report" -> {
                val text = phoneReport(ctx)
                if (args.getOrNull(1) == "save") {
                    val rec = ReportStore.save(ctx, rest.removePrefix("save"), text)
                    plain("saved: " + rec.label)
                } else if (args.size == 2 && args[1] == "share") { shareText(ctx, text); plain("report: " + L("shared", "paylaşıldı")) }
                else text.lines().flatMap { it.chunked(40).ifEmpty { listOf("") } }.map { AnnotatedString(it) } // dar ekran: 40 karakterde böl
            }
            // clean ram / clean cache terminalde (execute) arka plan iş parçacığında çalışır; buraya yalnızca yanlış kullanım gelir
            "clean" -> plain(L("usage: clean ram | clean cache", "kullanım: clean ram | clean cache"))
            "apps" -> plain(L("apps: runs in the terminal only", "apps: yalnızca terminalde çalışır"))
            "du" -> plain(L("du: runs in the terminal only", "du: yalnızca terminalde çalışır")) // asıl iş execute'ta, arka planda
            "imei" -> {
                openImeiDialer(ctx)
                plain(L("IMEI: dial *#06# (Android hides it from apps)", "IMEI: *#06# tuşla (Android uygulamalara göstermez)"))
            }
            "test" -> if (args.size == 1) Tests.listing(ctx).map { AnnotatedString(it) } else plain("test: " + L("unknown test", "bilinmeyen test") + ": $rest")
            "alias" -> {
                val aliases = list(ctx, "alias")
                if (args.size == 1) aliases.map { AnnotatedString("alias " + it) }
                else {
                    val name = rest.substringBefore('=').trim()
                    val value = rest.substringAfter('=', "").trim().trim('"', '\'')
                    if (name.isEmpty() || ' ' in name || '|' in name || name == "alias" || value.isEmpty()) plain(L("usage: alias name=command", "kullanım: alias ad=komut"))
                    else { save(ctx, "alias", aliases.filter { it.substringBefore('=') != name } + "$name=$value"); plain(L("saved", "kaydedildi")) }
                }
            }
            "unalias" -> {
                val aliases = list(ctx, "alias")
                if (args.size == 2 && aliases.any { it.substringBefore('=') == args[1] }) { save(ctx, "alias", aliases.filter { it.substringBefore('=') != args[1] }); plain(L("removed", "silindi")) }
                else plain(L("usage: unalias name", "kullanım: unalias ad") + if (args.size == 2) ": ${args[1]}: " + L("not found", "bulunamadı") else "")
            }
            "history" -> if (args.getOrNull(1) == "-c") { save(ctx, "gecmis", emptyList()); emptyList() }
            else past(ctx).mapIndexed { i, c -> AnnotatedString("%3d  %s".format(i + 1, c)) }
            "kernfetch", "fetch" -> kernfetch(ctx)
            "free" -> free(ctx)
            "df" -> df()
            "top" -> top(ctx)
            "sensors" -> sensors(ctx)
            "battery", "acpi" -> plain(Info.battery(ctx)?.let { b ->
                "Battery 0: ${b.status}, ${b.percent}%" + (b.powerW?.let { ", %.1f W".format(it) } ?: "") + (b.tempC?.let { ", " + tempText(ctx, it, 1) } ?: "")
            } ?: "No battery")
            "uptime" -> plain(uptime())
            "uname" -> plain(
                if (args.getOrNull(1) == "-a") "Linux ${user(ctx)} ${System.getProperty("os.version")} #1 SMP PREEMPT ${System.getProperty("os.arch")} Android"
                else "Linux",
            )
            "whoami" -> plain(user(ctx))
            "hostname" -> plain("kern")
            "date" -> plain(Date().toString())
            "echo" -> plain(rest)
            "pwd" -> plain("/home/${user(ctx)}")
            "ls" -> plain("Documents  Downloads  Pictures  .secrets")

            // Notlar ve yapılacaklar: yalnızca bu telefonda saklanır
            "note" -> {
                val notes = list(ctx, "not")
                when (args.getOrNull(1)) {
                    "add" -> { notes += rest.substringAfter("add").trim(); save(ctx, "not", notes); plain(L("saved", "kaydedildi")) }
                    "rm" -> pick(args, notes)?.let { notes.removeAt(it); save(ctx, "not", notes); plain(L("removed", "silindi")) } ?: noSuch()
                    "clear" -> { save(ctx, "not", emptyList()); plain(L("cleared", "temizlendi")) }
                    else -> if (notes.isEmpty()) plain(L("no notes. usage: note add <text>", "not yok. kullanım: note add <metin>"))
                    else notes.mapIndexed { i, n -> AnnotatedString("%2d  %s".format(i + 1, n)) }
                }
            }
            "todo" -> {
                val todos = list(ctx, "yapilacak")
                when (args.getOrNull(1)) {
                    "add" -> { todos += "0" + rest.substringAfter("add").trim(); save(ctx, "yapilacak", todos); plain(L("added", "eklendi")) }
                    "done" -> pick(args, todos)?.let { todos[it] = "1" + todos[it].drop(1); save(ctx, "yapilacak", todos); plain("✓") } ?: noSuch()
                    "rm" -> pick(args, todos)?.let { todos.removeAt(it); save(ctx, "yapilacak", todos); plain(L("removed", "silindi")) } ?: noSuch()
                    else -> if (todos.isEmpty()) plain(L("nothing to do. usage: todo add <text>, todo done <n>", "yapılacak yok. kullanım: todo add <metin>, todo done <n>"))
                    else todos.mapIndexed { i, td ->
                        val done = td.startsWith("1")
                        AnnotatedString("%2d  [%s] %s".format(i + 1, if (done) "x" else " ", td.drop(1)), SpanStyle(color = if (done) K.Dim else K.Text))
                    }
                }
            }

            // Görünüm
            "theme" -> when (args.getOrNull(1)) {
                "set" -> if (Themes.set(ctx, args.getOrNull(2) ?: "")) plain(L("theme changed", "tema değişti")) else plain("theme: ${args.getOrNull(2) ?: ""}: " + L("not found", "bulunamadı"))
                else -> Themes.list(ctx).map { AnnotatedString((if (it == Themes.current) "* " else "  ") + it.id, SpanStyle(color = Color(it.accent))) } +
                    plain(L("usage: theme set <name>", "kullanım: theme set <ad>"))
            }
            "export" -> {
                val value = rest.substringAfter("PS1=", "").trim().trim('"', '\'')
                if (rest == "json") plain(PhoneCollector(ctx).collect().toString(2))
                else if (value.isEmpty()) plain("""usage: export PS1="\u@\h:\w$ "  |  export json""")
                else { p(ctx).edit().putString("ps1", if (value.endsWith(" ")) value else "$value ").apply(); plain(L("prompt changed", "prompt değişti")) }
            }
            "achievements" -> {
                val f = found(ctx)
                listOf(AnnotatedString(L("hidden commands found", "bulunan gizli komutlar") + ": ${f.size}/${SECRETS.size}", SpanStyle(color = K.Warn))) +
                    SECRETS.map { AnnotatedString(if (it in f) "  ★ $it" else "  ? " + "?".repeat(it.length), SpanStyle(color = if (it in f) K.Ok else K.Dim)) }
            }

            // Gizli komutlar
            "sudo" -> if (rest == "make me a sandwich") {
                Themes.unlock(ctx, "phosphor")
                plain(L("Okay.\nPhosphor theme unlocked: theme set phosphor", "Tamam.\nPhosphor teması açıldı: theme set phosphor")) + discover(ctx, "sandwich")
            } else plain("${user(ctx)} is not in the sudoers file. This incident will be reported.") + discover(ctx, "sudo")
            "rm" -> if ("-rf" in args) plain("rm: it is dangerous to operate recursively on '/'\nrm: use --no-preserve-root to override this failsafe") + discover(ctx, "rm -rf")
            else plain("rm: Permission denied")
            "vim", "vi", "nano" -> plain(L("Opened. Now try to exit. (Hint: you can't.)", "Açıldı. Şimdi çıkmayı dene. (İpucu: çıkamazsın.)")) + discover(ctx, "vim")
            // Geçerli komut ve ağ araçları açıksa ShellPage net() ile canlı çalıştırır; buraya yalnızca hata düşer
            "ping", "traceroute" -> plain(
                "${args[0]}: " + if (!AppPrefs.netTools(ctx)) L("network tools are off. Turn them on in Settings → Network tools.", "ağ araçları kapalı. Ayarlar → Ağ araçları'ndan aç.")
                else if (args[0] == "ping") "usage: ping [-c N] <host>" else "usage: traceroute <host>",
            ) + discover(ctx, "ping")
            "hack" -> plain(L("Access granted. Just kidding.", "Erişim verildi. Şaka şaka.")) + discover(ctx, "hack")
            "cat" -> if (args.getOrNull(1) == ".secrets") plain(L("nice try. hint: sudo make me a sandwich", "iyi deneme. ipucu: sudo make me a sandwich")) + discover(ctx, "cat .secrets")
            else plain("cat: ${args.getOrNull(1) ?: ""}: Permission denied")
            "moo" -> moo(rest.ifEmpty { "moo" }) + discover(ctx, "moo")
            "quote" -> plain(FORTUNES.random()) + discover(ctx, "quote")
            "42" -> plain(L("The answer to life, the universe and everything.", "Hayatın, evrenin ve her şeyin cevabı.")) + discover(ctx, "42")
            else -> plain("sh: ${args[0]}: command not found")
        }
    }

    /** moo: metni söyleyen küçük yaratık. */
    private fun moo(text: String): List<AnnotatedString> = listOf(
        " " + "_".repeat(text.length + 2),
        "< $text >",
        " " + "-".repeat(text.length + 2),
        "      \\  .-\"\"-.",
        "       \\ |o  o|",
        "         '-==-'",
        "         /|  |\\",
    ).map { AnnotatedString(it) }

    private val FORTUNES get() = listOf(
        L("It works on my machine.", "Benim makinemde çalışıyor."),
        L("There is no place like 127.0.0.1", "127.0.0.1 gibisi yok."),
        L("Have you tried turning it off and on again?", "Kapatıp açmayı denedin mi?"),
        L("Real programmers count from 0.", "Gerçek yazılımcılar 0'dan sayar."),
        L("A bug is just an undocumented feature.", "Hata dediğin belgelenmemiş bir özelliktir."),
        L("Weekend plans: git push --force", "Hafta sonu planı: git push --force"),
        L("Commit early, commit often.", "Erken commit'le, sık commit'le."),
        L("Your phone is cooler than your CPU.", "Telefonun işlemcinden daha serin."),
    )

    /** choo: soldan geçen küçük uzay mekiği (bir kare). offset: mekiğin sol kenarı. */
    fun trainFrame(offset: Int, width: Int = 40): List<AnnotatedString> = listOf(
        "     ___         ",
        " ___/ o \\___     ",
        "<___________>==> ",
        "   '-'   '-'     ",
    ).map { row ->
        val line = " ".repeat(maxOf(offset, 0)) + row.drop(maxOf(-offset, 0))
        AnnotatedString(line.take(width).padEnd(width))
    }

    /** rain: rastgele yeşil karakter sağanağı (bir kare). */
    fun matrixFrame(rows: Int = 12, width: Int = 40): List<AnnotatedString> {
        val chars = "ｱｲｳｴｵｶｷｸｹｺ0123456789ABCDEF"
        return (0 until rows).map {
            AnnotatedString((0 until width).map { if (Math.random() < 0.55) chars.random() else ' ' }.joinToString(""), SpanStyle(color = Color(0xFF00FF41)))
        }
    }

    private fun kernfetch(ctx: Context): List<AnnotatedString> {
        val logo = brandLogo()
        val mem = Info.memory(ctx)
        val battery = Info.battery(ctx)
        val up = SystemClock.elapsedRealtime() / 1000
        val user = user(ctx)
        val info = listOf(
            AnnotatedString(user, SpanStyle(color = K.Accent)),
            AnnotatedString("-".repeat(user.length.coerceAtMost(18)), SpanStyle(color = K.Dim)),
        ) + listOf(
            "OS" to "Android ${Build.VERSION.RELEASE} ${Info.androidName()}",
            "Host" to Brag.marketName(ctx),
            "Kernel" to (System.getProperty("os.version")?.substringBefore('-') ?: "-"),
            "Uptime" to "%dh %dm".format(up / 3600, up % 3600 / 60),
            "CPU" to Brag.chip().name,
            "Memory" to "%.1f / %.1f GiB".format((mem.total - mem.available) / 1073741824.0, mem.total / 1073741824.0),
            "Battery" to (battery?.let { "${it.percent}%" } ?: "-"),
        ).map { (k, v) ->
            buildAnnotatedString {
                withStyle(SpanStyle(color = K.Accent)) { append("$k: ") }
                append(v)
            }
        }
        val rows = maxOf(logo.lines.size, info.size)
        val lines = (0 until rows).map { i ->
            buildAnnotatedString {
                withStyle(SpanStyle(color = Color(logo.color))) { append(logo.lines.getOrNull(i) ?: " ".repeat(logo.width)) }
                append("  ")
                info.getOrNull(i)?.let { append(it) }
            }
        }
        // Renk paleti: kernfetch'in sonundaki bloklar
        val palette = PALETTE.map { row -> buildAnnotatedString { row.forEach { withStyle(SpanStyle(color = it)) { append("███") } } } }
        return lines + AnnotatedString("") + palette
    }

    private fun gib(bytes: Long) = "%.1fG".format(bytes / 1073741824.0)

    private fun free(ctx: Context): List<AnnotatedString> {
        val m = Info.memory(ctx)
        return listOf(
            "%-7s%9s%9s%9s%9s".format("", "total", "used", "free", "cached"),
            "%-7s%9s%9s%9s%9s".format("Mem:", gib(m.total), gib(m.total - m.available), gib(m.available), gib(m.cached)),
            "%-7s%9s%9s%9s".format("Swap:", gib(m.swapTotal), gib(m.swapTotal - m.swapFree), gib(m.swapFree)),
        ).map { AnnotatedString(it) }
    }

    private fun df(): List<AnnotatedString> {
        val s = Info.storageStats()
        val used = s.total - s.available
        return listOf(
            "%-11s%6s%6s%6s%5s".format("Filesystem", "Size", "Used", "Avail", "Use%"),
            "%-11s%6s%6s%6s%5s".format("/data", "%.0fG".format(s.total / 1e9), "%.0fG".format(used / 1e9), "%.0fG".format(s.available / 1e9), "${used * 100 / s.total.coerceAtLeast(1)}%"), // depolama okunamazsa sıfıra bölme olmasın
        ).map { AnnotatedString(it) }
    }

    private fun top(ctx: Context): List<AnnotatedString> {
        val m = Info.memory(ctx)
        val header = AnnotatedString("top - ${uptime()}", SpanStyle(color = K.Dim))
        val cores = Info.cores().map { c ->
            val pct = if (c.currentMhz != null && (c.maxMhz ?: 0) > 0) c.currentMhz * 100.0 / c.maxMhz!! else 0.0
            buildAnnotatedString {
                append("cpu%-2d ".format(c.index))
                val filled = (pct / 10).toInt().coerceIn(0, 10)
                withStyle(SpanStyle(color = level(pct, 70.0, 95.0).color())) { append("|".repeat(filled)) }
                withStyle(SpanStyle(color = K.Line)) { append(".".repeat(10 - filled)) }
                append("  %4s MHz".format(c.currentMhz?.toString() ?: "-"))
            }
        }
        val mem = AnnotatedString("MiB Mem: %.0f total, %.0f used, %.0f avail".format(m.total / 1048576.0, (m.total - m.available) / 1048576.0, m.available / 1048576.0))
        return listOf(header) + cores + mem
    }

    private fun sensors(ctx: Context): List<AnnotatedString> {
        val zones = Info.thermalZones()
        val hw = Info.sensorList(ctx).map { AnnotatedString("${it.name} (${it.type})".take(40)) }
        if (zones.isEmpty() && hw.isEmpty()) return listOf(AnnotatedString(L("No sensors found!", "Sensör bulunamadı")))
        return zones.take(16).map { (name, c) ->
            buildAnnotatedString {
                append("%-18s ".format(name.take(18)))
                withStyle(SpanStyle(color = level(c, 45.0, 55.0).color())) { append((if (c >= 0) "+" else "") + tempText(ctx, c, 1)) }
            }
        } + hw
    }

    private fun uptime(): String {
        val s = SystemClock.elapsedRealtime() / 1000
        return "%s up %d:%02d".format(java.text.SimpleDateFormat("HH:mm:ss").format(Date()), s / 3600, s % 3600 / 60)
    }
}

/**
 * Terminal düğmesi: her temada aynı siyah (temayla değişmez, terminal olduğu hemen anlaşılsın), içinde ">_".
 * Başlık ızgarasının sağ üstünde durur. Görsel 34dp: üst satır yüksekliği (başlık yazısı ~35dp) değişmesin;
 * dokunma alanı KonsolTheme'deki 48dp ile genişler.
 */
@Composable
fun TerminalButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val edge = Color(0xFF5A5A5A)
    Box(
        modifier.size(34.dp).background(Color.Black).border(1.dp, edge, K.Shape)
            .semantics { contentDescription = L("Open terminal", "Terminali aç") }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(">_", style = monoBody.copy(color = Color(0xFF1CDC9A), fontWeight = FontWeight.Bold, fontSize = 15.sp), maxLines = 1, softWrap = false)
    }
}

/** Kabuk ekranı: geçmiş, komut satırı ve sık komut kısayolları. */
@Composable
fun ShellPage(onExit: () -> Unit, start: String? = null) {
    val ctx = LocalContext.current
    var prompt by remember { mutableStateOf(Shell.prompt(ctx)) }
    val history = remember { mutableStateListOf<AnnotatedString>() }
    var input by remember { mutableStateOf(TextFieldValue("")) }
    val past = remember { Shell.past(ctx) }
    var pos by remember { mutableIntStateOf(-1) } // ↑/↓ ile gezilen geçmiş sırası; -1: yeni satır
    var size by remember { mutableFloatStateOf(Shell.fontSize(ctx)) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    var live by remember { mutableStateOf<Job?>(null) } // watch, choo, rain: canlı güncellenen çıktı
    var busy by remember { mutableStateOf(false) } // canlı iş sürerken komut satırı gizlenir (isActive'i Compose izleyemez)
    var refocus by remember { mutableStateOf(false) } // iş bitince komut satırı odağı geri alsın
    var asking by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) } // test y/n sorusu; doluyken çipler yerine [ y ] [ n ]
    var fullscreen by remember { mutableStateOf<Pair<ScreenKind, CompletableDeferred<String?>>?>(null) } // ekran/dokunma testi katmanı
    var grabKeys by remember { mutableStateOf(false) } // yalnızca volume testinde ses tuşlarını tüketir
    val volumeKeys = remember { Channel<Int>(Channel.UNLIMITED) }
    var externalActive by remember { mutableStateOf(false) } // kamera/kaydedici testi: uygulama durur ama iş sürmeli
    var result by remember { mutableStateOf<CompletableDeferred<Int?>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result?.complete(it.resultCode) }
    var liveAt = -1 // test canlı bloğunun history'deki başlangıcı
    val io = remember {
        object : Tests.Io {
            // Satırlar sarmadığı için test metinleri 40 karaktere bölünür
            override fun print(line: String) { NetTools.pack(line.split(" "), " ", 40).forEach { history += AnnotatedString(it) } }
            override suspend fun ask(question: String): Boolean {
                print("$question [y/n]")
                val d = CompletableDeferred<Boolean>()
                asking = d
                try { return d.await() } finally { asking = null } // ^C işi iptal edince de kalkar
            }
            override suspend fun fullscreen(kind: ScreenKind): String? {
                val d = CompletableDeferred<String?>()
                fullscreen = kind to d
                try { return d.await() } finally { fullscreen = null } // ^C işi iptal edince katman kapanır
            }
            override suspend fun launch(intent: Intent): Int? {
                val d = CompletableDeferred<Int?>()
                result = d
                externalActive = true // dış etkinlik öne geçince ON_STOP testi iptal etmesin
                try {
                    try { launcher.launch(intent) } catch (e: ActivityNotFoundException) { return null }
                    return d.await()
                } finally { externalActive = false; result = null }
            }
            override fun live(lines: List<String>) {
                if (liveAt < 0 || liveAt > history.size) liveAt = history.size
                while (history.size > liveAt) history.removeAt(history.size - 1)
                lines.forEach { history += AnnotatedString(it) }
            }
            override val keys = volumeKeys
            override fun grabKeys(on: Boolean) { grabKeys = on }
            override suspend fun lineDelay() { if (Motion.enabled(ctx)) kotlinx.coroutines.delay(50) }
        }
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Arka plana geçince canlı iş (özellikle test: fener, ses) kalmasın
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (!externalActive) live?.cancel() }
    fun promptText() = buildAnnotatedString { withStyle(SpanStyle(color = K.Ok)) { append(prompt) } }

    fun startLive(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) {
        busy = true
        refocus = true
        val job = scope.launch(block = block)
        live = job
        // Eski iş yeni başlayanın ardından biterse busy'yi sıfırlamasın
        job.invokeOnCompletion { if (live === job) busy = false }
    }

    /** Son çıktı bloğunu her karede yenileyerek oynatır; yeni bir komut yazılınca durur. */
    fun animate(frames: Int?, delayMs: Long, frame: (Int) -> List<AnnotatedString>, after: List<AnnotatedString> = emptyList()) {
        startLive {
            val start = history.size
            var i = 0
            if (!Motion.enabled(ctx)) { // hareket yok: sonsuz akış ilk karede, sonlu olan son karede durur
                history += frame(if (frames == null) 0 else frames - 1)
                history += after
                return@startLive
            }
            while (frames == null || i < frames) {
                val lines = frame(i)
                while (history.size > start) history.removeAt(history.size - 1)
                history += lines
                i++
                kotlinx.coroutines.delay(delayMs)
            }
            history += after
        }
    }

    fun set(text: String) { input = TextFieldValue(text, TextRange(text.length)) } // imleç sonda

    fun execute(command: String) {
        live?.cancel()
        if (command.isNotBlank() && past.lastOrNull() != command) {
            past += command
            Shell.savePast(ctx, past)
        }
        pos = -1
        history += buildAnnotatedString { append(promptText()); append(command) }
        if (command.trim() == "history -c") past.clear() // run() kalıcı geçmişi sildi; bellekteki kopya geri yazmasın
        when (command.trim()) {
            "clear" -> history.clear()
            "exit", "logout" -> onExit()
            "watch top" -> animate(null, AppPrefs.liveMs, { Shell.run(ctx, "top") + AnnotatedString(L("(press ^C to stop)", "(durdurmak için ^C)"), SpanStyle(color = K.Dim)) })
            "clean ram", "clean cache" -> startLive {
                val ram = command.trim() == "clean ram"
                val line = withContext(Dispatchers.IO) {
                    if (ram) Cleaner.freedText(Cleaner.cleanRam(ctx).freed)
                    else Cleaner.freedText(Cleaner.cleanOwnCache(ctx), own = true).also { Cleaner.openSystemCache(ctx) }
                }
                history += AnnotatedString(line)
            }
            "du" -> startLive {
                val at = history.size
                history += AnnotatedString("du: …")
                val d = withContext(Dispatchers.IO) { StorageMap.load(ctx, hasUsageAccess(ctx)) { n, t -> history[at] = AnnotatedString("du: $n/$t") } }
                history.removeAt(at)
                StorageMap.duLines(d, hasUsageAccess(ctx)).forEach { history += AnnotatedString(it) }
            }
            "choo" -> animate(56, 70, { Shell.trainFrame(40 - it) }, Shell.discover(ctx, "choo"))
            "rain" -> animate(40, 90, { Shell.matrixFrame() }, Shell.discover(ctx, "rain"))
            else -> if (command.trim().substringBefore(' ') == "apps") startLive {
                val at = history.size
                history += AnnotatedString("apps: …")
                val l = withContext(Dispatchers.IO) { Apps.scan(ctx) { n, t -> history[at] = AnnotatedString("apps: $n/$t") } }
                history.removeAt(at)
                Apps.lines(l, command.trim().substringAfter(' ', "").trim()).forEach { (t, s) ->
                    t.chunked(40).forEach { history += AnnotatedString(it, s?.let { sv -> SpanStyle(color = sv.color()) } ?: SpanStyle()) }
                }
            } else Shell.tests(command)?.let { tests -> liveAt = -1; startLive {
                haptics.tick()
                Tests.execute(ctx, tests, io)
                // İptalde (^C) buraya gelinmez; bitince: hata varsa REJECT, yoksa CONFIRM
                val kinds = tests.mapNotNull { Tests.TestResults.map[it.name]?.result?.kind }
                if (Tests.Kind.FAIL in kinds) haptics.reject() else if (Tests.Kind.PASS in kinds) haptics.confirm()
            } } ?: Shell.net(ctx, command)?.let { net ->
                history += Shell.discover(ctx, "ping")
                startLive {
                    net.collect {
                        history += AnnotatedString(it)
                        // Sınırsız ping'de geçmiş sonsuz büyümesin
                        if (history.size > 2000) history.removeRange(0, history.size - 2000)
                    }
                }
            } ?: run {
                history += Shell.run(ctx, command)
                prompt = Shell.prompt(ctx) // export PS1 sonrası
            }
        }
        set("")
    }

    /** Klavyenin üstündeki tuşlar (Termux'taki gibi). */
    fun key(k: String) {
        when (k) {
            "TAB" -> {
                val (text, options) = Shell.complete(input.text)
                if (options.isNotEmpty()) history += AnnotatedString(options.joinToString("  "))
                set(text)
            }
            "↑" -> if (past.isNotEmpty()) {
                pos = if (pos == -1) past.lastIndex else maxOf(pos - 1, 0)
                set(past[pos])
            }
            "↓" -> if (pos != -1) {
                pos++
                if (pos > past.lastIndex) { pos = -1; set("") } else set(past[pos])
            }
            "^C" -> {
                if (live?.isActive == true) {
                    live?.cancel()
                    history += AnnotatedString("^C")
                } else {
                    history += buildAnnotatedString { append(promptText()); append(input.text + "^C") }
                }
                pos = -1
                set("")
            }
            else -> {
                val sel = input.selection
                input = TextFieldValue(input.text.replaceRange(sel.min, sel.max, k), TextRange(sel.min + k.length))
            }
        }
    }

    LaunchedEffect(Unit) {
        if (history.isEmpty()) history += buildAnnotatedString {
            append(L("Type ", "Kullanabileceğin komutları görmek için "))
            withStyle(SpanStyle(color = K.Accent, fontWeight = FontWeight.Bold)) { append("help") }
            append(L(" to see the commands you can use.", " yaz."))
        }
    }
    LaunchedEffect(start) { start?.let { execute(it) } } // Test sekmesinden gelen komut
    LaunchedEffect(history.size) { if (history.isNotEmpty()) list.animateScrollToItem(1) } // komut satırı görünsün

    val mono = monoBody.copy(fontSize = size.sp, lineHeight = (size * 1.33f).sp)
    val fixed = monoBody.copy(fontSize = 12.sp)
    Box(Modifier.fillMaxSize()) { // girinti korunuyor: fark küçük kalsın
    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
                // Yalnızca tek dokunuş: uzun basış ve sürükleme (seçim, kaydırma) onTap'e düşmez
                detectTapGestures(onTap = {
                    if (!busy) runCatching { focus.requestFocus(); keyboard?.show() } // satır ekranda değilse sessizce geç
                })
            }.pointerInput(Unit) {
                // İki parmakla yazı boyutu (Termux gibi); tek parmakla kaydırmaya karışmaz
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var zoomed = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            size = (size * event.calculateZoom()).coerceIn(8f, 24f)
                            event.changes.forEach { it.consume() }
                            zoomed = true
                        }
                    } while (event.changes.any { it.pressed })
                    if (zoomed) Shell.setFontSize(ctx, size)
                }
            },
            state = list,
            contentPadding = PaddingValues(12.dp),
        ) {
            // Tek blok: uzun basınca birden çok satır seçilip kopyalanabilsin
            item { SelectionContainer { Column { history.forEach { Text(glyphSafe(it), style = mono, softWrap = false) } } } }
            if (!busy) item {
                LaunchedEffect(Unit) {
                    if (refocus) { refocus = false; runCatching { focus.requestFocus(); keyboard?.show() } }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(promptText(), style = mono)
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        singleLine = true,
                        textStyle = mono,
                        cursorBrush = SolidColor(K.Text),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { execute(input.text) }),
                        // Fiziksel klavyede Ctrl+C metin alanı kopyalamadan önce yakalanır
                        modifier = Modifier.weight(1f).semantics { contentDescription = L("Command input", "Komut girişi") }.focusRequester(focus).onPreviewKeyEvent {
                            val ctrlC = it.type == KeyEventType.KeyDown && it.isCtrlPressed && it.key == Key.C
                            if (ctrlC) key("^C")
                            ctrlC
                        },
                    )
                }
            }
        }
        if (grabKeys) {
            val keyFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { keyFocus.requestFocus() }
            Box(Modifier.size(1.dp).focusRequester(keyFocus).focusable().onPreviewKeyEvent {
                val vol = it.key == Key.VolumeUp || it.key == Key.VolumeDown
                if (vol && it.type == KeyEventType.KeyDown) volumeKeys.trySend(if (it.key == Key.VolumeUp) android.view.KeyEvent.KEYCODE_VOLUME_UP else android.view.KeyEvent.KEYCODE_VOLUME_DOWN)
                vol
            })
        }
        // Telefonda yazmak zahmetli: sık komutlar tek dokunuşla; test sorusu varken y/n
        if (asking != null) Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("y" to true, "n" to false).forEach { (label, answer) ->
                Bracket(label, K.Accent, style = fixed) { asking?.complete(answer) }
            }
        } else LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(Shell.QUICK) { cmd ->
                Bracket(cmd, K.Accent, style = fixed) { execute(cmd) }
            }
        }
        Row(Modifier.fillMaxWidth().background(K.Surface).padding(4.dp)) {
            listOf("TAB", "↑", "↓", "-", "^C").forEach { k ->
                Text(
                    k,
                    style = fixed.copy(fontFamily = K.JetBrains, fontSize = 14.sp, textAlign = TextAlign.Center),
                    modifier = Modifier.weight(1f).clip(K.Shape).clickable(role = Role.Button) { key(k) }.padding(vertical = 10.dp),
                )
            }
        }
    }
    fullscreen?.let { (k, f) -> DisplayTest(k) { f.complete(it) } }
    }
}

/**
 * Linux açılışı gibi tam ekran: uygulamanın gerçekten okuduğu her şey (çekirdekler, sıcaklık sensörleri,
 * bellek, depolama, pil, ekran) satır satır "[  OK  ]" ile listelenir. Dokununca geçilir.
 */
@Composable
fun BootScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val lines = remember { mutableStateListOf<AnnotatedString>() }
    val list = rememberLazyListState()
    // Üst sınır: sensör okuması yavaş olsa ya da satır çok olsa da açılış en fazla 1 saniye
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1000)
        onDone()
    }
    LaunchedEffect(Unit) {
        val all = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { bootLines(ctx) }
        val step = (700L / all.size.coerceAtLeast(1)).coerceAtMost(60)
        all.forEach {
            lines += it
            list.scrollToItem(lines.size - 1)
            kotlinx.coroutines.delay(step)
        }
        kotlinx.coroutines.delay(200)
        onDone()
    }
    LazyColumn(
        Modifier.fillMaxSize().background(K.Bg).clickable(onClick = onDone).padding(horizontal = 10.dp),
        state = list,
        contentPadding = PaddingValues(top = 40.dp, bottom = 24.dp),
    ) {
        items(lines.size) { Text(lines[it], style = monoBody.copy(fontSize = 11.sp, lineHeight = 15.sp), softWrap = false) }
    }
}

private fun bootLines(ctx: Context): List<AnnotatedString> {
    fun ok(text: String) = buildAnnotatedString {
        append("[  ")
        withStyle(SpanStyle(color = K.Ok)) { append("OK") }
        append("  ] ")
        append(text)
    }
    fun info(text: String) = AnnotatedString(text, SpanStyle(color = K.Dim))
    val out = mutableListOf<AnnotatedString>()
    val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
    out += info("Kernfetch $version (${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"})")
    out += info("Linux ${System.getProperty("os.version")}")
    out += info("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Brag.marketName(ctx)}")
    out += AnnotatedString("")
    val chip = Brag.chip()
    val cores = Info.cores()
    out += ok("Detected ${chip.name}, ${cores.size} cores")
    cores.forEach { c -> out += ok("Probed cpu${c.index}: ${c.currentMhz ?: "-"} MHz (max ${c.maxMhz ?: "-"} MHz)") }
    val zones = Info.thermalZones()
    out += ok("Started thermal-monitor.service")
    zones.forEach { (name, temp) -> out += ok("Read sensor %s: %s".format(name, tempText(ctx, temp, 1))) }
    val mem = Info.memory(ctx)
    out += ok("Memory: %.1f GiB total, %.1f GiB available".format(mem.total / 1073741824.0, mem.available / 1073741824.0))
    if (mem.swapTotal > 0) out += ok("Activated swap /dev/zram0 (%.1f GiB)".format(mem.swapTotal / 1073741824.0))
    val disk = Info.storageStats()
    out += ok("Mounted /data (%.0f GB, %.0f GB free)".format(disk.total / 1e9, disk.available / 1e9))
    Info.battery(ctx)?.let { b ->
        out += ok("Started battery.service: ${b.percent}%, ${b.status}" + (b.tempC?.let { ", " + tempText(ctx, it, 1) } ?: ""))
    }
    runCatching { Info.screen(ctx) }.getOrNull()?.let { s ->
        out += ok("Display ${s.height}x${s.width} @ ${s.current} Hz (%.2f\")".format(s.inches))
    }
    out += ok(if (AppPrefs.netTools(ctx)) "Reached target network.target" else "Reached target network-offline.target")
    out += ok("Started kernfetch.service")
    out += AnnotatedString("")
    out += info("kern login: automatic")
    return out
}
