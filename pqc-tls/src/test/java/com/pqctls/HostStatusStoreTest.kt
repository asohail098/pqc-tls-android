package com.pqctls

import com.pqctls.HostStatus.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostStatusStoreTest {
    private var now = 1_000L
    private val store = HostStatusStore { now }

    @Test
    fun unseenHostIsUnknown() {
        val status = store.get("api.example.com")
        assertEquals(PqcCompatibility.UNKNOWN, status.compatibility)
        assertNull(status.source)
        assertEquals(0, status.observationCount)
    }

    @Test
    fun hostNamesAreNormalised() {
        store.record("API.Example.com.", "X25519MLKEM768", "TLSv1.3", Source.OKHTTP)
        assertEquals(PqcCompatibility.COMPATIBLE, store.get("api.example.com").compatibility)
        assertEquals(setOf("api.example.com"), store.statuses.value.keys)
    }

    @Test
    fun latestConnectionWinsAndCountsAreKept() {
        store.record("a.example", "X25519MLKEM768", "TLSv1.3", Source.OKHTTP)
        now = 2_000L
        store.record("a.example", "X25519", "TLSv1.3", Source.URL_CONNECTION)
        val status = store.get("a.example")
        assertEquals(PqcCompatibility.NOT_COMPATIBLE, status.compatibility)
        assertEquals("X25519", status.keyExchange)
        assertEquals(Source.URL_CONNECTION, status.source)
        assertEquals(2_000L, status.observedAtMillis)
        assertEquals(1, status.compatibleCount)
        assertEquals(1, status.notCompatibleCount)
        assertTrue(status.isMixed)
    }

    @Test
    fun unknownReasonIsUsedOnlyWhenTheResultIsUnknown() {
        val unknown = store.record("a.example", null, "TLSv1.3", Source.OKHTTP, unknownReason = "not readable")
        assertEquals(PqcCompatibility.UNKNOWN, unknown.compatibility)
        assertEquals("not readable", unknown.reason)

        val tls12 = store.record("b.example", null, "TLSv1.2", Source.OKHTTP, unknownReason = "not readable")
        assertEquals(PqcCompatibility.NOT_COMPATIBLE, tls12.compatibility)
        assertEquals("TLSv1.2 cannot use a post-quantum key exchange", tls12.reason)
    }

    @Test
    fun consistentHostIsNotMixed() {
        repeat(3) { store.record("a.example", "X25519MLKEM768", "TLSv1.3", Source.OKHTTP) }
        assertFalse(store.get("a.example").isMixed)
        assertEquals(3, store.get("a.example").compatibleCount)
    }

    @Test
    fun clearForgetsEverything() {
        store.record("a.example", "X25519", "TLSv1.3", Source.PROBE)
        store.clear()
        assertTrue(store.statuses.value.isEmpty())
    }

    @Test
    fun concurrentRecordsAreAllCounted() {
        val threads = (1..8).map {
            Thread { repeat(500) { store.record("a.example", "X25519MLKEM768", "TLSv1.3", Source.OKHTTP) } }
        }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)
        assertEquals(4_000, store.get("a.example").compatibleCount)
    }
}
