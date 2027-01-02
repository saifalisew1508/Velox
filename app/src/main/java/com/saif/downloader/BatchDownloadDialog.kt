package com.saif.downloader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun BatchDownloadDialog(
    initial: String,
    enqueue: suspend (DownloadBatch) -> BatchResult,
    onRecorded: () -> Unit,
    onClose: (String?) -> Unit,
) {
    // Keep tokens out of saved instance state and screenshots. Oversize pastes must
    // never silently submit a truncated URL or the previous draft.
    var text by remember { mutableStateOf(initial.takeIf { it.length <= MAX_BATCH_CHARACTERS }.orEmpty()) }
    var oversized by remember { mutableStateOf(initial.length > MAX_BATCH_CHARACTERS) }
    var busy by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val draft = text
    var parsed by remember(draft) { mutableStateOf<DownloadBatch?>(null) }
    LaunchedEffect(draft) {
        parsed = withContext(Dispatchers.Default) { DownloadBatch.parse(draft) }
    }
    val plan = parsed
    val approve = rememberDownloadApproval(httpLines = plan?.httpLines.orEmpty())

    fun edit(value: String) {
        if (busy) return
        oversized = value.length > MAX_BATCH_CHARACTERS
        if (!oversized) text = value
        outcome = null
    }

    fun queue(snapshot: DownloadBatch) {
        if (busy || oversized || snapshot !== parsed || !snapshot.ready) return
        busy = true
        scope.launch {
            try {
                val result = enqueue(snapshot)
                if (result.queued > 0 || result.recordedLines.isNotEmpty()) onRecorded()
                val summary = buildString {
                    append("Queued ").append(result.queued).append(" of ").append(snapshot.links.size).append(".")
                    if (result.recordedLines.isNotEmpty()) {
                        append(" Check Downloads for lines ").append(result.recordedLines.joinToString())
                        append(". Use Resume if paused.")
                    }
                    if (result.retry.isNotEmpty()) {
                        append(" Could not add lines ").append(result.retry.joinToString { it.line.toString() })
                        append(". Only these links remain for retry.")
                    }
                }
                if (result.retry.isEmpty()) onClose(summary)
                else {
                    text = result.retry.joinToString("\n") { it.url }
                    outcome = summary
                }
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose(null) },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(uiLabel("Batch download")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("One direct file or stream link per line, up to $MAX_BATCH_LINKS. Velox handles these downloads.")
                outcome?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedTextField(
                    value = text,
                    onValueChange = ::edit,
                    readOnly = busy,
                    label = { Text("HTTP or HTTPS links") },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6,
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { clipboard.getText()?.text?.let(::edit) }, enabled = !busy) {
                        Text("Paste list")
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { edit("") }, enabled = !busy && (text.isNotEmpty() || oversized)) {
                        Text(uiLabel("Clear"))
                    }
                }
                val error = MaterialTheme.colorScheme.error
                when {
                    oversized -> Text("Paste too large. Split the list into smaller groups.", color = error)
                    plan == null -> Text("Checking links…")
                    plan.tooMany -> Text("Use at most $MAX_BATCH_LINKS nonblank lines.", color = error)
                    else -> {
                        if (plan.invalid.isNotEmpty()) Text("Invalid lines · " + plan.invalid.joinToString(), color = error)
                        if (plan.posts.isNotEmpty()) Text("Open social posts in the browser · " + plan.posts.joinToString(), color = error)
                        if (plan.duplicates.isNotEmpty()) Text("Skipping duplicate lines · " + plan.duplicates.joinToString())
                        if (plan.httpLines.isNotEmpty()) Text("Unencrypted HTTP · lines " + plan.httpLines.joinToString(), color = error)
                    }
                }
                if (busy) Text("Adding downloads…")
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && !oversized && plan?.ready == true,
                onClick = {
                    if (plan != null && plan.ready && !busy && !oversized)
                        approve(plan.httpLines.isNotEmpty()) { queue(plan) }
                },
            ) { Text(if (plan?.ready == true) "Queue " + plan.links.size else "Queue links") }
        },
        dismissButton = {
            TextButton(onClick = { onClose(null) }, enabled = !busy) { Text(uiLabel("Close")) }
        },
    )
}
