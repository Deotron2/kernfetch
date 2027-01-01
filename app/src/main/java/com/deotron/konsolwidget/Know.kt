package com.deotron.konsolwidget

/** "Bilmeye değer" kartları: statik bilgi, telefondan okunmaz. title/body L() ile seçilir. */
class KnowCard(val id: String, val title: String, val body: String)

fun knowCards(): List<KnowCard> = listOf(
    KnowCard("face", L("2D face unlock is a weak class", "2B yüz tanıma zayıf sınıftır"),
        L("Most phones unlock the face with the front camera only, which is not rated strong. A photo or video of you may fool some of them. Fingerprint or PIN is the safer choice for banking.",
            "Çoğu telefon yüzü yalnızca ön kamerayla tanır ve bu güçlü sınıf sayılmaz. Bazılarını fotoğrafın ya da videon kandırabilir. Bankacılık için parmak izi ya da PIN daha güvenlidir.")),
    KnowCard("sms", L("SMS codes and SIM swap", "SMS kodu ve SIM değiştirme"),
        L("Whoever takes over your number (SIM swap) receives your SMS codes. Where an app offers it, an authenticator app (TOTP) or a passkey is a stronger second step than SMS.",
            "Numaranı ele geçiren (SIM değiştirme) SMS kodlarını alır. Uygulama sunuyorsa doğrulayıcı uygulama (TOTP) ya da passkey, SMS'ten güçlü bir ikinci adımdır.")),
    KnowCard("otp", L("Codes in notifications", "Bildirimde görünen kodlar"),
        L("A code shown on the lock screen can be read by anyone nearby, and apps with notification access can read it too. Hiding sensitive content on the lock screen and limiting notification access reduces this.",
            "Kilit ekranında görünen kodu yakındaki herkes okuyabilir; bildirim erişimi olan uygulamalar da okuyabilir. Kilit ekranında hassas içeriği gizlemek ve bildirim erişimini sınırlamak bunu azaltır.")),
    KnowCard("clip", L("Passwords on the clipboard", "Panodaki parolalar"),
        L("Apps can read the clipboard while they are in use. Android 13 and later clear copied passwords after a while, but older versions keep them. Prefer autofill from a password manager over copy and paste.",
            "Uygulamalar kullanımdayken panoyu okuyabilir. Android 13 ve sonrası kopyalanan parolaları bir süre sonra temizler, eski sürümler tutar. Kopyala-yapıştır yerine parola yöneticisinin otomatik doldurmasını tercih et.")),
    KnowCard("a11y", L("Accessibility abuse and sideloading", "Erişilebilirlik kötüye kullanımı ve yan yükleme"),
        L("An accessibility service can read the screen and tap for you, which malware abuses. Android 13 and later add “restricted settings” for apps installed outside a store; allow it only for apps you trust.",
            "Erişilebilirlik servisi ekranı okuyup senin yerine dokunabilir, kötü yazılımlar bunu kötüye kullanır. Android 13 ve sonrası mağaza dışı uygulamalar için “kısıtlı ayarlar” getirir; yalnızca güvendiğin uygulamaya izin ver.")),
    KnowCard("overlay", L("Drawing over other apps (tapjacking)", "Ekran üstü çizim (tapjacking)"),
        L("An app allowed to draw over others can cover a button with a fake one, so you tap something else. Check which apps have this permission in the Apps tab or in settings, and remove it where unneeded.",
            "Diğer uygulamaların üstüne çizebilen bir uygulama düğmeyi sahtesiyle örtebilir, sen başka bir şeye dokunursun. Bu izne sahip uygulamalara ayarlardan bak, gereksizse kaldır.")),
    KnowCard("wifi", L("Public Wi-Fi", "Kamu Wi-Fi'ı"),
        L("On an open network, others nearby may watch or alter traffic that is not encrypted, and a fake hotspot can copy a real name. Prefer mobile data or a VPN you trust for anything sensitive.",
            "Açık ağda yakındakiler şifrelenmemiş trafiği izleyebilir ya da değiştirebilir; sahte erişim noktası gerçek adı taklit edebilir. Hassas işlerde mobil veri ya da güvendiğin bir VPN tercih et.")),
    KnowCard("radio", L("Fake cell towers and SS7", "Sahte baz istasyonu ve SS7"),
        L("This app cannot detect fake base stations or attacks on the carrier network (SS7); this is information only. On Android 12 and later you can turn off “Allow 2G” to avoid the weakest radio link.",
            "Bu uygulama sahte baz istasyonunu ya da operatör ağındaki (SS7) saldırıları tespit edemez; yalnızca bilgidir. Android 12 ve sonrasında “2G’ye izin ver” kapatılarak en zayıf radyo bağlantısından kaçınılabilir.")),
    KnowCard("smartlock", L("Smart Lock trusted places", "Smart Lock güvenilir yerler"),
        L("Trusted places or devices can keep the phone unlocked, so it may stay open for anyone who picks it up there. This app cannot read that setting; check it in Security settings.",
            "Güvenilir yer ya da cihazlar telefonu açık tutabilir; orada eline alan herkes için açık kalabilir. Bu uygulama o ayarı okuyamaz; Güvenlik ayarlarından kendin bak.")),
)

/** Bulgudaki kartı olan kartlar en üste (ikinci değer: senin telefonunda). OK bulgular saymaz. */
fun knowOrder(found: List<Finding>, cards: List<KnowCard> = knowCards()): List<Pair<KnowCard, Boolean>> {
    val mine = found.filter { it.severity != Severity.OK }.mapNotNull { it.card }.toSet()
    return cards.map { it to (it.id in mine) }.sortedByDescending { it.second } // kararlı: kalan sıra korunur
}
