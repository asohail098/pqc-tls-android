package com.pqctls

import android.util.Log
import org.conscrypt.Conscrypt
import java.net.Socket
import java.util.Collections
import java.util.WeakHashMap
import javax.net.ssl.SSLSocket

/** Reads the negotiated key exchange from a finished TLS connection and records it, once per connection. */
internal class TlsObserver(private val store: HostStatusStore) {
    private val seen: MutableMap<Socket, Boolean> = Collections.synchronizedMap(WeakHashMap())

    /**
     * Must only be called after the handshake has finished. Never throws: a failure here must not break the app's
     * request, so it is logged and null is returned.
     */
    fun observe(socket: SSLSocket, hostHint: String?, source: HostStatus.Source): HostStatus? = try {
        if (seen.put(socket, true) != null) {
            null
        } else {
            val session = socket.session
            val tlsVersion = session?.protocol?.takeUnless { it.equals("NONE", ignoreCase = true) }
            val conscrypt = Conscrypt.isConscrypt(socket)
            val host = hostHint
                ?: (if (conscrypt) Conscrypt.getHostname(socket) else null)
                ?: session?.peerHost
            when {
                host.isNullOrBlank() -> null
                conscrypt -> store.record(host, Conscrypt.getGroupName(socket), tlsVersion, source)
                else -> store.record(host, null, tlsVersion, source, unknownReason = NOT_CONSCRYPT)
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "Could not read the key exchange of a connection", e)
        null
    }

    companion object {
        private const val TAG = "PqcTls"
        const val NOT_CONSCRYPT =
            "The connection was not made by the bundled Conscrypt, so its key exchange cannot be read. " +
                "Call PqcTls.install() before any network request."
    }
}
