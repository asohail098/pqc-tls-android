package com.pqctls.sample

import android.os.Build
import android.os.Bundle
import android.util.Log
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.pqctls.PqcTls
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.Security
import javax.net.ssl.TrustManagerFactory
import kotlin.coroutines.resume

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private lateinit var runner: CheckRunner
    private var pageLoad: CancellableContinuation<String>? = null

    private val results = mutableStateMapOf<String, CheckResult>()
    private var running by mutableStateOf(false)
    private var probeMessage by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = createWebView()
        runner = CheckRunner { url ->
            withTimeoutOrNull(30_000) {
                suspendCancellableCoroutine { continuation ->
                    pageLoad = continuation
                    webView.loadUrl(url)
                }
            } ?: "Page did not finish loading"
        }
        val setup = setupLines()

        setContent {
            SampleScreen(
                setup = setup,
                results = results,
                running = running,
                probeMessage = probeMessage,
                webView = webView,
                onRunAll = { runAll(rounds = 1) },
                onProbe = ::probe,
            )
        }

        if (intent.getBooleanExtra(EXTRA_AUTORUN, false)) runAll(intent.getIntExtra(EXTRA_ROUNDS, 1))
    }

    private fun runAll(rounds: Int) {
        if (running) return
        running = true
        lifecycleScope.launch {
            val log = ResultLog(File(getExternalFilesDir(null), RESULTS_FILE))
            setupLines().forEach { log.write("SETUP|$it") }
            val counts = mutableMapOf<Verdict, Int>()
            for (round in 1..rounds) {
                runner.startNewRound()
                for (check in Checks.all) {
                    val result = runner.run(check)
                    results[check.id] = result
                    counts[result.verdict] = (counts[result.verdict] ?: 0) + 1
                    log.write(logLine(round, result))
                }
            }
            log.write(
                "DONE|rounds=$rounds|passed=${counts[Verdict.PASS] ?: 0}|failed=${counts[Verdict.FAIL] ?: 0}" +
                    "|inconclusive=${counts[Verdict.INCONCLUSIVE] ?: 0}|total=${counts.values.sum()}",
            )
            running = false
        }
    }

    private fun probe(host: String) {
        val trimmed = host.trim()
        if (trimmed.isEmpty()) return
        probeMessage = "Probing $trimmed…"
        lifecycleScope.launch {
            val status = PqcTls.probe(trimmed)
            probeMessage = "$trimmed: ${status.compatibility.label}. ${status.reason}"
        }
    }

    private fun createWebView() = WebView(this).apply {
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) = finishPageLoad("Page loaded")

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) finishPageLoad("Page failed: ${error.description}")
            }
        }
    }

    private fun finishPageLoad(outcome: String) {
        pageLoad?.takeIf { it.isActive }?.resume(outcome)
        pageLoad = null
    }

    private fun setupLines(): List<String> = listOf(
        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}",
        "PqcTls ${PqcTls.version}, Conscrypt ${PqcTls.conscryptVersion}, installed: ${PqcTls.isInstalled}",
        "First security provider: ${Security.getProviders().firstOrNull()?.name}",
        "Certificate checks by: ${TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).provider.name}",
    )

    private fun logLine(round: Int, r: CheckResult) = listOf(
        "RESULT", round, r.check.id, r.check.host, r.status.compatibility.name, r.status.keyExchange,
        r.status.tlsVersion, r.status.source?.name, r.serverReportedKex, r.outcome, r.check.expected.name,
        r.verdict.name,
    ).joinToString("|") { it?.toString()?.replace('|', '/') ?: "" }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val TAG = "PqcTlsSample"
        const val EXTRA_AUTORUN = "autorun"
        const val EXTRA_ROUNDS = "rounds"

        /** Written to the app's external files folder, so a test script can pull it with adb. */
        const val RESULTS_FILE = "results.txt"
    }
}
