package io.legado.app.ui.main

import io.legado.app.data.appDb
import io.legado.app.data.dao.sameBodyRules
import io.legado.app.data.AppDatabase
import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssArticleCategory
import io.legado.app.data.entities.RssSource
import io.legado.app.model.rss.Rss
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import io.legado.app.help.http.okHttpClient
import io.legado.app.help.http.newCallResponseBody
import io.legado.app.help.source.sortUrls
import kotlinx.coroutines.*
import splitties.init.appCtx

internal fun rssWebUrl(value: String): String? {
    val url = value.trim()
    // Plain feed addresses must not carry Legado request options or script templates.
    if (url.any { it.isWhitespace() || it in "{}<>" } || url.contains("@js:", true)) return null
    return url.toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() }?.toString()
}

internal data class FeedRequest(val url: String, val page: Int, val revision: Int = 0)

internal suspend fun refreshFeed(source: RssSource, sort: String, request: FeedRequest): String? {
    val (articles, next) = Rss.getArticlesAwait(sort, request.url, source, request.page)
    val rows = articles.filter { it.link.isNotBlank() }.distinctBy { it.link }
    if (rows.isEmpty()) {
        check(request.page > 1) { "未解析到文章，请检查订阅地址或规则" }
        return null
    }
    val days = appCtx.getSharedPreferences("rss_reader", 0).getInt("expire", 0)
    val now = System.currentTimeMillis()
    cacheFeedPage(appDb, source, sort, request.page, rows, rssCacheCutoff(days, now), now)
    return next?.takeIf { it.isNotBlank() }
}

internal fun rssCacheCutoff(days: Int, now: Long): Long? =
    if (days > 0) now - days * 86400000L else null

/** Keep the article once, but store each category's independent order and membership. */
internal fun cacheFeedPage(
    db: AppDatabase,
    source: RssSource,
    sort: String,
    page: Int,
    rows: List<RssArticle>,
    expiry: Long?,
    now: Long = System.currentTimeMillis()
) {
    val dao = db.rssArticleDao
    db.runInTransaction {
        val current = db.rssSourceDao.getByKey(source.sourceUrl) ?: return@runInTransaction
        if (!current.enabled || !current.sameBodyRules(source)) return@runInTransaction
        val start = if (page == 1) now
            else (dao.oldestOrder(source.sourceUrl, sort).takeIf { it != 0L } ?: now) - 1
        rows.forEachIndexed { index, article -> article.order = start - index }
        val categories = rows.map { RssArticleCategory(it.origin, it.link, sort, it.order) }.toTypedArray()
        if (page == 1) {
            rows.filter { it.content.isNullOrBlank() }.forEach {
                it.content = dao.get(it.origin, it.link)?.content
            }
            dao.insert(*rows.toTypedArray())
            dao.replaceCategories(*categories)
            // Retain older pages. The first page is only a window into the feed.
        } else {
            dao.append(*rows.toTypedArray())
            // The article may already exist under another category.
            dao.appendCategories(*categories)
        }
        // Retention applies to freshly fetched as well as older cache rows, atomically.
        // Read records remain, so subsequent refreshes cannot resurrect expired articles.
        expiry?.let { dao.trimRead(it, source.sourceUrl) }
    }
}

internal fun recordKey(origin: String, link: String) = "$origin\n$link"

internal suspend fun refreshSubscriptions(sources: List<RssSource>): Int = supervisorScope {
    val slots = kotlinx.coroutines.sync.Semaphore(3)
    sources.filter { it.enabled && !it.singleUrl }.map { source ->
        async(Dispatchers.IO) {
            slots.acquire()
            try {
                withTimeoutOrNull(45000) {
                    source.sortUrls().ifEmpty { listOf("" to source.sourceUrl) }.forEach { (sort, url) ->
                        refreshFeed(source, sort, FeedRequest(url, 1))
                    }
                    true
                } ?: false
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                false
            } finally { slots.release() }
        }
    }.awaitAll().count { !it }
}

internal fun parseOutlines(xml: String): List<RssSource> {
    val doc = Jsoup.parse(xml, "", Parser.xmlParser())
    return doc.select("outline").mapNotNull { item ->
        val address = rssWebUrl(item.attr("xmlUrl")) ?: return@mapNotNull null
        val name = item.attr("title").ifBlank { item.attr("text") }.ifBlank { address }
        val parent = item.parent()?.takeIf { it.tagName() == "outline" }
        RssSource(sourceUrl = address, sourceName = name,
            sourceGroup = parent?.let { it.attr("text").ifBlank { it.attr("title") } })
    }.distinctBy { it.sourceUrl }
}

internal suspend fun inspectFeed(address: String): Pair<String, String> {
    val text = okHttpClient.newCallResponseBody { url(address) }.charStream().use {
        val buf = CharArray(65536)
        var used = 0
        while (used < buf.size) {
            val n = it.read(buf, used, buf.size - used)
            if (n < 0) break
            used += n
        }
        String(buf, 0, used)
    }
    val root = Jsoup.parse(text, address, Parser.xmlParser()).selectFirst("channel,feed")
        ?: return "" to ""
    val icon = root.selectFirst("image > url,icon,logo")?.text().orEmpty()
    val base = address.toHttpUrlOrNull()
    return root.selectFirst("title")?.text().orEmpty() to
        (base?.resolve(icon.ifBlank { "/favicon.ico" })?.toString() ?: "")
}

internal fun saveSubscription(old: RssSource, updated: RssSource) {
    val dao = appDb.rssSourceDao
    appDb.runInTransaction {
        val from = old.sourceUrl
        val to = updated.sourceUrl
        if (from == to) {
            dao.update(updated)
        } else {
            check(!dao.has(to)) { "该订阅地址已存在" }
            if (from.isNotEmpty()) {
                if (!old.sameBodyRules(updated)) dao.invalidateBodies(from)
                appDb.rssArticleDao.updateOrigin(to, from)
                appDb.rssStarDao.updateOrigin(to, from)
                appDb.rssReadRecordDao.moveOrigin(from, to)
                dao.delete(from)
            }
            dao.insert(if (from.isEmpty()) updated.copy(customOrder = dao.maxOrder + 1) else updated)
        }
    }
}

internal data class ArticleBlock(val value: String, val image: Boolean = false)

internal fun articleBlocks(html: String?, base: String): List<ArticleBlock> {
    if (html.isNullOrBlank()) return emptyList()
    val doc = Jsoup.parseBodyFragment(html, base)
    doc.select("script, style, iframe").remove()
    val images = mutableMapOf<String, String>()
    doc.select("img").forEach { img ->
        val url = rssWebUrl(img.absUrl("data-src").ifBlank { img.absUrl("src") })
        if (url != null) {
            val token = "\uFFFC" + images.size
            images[token] = url
            img.before(org.jsoup.nodes.TextNode("\n$token\n"))
        }
        img.remove()
    }
    doc.select("p, div, li, h1, h2, h3, blockquote").forEach { it.before(org.jsoup.nodes.TextNode("\n")) }
    return doc.body().wholeText().lineSequence().map(String::trim).filter(String::isNotBlank)
        .map { images[it]?.let { url -> ArticleBlock(url, true) } ?: ArticleBlock(it) }.toList()
}
