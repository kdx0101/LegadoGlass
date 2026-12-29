package io.legado.app.ui.main

import io.legado.app.data.entities.RssSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Test

class RssAdvancedRulesTest {
    @Test fun plainAddressPathStillNormalizesAndRejectsRules() {
        assertEquals("https://example.org/", rssDraftAddress(" https://EXAMPLE.org ", "", false))
        listOf("file:///x", "javascript:alert(1)", "https://u:p@example.org",
            "https://example.org/feed,{\"method\":\"POST\"}", "@js:'https://example.org/'")
            .forEach { assertNull(it, rssDraftAddress(it, "", false)) }
    }

    @Test fun advancedModePreservesSupportedRuleAddressesVerbatim() {
        listOf("https://example.org/feed,{\"method\":\"POST\",\"body\":\"a=b\"}",
            "https://example.org/feeds/{{page}}", "https://{{host}}/feed",
            "@js:'https://example.org/'", "<js>'https://example.org/'</js>")
            .forEach { assertEquals(it, it, rssDraftAddress(it, "", true)) }
        assertNull(rssDraftAddress("file:///x", "", true))
        assertNull(rssDraftAddress("https://u:p@example.org/feed,{\"method\":\"POST\"}", "", true))
    }

    @Test fun ordinaryEditRetainsPreviouslyImportedAdvancedAddress() {
        val imported = "https://example.org/feed,{\"method\":\"POST\"}"
        assertEquals(imported, rssDraftAddress(imported, imported, false))
        assertNull(rssDraftAddress(imported + " ", imported, false))
    }

    @Test fun mergingBaseFieldsPreservesAdvancedConfigurationAndDoesNotMutateOriginal() {
        val source = RssSource(sourceUrl = "https://example.org/", sourceName = "旧", sourceIcon = "icon",
            ruleArticles = "list", ruleTitle = "title", ruleContent = "body",
            loginUrl = "@js:login()", loginUi = "[]", loginCheckJs = "verify()",
            coverDecodeJs = "decode()", header = "{\"X\":\"Y\"}", jsLib = "lib",
            contentWhitelist = "allow", contentBlacklist = "block",
            shouldOverrideUrlLoading = "override", injectJs = "inject", style = "p {}",
            articleStyle = 2, enabledCookieJar = null, customOrder = 4, lastUpdateTime = 100L)
        val edited = source.copy(ruleContent = "newBody")
        val result = buildRssDraft(edited, "https://new.example.org/", " 新 ", " 分组 ", false)
        assertNotSame(source, result)
        assertEquals("https://example.org/", source.sourceUrl)
        assertEquals("body", source.ruleContent)
        assertEquals("https://new.example.org/", result.sourceUrl)
        assertEquals("新", result.sourceName)
        assertEquals("分组", result.sourceGroup)
        assertFalse(result.enabled)
        assertEquals("newBody", result.ruleContent)
        assertEquals(edited.ruleArticles, result.ruleArticles)
        assertEquals(edited.ruleTitle, result.ruleTitle)
        assertEquals(edited.loginUrl, result.loginUrl)
        assertEquals(edited.loginUi, result.loginUi)
        assertEquals(edited.loginCheckJs, result.loginCheckJs)
        assertEquals(edited.coverDecodeJs, result.coverDecodeJs)
        assertEquals(edited.header, result.header)
        assertEquals(edited.jsLib, result.jsLib)
        assertEquals(edited.contentWhitelist, result.contentWhitelist)
        assertEquals(edited.contentBlacklist, result.contentBlacklist)
        assertEquals(edited.shouldOverrideUrlLoading, result.shouldOverrideUrlLoading)
        assertEquals(edited.injectJs, result.injectJs)
        assertEquals(edited.style, result.style)
        assertEquals(edited.sourceIcon, result.sourceIcon)
        assertEquals(2, result.articleStyle)
        assertEquals(4, result.customOrder)
        assertEquals(100L, result.lastUpdateTime)
        assertNull(result.enabledCookieJar)
    }
}
