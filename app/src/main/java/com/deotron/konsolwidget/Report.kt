package com.deotron.konsolwidget

import android.content.Context
import java.text.DateFormat
import java.util.Date

/** Telefon kontrol raporu (saf): sonuçlar (ad → PASS/FAIL/SKIP/TIMEOUT; null = çalışmadı), sonra bölümler. */
fun reportText(header: String, results: List<Pair<String, String?>>, sections: List<Section>): String {
    fun count(kind: String) = results.count { it.second?.startsWith(kind) == true }
    val failed = count("FAIL") + count("TIMEOUT")
    val notRun = results.count { it.second == null }
    val ran = results.size - notRun
    val verdict = if (ran == 0) "no tests run" else if (failed > 0) "check failed tests" else "ok"
    val tests = listOf("# tests") + results.map { (n, k) -> n.padEnd(13) + (k ?: "not run") } +
        "${count("PASS")} passed, $failed failed, ${count("SKIP")} skipped, $notRun not run" + "verdict: $verdict"
    return (listOf(header, tests.joinToString("\n")) + sections.filter { it.rows.isNotEmpty() }.map { sectionText(it) }).joinToString("\n\n")
}

/** Bu cihazın raporu: son test sonuçları, pil, güvenlik ve cihaz. */
fun phoneReport(ctx: Context): String {
    val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    val header = "Kernfetch $version phone check — ${Brag.marketName(ctx)} — ${DateFormat.getDateTimeInstance().format(Date())}"
    val results = Tests.ALL.map { t ->
        val e = Tests.TestResults.map[t.name]
        // not varsa parantez içinde
        t.name to e?.let { it.result.kind.name + if (it.result.note.isEmpty()) "" else " (${it.result.note})" }
    }
    val security = listOf(Info.securityLock(ctx))
    fun tag(tag: String, s: List<Section>) = listOf(Section("# $tag", s.flatMap { it.rows }))
    val found = audit(AuditInput.read(ctx), java.time.LocalDate.now())
    val bad = found.filter { it.severity >= Severity.WARN }.map { Row("[${it.severity.word()}]", it.title) }
    return reportText(header, results, tag("battery", Info.batterySections(ctx)) + tag("security", security) + tag("device", Info.device(ctx).take(1)) +
        Section("# " + L("security audit", "güvenlik denetimi"), listOf(Row(L("summary", "özet"), auditSummary(found))) + bad))
}
