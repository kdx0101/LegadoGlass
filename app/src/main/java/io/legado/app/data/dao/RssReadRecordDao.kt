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
        where instr(r.record, char(10)) = 0 group by a.link having count(*) = 1""")
    fun migrateUnambiguousLinks()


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
