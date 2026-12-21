package com.pqctls.sample

import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pqctls.HostStatus
import com.pqctls.PqcCompatibility
import com.pqctls.PqcTls

@Composable
fun SampleScreen(
    setup: List<String>,
    results: Map<String, CheckResult>,
    running: Boolean,
    probeMessage: String?,
    webView: WebView,
    onRunAll: () -> Unit,
    onProbe: (String) -> Unit,
) {
    val statuses by PqcTls.statuses.collectAsState()
    var probeHost by rememberSaveable { mutableStateOf("") }

    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text("PQC TLS Sample", style = MaterialTheme.typography.headlineSmall)
                    setup.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                item {
                    Button(onClick = onRunAll, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                        Text(if (running) "Running checks…" else "Run all checks")
                    }
                }
                item { SectionTitle("Checks") }
                items(Checks.all, key = { it.id }) { check -> CheckCard(check, results[check.id]) }
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text("WebView used by the WebView check", fontWeight = FontWeight.SemiBold)
                            AndroidView(factory = { webView }, modifier = Modifier.fillMaxWidth().height(120.dp))
                        }
                    }
                }
                item { SectionTitle("Probe any host") }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = probeHost,
                            onValueChange = { probeHost = it },
                            label = { Text("Host name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = { onProbe(probeHost) }) { Text("Probe") }
                    }
                    probeMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                item { SectionTitle("All hosts seen by the library") }
                if (statuses.isEmpty()) {
                    item { Text("None yet. Run the checks or probe a host.") }
                }
                items(statuses.values.sortedBy { it.host }, key = { "host-" + it.host }) { HostRow(it) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun CheckCard(check: Check, result: CheckResult?) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(check.title, fontWeight = FontWeight.SemiBold)
                    Text(check.host, style = MaterialTheme.typography.bodySmall)
                }
                if (result != null) StatusBadge(result.status.compatibility)
            }
            Text(check.explanation, style = MaterialTheme.typography.bodySmall)
            Text("Expected: ${check.expected.label}", style = MaterialTheme.typography.bodySmall)
            if (result == null) {
                Text("Not run yet", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("Outcome: ${result.outcome}", style = MaterialTheme.typography.bodySmall)
                Text(details(result.status), style = MaterialTheme.typography.bodySmall)
                result.serverReportedKex?.let {
                    Text("Server reports: $it", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    result.verdict.label,
                    color = when (result.verdict) {
                        Verdict.PASS -> GREEN
                        Verdict.FAIL -> RED
                        Verdict.INCONCLUSIVE -> AMBER
                    },
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun HostRow(status: HostStatus) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(status.host, fontWeight = FontWeight.SemiBold)
            Text(details(status), style = MaterialTheme.typography.bodySmall)
            Text(
                "Connections: ${status.observationCount}" + if (status.isMixed) " (results differ)" else "",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        StatusBadge(status.compatibility)
    }
}

@Composable
fun StatusBadge(compatibility: PqcCompatibility) {
    val color = when (compatibility) {
        PqcCompatibility.COMPATIBLE -> GREEN
        PqcCompatibility.NOT_COMPATIBLE -> RED
        PqcCompatibility.UNKNOWN -> GRAY
    }
    Text(
        compatibility.label,
        color = Color.White,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(color).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private fun details(status: HostStatus): String = listOfNotNull(
    status.keyExchange,
    status.tlsVersion,
    status.source?.label?.let { "via $it" },
).joinToString(" · ").ifEmpty { status.reason }.let { if (it == status.reason) it else "$it. ${status.reason}" }

private val GREEN = Color(0xFF1B7F3B)
private val RED = Color(0xFFB3261E)
private val GRAY = Color(0xFF5F6368)
private val AMBER = Color(0xFF8A5A00)
