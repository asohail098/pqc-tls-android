package com.pqctls

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Keeps the latest result per host. Safe to call from any thread. */
internal class HostStatusStore(private val clock: () -> Long = System::currentTimeMillis) {
    private val state = MutableStateFlow<Map<String, HostStatus>>(emptyMap())

    val statuses: StateFlow<Map<String, HostStatus>> = state.asStateFlow()

    /** Records one connection. [unknownReason] replaces the classifier's reason when the result is unknown. */
    fun record(
        host: String,
        group: String?,
        tlsVersion: String?,
        source: HostStatus.Source,
        unknownReason: String? = null,
    ): HostStatus {
        val key = normalize(host)
        val verdict = KeyExchangeClassifier.classify(group, tlsVersion)
        val reason = if (verdict.compatibility == PqcCompatibility.UNKNOWN && unknownReason != null) {
            unknownReason
        } else {
            verdict.reason
        }
        var recorded: HostStatus? = null
        state.update { map ->
            val previous = map[key]
            val next = HostStatus(
                host = key,
                compatibility = verdict.compatibility,
                keyExchange = verdict.group,
                tlsVersion = tlsVersion,
                source = source,
                observedAtMillis = clock(),
                reason = reason,
                compatibleCount = (previous?.compatibleCount ?: 0) +
                    if (verdict.compatibility == PqcCompatibility.COMPATIBLE) 1 else 0,
                notCompatibleCount = (previous?.notCompatibleCount ?: 0) +
                    if (verdict.compatibility == PqcCompatibility.NOT_COMPATIBLE) 1 else 0,
                unknownCount = (previous?.unknownCount ?: 0) +
                    if (verdict.compatibility == PqcCompatibility.UNKNOWN) 1 else 0,
            )
            recorded = next
            map + (key to next)
        }
        return recorded!!
    }

    fun get(host: String): HostStatus = normalize(host).let { state.value[it] ?: HostStatus.notSeen(it) }

    fun clear() {
        state.value = emptyMap()
    }

    companion object {
        fun normalize(host: String): String =
            host.trim().removePrefix("[").removeSuffix("]").trimEnd('.').lowercase()
    }
}
