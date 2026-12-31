package io.legado.app.ui.main

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.http.SslError
import android.net.Uri
import android.os.SystemClock
import android.os.Build
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.legado.app.R
import io.legado.app.ui.association.OnLineImportActivity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import io.legado.app.data.entities.RssSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.DataNode
import java.io.ByteArrayInputStream

/** Resolve ordinary links only; request/script rules still belong to the source engine. */
internal fun rssResolveWebUrl(base: String, link: String): String? {
    rssWebUrl(link)?.let { return it }
    val value = link.trim()
    if (value.isEmpty() || value.any { it.isWhitespace() || it in "{}<>" } ||
        value.contains("@js:", true) || value.startsWith("@") ||
        Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(value)) return null
    return rssWebUrl(base)?.toHttpUrlOrNull()?.resolve(value)?.toString()?.let(::rssWebUrl)
}

internal fun rssArticleWebUrl(origin: String, link: String, source: RssSource?): String? {
    val sort = source?.takeIf { it.singleUrl && link == origin }?.sortUrl?.takeIf(String::isNotBlank)
    if (sort == null) return rssResolveWebUrl(origin, link)
    // Single-page sources can specify a named, relative or absolute page. Do not
    // evaluate script URLs or silently convert a POST/request rule into a GET.
    val first = sort.trim().substringBefore("&&").substringBefore('\n')
    if (first.startsWith("@js:", true) || first.startsWith("<js>", true)) return null
    return rssWebUrl(first) ?: rssResolveWebUrl(origin, first.substringAfter("::", first))
}

internal fun rssSameWebOrigin(first: String?, second: String): Boolean {
    val a = first?.toHttpUrlOrNull() ?: return false
    val b = second.toHttpUrlOrNull() ?: return false
    return a.scheme == b.scheme && a.host == b.host && a.port == b.port
}

/** Retain rich article markup while keeping the feed document on an opaque origin. */
internal fun rssArticleWebHtml(body: String, base: String?, sourceStyle: String?, scripts: Boolean): String {
    val doc = Jsoup.parse(body)
    // Only our base/CSP may define how this document resolves links or runs content.
    doc.select("base, meta[http-equiv], object, embed, iframe[srcdoc]").remove()
    if (!scripts) doc.select("script").remove()
    base?.let(::rssWebUrl)?.let { doc.head().prependElement("base").attr("href", it) }
    val network = if (base?.startsWith("https://", true) == true) "https:" else "https: http:"
    val scriptPolicy = if (scripts) "script-src 'unsafe-inline' $network; connect-src $network;"
        else "script-src 'none'; connect-src 'none';"
    doc.head().prependElement("meta").attr("http-equiv", "Content-Security-Policy").attr("content",
        "default-src 'none'; img-src $network data: blob:; media-src $network blob:; " +
            "style-src 'unsafe-inline' $network; font-src $network data:; " +
            "frame-src $network; object-src 'none'; form-action 'none'; $scriptPolicy")
    doc.head().prependElement("meta").attr("charset", "utf-8")
    doc.head().prependElement("meta").attr("name", "viewport").attr("content", "width=device-width, initial-scale=1")
    val css = "body{margin:12px;overflow-wrap:anywhere;line-height:1.65}" +
        "img,video{max-width:100%;height:auto}iframe{max-width:100%;min-height:180px}" +
        "video{width:100%}table{max-width:100%;display:block;overflow-x:auto}" +
        "pre{white-space:pre-wrap;overflow-wrap:anywhere}" +
        sourceStyle.orEmpty().replace(Regex("</style", RegexOption.IGNORE_CASE), "")
    doc.head().appendElement("style").appendChild(DataNode(css))
    doc.outputSettings().prettyPrint(false)
    return doc.outerHtml()
}

