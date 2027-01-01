package com.saif.downloader

import android.content.Context
import android.net.Uri
import android.os.Handler
import org.mozilla.geckoview.*

/** Read browser selection and lifetime at callback time, including after tab switches. */
internal fun GeckoBrowser.bindSessionDelegates(
    tab: GeckoTab,
    settings: AppSettings,
    context: Context,
    handler: Handler,
    isClosed: () -> Boolean,
    openChild: (String) -> GeckoSession?,
) {
    val session = tab.session
    val privateMode = tab.privateMode
    if (!privateMode)
        session.historyDelegate =
            object : GeckoSession.HistoryDelegate {
                override fun onVisited(
                    session: GeckoSession,
                    url: String,
                    lastVisitedURL: String?,
                    flags: Int,
                ): GeckoResult<Boolean> {
                    return GeckoResult.fromValue(
                        settings.recordVisit(url) &&
                            (url == tab.url || url in settings.values("history")),
                    )
                }

                override fun getVisited(
                    session: GeckoSession,
                    urls: Array<out String>,
                ): GeckoResult<BooleanArray> {
                    val visited =
                        if (settings.historyEnabled) settings.values("history").toHashSet()
                        else emptySet<String>()
                    return GeckoResult.fromValue(
                        BooleanArray(urls.size) { urls[it] in visited },
                    )
                }
            }
    session.progressDelegate =
        object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                tab.loadProgress = 4
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                if (tab.loadProgress < 100)
                    tab.loadProgress = maxOf(tab.loadProgress, progress.coerceIn(1, 100))
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                tab.loadProgress = 100
                if (success && !privateMode) tab.captureVersion++
            }
        }
    session.scrollDelegate =
        object : GeckoSession.ScrollDelegate {
            private val toolbar = ToolbarScroll()
            private val afterScroll = Runnable {
                if (!isClosed() && tab === tabs.getOrNull(selected)) tab.captureVersion++
            }

            override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
                tab.hideToolbar = toolbar.hidden(tab.scrolled, scrollY, tab.hideToolbar)
                if (
                    !privateMode && scrollY != tab.scrolled && tab === tabs.getOrNull(selected)
                ) {
                    handler.removeCallbacks(afterScroll)
                    handler.postDelayed(afterScroll, 350)
                }
                tab.scrolled = scrollY
            }
        }
    session.navigationDelegate =
        object : GeckoSession.NavigationDelegate {
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny>? {
                val target = Uri.parse(request.uri)
                if (!isAppLink(target)) return null
                if (
                    !isClosed() &&
                        tab === tabs.getOrNull(selected) &&
                        request.hasUserGesture &&
                        !request.isRedirect
                )
                    openAppLink(context, settings, target, privateMode)
                return GeckoResult.fromValue(AllowOrDeny.DENY)
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String,
            ): GeckoResult<GeckoSession>? {
                if (isClosed() || tab !== tabs.getOrNull(selected)) return null
                if (uri.isNotBlank() && uri != "about:blank" && validatedUrl(uri) == null)
                    return null
                // Gecko opens the child itself and preserves the target window relationship.
                val child = openChild(uri.takeUnless { it == "about:blank" }.orEmpty()) ?: return null
                return GeckoResult.fromValue(child)
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                if (isClosed() || tab !in tabs || tab.waitingForBridge) return
                tab.surface = tab.surface.location(url)
                if (url == null) return
                val next = url.takeUnless { it.equals("about:blank", true) }.orEmpty()
                if (tab.url != next) {
                    tab.offerTranslation = false
                    tab.sourceLanguage = ""
                    tab.favicon = null
                    tab.pageTitle = ""
                    tab.pagePoster = null
                    tab.title = ""
                    tab.highlights = ""
                    tab.hideToolbar = false
                    tab.scrolled = 0
                    if (tab.url.substringBefore('#') != next.substringBefore('#'))
                        tab.previewImage = null
                    tab.resetFeed()
                    tab.sources.clear()
                    tab.cache.clear()
                    tab.generation++
                }
                tab.trackingPermission = perms.firstOrNull {
                    it.permission == GeckoSession.PermissionDelegate.PERMISSION_TRACKING &&
                        it.privateMode == tab.privateMode
                }
                tab.url = next
                if (next.isBlank()) return
                if (!privateMode && settings.recordVisit(next))
                    settings.save("history", listOf(next) + settings.values("history"))
                persist()
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                tab.back = canGoBack
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                tab.forward = canGoForward
            }
        }
    session.contentDelegate =
        object : GeckoSession.ContentDelegate {
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                if (
                    isClosed() ||
                        tab !== tabs.getOrNull(selected) ||
                        attachment != null ||
                        response.fullLength() == null ||
                        response.body == null ||
                        validatedUrl(response.uri) == null
                ) {
                    response.discardBody()
                    if (!isClosed())
                        android.widget.Toast.makeText(
                                context,
                                when {
                                    attachment != null -> "Confirm the pending download first"
                                    response.statusCode >= 400 ->
                                        mediaHttpFailure(response.statusCode)
                                    response.statusCode == 206 ->
                                        "Server sent only a partial file"
                                    else -> "No downloadable response received"
                                },
                                android.widget.Toast.LENGTH_LONG,
                            )
                            .show()
                    return
                }
                attachmentTab = tab
                attachment = response
            }

            override fun onTitleChange(session: GeckoSession, title: String?) {
                if (!tab.deferredLoad && tab.title != title.orEmpty()) {
                    tab.title = title.orEmpty()
                    if (!privateMode) {
                        tab.captureVersion++
                        persist()
                    }
                }
            }
        }
}
