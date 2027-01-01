package com.deotron.konsolwidget

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec

// Donanım kanıtı: AndroidKeyStore anahtar attestation'ı. Telefonun beyanıyla karşılaştırılır; ağ yok, anahtar hemen silinir.

/** Seviye: Software/TEE/StrongBox. Yamalar YYYYMM ya da YYYYMMDD. rootPinned her zaman false: kök Google'a sabitlenmiyor. */
data class Attestation(
    val level: String, val deviceLocked: Boolean?, val bootState: String?,
    val osPatch: Int?, val vendorPatch: Int?, val bootPatch: Int?,
    val chainLen: Int = 0, val rootPinned: Boolean = false,
) {
    fun raw() = "attest level=$level locked=$deviceLocked bootState=$bootState osPatch=$osPatch vendorPatch=$vendorPatch bootPatch=$bootPatch chain=$chainLen rootPinned=$rootPinned"
}

object Attest {
    private const val OID = "1.3.6.1.4.1.11129.2.1.17"
    private const val ALIAS = "kernfetch_attest"

    /** Ana iş parçacığında çağrılmaz. Okunamazsa ya da zincir doğrulanamazsa null: bulgu uydurulmaz. */
    fun read(): Attestation? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        try {
            val chain = generate(ks, strongBox = Build.VERSION.SDK_INT >= 28) ?: generate(ks, false) ?: return null
            // Her sertifika bir üsttekiyle imzalı ve tarihi geçerli; kök yalnızca kendi kendine imzalı mı diye bakılır
            for (c in chain) c.checkValidity()
            for (n in 0 until chain.size - 1) chain[n].verify(chain[n + 1].publicKey)
            chain.last().verify(chain.last().publicKey)
            val ext = chain[0].getExtensionValue(OID) ?: return null
            val inner = Der.tlv(ext, 0) // OCTET STRING sargısı
            parse(ext.copyOfRange(inner.cs, inner.ce))?.copy(chainLen = chain.size)
        } finally {
            runCatching { ks.deleteEntry(ALIAS) }
        }
    }.getOrNull()

    private fun generate(ks: KeyStore, strongBox: Boolean): List<X509Certificate>? = runCatching {
        ks.deleteEntry(ALIAS)
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setAttestationChallenge(ByteArray(16).also { SecureRandom().nextBytes(it) })
            .apply { if (strongBox && Build.VERSION.SDK_INT >= 28) setIsStrongBoxBacked(true) }
            .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply { initialize(spec) }.generateKeyPair()
        ks.getCertificateChain(ALIAS).map { it as X509Certificate }.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /**
     * KeyDescription DER: SEQUENCE { sürüm, attestationSecurityLevel, kmVersion, kmSecurityLevel, challenge, uniqueId,
     * softwareEnforced, teeEnforced }. AuthorizationList alanları [n] EXPLICIT; 704 rootOfTrust, 706 osPatch, 718 vendor, 719 boot.
     */
    fun parse(der: ByteArray): Attestation? = runCatching {
        val kids = Der.children(der, Der.tlv(der, 0))
        if (kids.size < 8) return null
        val level = when (Der.int(der, kids[1])) { 0L -> "Software"; 1L -> "TEE"; 2L -> "StrongBox"; else -> return null }
        val lists = listOf(kids[7], kids[6]).map { Der.children(der, it) } // önce tee, sonra yazılım
        fun field(tag: Int) = lists.firstNotNullOfOrNull { l -> l.firstOrNull { it.cls == 2 && it.tag == tag } }
        fun patch(tag: Int) = field(tag)?.let { Der.int(der, Der.tlv(der, it.cs)).toInt() }
        val rot = field(704)?.let { Der.children(der, Der.tlv(der, it.cs)) }
        Attestation(
            level,
            deviceLocked = rot?.getOrNull(1)?.let { der[it.cs] != 0.toByte() },
            bootState = rot?.getOrNull(2)?.let { arrayOf("Verified", "SelfSigned", "Unverified", "Failed").getOrNull(Der.int(der, it).toInt()) },
            osPatch = patch(706), vendorPatch = patch(718), bootPatch = patch(719),
        )
    }.getOrNull()
}

/** Asgari DER okuyucu: yalnızca etiket/uzunluk/içerik. cs..ce içerik aralığı. */
object Der {
    class Tlv(val cls: Int, val tag: Int, val cs: Int, val ce: Int)

    fun tlv(b: ByteArray, p0: Int): Tlv {
        var p = p0
        val first = b[p++].toInt() and 0xFF
        var tag = first and 0x1F
        if (tag == 0x1F) { // yüksek etiket numarası: base-128
            tag = 0
            do { val x = b[p++].toInt() and 0xFF; tag = tag shl 7 or (x and 0x7F) } while (x and 0x80 != 0)
        }
        var len = b[p++].toInt() and 0xFF
        if (len and 0x80 != 0) {
            val n = len and 0x7F
            require(n in 1..3)
            len = 0
            repeat(n) { len = len shl 8 or (b[p++].toInt() and 0xFF) }
        }
        require(p + len <= b.size)
        return Tlv(first shr 6, tag, p, p + len)
    }

    fun children(b: ByteArray, t: Tlv): List<Tlv> {
        val out = mutableListOf<Tlv>()
        var p = t.cs
        while (p < t.ce) { val c = tlv(b, p); out += c; p = c.ce }
        return out
    }

    /** INTEGER / ENUMERATED (işaretli, büyük-endian). */
    fun int(b: ByteArray, t: Tlv): Long {
        require(t.ce - t.cs in 1..8)
        var v = if (b[t.cs] < 0) -1L else 0L
        for (n in t.cs until t.ce) v = v shl 8 or (b[n].toLong() and 0xFF)
        return v
    }
}
