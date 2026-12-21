package com.pqctls

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import org.conscrypt.Conscrypt
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.Security
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Post-quantum TLS for Android apps.
 *
 * 1. Call [install] as the first line of `Application.onCreate()`. OkHttp, Retrofit and `HttpsURLConnection`
 *    then offer the hybrid key exchange X25519MLKEM768 on Android 5 and later.
 * 2. Add [interceptor] to each `OkHttpClient` whose connections should be reported.
 * 3. Read [status] or collect [statuses] to show each host's result in the app's own UI.
 *
 * Certificate validation is unchanged: the platform's own trust manager, including the app's network security
 * config, still checks every certificate.
 */
object PqcTls {
    private const val TAG = "PqcTls"

    private val store = HostStatusStore()
    private val observer = TlsObserver(store)

    @Volatile
    private var installedContext: SSLContext? = null

    /** This library's version. */
    @JvmStatic
    val version: String = BuildConfig.VERSION

    /** The bundled Conscrypt version, for example `2.10.0`. */
    @JvmStatic
    val conscryptVersion: String
        get() = Conscrypt.version().let { "${it.major()}.${it.minor()}.${it.patch()}" }

    /** True after [install] has run. */
    @JvmStatic
    val isInstalled: Boolean
        get() = installedContext != null

    /** Every host seen so far, keyed by lower-case host name. Updates on each new connection. */
    @JvmStatic
    val statuses: StateFlow<Map<String, HostStatus>>
        get() = store.statuses

    /**
     * Makes the bundled Conscrypt the app's first security provider and starts recording `HttpsURLConnection`
     * handshakes. Call it once, before any network request; later calls do nothing.
     *
     * A connection opened before this call keeps the platform TLS stack, and its result is reported as unknown.
     */
    @JvmStatic
    @Synchronized
    fun install() {
        if (installedContext != null) return

        // Without its own trust manager, Conscrypt leaves certificate checks to the platform, which also
        // applies the app's network security config (pins, custom CAs, cleartext rules).
        val provider = Conscrypt.newProviderBuilder().provideTrustManager(false).build()
        if (Security.insertProviderAt(provider, 1) == -1) {
            Log.w(TAG, "A security provider named ${provider.name} was already installed and was kept")
        }
        val first = Security.getProviders().firstOrNull()
        if (first == null || !Conscrypt.isConscrypt(first)) {
            Log.w(TAG, "Conscrypt is not the first security provider (${first?.name}); PQC may not be offered")
        }

        val context = SSLContext.getInstance("TLS", provider).apply { init(null, arrayOf(platformTrustManager()), null) }
        HttpsURLConnection.setDefaultSSLSocketFactory(ObservingSSLSocketFactory(context.socketFactory, observer))
        installedContext = context
        Log.i(TAG, "Installed Conscrypt $conscryptVersion as the first security provider")
    }

    /**
     * An OkHttp network interceptor that records the key exchange of every connection the client makes.
     * Add it with `addNetworkInterceptor`. It does not change requests or responses.
     */
    @JvmStatic
    fun interceptor(): Interceptor = PqcTlsInterceptor(observer)

    /** The latest result for [host]. A host never seen is [PqcCompatibility.UNKNOWN]. */
    @JvmStatic
    fun status(host: String): HostStatus = store.get(host)

    /** Forgets every recorded host. */
    @JvmStatic
    fun clear() = store.clear()

    /**
     * Checks [host] directly: connects, completes a TLS handshake, verifies the certificate and host name, and
     * closes the connection. No request is sent. The result is also recorded in [statuses].
     *
     * A failed handshake, including a certificate error, gives [PqcCompatibility.UNKNOWN].
     */
    suspend fun probe(host: String, port: Int = 443, timeoutMillis: Int = 10_000): HostStatus =
        withContext(Dispatchers.IO) { probeBlocking(host, port, timeoutMillis) }

    /** Blocking form of [probe] for Java callers. Never call it on the main thread. */
    @JvmStatic
    @JvmOverloads
    fun probeBlocking(host: String, port: Int = 443, timeoutMillis: Int = 10_000): HostStatus {
        val context = installedContext ?: standaloneContext
        val raw = Socket()
        return try {
            raw.connect(InetSocketAddress(host, port), timeoutMillis)
            raw.soTimeout = timeoutMillis
            (context.socketFactory.createSocket(raw, host, port, true) as SSLSocket).use { socket ->
                socket.startHandshake()
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, socket.session)) {
                    throw SSLPeerUnverifiedException("The certificate does not match $host")
                }
                observer.observe(socket, host, HostStatus.Source.PROBE)
                    ?: store.record(host, null, null, HostStatus.Source.PROBE, "The key exchange could not be read")
            }
        } catch (e: IOException) {
            store.record(host, null, null, HostStatus.Source.PROBE, "Probe failed: ${e.javaClass.simpleName}")
        } finally {
            raw.close()
        }
    }

    /** Used by [probe] when [install] was not called, so a probe never changes the app's providers. */
    private val standaloneContext: SSLContext by lazy {
        val provider = Conscrypt.newProviderBuilder().provideTrustManager(false).build()
        SSLContext.getInstance("TLS", provider).apply { init(null, arrayOf(platformTrustManager()), null) }
    }

    private fun platformTrustManager(): X509TrustManager =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
            .trustManagers
            .filterIsInstance<X509TrustManager>()
            .first()
}
