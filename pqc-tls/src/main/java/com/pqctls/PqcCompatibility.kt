package com.pqctls

/** The key exchange a host's TLS connection used, as far as this library could see it. */
enum class PqcCompatibility(val label: String) {
    /** The hybrid post-quantum group X25519MLKEM768 was negotiated. */
    COMPATIBLE("PQC compatible"),

    /** The connection fell back to a classical key exchange, for example X25519, or used TLS 1.2 or older. */
    NOT_COMPATIBLE("Not compatible"),

    /**
     * The key exchange could not be determined: no connection was seen, it was made by another TLS stack
     * (WebView, Cronet, an SDK with its own stack), or the group was missing or unrecognised.
     * Never treat this as compatible.
     */
    UNKNOWN("Unknown"),
}