/** Legacy source lists use prefixes or regular expressions; blacklists take precedence. */
internal class RssWebFilter(blacklist: String?, whitelist: String?) {
    private class Rule(val text: String) {
        val regex = runCatching { text.toRegex() }.getOrNull()
        fun matches(url: String) = url.startsWith(text) || runCatching { regex?.matches(url) == true }.getOrDefault(false)
    }
    private fun rules(value: String?) = value.orEmpty().split(",").map(String::trim)
        .filter(String::isNotEmpty).map(::Rule)
    private val denied = rules(blacklist)
    private val allowed = rules(whitelist)
    fun permits(url: String) = if (denied.isNotEmpty()) denied.none { it.matches(url) }
        else allowed.isEmpty() || allowed.any { it.matches(url) }
}

private fun blockedWebResource() = WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(byteArrayOf()))

internal fun openRssExternal(host: MainActivity, url: String) {
    rssWebUrl(url)?.let {
        try { host.startActivity(Intent(Intent.ACTION_VIEW, it.toUri())) }
        catch (_: ActivityNotFoundException) { Toast.makeText(host, "未找到浏览器", Toast.LENGTH_SHORT).show() }
    }
}

/** No native bridge is exposed to web pages. Keep a small, lifecycle-bound navigation controller. */
@Stable
private class SubscriptionBrowser {
    private var view: WebView? = null
    var url by mutableStateOf<String?>(null)
        private set
    var canBack by mutableStateOf(false)
        private set
    var canForward by mutableStateOf(false)
        private set

    fun attach(web: WebView, initial: String?) {
        view = web
        url = initial
        canBack = false
        canForward = false
    }

    fun update(web: WebView, address: String?) {
        if (view !== web) return
        rssWebUrl(address.orEmpty())?.let { url = it }
        canBack = web.canGoBack()
        canForward = web.canGoForward()
    }

    fun release(web: WebView) {
        if (view !== web) return
        view = null
        canBack = false
        canForward = false
    }

    fun back() { view?.takeIf { it.canGoBack() }?.goBack() }
    fun forward() { view?.takeIf { it.canGoForward() }?.goForward() }
    fun reload() { view?.reload() }
    fun resume() { view?.onResume() }
    fun pause() {
        view?.let { web ->
            if (web.settings.javaScriptEnabled) {
                // Fixed media pause script only. It contains no data from the page or rules.
                runCatching { web.evaluateJavascript("document.querySelectorAll('audio,video').forEach(function(e){e.pause()})", null) }
            }
            web.onPause()
        }
    }
}

private fun shareSubscriptionPage(host: MainActivity, url: String) {
    val address = rssWebUrl(url) ?: return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, address)
    }
    try { host.startActivity(Intent.createChooser(intent, "分享网页")) }
    catch (_: ActivityNotFoundException) { Toast.makeText(host, "未找到分享应用", Toast.LENGTH_SHORT).show() }
}

private fun openSubscriptionImport(host: MainActivity, request: SubscriptionImport) {
    // Rebuild the URI from a validated type and HTTP(S) source URL rather than passing an
    // arbitrary deep link or intent from the website to the existing import activity.
    val data = Uri.Builder().scheme("legado").authority("import")
        .appendPath(request.type).appendQueryParameter("src", request.url).build()
    try { host.startActivity(Intent(host, OnLineImportActivity::class.java).setData(data)) }
    catch (_: ActivityNotFoundException) { Toast.makeText(host, "无法打开导入页面", Toast.LENGTH_SHORT).show() }
}

