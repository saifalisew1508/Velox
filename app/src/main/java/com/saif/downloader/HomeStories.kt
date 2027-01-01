package com.saif.downloader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.StringReader
import java.net.InetAddress
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.xml.sax.InputSource

internal data class Story(val title: String, val url: String)

internal fun storyUrl(raw: String, feed: Boolean = false): String? {
    if (raw.length > 2048) return null
    val url = externalWebUrl(raw) ?: return null
    val uri = URI(url)
    val host = uri.host.lowercase().trimEnd('.')
    if (uri.scheme != "https" || uri.port != -1 || '.' !in host || ':' in host ||
        host.substringAfterLast('.').none { it in 'a'..'z' } ||
        host.endsWith(".local") || host.endsWith(".localhost") || host.endsWith(".internal") ||
        (feed && (uri.rawQuery != null || uri.rawFragment != null))) return null
    return url
}

internal fun parseStories(xml: String): List<Story> {
    require(xml.length <= 512 * 1024 && !xml.contains("<!DOCTYPE", true) && !xml.contains("<!ENTITY", true))
    val parser = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
    }.newDocumentBuilder()
    parser.setEntityResolver { _, _ -> error("External entities are disabled") }
    val root = parser.parse(InputSource(StringReader(xml))).documentElement
    val atom = root.localName == "feed"
    require(atom || root.localName == "rss")
    val entries = root.getElementsByTagNameNS("*", if (atom) "entry" else "item")
    val stories = linkedMapOf<String, Story>()
    for (i in 0 until minOf(entries.length, 60)) {
        val item = entries.item(i) as? Element ?: continue
        var title = ""
        var link = ""
        for (j in 0 until item.childNodes.length) {
            val node = item.childNodes.item(j) as? Element ?: continue
            when (node.localName) {
                "title" -> title = node.textContent.orEmpty().trim().take(180)
                    .filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
                "link" -> if (!atom) link = node.textContent.orEmpty().trim()
                    else if (node.getAttribute("rel") in listOf("", "alternate"))
                        link = node.getAttribute("href")
            }
        }
        val url = storyUrl(link) ?: continue
        if (title.isNotBlank()) stories[url] = Story(title, url)
        if (stories.size == 6) break
    }
    return stories.values.toList()
}

private fun readStories(source: String): List<Story> {
    val uri = URI(requireNotNull(storyUrl(source, feed = true)))
    require(InetAddress.getAllByName(uri.host).all {
        !it.isLoopbackAddress && !it.isSiteLocalAddress && !it.isAnyLocalAddress &&
            !it.isLinkLocalAddress && !it.isMulticastAddress
    })
    val c = uri.toURL().openConnection() as HttpsURLConnection
    return try {
        c.instanceFollowRedirects = false
        c.useCaches = false
        c.connectTimeout = 4500
        c.readTimeout = 5000
        c.setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
        require(c.responseCode == 200 && c.contentLengthLong <= 512 * 1024)
        val xml = c.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val buffer = CharArray(8192)
            buildString {
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    require(length + count <= 512 * 1024)
                    append(buffer, 0, count)
                }
            }
        }
        parseStories(xml.removePrefix("\uFEFF"))
    } finally {
        c.disconnect()
    }
}

@Composable
internal fun StorySettings(settings: AppSettings) {
    var saved by remember { mutableStateOf(settings.choice("storyFeed", "")) }
    var input by remember { mutableStateOf(saved) }
    var enabled by remember { mutableStateOf(settings.flag("stories", false)) }
    Row(Modifier.settingsCapsule().padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text("Stories", Modifier.weight(1f))
        Switch(enabled, { enabled = it; settings.setFlag("stories", it) })
    }
    if (enabled || saved.isNotEmpty()) {
        Text("Use a public RSS or Atom feed you trust. Normal home tabs contact this site using Android networking. Enter the final HTTPS URL without redirects, tokens or a query.", Modifier.padding(16.dp))
        OutlinedTextField(input, { input = it.trim().take(2049) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            singleLine = true, label = { Text("Feed URL") }, isError = input.isNotBlank() && storyUrl(input, true) == null)
        Row(Modifier.padding(horizontal = 16.dp)) {
            TextButton(enabled = input != saved && storyUrl(input, true) != null, onClick = {
                settings.choose("storyFeed", input)
                saved = input
                settings.setFlag("stories", true)
                enabled = true
            }) { Text(if (saved == input && saved.isNotEmpty()) "Saved" else "Save and enable") }
            if (saved.isNotEmpty()) TextButton(onClick = {
                settings.save("storyFeed", emptyList())
                settings.setFlag("stories", false)
                enabled = false
                saved = ""
                input = ""
            }) { Text("Remove feed") }
        }
    }
}

@Composable
internal fun HomeStories(browser: GeckoBrowser, settings: AppSettings) {
    if (browser.current.privateMode || !settings.flag("stories", false)) return
    val source = storyUrl(settings.choice("storyFeed", ""), true) ?: return
    var refresh by remember { mutableIntStateOf(0) }
    var stories by remember(source) { mutableStateOf<List<Story>?>(null) }
    LaunchedEffect(source, refresh) {
        stories = null
        stories = withContext(Dispatchers.IO) {
            try { readStories(source) } catch (_: Exception) { emptyList() }
        }
    }
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text("Stories · " + URI(source).host, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(enabled = stories != null, onClick = { refresh++ }) { Text("Refresh") }
    }
    if (stories == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    else if (stories.isNullOrEmpty()) Text("No stories available. Check the feed URL in Homepage settings.")
    stories.orEmpty().forEach { story ->
        Column(Modifier.settingsCapsule().clickable { browser.navigate(story.url) }.padding(14.dp)) {
            Text(story.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(URI(story.url).host, style = MaterialTheme.typography.labelSmall)
        }
    }
}
