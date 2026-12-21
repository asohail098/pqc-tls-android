package com.pqctls

/**
 * The latest observation for one host.
 *
 * @property host lower-case host name, as used for lookups.
 * @property compatibility the result of the most recent connection to this host.
 * @property keyExchange the negotiated group as reported by Conscrypt, for example `X25519MLKEM768`; null if not known.
 * @property tlsVersion for example `TLSv1.3`; null if not known.
 * @property source which path produced the most recent observation; null if the host was never seen.
 * @property observedAtMillis wall-clock time of the most recent observation; null if the host was never seen.
 * @property reason one line explaining the result.
 * @property compatibleCount number of observed connections that were [PqcCompatibility.COMPATIBLE].
 * @property notCompatibleCount number of observed connections that were [PqcCompatibility.NOT_COMPATIBLE].
 * @property unknownCount number of observed connections that were [PqcCompatibility.UNKNOWN].
 */
data class HostStatus(
    val host: String,
    val compatibility: PqcCompatibility,
    val keyExchange: String?,
    val tlsVersion: String?,
    val source: Source?,
    val observedAtMillis: Long?,
    val reason: String,
    val compatibleCount: Int = 0,
    val notCompatibleCount: Int = 0,
    val unknownCount: Int = 0,
) {
    /** Where an observation came from. */
    enum class Source(val label: String) {
        /** A request made by an OkHttp (or Retrofit) client that has [PqcTls.interceptor]. */
        OKHTTP("OkHttp"),

        /** A request made through `HttpsURLConnection`, which includes Glide's default loader. */
        URL_CONNECTION("HttpsURLConnection"),

        /** A handshake-only check made by [PqcTls.probe]. */
        PROBE("Probe"),
    }

    /** True when different connections to this host had different results, for example behind mixed load balancers. */
    val isMixed: Boolean
        get() = listOf(compatibleCount, notCompatibleCount, unknownCount).count { it > 0 } > 1

    /** Total number of connections observed for this host. */
    val observationCount: Int
        get() = compatibleCount + notCompatibleCount + unknownCount

    internal companion object {
        fun notSeen(host: String) = HostStatus(
            host = host,
            compatibility = PqcCompatibility.UNKNOWN,
            keyExchange = null,
            tlsVersion = null,
            source = null,
            observedAtMillis = null,
            reason = "No connection to this host has been seen by the library",
        )
    }
}
