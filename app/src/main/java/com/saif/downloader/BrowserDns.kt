package com.saif.downloader

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoWebExecutor

// Also configure runtimes created by a background transfer before the first tab.
internal fun GeckoRuntimeSettings.restoreBrowserDns(saved: AppSettings): Boolean {
    return try {
        configureBrowserDns(saved.geckoDns, saved.dnsLevel(), saved.values("dnsExceptions"))
        true
    } catch (_: IllegalArgumentException) {
        // Fail closed without overwriting a provider the user may want to repair.
        configureBrowserDns("https://invalid.invalid/dns-query", "Max", emptyList())
        false
    }
}

internal fun GeckoRuntimeSettings.configureBrowserDns(
    endpoint: String,
    level: String,
    exceptions: List<String>,
): String {
    val mode = when (level) {
        "Default" -> GeckoRuntimeSettings.TRR_MODE_OFF
        "Increased" -> GeckoRuntimeSettings.TRR_MODE_FIRST
        "Max" -> GeckoRuntimeSettings.TRR_MODE_ONLY
        "Off" -> GeckoRuntimeSettings.TRR_MODE_DISABLED
        else -> throw IllegalArgumentException("Unknown DNS mode")
    }
    val url = if (level == "Increased" || level == "Max") resolverUrl(endpoint) else ""
    require(exceptions.size <= 100 && exceptions.all(::validDnsException)) { "Invalid DNS exception" }
    if (level != "Default") setDohAutoselectEnabled(false)
    setTrustedRecursiveResolverExcludedDomains(exceptions.distinct())
    setTrustedRecursiveResolverUri(url)
    setTrustedRecursiveResolverMode(mode)
    if (level == "Default") setDohAutoselectEnabled(true)
    return url
}

@Composable
internal fun BrowserDnsCheck(browser: GeckoBrowser) {
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    Text("Test example.com using the browser’s current settings. Apply changes first. Cached answers or fallback can also succeed.")
    TextButton(enabled = !checking, onClick = {
        checking = true
        result = ""
        fun finish(ok: Boolean) {
            checking = false
            result = if (ok) "Browser lookup succeeded" else "Browser lookup failed"
        }
        runCatching {
            GeckoWebExecutor(browser.runtime).resolve("example.com")
                .accept({ finish(!it.isNullOrEmpty()) }, { finish(false) })
        }.onFailure { finish(false) }
    }) { Text(if (checking) "Looking up…" else "Test active browser DNS") }
    if (result.isNotBlank()) Text(result)
}
