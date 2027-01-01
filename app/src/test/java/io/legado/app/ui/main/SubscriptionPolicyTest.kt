package io.legado.app.ui.main

import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssSource
import org.junit.Assert.*
import org.junit.Test

class SubscriptionPolicyTest {
    @Test fun subscriptionsNeverExposeThePrimaryDock() {
        for (discover in listOf(false, true)) {
            assertFalse("rss" in primaryShelfRoutes(discover))
            assertTrue("settings" in primaryShelfRoutes(discover))
        }
    }

    @Test fun subscriptionPrefersWebWhenAUrlOrBodyExists() {
        val url = "https://example.org"
        val row = RssArticle(origin = url, link = "$url/article")
        val ordinary = RssSource(sourceUrl = url)
        assertTrue(subscriptionStartsInWeb(ordinary, row))
        assertTrue(subscriptionStartsInWeb(ordinary.copy(ruleArticles = ".items"), row))
        assertTrue(subscriptionStartsInWeb(ordinary.copy(sortUrl = "新闻::/news"), row))
        assertTrue(subscriptionStartsInWeb(ordinary.copy(singleUrl = true), row))
        assertTrue(subscriptionStartsInWeb(null, row))
        assertFalse(subscriptionStartsInWeb(ordinary.copy(singleUrl = true),
            RssArticle(origin = url, link = "@js: getUrl()")))
    }

    @Test fun legacySourceGroupsAreNotTreatedAsOneGroup() {
        assertEquals(listOf("新闻", "工具", "社区"), subscriptionGroups(
            RssSource(sourceGroup = "新闻, 工具；社区,新闻")))
        assertEquals(listOf("未分组"), subscriptionGroups(RssSource(sourceGroup = "")))
    }

    @Test fun autoPagingOnlyOccursForActiveUserScrollAndHealthyNextPage() {
        val next = "https://example.org/next"
        assertTrue(shouldLoadMoreSubscription(true, true, true, false, false, next))
        assertFalse(shouldLoadMoreSubscription(false, true, true, false, false, next))
        assertFalse(shouldLoadMoreSubscription(true, false, true, false, false, next))
        assertFalse(shouldLoadMoreSubscription(true, true, false, false, false, next))
        assertFalse(shouldLoadMoreSubscription(true, true, true, true, false, next))
        assertFalse(shouldLoadMoreSubscription(true, true, true, false, true, next))
        assertFalse(shouldLoadMoreSubscription(true, true, true, false, false, null))
    }

    @Test fun websiteJavascriptDoesNotEnableExtractedScripts() {
        assertTrue(subscriptionWebJavaScript(true, true, false))
        assertFalse(subscriptionWebJavaScript(true, false, false))
        assertFalse(subscriptionWebJavaScript(false, true, false))
        assertTrue(subscriptionWebJavaScript(false, false, true))
    }

    @Test fun importsOnlyRecognizedRoutesWithNetworkUrls() {
        val url = "https://example.org/sources.json"
        assertEquals(SubscriptionImport("bookSource", "书源", url),
            parseSubscriptionImport("legado://import/bookSource?src=https%3A%2F%2Fexample.org%2Fsources.json"))
        assertEquals(SubscriptionImport("rssSource", "订阅源", url),
            parseSubscriptionImport("yuedu://rsssource/importonline?src=$url"))
        listOf("legado://import/unknown?src=$url", "intent://import/bookSource?src=$url",
            "legado://import/bookSource?src=file%3A%2F%2F%2Fsdcard%2Fsecret",
            "legado://import/bookSource?src=$url&src=https://evil.test", "legado://user@import/bookSource?src=$url")
            .forEach { assertNull(it, parseSubscriptionImport(it)) }
    }
}
