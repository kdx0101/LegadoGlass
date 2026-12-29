package io.legado.app.ui.main

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.legado.app.data.AppDatabase
import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssReadRecord
import io.legado.app.data.entities.RssSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RssCacheTest {
    private lateinit var db: AppDatabase
    private val source = RssSource(sourceUrl = "https://example.org/rss", sourceName = "Feed")
    private fun article(link: String, sort: String, body: String? = null, origin: String = source.sourceUrl) =
        RssArticle(origin = origin, link = "https://example.org/$link", sort = sort, title = link, content = body)

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java
        ).allowMainThreadQueries().build()
        db.rssSourceDao.insert(source)
    }

    @After
    fun teardown() = db.close()

    @Test
    fun categoryMembershipSurvivesRefreshPaginationAndSourceMove() = runBlocking {
        val shared = article("shared", "A", "cached body")
        cacheFeedPage(db, source, "A", 1, listOf(shared, article("a", "A")), null, 1000)
        db.rssReadRecordDao.insertRecord(RssReadRecord(recordKey(shared.origin, shared.link), shared.title, 10))
        cacheFeedPage(db, source, "B", 1, listOf(article("b", "B"), article("shared", "B")), null, 2000)

        assertEquals(listOf("shared", "a"), db.rssArticleDao.flowByOriginSort(source.sourceUrl, "A").first().map { it.title })
        assertEquals(listOf("b", "shared"), db.rssArticleDao.flowByOriginSort(source.sourceUrl, "B").first().map { it.title })
        assertEquals("cached body", db.rssArticleDao.get(shared.origin, shared.link)?.content)
        assertTrue(db.rssArticleDao.flowByOriginSort(source.sourceUrl, "A").first().first().read)
        assertTrue(db.rssArticleDao.flowByOriginSort(source.sourceUrl, "B").first().last().read)
        assertEquals(3, db.rssArticleDao.timeline().first().size)
        assertEquals(2, db.rssArticleDao.counts().first().single().unread)

        cacheFeedPage(db, source, "C", 1, listOf(article("c", "C")), null, 3000)
        cacheFeedPage(db, source, "C", 2, listOf(article("shared", "C")), null, 3001)
        assertEquals(listOf("c", "shared"), db.rssArticleDao.flowByOriginSort(source.sourceUrl, "C").first().map { it.title })
        assertEquals(4, db.rssArticleDao.timeline().first().size)

        val newUrl = "https://example.org/other"
        db.rssSourceDao.insert(source.copy(sourceUrl = newUrl))
        db.rssArticleDao.updateOrigin(newUrl, source.sourceUrl)
        assertEquals(listOf("shared", "a"), db.rssArticleDao.flowByOriginSort(newUrl, "A").first().map { it.title })
        assertEquals(listOf("b", "shared"), db.rssArticleDao.flowByOriginSort(newUrl, "B").first().map { it.title })
        assertEquals(listOf("c", "shared"), db.rssArticleDao.flowByOriginSort(newUrl, "C").first().map { it.title })
        assertTrue(db.rssArticleDao.flowByOriginSort(source.sourceUrl, "A").first().isEmpty())
        db.rssArticleDao.delete(newUrl)
        assertEquals(0L, db.rssArticleDao.oldestOrder(newUrl, "A"))
    }

    @Test
    fun repeatedReadResetsRetentionButOlderImportsDoNot() {
        val row = article("recent", "A", "body")
        db.rssArticleDao.insert(row)
        val first = RssReadRecord(recordKey(row.origin, row.link), row.title, 10)
        db.rssReadRecordDao.recordRead(first)
        db.rssReadRecordDao.recordRead(first.copy(readTime = 900))
        db.rssReadRecordDao.insertRecord(first)
        assertEquals(0, db.rssArticleDao.trimRead(100))
        assertEquals(1, db.rssArticleDao.trimRead(901))
    }

    @Test
    fun ambiguousLegacyLinkIsNotReassignedWhenAFeedDisappears() {
        val a = article("shared", "A")
        val b = a.copy(origin = "https://another.example/rss")
        val unique = article("unique", "A")
        db.rssArticleDao.insert(a, b, unique)
        val dao = db.rssReadRecordDao
        dao.insertRecord(RssReadRecord(a.link), RssReadRecord(unique.link))
        dao.migrateUnambiguousLinks()
        db.rssArticleDao.delete(a.origin)
        dao.migrateUnambiguousLinks()
        val keys = dao.getRecords().map { it.record }
        assertTrue(recordKey(unique.origin, unique.link) in keys)
        assertFalse(recordKey(b.origin, b.link) in keys)
    }

    @Test
    fun ruleChangeInvalidatesBodiesWithoutRemovingArticlesOrStars() {
        val row = article("story", "A", "old")
        db.rssArticleDao.insert(row)
        db.rssStarDao.insert(row.toStar())
        db.rssSourceDao.update(source.copy(sourceName = "Renamed"))
        assertEquals("old", db.rssArticleDao.get(row.origin, row.link)?.content)
        db.rssSourceDao.update(source.copy(ruleContent = "div.story"))
        assertNull(db.rssArticleDao.get(row.origin, row.link)!!.content)
        assertNotNull(db.rssStarDao.get(row.origin, row.link))
        db.rssArticleDao.saveBody(row.origin, row.link, "new")
        db.rssSourceDao.insert(source)
        assertNull(db.rssArticleDao.get(row.origin, row.link)!!.content)
    }

    @Test
    fun expiredReadCacheStaysGoneWithoutRemovingUnreadRecentOrStarred() = runBlocking {
        val expired = article("expired", "A")
        val starred = article("starred", "A")
        val recent = article("recent", "A")
        val unread = article("unread", "A")
        val rows = listOf(expired, starred, recent, unread)
        cacheFeedPage(db, source, "A", 1, rows, null, 1000)
        db.rssStarDao.insert(starred.toStar())
        db.rssReadRecordDao.insertRecord(
            RssReadRecord(recordKey(expired.origin, expired.link), expired.title, 10),
            RssReadRecord(recordKey(starred.origin, starred.link), starred.title, 10),
            RssReadRecord(recordKey(recent.origin, recent.link), recent.title, 900)
        )
        db.rssArticleDao.trimRead(100)
        assertNull(db.rssArticleDao.get(expired.origin, expired.link))

        cacheFeedPage(db, source, "A", 1, rows, 100, 2000)
        cacheFeedPage(db, source, "B", 2, rows, 100, 2001)
        assertNull(db.rssArticleDao.get(expired.origin, expired.link))
        assertEquals(setOf("starred", "recent", "unread"), db.rssArticleDao.timeline().first().map { it.title }.toSet())
        assertEquals(setOf("starred", "recent", "unread"), db.rssArticleDao.flowByOriginSort(source.sourceUrl, "B").first().map { it.title }.toSet())
        assertNotNull(db.rssStarDao.get(starred.origin, starred.link))
        assertTrue(db.rssReadRecordDao.getRecords().any { it.record == recordKey(expired.origin, expired.link) })

        val other = source.copy(sourceUrl = "https://another.example/rss")
        db.rssSourceDao.insert(other)
        cacheFeedPage(db, other, "A", 1, listOf(article("expired", "A", origin = other.sourceUrl)), 100, 2002)
        assertNotNull(db.rssArticleDao.get(other.sourceUrl, expired.link))
    }
}
