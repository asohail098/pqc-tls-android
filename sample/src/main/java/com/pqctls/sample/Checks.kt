package com.pqctls.sample

import com.pqctls.HostStatus
import com.pqctls.PqcCompatibility
import com.pqctls.PqcTls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URL
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

/** What a check should show if the library works as documented. */
enum class Expected(val label: String) {
    COMPATIBLE("PQC compatible"),
    NOT_COMPATIBLE("Not compatible"),
    UNKNOWN("Unknown"),
    REJECTED("Request rejected"),
}

enum class CheckKind { OKHTTP, URL_CONNECTION, WEBVIEW, PROBE, NOT_CONTACTED, OKHTTP_WRONG_PIN }

data class Check(
    val id: String,
    val title: String,
    val kind: CheckKind,
    val host: String,
    val path: String,
    val expected: Expected,
    val explanation: String,
)

data class CheckResult(
    val check: Check,
    /** What the request itself did, for example "HTTP 200" or "Rejected: certificate error". */
    val outcome: String,
    /** The library's answer for the host after the check. */
    val status: HostStatus,
    /** For Cloudflare trace pages only: the key exchange the server itself reports, as an independent cross-check. */
    val serverReportedKex: String?,
    val requestRejected: Boolean,
    /** The request failed for a reason that says nothing about TLS, such as a timeout or a reset. */
    val networkFailure: Boolean,
) {
    val verdict: Verdict
        get() = when {
            check.expected == Expected.UNKNOWN ->
                if (status.compatibility == PqcCompatibility.UNKNOWN) Verdict.PASS else Verdict.FAIL
            networkFailure -> Verdict.INCONCLUSIVE
            check.expected == Expected.REJECTED -> if (requestRejected) Verdict.PASS else Verdict.FAIL
            requestRejected -> Verdict.FAIL
            check.expected == Expected.COMPATIBLE ->
                if (status.compatibility == PqcCompatibility.COMPATIBLE &&
                    (serverReportedKex == null || serverReportedKex == "X25519MLKEM768")
                ) Verdict.PASS else Verdict.FAIL
            else -> if (status.compatibility == PqcCompatibility.NOT_COMPATIBLE) Verdict.PASS else Verdict.FAIL
        }
}

enum class Verdict(val label: String) {
    PASS("Matches expected"),
    FAIL("Does not match expected"),
    INCONCLUSIVE("Inconclusive: network error, not a TLS result"),
}

/** Loads a page in a real WebView and returns when it has finished. */
fun interface WebViewLoader {
    suspend fun load(url: String): String
}

object Checks {
    val all = listOf(
        Check(
            "okhttp-pqc", "OkHttp request", CheckKind.OKHTTP, "www.cloudflare.com", "/cdn-cgi/trace",
            Expected.COMPATIBLE, "A server that supports the hybrid key exchange.",
        ),
        Check(
            "okhttp-classical", "OkHttp request", CheckKind.OKHTTP, "github.com", "/robots.txt",
            Expected.NOT_COMPATIBLE, "A real server that answers with a classical key exchange although PQC is offered.",
        ),
        Check(
            "urlconnection-pqc", "HttpsURLConnection request", CheckKind.URL_CONNECTION, "one.one.one.one",
            "/cdn-cgi/trace", Expected.COMPATIBLE, "The path Glide and URL.openConnection() use. No interceptor needed.",
        ),
        Check(
            "probe-pqc", "Probe (handshake only)", CheckKind.PROBE, "www.google.com", "",
            Expected.COMPATIBLE, "PqcTls.probe() checks a host without sending a request.",
        ),
        Check(
            "probe-classical", "Probe (handshake only)", CheckKind.PROBE, "httpbin.org", "",
            Expected.NOT_COMPATIBLE, "A second real server that stays classical.",
        ),
        Check(
            "webview", "WebView page", CheckKind.WEBVIEW, "example.com", "/",
            Expected.UNKNOWN, "WebView uses the phone's browser engine, which the library cannot see.",
        ),
        Check(
            "not-contacted", "Host never contacted", CheckKind.NOT_CONTACTED, "api.example.org", "",
            Expected.UNKNOWN, "No connection was made, so the library does not guess.",
        ),
        Check(
            "expired-certificate", "Expired certificate", CheckKind.OKHTTP, "expired.badssl.com", "/",
            Expected.REJECTED, "Certificate checks still work after install().",
        ),
        Check(
            "okhttp-wrong-pin", "Wrong OkHttp certificate pin", CheckKind.OKHTTP_WRONG_PIN, "www.cloudflare.com", "/",
            Expected.REJECTED, "OkHttp CertificatePinner is still enforced.",
        ),
        Check(
            "config-wrong-pin-okhttp", "Wrong pin in network security config (OkHttp)", CheckKind.OKHTTP,
            "www.wikipedia.org", "/", Expected.REJECTED, "Pins in network_security_config.xml are still enforced.",
        ),
        Check(
            "config-wrong-pin-urlconnection", "Wrong pin in network security config (HttpsURLConnection)",
            CheckKind.URL_CONNECTION, "www.wikipedia.org", "/", Expected.REJECTED,
            "The same pin also applies to HttpsURLConnection.",
        ),
    )
}