@Composable
internal fun RssWebPane(host: MainActivity, title: String, body: String?, pageUrl: String?, base: String?,
                        source: RssSource?, starred: Boolean, favoriteEnabled: Boolean,
                        close: () -> Unit, favorite: () -> Unit, nativeReading: () -> Unit,
                        onRead: () -> Unit) {
    val hasBody = !body.isNullOrBlank()
    var original by rememberSaveable(pageUrl) {
        mutableStateOf(pageUrl != null && (source?.singleUrl == true || source?.ruleContent.isNullOrBlank() || !hasBody))
    }

    // Website JavaScript is normal browser functionality and is independent of the source's
    // injected JS or active content in extracted HTML. Only the latter requires explicit permission.
    var websiteJs by rememberSaveable(pageUrl, source?.enableJs) { mutableStateOf(source?.enableJs != false) }
    var injectionGranted by remember(pageUrl, source?.sourceUrl, source?.injectJs) { mutableStateOf(false) }
    var confirmScripts by remember { mutableStateOf(false) }
    var external by remember { mutableStateOf<String?>(null) }
    var importRequest by remember { mutableStateOf<SubscriptionImport?>(null) }
    var lastImportAt by remember { mutableLongStateOf(0L) }
    var lastImport by remember { mutableStateOf<SubscriptionImport?>(null) }
    var menu by remember { mutableStateOf(false) }
    var revision by rememberSaveable { mutableIntStateOf(0) }
    val injectionEnabled = source?.enableJs == true && injectionGranted
    val scripts = subscriptionWebJavaScript(original, websiteJs, injectionEnabled)
    val read by rememberUpdatedState(onRead)
    val htmlBase = base.takeIf { source?.loadWithBaseUrl != false }
    val document by key(body, htmlBase, source?.style, injectionEnabled) {
        produceState<String?>(null) {
            value = if (hasBody) withContext(Dispatchers.Default) {
                rssArticleWebHtml(body.orEmpty(), htmlBase, source?.style, injectionEnabled)
            } else null
        }
    }
    val browser = remember { SubscriptionBrowser() }
    val current = browser.url ?: pageUrl
    val scopeUrl = rssWebUrl(current.orEmpty())
    LifecycleResumeEffect(browser) {
        browser.resume()
        onPauseOrDispose { browser.pause() }
    }
    BackHandler(browser.canBack) { browser.back() }

    SubscriptionFrame(title.ifBlank { "订阅内容" }, close, fullWidth = true, actions = {
        IconButton(favorite, enabled = favoriteEnabled) {
            Icon(painterResource(if (starred) R.drawable.ic_star else R.drawable.ic_star_border),
                if (starred) "取消收藏" else "收藏", tint = if (favoriteEnabled) Jade else Ink.copy(.4f))
        }
        IconButton({ scopeUrl?.let { shareSubscriptionPage(host, it) } }, enabled = scopeUrl != null) {
            Icon(painterResource(R.drawable.ic_share), "分享网页", tint = Ink.copy(if (scopeUrl != null) 1f else .30f))
        }
        Bubble(R.drawable.ic_more_vert, "网页更多操作") { menu = true }
    }) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth().background(androidx.compose.ui.graphics.Color.White)) {
                if (original && pageUrl == null) {
                    RssNotice("此内容没有可直接访问的网页；请查看正文或切换水墨阅读。", "水墨阅读", nativeReading)
                } else if (!original && document == null) {
                    if (hasBody) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { InkRipple() }
                    else RssNotice("此订阅未提供正文，可以打开原网页。", if (pageUrl == null) "水墨阅读" else "原网页") {
                        if (pageUrl == null) nativeReading() else original = true
                    }
                } else {
                    val rendered = if (original) null else document
                    val initial = if (original) pageUrl else htmlBase
                    key(original, rendered, initial, scripts, injectionEnabled, revision) {
                        SafeRssWebView(initial, rendered, source, scripts, injectionEnabled, browser,
                            onRead = { read() }, external = { external = it }, confirmImport = { request, gesture ->
                                val now = SystemClock.elapsedRealtime()
                                if (importRequest == null && (gesture || request != lastImport || now - lastImportAt > 2500)) {
                                    lastImport = request
                                    lastImportAt = now
                                    importRequest = request
                                }
                            })
                    }
                }
            }
            GlassPane(Modifier.fillMaxWidth(), 0.dp, dark = isSystemInDarkTheme()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ browser.back() }, enabled = browser.canBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), "网页后退",
                            tint = Ink.copy(if (browser.canBack) 1f else .30f))
                    }
                    IconButton({ browser.forward() }, enabled = browser.canForward) {
                        Icon(painterResource(R.drawable.ic_arrow_right), "网页前进",
                            tint = Ink.copy(if (browser.canForward) 1f else .30f))
                    }
                    IconButton({ if (original && browser.url != null) browser.reload() else revision++ }) {
                        Icon(painterResource(R.drawable.ic_refresh_black_24dp), "刷新网页", tint = Ink)
                    }
                    IconButton({ scopeUrl?.let { openRssExternal(host, it) } }, enabled = scopeUrl != null) {
                        Icon(painterResource(R.drawable.ic_subscription_external), "用浏览器打开",
                            tint = Ink.copy(if (scopeUrl != null) 1f else .30f))
                    }
                }
            }
        }
    }
    if (menu) InkSheet({ menu = false }) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("网页设置", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            if (hasBody && pageUrl != null) SettingsLink(if (original) "查看规则正文" else "查看原网页",
                R.drawable.ic_bottom_rss_feed_e) { original = !original; menu = false }
            SettingsLink("水墨阅读", R.drawable.ic_bookmark, "使用墨舟原生排版和朗读") {
                menu = false; nativeReading()
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("网页 JavaScript", color = Ink)
                    Text("正常网站显示与交互", color = Ink.copy(.65f), fontSize = 12.sp)
                }
                InkToggle(websiteJs) { websiteJs = it }
            }
            if (source?.enableJs == true) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("规则注入及正文脚本", color = Ink)
                    Text("仅当前阅读会话，需信任此源", color = Ink.copy(.65f), fontSize = 12.sp)
                }
                InkToggle(injectionEnabled) { value ->
                    if (value) { menu = false; confirmScripts = true }
                    else injectionGranted = false
                }
            }
        }
        InkSheetFooter { InkSheetPrimaryAction("完成", { menu = false }, Modifier.fillMaxWidth()) }
    }
    if (confirmScripts) InkConfirm("启用规则脚本",
        "允许当前订阅源的注入脚本和提取正文中的脚本，仅在本次阅读会话生效。普通网页 JavaScript 无需此授权。",
        "启用", { confirmScripts = false }, destructive = false) { confirmScripts = false; injectionGranted = true }
    importRequest?.let { request ->
        InkConfirm("导入${request.label}",
            "网站请求导入以下配置：\n${request.url}\n仅在你确认后打开导入流程，请检查来源并只导入可信规则。",
            "继续导入", { importRequest = null }, destructive = false) {
            importRequest = null
            openSubscriptionImport(host, request)
        }
    }
    external?.let { url ->
        InkConfirm("离开规则正文", "将在浏览器中打开：\n$url", "打开浏览器", { external = null }, destructive = false) {
            external = null
            openRssExternal(host, url)
        }
    }
}

