package io.legado.app.data.dao

import androidx.room.*
import io.legado.app.data.entities.RssReadRecord

@Dao
interface RssReadRecordDao {
    @Query("""insert or ignore into rssReadRecords(record, title, readTime, read)
        select a.origin || char(10) || a.link, a.title, :now, 1 from rssArticles a
        inner join rssSources s on s.sourceUrl = a.origin where s.enabled = 1""")
    fun markEnabledRead(now: Long)

    @Query("""insert or ignore into rssReadRecords(record, title, readTime, read)
        select min(a.origin) || char(10) || a.link, r.title, r.readTime, r.read
        from rssReadRecords r join rssArticles a on a.link = r.record
        where instr(r.record, char(10)) = 0
        and r.record not in (select substr(record, instr(record, char(10)) + 1)
            from rssReadRecords where instr(record, char(10)) > 0)
        group by a.link having count(*) = 1""")
    fun copyUniqueLegacyLinks()

    // Reserve the empty origin for archived legacy keys. An ambiguous link must
    // never become "unique" just because another source or cache row disappeared.
    @Query("""update or ignore rssReadRecords set record = char(10) || record
        where instr(record, char(10)) = 0 and record in (select link from rssArticles)""")
    fun archiveMatchedLinks()

    @Transaction
    fun migrateUnambiguousLinks() {
        copyUniqueLegacyLinks()
        archiveMatchedLinks()
    }

    // Opening an article updates its retention date. Import remains insert-only.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun recordRead(record: RssReadRecord)


    @Query("update or replace rssReadRecords set record = :newOrigin || substr(record, length(:old) + 1) where substr(record, 1, length(:old) + 1) = :old || char(10)")
    fun moveOrigin(old: String, newOrigin: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertRecord(vararg rssReadRecord: RssReadRecord)

    @Query("select * from rssReadRecords order by readTime desc")
    fun getRecords(): List<RssReadRecord>

    @get:Query("select count(1) from rssReadRecords")
    val countRecords: Int

    @Query("delete from rssReadRecords")
    fun deleteAllRecord()

}
