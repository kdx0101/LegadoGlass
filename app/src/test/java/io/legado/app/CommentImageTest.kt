package io.legado.app

import io.legado.app.constant.AppPattern
import io.legado.app.help.book.CommentImage
import org.junit.Assert.*
import org.junit.Test

class CommentImageTest {
    private val chapter = """https://example.invalid/chapter.png,{"js":"showFanqieComment('https://example.invalid/chapter')"}"""
    private val paragraph = """https://example.invalid/bubble.png,{"click":"showCmt('https://example.invalid/paragraph')"}"""
    private val god = """https://example.invalid/card.png,{"commentType":"god","commentText":"这句很有趣。","commentUrl":"https://example.invalid/comment"}"""
    private fun image(src: String) = "<img src='$src'>"
    private fun firstSource(line: String): String {
        val matcher = AppPattern.imgPattern.matcher(line)
        assertTrue(matcher.find())
        return matcher.group(1)!!
    }

    @Test fun explicitCommentCardKeepsTextAndValidatedUrl() {
        val card = CommentImage.parse(god)!!
        assertTrue(card.isGodComment)
        assertEquals("这句很有趣。", card.cardText)
        assertEquals("https://example.invalid/comment", card.url)
        assertTrue(CommentImage.hasBlockCard(image(god)))
    }

    @Test fun distinctFiltersDoNotHideOtherCommentsOrOrdinaryImages() {
        val body = "正文" + image(chapter) + image(paragraph) + image(god) +
            image("https://example.invalid/ordinary.jpg")
        val hidden = CommentImage.filter(body, chapters = true, paragraphs = true, god = false)
        assertTrue(hidden.contains("showFanqieComment"))
        assertTrue(hidden.contains("showCmt"))
        assertTrue(hidden.contains("ordinary.jpg"))
        assertFalse(hidden.contains("commentText"))

        val onlyGod = CommentImage.filter(body, chapters = false, paragraphs = false, god = true)
        assertTrue(onlyGod.contains("commentText"))
        assertFalse(onlyGod.contains("showFanqieComment"))
        assertFalse(onlyGod.contains("showCmt"))
    }

    @Test fun explicitPlainTextBecomesLocalCardWithoutLosingQuotedText() {
        val sourceText = "　　【神评论】这是一个 \"例子\"，含有 < 和 > 及 ' 。"
        val formatted = CommentImage.filter(sourceText, true, true, true)
        val card = CommentImage.parse(firstSource(formatted))!!
        assertEquals("这是一个 \"例子\"，含有 < 和 > 及 ' 。", card.cardText)
        assertNull(card.url)
        assertTrue(CommentImage.hasBlockCard(formatted))
        assertEquals("", CommentImage.filter(sourceText, true, true, false))
        val prose = "他读到了一个神评论，然后继续前进。"
        assertEquals(prose, CommentImage.filter(prose, true, true, false))
    }

    @Test fun blockCardDoesNotMoveAdjacentParagraphBadges() {
        val before = "小说正文" + image(paragraph)
        val block = image(god)
        val parts = CommentImage.splitGodCards(before + block + "后文")
        assertEquals(listOf(before, block, "后文"), parts)
        assertFalse(CommentImage.hasBlockCard(parts.first()))
        assertTrue(CommentImage.hasBlockCard(parts[1]))
    }

    @Test fun godHandlerIsRecognizedWithoutExecutingIt() {
        val src = """https://example.invalid/card.png,{"click":"showGodComment('https://example.invalid/discussion')"}"""
        val card = CommentImage.parse(src)!!
        assertEquals("https://example.invalid/card.png", card.image)
        assertEquals("https://example.invalid/discussion", card.url)
        assertEquals("神评论", card.title)
        assertNull(card.cardText)
        assertEquals("", CommentImage.filter(image(src), true, true, false))
    }

    @Test fun localOrJavascriptCommentLinksAreNotOpened() {
        val unsafe = """https://example.invalid/card.png,{"commentType":"god","commentText":"文本","commentUrl":"javascript:alert(1)"}"""
        assertNull(CommentImage.parse(unsafe)?.url)
        val deceptive = """https://example.invalid/card.png,{"commentType":"god","commentText":"文本","commentUrl":"https://example.invalid@other.invalid/"}"""
        assertNull(CommentImage.parse(deceptive)?.url)
        assertNull(CommentImage.parse("""https://example.invalid/ordinary.png,{"commentType":"other"}"""))
    }

    @Test fun paragraphCountIsReadOnlyFromExplicitSourceMetadata() {
        val counted = """https://example.invalid/bubble.svg,{"click":"showCmt('https://example.invalid/discussion')","commentCount":"99+"}"""
        assertEquals("99+", CommentImage.parse(counted)?.countLabel)
        assertEquals("36", CommentImage.parse(counted.replace("\"99+\"", "36"))?.countLabel)
        assertNull(CommentImage.parse(paragraph)?.countLabel)
        assertNull(CommentImage.parse(counted.replace("99+", "unknown"))?.countLabel)
        assertNull(CommentImage.parse(chapter)?.countLabel)
    }
}
