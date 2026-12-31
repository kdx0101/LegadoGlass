package io.legado.app.data.dao

import androidx.room.*
import io.legado.app.data.entities.DailyReading
import io.legado.app.data.entities.ChapterReading
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.ZoneId
import io.legado.app.data.entities.ReadRecord
import io.legado.app.data.entities.ReadRecordShow

@Dao
interface ReadRecordDao {
    @Query("SELECT COUNT(DISTINCT bookName) FROM readRecord WHERE readTime > 0")
    fun titleCount(): Flow<Int>

    @Query("SELECT bookName, SUM(readTime) AS readTime, MAX(lastRead) AS lastRead FROM readRecord WHERE readTime > 0 GROUP BY bookName ORDER BY readTime DESC, bookName")
    fun ranking(): Flow<List<ReadRecordShow>>

    @Query("SELECT day, SUM(millis) AS millis FROM dailyReading GROUP BY day ORDER BY day")
    fun days(): Flow<List<DayTotal>>

    // Keep this week plus the most recent uninterrupted run, even across Monday.
    // The (day, bookName) primary key supports both the range and previous-day lookup.
    @Query("""SELECT day, SUM(millis) AS millis FROM dailyReading
        WHERE day BETWEEN min(:monday, coalesce((
            SELECT d.day FROM dailyReading d WHERE d.day <= :today
            AND NOT EXISTS (SELECT 1 FROM dailyReading prev WHERE prev.day = d.day - 1)
            ORDER BY d.day DESC LIMIT 1
        ), :monday)) AND :today GROUP BY day""")
    fun homeDays(monday: Long, today: Long): Flow<List<DayTotal>>

    @Query("SELECT millis FROM dailyReading WHERE day=:day AND bookName=:title")
    fun dayTime(day: Long, title: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveDay(row: DailyReading)

    @Query("SELECT * FROM dailyReading ORDER BY day, bookName")
    fun dailyRows(): List<DailyReading>

    @Query("SELECT * FROM chapterReading WHERE bookUrl=:bookUrl ORDER BY lastRead DESC")
    fun chapterVisitsForBook(bookUrl: String): Flow<List<ChapterReading>>

    @Query("""SELECT * FROM chapterReading WHERE :query = '' OR instr(lower(bookName), lower(:query)) > 0
        OR instr(lower(author), lower(:query)) > 0 OR instr(lower(chapterTitle), lower(:query)) > 0
        ORDER BY lastRead DESC, bookUrl, chapterUrl LIMIT :limit""")
    fun recentChapterVisits(query: String, limit: Int): Flow<List<ChapterReading>>

    @Query("SELECT * FROM chapterReading")
    fun chapterRows(): List<ChapterReading>

    @Query("SELECT lastRead FROM chapterReading WHERE bookUrl=:bookUrl AND chapterUrl=:chapterUrl")
    fun chapterVisitTime(bookUrl: String, chapterUrl: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveChapterVisit(row: ChapterReading)

    @Transaction
    fun mergeChapterVisit(row: ChapterReading) {
        if (row.lastRead <= 0 || row.position < 0 || row.bookUrl.isNullOrBlank() ||
            row.chapterUrl.isNullOrBlank() || row.recordTitle.isNullOrBlank() || row.bookName.isNullOrBlank() ||
            row.chapterTitle.isNullOrBlank() || (row.author as String?) == null) return
        if (row.lastRead > (chapterVisitTime(row.bookUrl, row.chapterUrl) ?: 0L)) saveChapterVisit(row)
    }

    // Capture all personal reading history together for a consistent backup.
    @Transaction
    fun readingSnapshot(): Triple<List<ReadRecord>, List<DailyReading>, List<ChapterReading>> =
        Triple(all, dailyRows(), chapterRows())

    @Transaction
    fun restoreReading(records: List<ReadRecord>, days: List<DailyReading>, chapters: List<ChapterReading> = emptyList()) {
        for (row in records) {
            val local = getReadTime(row.deviceId, row.bookName)
            if (local == null || row.readTime > local) insert(row)
        }
        for (row in days) {
            if (row.millis <= 0 || row.bookName.isNullOrBlank()) continue
            if (row.millis > (dayTime(row.day, row.bookName) ?: 0L)) saveDay(row)
        }
        chapters.forEach { mergeChapterVisit(it) }
    }

    @Transaction
    fun recordSession(title: String, start: Long, end: Long, zone: ZoneId, chapter: ChapterReading? = null) {
        if (title.isBlank() || start <= 0 || start >= end) return
        val total = getReadTime("", title) ?: 0L
        insert(ReadRecord("", title, total + (end - start), end))
        var cursor = start
        while (cursor < end) {
            val date = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
            val until = minOf(end, date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            val day = date.toEpochDay()
            saveDay(DailyReading(day, title, (dayTime(day, title) ?: 0L) + (until - cursor)))
            cursor = until
        }
        chapter?.let { mergeChapterVisit(it) }
    }


    @Query("select distinct bookName from readRecord where readTime > 0")
    fun watchedTitles(): kotlinx.coroutines.flow.Flow<List<String>>

    @get:Query("select * from readRecord")
    val all: List<ReadRecord>

    @get:Query(
        """
        select bookName, sum(readTime) as readTime, max(lastRead) as lastRead 
        from readRecord 
        group by bookName 
        order by bookName collate localized"""
    )
    val allShow: List<ReadRecordShow>

    @get:Query("select sum(readTime) from readRecord")
    val allTime: Long

    @Query(
        """
        select bookName, sum(readTime) as readTime, max(lastRead) as lastRead 
        from readRecord 
        where bookName like '%' || :searchKey || '%'
        group by bookName 
        order by bookName collate localized"""
    )
    fun search(searchKey: String): List<ReadRecordShow>

    @Query("select sum(readTime) from readRecord where bookName = :bookName")
    fun getReadTime(bookName: String): Long?

    @Query("select readTime from readRecord where deviceId = :androidId and bookName = :bookName")
    fun getReadTime(androidId: String, bookName: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(vararg readRecord: ReadRecord)

    @Update
    fun update(vararg record: ReadRecord)

    @Delete
    fun delete(vararg record: ReadRecord)

    @Query("delete from readRecord")
    fun clearTotals()

    @Query("DELETE FROM dailyReading")
    fun clearDaily()

    @Query("DELETE FROM chapterReading WHERE bookUrl = :bookUrl AND chapterUrl = :chapterUrl")
    fun deleteChapterVisit(bookUrl: String, chapterUrl: String)

    @Query("DELETE FROM chapterReading")
    fun clearChapters()

    @Transaction
    fun clear() { clearTotals(); clearDaily(); clearChapters() }

    @Query("delete from readRecord where bookName = :bookName")
    fun deleteTotal(bookName: String)

    @Query("DELETE FROM dailyReading WHERE bookName = :bookName")
    fun deleteDays(bookName: String)

    @Query("DELETE FROM chapterReading WHERE recordTitle = :bookName")
    fun deleteChapters(bookName: String)

    @Transaction
    fun deleteByName(bookName: String) { deleteTotal(bookName); deleteDays(bookName); deleteChapters(bookName) }
}

data class DayTotal(val day: Long, val millis: Long)
