package com.pqctls

/**
 * Turns what a connection reported into a [PqcCompatibility].
 *
 * Only the negotiated group and the TLS version count. HTTP status, device model and library versions say nothing
 * about the key exchange, so they are never used. Anything not positively identified is [PqcCompatibility.UNKNOWN].
 */
internal object KeyExchangeClassifier {
    const val HYBRID_GROUP = "X25519MLKEM768"

    private val CLASSICAL_GROUPS = setOf(
        "X25519", "X448", "P-256", "P-384", "P-521", "FFDHE2048", "FFDHE3072", "FFDHE4096", "FFDHE6144", "FFDHE8192",
    )

    private val PRE_TLS13 = setOf("TLSV1.2", "TLSV1.1", "TLSV1", "SSLV3")

    data class Verdict(val compatibility: PqcCompatibility, val group: String?, val reason: String)

    fun classify(group: String?, tlsVersion: String?): Verdict {
        val canonical = group?.takeIf { it.isNotBlank() }?.let(::canonicalGroup)
        val tls = tlsVersion?.trim()?.uppercase()
        val preTls13 = tls in PRE_TLS13
        return when {
            canonical == HYBRID_GROUP && preTls13 ->
                Verdict(PqcCompatibility.UNKNOWN, canonical, "Hybrid group reported on $tlsVersion, which is inconsistent")
            canonical == HYBRID_GROUP ->
                Verdict(PqcCompatibility.COMPATIBLE, canonical, "Hybrid key exchange $HYBRID_GROUP negotiated")
            preTls13 ->
                Verdict(PqcCompatibility.NOT_COMPATIBLE, canonical, "$tlsVersion cannot use a post-quantum key exchange")
            canonical in CLASSICAL_GROUPS ->
                Verdict(PqcCompatibility.NOT_COMPATIBLE, canonical, "Fell back to classical key exchange $canonical")
            canonical == null ->
                Verdict(PqcCompatibility.UNKNOWN, null, "The key exchange was not reported")
            canonical.contains("KYBER") ->
                Verdict(PqcCompatibility.UNKNOWN, canonical, "Pre-standard draft Kyber group $canonical")
            else ->
                Verdict(PqcCompatibility.UNKNOWN, canonical, "Unrecognised key exchange $canonical")
        }
    }

    /** Maps the spellings used by BoringSSL, Cloudflare and the JDK to one name per group. */
    fun canonicalGroup(name: String): String = when (val n = name.trim().uppercase()) {
        "P256", "CURVEP256", "SECP256R1", "PRIME256V1" -> "P-256"
        "P384", "CURVEP384", "SECP384R1" -> "P-384"
        "P521", "CURVEP521", "SECP521R1" -> "P-521"
        else -> n
    }
}
