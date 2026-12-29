package io.legado.app.ui.main

import io.legado.app.data.entities.RssSource
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class RssWebModeTest {
    @Test fun resolvesSafeWebLinksAndSinglePageSource() {
        val origin = "https://example.org/feed/index"
        assertEquals("https://example.org/article", rssResolveWebUrl(origin, "../article"))
        assertEquals("https://example.org/article", rssArticleWebUrl(origin, origin,
            RssSource(sourceUrl = origin, singleUrl = true, sortUrl = "详情::../article")))
        assertEquals(origin, rssArticleWebUrl(origin, origin, RssSource(sourceUrl = origin, singleUrl = true)))
        assertNull(rssArticleWebUrl(origin, origin,
            RssSource(sourceUrl = origin, singleUrl = true, sortUrl = "@js:'https://example.org/article'")))
        assertNull(rssArticleWebUrl(origin, origin,
            RssSource(sourceUrl = origin, singleUrl = true, sortUrl = "https://example.org/page,{\"method\":\"POST\"}")))
    }

    @Test fun rejectsUnsafeNavigationSchemesAndCredentials() {
        val origin = "https://example.org/"
        listOf("file:///sdcard/test", "content://provider/file", "intent://test/#Intent;end",
            "javascript:alert(1)", "data:text/html,hello", "https://user:pass@example.org",
            "//user:pass@example.org", "https://example.org/{{rule}}", "@js:'x'")
            .forEach { assertNull(it, rssResolveWebUrl(origin, it)) }
        assertTrue(rssSameWebOrigin(origin, "https://example.org/path"))
        assertFalse(rssSameWebOrigin(origin, "https://example.org.evil.test/path"))
        assertFalse(rssSameWebOrigin(origin, "http://example.org/"))
        assertFalse(rssSameWebOrigin(origin, "https://example.org:444/"))
    }

    @Test fun keepsRichMarkupButUsesOnlyOwnBaseAndCsp() {
        val html = rssArticleWebHtml(
            """<base href="https://wrong.example/"><meta http-equiv="refresh" content="0;url=https://wrong.example/">
                <table><tr><td>标题</td></tr></table><a href="/article">阅读</a>
                <img src="/cover.png"><video controls src="/video.mp4"></video>
                <script>alert(1)</script><object data="file:///sdcard/test"></object>""",
            "https://example.org/feed/", "p { color: red; }", false)
        val doc = Jsoup.parse(html)
        assertEquals(1, doc.select("base").size)
        assertEquals("https://example.org/feed/", doc.selectFirst("base")?.attr("href"))
        assertEquals("标题", doc.select("td").text())
        assertEquals("/article", doc.selectFirst("a")?.attr("href"))
        assertEquals("/cover.png", doc.selectFirst("img")?.attr("src"))
        assertEquals("/video.mp4", doc.selectFirst("video")?.attr("src"))
        assertTrue(doc.selectFirst("video")?.hasAttr("controls") == true)
        assertTrue(doc.select("script, object, meta[http-equiv=refresh]").isEmpty())
        assertTrue(doc.selectFirst("meta[http-equiv=Content-Security-Policy]")?.attr("content")
            ?.contains("script-src 'none'") == true)
        assertTrue(html.contains("p { color: red; }"))
    }

    @Test fun scriptPolicyIsExplicitAndDoesNotGrantObjectOrFormAccess() {
        val html = rssArticleWebHtml("<script>document.title='ok'</script>", null, null, true)
        val doc = Jsoup.parse(html)
        assertEquals(1, doc.select("script").size)
        assertTrue(doc.select("base").isEmpty())
        val csp = doc.selectFirst("meta[http-equiv=Content-Security-Policy]")!!.attr("content")
        assertTrue(csp.contains("script-src 'unsafe-inline'"))
        assertTrue(csp.contains("object-src 'none'"))
        assertTrue(csp.contains("form-action 'none'"))
    }

    @Test fun sourceFilterFollowsLegacyBlacklistPrecedence() {
        val deny = RssWebFilter("https://example.org/ads,.*tracker.*", "https://only.test/")
        assertFalse(deny.permits("https://example.org/ads/banner"))
        assertFalse(deny.permits("https://other.test/tracker.js"))
        assertTrue(deny.permits("https://example.org/article"))
        val allow = RssWebFilter(null, "https://example.org/")
        assertTrue(allow.permits("https://example.org/article"))
        assertFalse(allow.permits("https://bad.test/article"))
    }
}
