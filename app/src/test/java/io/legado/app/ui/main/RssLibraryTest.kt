package io.legado.app.ui.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RssLibraryTest {
    private fun rssText(html: String?) =
        articleBlocks(html, "https://example.org/").joinToString("\n") { it.value }

    @Test fun cacheExpiryUsesReadRetentionWindow() {
        val now = 1_000_000_000L
        assertNull(rssCacheCutoff(0, now))
        assertEquals(now - 7 * 86400000L, rssCacheCutoff(7, now))
    }

    @Test fun normalizesPlainFeeds() {
        assertEquals("https://example.org/", rssWebUrl("  https://EXAMPLE.org "))
        assertEquals("http://example.org/news?a=1&b=2", rssWebUrl("http://example.org/news?a=1&b=2"))
    }

    @Test fun rejectsInvalidAddressesAndScriptRules() {
        listOf("", "file:///test.xml", "javascript:demo", "https://user:pass@example.org",
            "https://example.org/{{rule}}", "https://example.org/feed,{\"method\":\"POST\"}",
            "https://example.org/@js:test").forEach { assertNull(it, rssWebUrl(it)) }
    }

    @Test fun stripsMarkupButKeepsLineBreaks() {
        assertEquals("A & B\nC\nD", rssText("<p>A &amp; B<br>C</p><p>D</p><script>hidden</script>"))
    }

    @Test fun keepsPlainText() {
        assertEquals("", rssText(null))
        assertEquals("one\ntwo", rssText(" one\ntwo "))
    }

    @Test fun traditionalFeedKeepsContentAndUsesRedirectBase() {
        val xml = """<rss><channel><item><title>A</title><link>story</link>
            <content:encoded><![CDATA[<p>Body</p>]]></content:encoded>
            <enclosure type="image/jpeg" url="/cover.jpg"/></item></channel></rss>"""
        val row = io.legado.app.model.rss.RssParserDefault.parseXML("books", xml,
            "https://original.org/", "https://example.org/path/").first.single()
        assertEquals("https://example.org/path/story", row.link)
        assertEquals("https://example.org/cover.jpg", row.image)
        assertEquals("https://original.org/", row.origin)
        assertEquals("<p>Body</p>", row.content)
    }

    @Test fun atomChoosesAlternateLink() {
        val xml = """<feed xmlns="http://www.w3.org/2005/Atom"><entry>
            <link rel="self" href="/feed"/><link rel="alternate" href="/post"/>
            <title>A</title><updated>2026-12-01</updated><summary>Intro</summary></entry></feed>"""
        val row = io.legado.app.model.rss.RssParserDefault.parseXML("", xml, "https://example.org/").first.single()
        assertEquals("https://example.org/post", row.link)
        assertEquals("Intro", row.description)
        assertEquals("2026-12-01", row.pubDate)
    }

    @Test fun opmlFiltersInvalidLinksAndDuplicates() {
        val xml = """<opml><body><outline text="Novel"><outline title="Feed" xmlUrl="https://example.org/rss"/>
          <outline xmlUrl="https://example.org/rss"/><outline xmlUrl="file:///local"/></outline></body></opml>"""
        val row = parseOutlines(xml).single()
        assertEquals("Novel", row.sourceGroup)
        assertEquals("Feed", row.sourceName)
    }

    @Test fun keepsInlineImageOrderAndRejectsLocalFiles() {
        val blocks = articleBlocks("""<p>A<img src="/a.jpg">B<img src="file:///x"></p>""", "https://example.org/")
        assertEquals(listOf(ArticleBlock("A"), ArticleBlock("https://example.org/a.jpg", true), ArticleBlock("B")), blocks)
    }

    @Test fun sameArticleFromDifferentSourcesHasIndependentReadState() {
        org.junit.Assert.assertNotEquals(recordKey("a","b"), recordKey("c","b"))
    }
}