@Composable
@Suppress("DEPRECATION")
@SuppressLint("SetJavaScriptEnabled")
private fun SafeRssWebView(initial: String?, html: String?, source: RssSource?, scripts: Boolean,
                           injection: Boolean, browser: SubscriptionBrowser, onRead: () -> Unit,
                           external: (String) -> Unit,
                           confirmImport: (SubscriptionImport, Boolean) -> Unit) {
    var loading by remember { mutableStateOf(true) }
    var failure by remember { mutableStateOf<String?>(null) }
    var marked by remember { mutableStateOf(false) }
    val mark by rememberUpdatedState(onRead)
    val leave by rememberUpdatedState(external)
    val requestImport by rememberUpdatedState(confirmImport)
    val filter = remember(source?.contentBlacklist, source?.contentWhitelist) {
        RssWebFilter(source?.contentBlacklist, source?.contentWhitelist)
    }
    val https = initial?.startsWith("https://", true) == true
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    browser.attach(this, initial)
                    settings.apply {
                        javaScriptEnabled = scripts
                        javaScriptCanOpenWindowsAutomatically = false
                        domStorageEnabled = scripts && html == null
                        setSupportMultipleWindows(false)
                        allowFileAccess = false
                        allowContentAccess = false
                        allowFileAccessFromFileURLs = false
                        allowUniversalAccessFromFileURLs = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        mediaPlaybackRequiresUserGesture = true
                        setGeolocationEnabled(false)
                        builtInZoomControls = true
                        displayZoomControls = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) safeBrowsingEnabled = true
                    }
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                    webChromeClient = object : WebChromeClient() {
                        override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
                        override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
                            callback?.invoke(origin.orEmpty(), false, false)
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        private fun route(raw: String, main: Boolean, gesture: Boolean): Boolean {
                            if (main) parseSubscriptionImport(raw)?.let { requestImport(it, gesture); return true }
                            val url = rssWebUrl(raw) ?: return true
                            if (!filter.permits(url) || (https && url.startsWith("http://", true))) return true
                            if (!main) return false
                            // Actual websites can navigate between HTTP(S) origins as in a normal
                            // reader browser; rule-derived HTML remains opaque and cannot launch
                            // arbitrary apps. Injection is restricted to the initial source origin.
                            if (html == null || rssSameWebOrigin(initial, url)) return false
                            leave(url)
                            return true
                        }

                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                            route(request.url.toString(), request.isForMainFrame, request.hasGesture())

                        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                            route(url, true, false)

                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val url = request.url.toString()
                            val scheme = request.url.scheme.orEmpty().lowercase()
                            if (scheme == "data" || scheme == "blob" || url == "about:blank") return null
                            val valid = rssWebUrl(url) ?: return blockedWebResource()
                            if (https && scheme == "http" || !filter.permits(valid)) return blockedWebResource()
                            return null
                        }

                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            loading = true
                            failure = null
                            browser.update(view, url)
                        }

                        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                            browser.update(view, url)
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            loading = false
                            browser.update(view, url)
                            if (failure != null) return
                            val suppliedDocument = html != null && (url == null || url == "about:blank" || url.startsWith("data:"))
                            val served = rssWebUrl(url.orEmpty()) != null
                            if (!marked && (suppliedDocument || served)) {
                                marked = true
                                mark()
                            }
                            if (injection && (suppliedDocument || (served && rssSameWebOrigin(initial, url.orEmpty())))) {
                                source?.injectJs?.takeIf(String::isNotBlank)?.let { view.evaluateJavascript(it, null) }
                            }
                        }

                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (request.isForMainFrame) { loading = false; failure = "网页加载失败，请刷新重试。" }
                        }

                        override fun onReceivedError(view: WebView, errorCode: Int, description: String?, failingUrl: String?) {
                            loading = false
                            failure = "网页加载失败，请刷新重试。"
                        }

                        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                            if (request.isForMainFrame) { loading = false; failure = "网页返回错误，请刷新重试。" }
                        }

                        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                            handler.cancel()
                            loading = false
                            failure = "网页证书校验失败，已停止访问。"
                        }
                    }
                    setDownloadListener { _, _, _, _, _ ->
                        Toast.makeText(context, "请在浏览器中处理网页下载", Toast.LENGTH_SHORT).show()
                    }
                    // Extracted HTML never acquires a remote site's origin or cookies.
                    if (html != null) loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                    else initial?.let { url ->
                        if (filter.permits(url)) loadUrl(url)
                        else { loading = false; failure = "订阅源的网页过滤规则已拦截此地址。" }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { view ->
                browser.release(view)
                view.stopLoading()
                view.onPause()
                view.webViewClient = WebViewClient()
                view.webChromeClient = WebChromeClient()
                view.removeAllViews()
                view.destroy()
            },
            update = {}
        )
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter), color = Jade)
        failure?.let { Text(it, Modifier.align(Alignment.TopCenter).padding(12.dp), color = MaterialTheme.colorScheme.error) }
    }
}
