package com.saif.downloader

import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay
import org.json.JSONObject

internal fun speechChunks(text: String, limit: Int): List<String> {
    require(limit > 1)
    val chunks = mutableListOf<String>()
    var start = 0
    while (start < text.length) {
        var end = minOf(start + limit, text.length)
        if (end < text.length) {
            val boundary = text.lastIndexOfAny(charArrayOf(' ', '\n', '।', '.', '?', '!'), end - 1)
            if (boundary >= start + limit / 2) end = boundary + 1
            if (text[end - 1].isHighSurrogate()) end--
        }
        text.substring(start, end).trim().takeIf { it.isNotEmpty() }?.let { chunks.add(it) }
        start = end
    }
    return chunks
}

@Composable
internal fun ListenToPage(browser: GeckoBrowser, tab: GeckoTab, close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    val page = tab.url
    val port = tab.speechPort
    val original = remember { tab to page }
    if (original.first !== tab || original.second != page) {
        LaunchedEffect(Unit) { close() }
        return
    }
    var request by remember(port) { mutableStateOf("") }
    var status by remember(port) { mutableStateOf("") }
    var rate by remember { mutableFloatStateOf(1f) }
    var speaking by remember(port) { mutableStateOf(false) }
    val latestClose by rememberUpdatedState(close)
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) latestClose()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    if (request.isNotEmpty() && port != null) {
        val token = request
        LaunchedEffect(token) {
            delay(10000)
            if (!speaking && request == token) {
                status = "No response. Try reloading this page."
                request = ""
            }
        }
        DisposableEffect(token, port) {
            val main = Handler(Looper.getMainLooper())
            var disposed = false
            var received = false
            var engine: TextToSpeech? = null
            fun active() = !disposed && request == token && tab.speechPort === port &&
                browser.tabs.getOrNull(browser.selected) === tab && tab.url == page
            fun finish(message: String) {
                if (!active()) return
                speaking = false
                status = message
                request = ""
            }
            tab.speechReply = reply@{ json ->
                if (!active() || received || json.optString("read") != token) return@reply
                received = true
                val chunks = speechChunks(json.optString("text"), minOf(1200, TextToSpeech.getMaxSpeechInputLength()))
                if (chunks.isEmpty()) {
                    finish("No readable paragraphs found.")
                    return@reply
                }
                val locale = Locale.forLanguageTag(json.optString("lang").take(32))
                    .takeIf { it.language.isNotBlank() } ?: Locale.getDefault()
                status = "Preparing voice…"
                engine = TextToSpeech(context) { result ->
                    main.post {
                        if (!active()) return@post
                        val tts = engine
                        if (tts == null || result != TextToSpeech.SUCCESS) {
                            finish("Text-to-speech is unavailable on this device.")
                            return@post
                        }
                        val voice = tts.voices.orEmpty().filter {
                            it.locale.language == locale.language && !it.isNetworkConnectionRequired &&
                                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                        }.maxByOrNull { if (it.locale == locale) 1 else 0 }
                        if (voice == null || tts.setVoice(voice) != TextToSpeech.SUCCESS) {
                            finish("Install an offline voice for " + locale.displayLanguage + " in Android settings.")
                            return@post
                        }
                        tts.setSpeechRate(rate)
                        fun play(index: Int) {
                            if (!active()) return
                            if (index >= chunks.size) {
                                finish("Finished reading.")
                                return
                            }
                            speaking = true
                            status = "Reading section " + (index + 1) + " of " + chunks.size
                            if (tts.speak(chunks[index], TextToSpeech.QUEUE_FLUSH, null, index.toString()) == TextToSpeech.ERROR)
                                finish("The voice could not read this page.")
                        }
                        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) = Unit
                            override fun onDone(utteranceId: String?) {
                                val next = utteranceId?.toIntOrNull()?.plus(1) ?: return
                                main.post { play(next) }
                            }
                            @Deprecated("Required by Android")
                            override fun onError(utteranceId: String?) {
                                main.post { finish("The voice stopped unexpectedly.") }
                            }
                        })
                        play(0)
                    }
                }
            }
            runCatching { port.postMessage(JSONObject().put("read", token).put("page", page)) }
                .onFailure { finish("Reload the page and try again.") }
            onDispose {
                disposed = true
                tab.speechReply = null
                engine?.stop()
                engine?.shutdown()
                main.removeCallbacksAndMessages(null)
            }
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Listen to page") },
        text = {
            Column {
                Text("Read up to 30,000 characters using an offline voice from your Android speech engine. Closing this window stops playback.")
                if (port == null) Text("Reload this page to connect the reader.")
                else {
                    Text("Speed · " + (rate * 100).toInt() + "%")
                    Slider(rate, { rate = it }, enabled = request.isEmpty(), valueRange = 0.5f..2f, steps = 5)
                    if (status.isNotEmpty()) Text(status)
                }
            }
        },
        confirmButton = {
            when {
                port == null -> TextButton(onClick = { close(); browser.reload() }) { Text("Reload") }
                request.isNotEmpty() -> TextButton(onClick = {
                    request = ""
                    status = "Stopped"
                    speaking = false
                }) { Text("Stop") }
                else -> TextButton(onClick = {
                    status = "Getting page text…"
                    request = UUID.randomUUID().toString()
                }) { Text("Play") }
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Close") } }
    )
}
