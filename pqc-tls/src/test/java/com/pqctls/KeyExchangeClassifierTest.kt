package com.pqctls

import com.pqctls.PqcCompatibility.COMPATIBLE
import com.pqctls.PqcCompatibility.NOT_COMPATIBLE
import com.pqctls.PqcCompatibility.UNKNOWN
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyExchangeClassifierTest {
    private fun classify(group: String?, tls: String? = "TLSv1.3") = KeyExchangeClassifier.classify(group, tls).compatibility

    @Test
    fun hybridGroupIsCompatible() {
        assertEquals(COMPATIBLE, classify("X25519MLKEM768"))
        assertEquals(COMPATIBLE, classify("x25519mlkem768"))
        assertEquals(COMPATIBLE, classify("X25519MLKEM768", tls = null))
    }

    @Test
    fun classicalGroupsAreNotCompatible() {
        listOf("X25519", "x25519", "P-256", "CurveP256", "secp256r1", "prime256v1", "P-384", "P-521", "X448", "FFDHE2048")
            .forEach { assertEquals(it, NOT_COMPATIBLE, classify(it)) }
    }

    @Test
    fun tls12IsNotCompatibleWhateverTheGroup() {
        listOf(null, "X25519", "P-256").forEach { assertEquals(it.toString(), NOT_COMPATIBLE, classify(it, "TLSv1.2")) }
        assertEquals(NOT_COMPATIBLE, classify(null, "TLSv1"))
    }

    /** Never guess: anything not positively identified must be unknown, and never compatible. */
    @Test
    fun missingOrUnrecognisedGroupIsUnknown() {
        listOf(null, "", "  ", "none", "MLKEM1024", "SomethingNew", "X25519Kyber768Draft00")
            .forEach { assertEquals(it.toString(), UNKNOWN, classify(it)) }
        assertEquals(UNKNOWN, classify(null, tls = null))
    }

    @Test
    fun hybridGroupOnTls12IsInconsistentAndUnknown() {
        assertEquals(UNKNOWN, classify("X25519MLKEM768", "TLSv1.2"))
    }

    @Test
    fun reasonsNameTheGroup() {
        assertEquals(
            "Fell back to classical key exchange X25519",
            KeyExchangeClassifier.classify("X25519", "TLSv1.3").reason,
        )
        assertEquals("P-256", KeyExchangeClassifier.classify("secp256r1", "TLSv1.3").group)
    }
}
