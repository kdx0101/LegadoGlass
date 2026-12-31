package io.legado.app.ui.main

import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssSource
import org.junit.Assert.*
import org.junit.Test

class SubscriptionPolicyTest {
    @Test fun ruleAndWebsiteSourcesPreferWebButFeedKeepsNative() {
        val url = "https://example.org"
        val row = RssArticle(origin = url, link = "$url/article")
        val ordinary = RssSource(sourceUrl = url)
        assertFalse(subscriptionStartsInWeb(ordinary, row))
        assertTrue(subscriptionStartsInWeb(ordinary.copy(ruleArticles = ".items"), row))
        assertTrue(subscriptionStartsInWeb(ordinary.copy(sortUrl = "新闻::/news"), row))
        assertTrue(subscriptionStartsInWeb(ordinary.copy(singleUrl = true), row))
        assertFalse(subscriptionStartsInWeb(null, row))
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
}
