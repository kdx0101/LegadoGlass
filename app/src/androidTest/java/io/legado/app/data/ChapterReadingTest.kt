package io.legado.app.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.legado.app.data.entities.ChapterReading
import io.legado.app.data.entities.ReadRecord
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class ChapterReadingTest {
    private lateinit var db: AppDatabase
    private val zone = ZoneId.of("UTC")
    private fun visit(book: String = "book://one", chapter: String = "chapter://one",
                      time: Long = 1000, pos: Int = 3) = ChapterReading(
        book, chapter, "小说", "作者", "小说", "第一章", time, pos)

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After fun teardown() = db.close()

    @Test fun latestPositionAndSourceIdentityArePreservedOnRestore() = runBlocking {
        val dao = db.readRecordDao
        dao.recordSession("小说", 500, 1000, zone, visit())
        dao.recordSession("小说", 1000, 2000, zone, visit(time = 2000, pos = 9))
        dao.restoreReading(emptyList(), emptyList(), listOf(
            visit(time = 800, pos = 1), visit(book = "book://other", time = 3000)
        ))
        assertEquals(9, dao.chapterVisitsForBook("book://one").first().single().position)
        assertEquals(3, dao.chapterVisitsForBook("book://other").first().single().position)
        assertEquals(listOf("book://other", "book://one"),
            dao.recentChapterVisits("第一", 20).first().map { it.bookUrl })
        assertEquals(1500L, dao.getReadTime("小说"))
        assertEquals(2, dao.readingSnapshot().third.size)
    }

    @Test fun legacyBackupDoesNotInventChapterVisitsAndClearRemovesThem() = runBlocking {
        val dao = db.readRecordDao
        dao.restoreReading(listOf(ReadRecord("", "小说", 500, 200)), emptyList())
        assertTrue(dao.recentChapterVisits("", 20).first().isEmpty())
        dao.recordSession("小说", 600, 1000, zone, visit())
        dao.deleteChapterVisit("book://one", "chapter://one")
        assertTrue(dao.chapterRows().isEmpty())
        assertEquals(900L, dao.getReadTime("小说"))
        dao.recordSession("小说", 1000, 2000, zone, visit(time = 2000))
        dao.deleteByName("小说")
        assertTrue(dao.chapterRows().isEmpty())
        dao.recordSession("小说", 2000, 3000, zone, visit(time = 3000))
        dao.clear()
        assertTrue(dao.chapterRows().isEmpty())
        assertTrue(dao.dailyRows().isEmpty())
    }
}
