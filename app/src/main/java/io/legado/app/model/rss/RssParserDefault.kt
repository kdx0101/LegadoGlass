package io.legado.app.model.rss

import io.legado.app.data.entities.RssArticle
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/** Parse feed XML without loading resources or evaluating HTML. */
object RssParserDefault {
    private fun Element.childTag(vararg tags: String): Element? =
        tags.firstNotNullOfOrNull { tag -> children().firstOrNull { it.tagName().equals(tag, true) } }

    private fun Element.payload(): String =
        if (childrenSize() == 0) wholeText().trim() else html()

    fun parseXML(sortName: String, xml: String, sourceUrl: String, base: String = sourceUrl):
        Pair<MutableList<RssArticle>, String?> {
        val doc = Jsoup.parse(xml, base, Parser.xmlParser())
        val rows = doc.getAllElements().filter { it.tagName().substringAfter(':').lowercase() in setOf("entry", "item") }
        return rows.mapNotNullTo(mutableListOf<RssArticle>()) { row ->
            val link = row.children().firstOrNull {
                it.tagName().substringAfter(':').equals("link", true) &&
                    it.attr("rel").lowercase() in setOf("", "alternate")
            }
            val raw = link?.attr("href").orEmpty().ifBlank { link?.text().orEmpty() }
                .ifBlank { row.childTag("guid", "id")?.text().orEmpty().takeIf { it.startsWith("http") }.orEmpty() }
            if (raw.isBlank()) return@mapNotNullTo null
            val url = org.jsoup.internal.StringUtil.resolve(base, raw.trim())
            if (url.isEmpty()) return@mapNotNullTo null
            val description = row.childTag("description", "summary", "atom:summary")?.payload()
            val content = row.childTag("content:encoded", "content", "atom:content")?.payload()
            val image = row.childTag("media:thumbnail", "media:content", "enclosure")
                ?.takeIf { !it.hasAttr("type") || it.attr("type").startsWith("image/") }
                ?.absUrl("url").orEmpty().ifBlank {
                    Jsoup.parseBodyFragment(description ?: content.orEmpty(), url).selectFirst("img[src]")?.absUrl("src").orEmpty()
                }
            RssArticle(origin = sourceUrl, sort = sortName, link = url,
                title = row.childTag("title", "atom:title")?.text().orEmpty().ifBlank { url },
                pubDate = row.childTag("pubDate", "published", "updated", "dc:date", "time", "atom:updated")?.text(),
                image = image.takeIf { it.isNotEmpty() }, content = content, description = description)
        } to null
    }
}