class CheckRunner(private val webViewLoader: WebViewLoader) {
    // The whole adoption, part 2 of 2: one network interceptor on the app's client.
    private val client = OkHttpClient.Builder()
        .addNetworkInterceptor(PqcTls.interceptor())
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private val wrongPinClient = client.newBuilder()
        .certificatePinner(
            CertificatePinner.Builder()
                .add("www.cloudflare.com", "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
                .build(),
        )
        .build()

    /** Closes pooled connections, so the next round makes new handshakes. Closing a TLS socket is network I/O. */
    suspend fun startNewRound() = withContext(Dispatchers.IO) {
        client.connectionPool.evictAll()
        wrongPinClient.connectionPool.evictAll()
    }

    suspend fun run(check: Check): CheckResult = withContext(Dispatchers.IO) {
        val url = "https://${check.host}${check.path}"
        val attempt = try {
            when (check.kind) {
                CheckKind.OKHTTP -> okHttp(client, url)
                CheckKind.OKHTTP_WRONG_PIN -> okHttp(wrongPinClient, url)
                CheckKind.URL_CONNECTION -> urlConnection(url)
                CheckKind.WEBVIEW -> Attempt(withContext(Dispatchers.Main) { webViewLoader.load(url) }, null)
                CheckKind.PROBE -> PqcTls.probe(check.host).let { probed ->
                    if (probed.reason.startsWith("Probe failed")) {
                        Attempt(probed.reason, null, networkFailure = true)
                    } else {
                        Attempt("Handshake completed", null)
                    }
                }
                CheckKind.NOT_CONTACTED -> Attempt("No request made", null)
            }
        } catch (e: IOException) {
            // Only a certificate or pin failure counts as rejected; a timeout or reset proves nothing.
            describe(e).let { Attempt(it, null, rejected = it.startsWith("Rejected"), networkFailure = !it.startsWith("Rejected")) }
        }
        CheckResult(check, attempt.outcome, PqcTls.status(check.host), attempt.serverKex, attempt.rejected, attempt.networkFailure)
    }

    private data class Attempt(
        val outcome: String,
        val serverKex: String?,
        val rejected: Boolean = false,
        val networkFailure: Boolean = false,
    )

    private fun okHttp(client: OkHttpClient, url: String): Attempt =
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            Attempt("HTTP ${response.code}", traceKex(response.body?.string().orEmpty()))
        }

    private fun urlConnection(url: String): Attempt {
        val connection = URL(url).openConnection() as HttpsURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        // A new connection every time, so each round is a fresh handshake.
        connection.setRequestProperty("Connection", "close")
        return try {
            val code = connection.responseCode
            val body = (if (code < 400) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }
            Attempt("HTTP $code", body?.let(::traceKex))
        } finally {
            connection.disconnect()
        }
    }

    /** Only the `kex=` line is read from a Cloudflare trace page; nothing else from it is kept or shown. */
    private fun traceKex(body: String): String? =
        body.lineSequence().firstOrNull { it.startsWith("kex=") }?.substringAfter('=')?.trim()

    private fun describe(e: IOException): String {
        // OkHttp tries every address of a host; a pin failure on one address can be suppressed under a later
        // connect failure on another (for example IPv6 on a network without it), so suppressed errors count too.
        val text = allErrors(e).joinToString(" ") { it.message.orEmpty() }
        return when {
            CERTIFICATE_PIN.any { text.contains(it, ignoreCase = true) } -> "Rejected: certificate pin mismatch"
            text.contains("expired", ignoreCase = true) -> "Rejected: certificate expired"
            CERTIFICATE_TRUST.any { text.contains(it, ignoreCase = true) } -> "Rejected: certificate not trusted"
            else -> "Failed: ${e.javaClass.simpleName} ${e.message.orEmpty()}".trim()
        }
    }

    private fun allErrors(root: Throwable): List<Throwable> {
        val found = mutableListOf<Throwable>()
        val pending = ArrayDeque(listOf(root))
        while (pending.isNotEmpty() && found.size < 50) {
            val next = pending.removeFirst()
            if (found.any { it === next }) continue
            found += next
            next.cause?.let(pending::add)
            pending.addAll(next.suppressed)
        }
        return found
    }

    private companion object {
        val CERTIFICATE_PIN = listOf("Certificate pinning failure", "Pin verification failed")
        val CERTIFICATE_TRUST = listOf("Trust anchor", "CertPathValidator", "not verified", "certificate")
    }
}
