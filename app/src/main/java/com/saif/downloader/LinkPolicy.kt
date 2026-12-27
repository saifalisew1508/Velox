package com.saif.downloader

import java.net.URI

internal const val DEFAULT_HTTPS_MODE = "All tabs"
internal const val HTTP_DOWNLOAD_WARNING =
    "This download uses unencrypted HTTP. Someone on the network could read the link or change the file."

internal fun usesHttp(vararg urls: String?): Boolean =
    urls.any { it?.trim()?.startsWith("http://", ignoreCase = true) == true }

// Gecko enforces HTTPS-Only itself. The fallback WebView has no equivalent
// setting, so upgrade ordinary top-level web links and retain its local origin.
internal fun webViewTarget(url: String, mode: String): String {
    if (mode != "All tabs" || !usesHttp(url)) return url
    val uri = URI(validatedUrl(url) ?: return url)
    if (uri.host.lowercase() in setOf("localhost", "127.0.0.1", "[::1]")) return url
    return "https://" + uri.rawAuthority.removeSuffix(":80") + url.trim().substring("http://".length + uri.rawAuthority.length)
}

internal fun externalWebUrl(input: String?): String? {
    if (input == null || input.length > 16384 || input.any { it.isISOControl() || it == '\\' }) return null
    val value = validatedUrl(input) ?: return null
    val uri = URI(value)
    if (uri.port != -1 && uri.port !in 1..65535) return null
    val authority = if (uri.port < 0) uri.host else "${uri.host}:${uri.port}"
    if (uri.rawAuthority != authority) return null
    return value
}

internal fun sharedWebUrl(text: String?): String? {
    if (text == null || text.length > 32768) return null
    val candidate = Regex("""https?://[^\s]+""", RegexOption.IGNORE_CASE)
        .find(text)?.value?.trimEnd('.', ',', ')') ?: return null
    return externalWebUrl(candidate)
}
