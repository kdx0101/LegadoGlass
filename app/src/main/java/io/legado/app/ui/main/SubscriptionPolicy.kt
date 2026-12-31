package io.legado.app.ui.main

import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssSource

/** Prefer original subscription browsing; only fall back to native reading for unusable links and empty content. */
internal fun subscriptionStartsInWeb(source: RssSource?, article: RssArticle): Boolean {
    return rssArticleWebUrl(article.origin, article.link, source) != null ||
        !article.content.isNullOrBlank() || !article.description.isNullOrBlank()
}

/** Do not prefetch inactive categories, load repeatedly on errors, or start concurrent page requests. */
internal fun shouldLoadMoreSubscription(active: Boolean, scrolling: Boolean, nearEnd: Boolean,
                                        pending: Boolean, error: Boolean, next: String?): Boolean =
    active && scrolling && nearEnd && !pending && !error && !next.isNullOrBlank()

/** Normal website JS is not permission to run rule-injected or extracted-document scripts. */
internal fun subscriptionWebJavaScript(original: Boolean, websiteJs: Boolean, injectionEnabled: Boolean): Boolean =
    if (original) websiteJs || injectionEnabled else injectionEnabled

internal data class SubscriptionImport(val type: String, val label: String, val url: String)

/** Accept only the existing reader import routes and validated network source URLs. */
internal fun parseSubscriptionImport(raw: String): SubscriptionImport? {
    if (raw.length > 8192) return null
    val uri = runCatching { java.net.URI(raw) }.getOrNull() ?: return null
    if (uri.scheme?.lowercase() !in listOf("legado", "yuedu") ||
        uri.rawAuthority != uri.host || uri.rawFragment != null) return null
    val type = when {
        uri.host == "import" -> uri.path?.removePrefix("/")
        uri.path == "/importonline" -> when (uri.host) {
            "booksource" -> "bookSource"
            "rsssource" -> "rssSource"
            "replace" -> "replaceRule"
            else -> null
        }
        else -> null
    } ?: return null
    val label = when (type) {
        "bookSource" -> "书源"
        "rssSource" -> "订阅源"
        "replaceRule" -> "替换规则"
        "textTocRule" -> "目录规则"
        "httpTTS" -> "朗读引擎"
        "dictRule" -> "词典规则"
        "theme" -> "主题"
        "readConfig" -> "阅读配置"
        "addToBookshelf" -> "书籍"
        else -> return null
    }
    val query = uri.rawQuery ?: return null
    if (!query.startsWith("src=") || '&' in query) return null
    val decoded = runCatching { java.net.URLDecoder.decode(query.substring(4), "UTF-8") }.getOrNull() ?: return null
    val url = rssWebUrl(decoded) ?: return null
    return SubscriptionImport(type, label, url)
}
