package io.legado.app.ui.main

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.http.SslError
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
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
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

@Composable
internal fun RssWebPane(host: MainActivity, body: String?, pageUrl: String?, base: String?,
                        source: RssSource?, onRead: () -> Unit) {
    val hasBody = !body.isNullOrBlank()
    var original by remember(pageUrl) { mutableStateOf(!hasBody) }
    var scripts by remember { mutableStateOf(false) }
    var confirmScripts by remember { mutableStateOf(false) }
    var external by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val allowScripts = scripts && source?.enableJs == true
    val read by rememberUpdatedState(onRead)
    val htmlBase = base.takeIf { source?.loadWithBaseUrl != false }
    val document by key(body, htmlBase, source?.style, allowScripts) {
        produceState<String?>(null) {
            value = if (hasBody) withContext(Dispatchers.Default) {
                rssArticleWebHtml(body.orEmpty(), htmlBase, source?.style, allowScripts)
            } else null
        }
    }
    var toolsVisible by remember(original, allowScripts, revision) { mutableStateOf(true) }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        if (toolsVisible) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (original) "原网页" else "文章 HTML", color = Jade, fontSize = 13.sp,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hasBody && pageUrl != null) TextButton({ original = !original }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text(if (original) "看正文" else "看原网页", color = Jade, maxLines = 1)
            }
            if (source?.enableJs == true) TextButton({
                if (allowScripts) scripts = false else confirmScripts = true
            }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text(if (allowScripts) "关闭脚本" else "启用脚本", color = Jade, maxLines = 1) }
            TextButton({ revision++ }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("刷新", color = Jade) }
        }
        if (original && pageUrl == null) {
            RssNotice("此文章没有可直接访问的网页地址；脚本或请求规则请使用原生阅读。")
        } else if (!original && document == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { InkRipple() }
        } else {
            val rendered = if (original) null else document
            val initial = if (original) pageUrl else htmlBase
            key(original, rendered, initial, allowScripts, revision) {
                SafeRssWebView(initial, rendered, source, allowScripts, onRead = { read() },
                    external = { external = it }, showTools = { toolsVisible = it })
            }
        }
    }
    if (confirmScripts) InkConfirm("启用网页脚本", "仅对当前阅读会话启用网页 JavaScript 和此订阅源配置的注入脚本。请确认信任该订阅源。", "启用",
        { confirmScripts = false }, destructive = false) { confirmScripts = false; scripts = true }
    external?.let { url ->
        InkConfirm("离开订阅网页", "将在浏览器中打开：\n$url", "打开浏览器", { external = null }, destructive = false) {
            external = null
            openRssExternal(host, url)
        }
    }
}

@Composable
@Suppress("DEPRECATION")
@SuppressLint("SetJavaScriptEnabled")
private fun SafeRssWebView(initial: String?, html: String?, source: RssSource?, scripts: Boolean,
                           onRead: () -> Unit, external: (String) -> Unit, showTools: (Boolean) -> Unit) {
    var loading by remember { mutableStateOf(true) }
    var failure by remember { mutableStateOf<String?>(null) }
    var marked by remember { mutableStateOf(false) }
    val mark by rememberUpdatedState(onRead)
    val leave by rememberUpdatedState(external)
    val tools by rememberUpdatedState(showTools)
    val filter = remember(source?.contentBlacklist, source?.contentWhitelist) {
        RssWebFilter(source?.contentBlacklist, source?.contentWhitelist)
    }
    val https = initial?.startsWith("https://", true) == true
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    if (Build.VERSION.SDK_INT >= 23) {
                        val threshold = (resources.displayMetrics.density * 56).toInt()
                        var anchor = 0
                        setOnScrollChangeListener { _, _, y, _, _ ->
                            if (y <= 0 || anchor - y > threshold || !canScrollVertically(1)) {
                                tools(true)
                                anchor = y
                            } else if (y - anchor > threshold) {
                                tools(false)
                                anchor = y
                            }
                        }
                    }
                    settings.apply {
                        javaScriptEnabled = scripts
                        javaScriptCanOpenWindowsAutomatically = false
                        domStorageEnabled = scripts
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
                        private fun route(raw: String, main: Boolean): Boolean {
                            val url = rssWebUrl(raw) ?: return true
                            if (!filter.permits(url)) return true
                            if (!main) return https && url.startsWith("http://", true)
                            if (rssSameWebOrigin(initial, url)) return false
                            // No web redirects, custom schemes or links launch an app automatically.
                            leave(url)
                            return true
                        }

                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                            route(request.url.toString(), request.isForMainFrame)

                        @Suppress("DEPRECATION")
                        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = route(url, true)

                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val url = request.url.toString()
                            val scheme = request.url.scheme.orEmpty().lowercase()
                            // The supplied document has a data/opaque origin; image data and
                            // media blob URLs are allowed, never file/content/local app schemes.
                            if (scheme == "data" || scheme == "blob" || url == "about:blank") return null
                            val valid = rssWebUrl(url) ?: return blockedWebResource()
                            if (https && scheme == "http" || !filter.permits(valid)) return blockedWebResource()
                            return null
                        }

                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            loading = true
                            failure = null
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            loading = false
                            if (failure != null) return
                            val suppliedDocument = html != null && (url == null || url == "about:blank" || url.startsWith("data:"))
                            val servedPage = rssWebUrl(url.orEmpty()) != null && rssSameWebOrigin(initial, url.orEmpty())
                            if (!marked && (suppliedDocument || servedPage)) {
                                marked = true
                                mark()
                            }
                            if (scripts && (suppliedDocument || servedPage)) {
                                source?.injectJs?.takeIf(String::isNotBlank)?.let { view.evaluateJavascript(it, null) }
                            }
                        }

                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (request.isForMainFrame) { loading = false; failure = "网页加载失败，请刷新重试。" }
                        }

                        @Suppress("DEPRECATION")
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
                    // An RSS fragment is NOT served by its purported website. Using
                    // a remote loadData base would incorrectly grant its origin/cookies.
                    if (html != null) loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                    else initial?.let { url ->
                        if (filter.permits(url)) loadUrl(url)
                        else { loading = false; failure = "订阅源的网页过滤规则已拦截此地址。" }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { view ->
                if (Build.VERSION.SDK_INT >= 23) view.setOnScrollChangeListener(null)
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
