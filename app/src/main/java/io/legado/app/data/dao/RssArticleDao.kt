package io.legado.app.data.dao

import androidx.room.*
import io.legado.app.data.entities.RssArticle
import kotlinx.coroutines.flow.Flow

data class RssCount(val origin: String, val unread: Int, val updated: Long)

private const val articleRows = """
    select a.origin, a.link, a.sort, a.title, a.`order`, null as content, null as description,
           a.image, a.`group`, a.pubDate, null as variable, coalesce(r.read, 0) as read
    from rssArticles a
    join rssSources s on s.sourceUrl = a.origin and s.enabled = 1
    left join rssReadRecords r on r.record = a.origin || char(10) || a.link
"""

@Dao
interface RssArticleDao {
    @Query("""delete from rssArticles where exists (select 1 from rssReadRecords r
        where r.record = rssArticles.origin || char(10) || rssArticles.link and r.read = 1
        and r.readTime > 0 and r.readTime < :before)
        and not exists (select 1 from rssStars f where f.origin = rssArticles.origin and f.link = rssArticles.link)""")
    fun trimRead(before: Long): Int


    @Query("select * from rssArticles where origin = :origin and link = :link")
    fun get(origin: String, link: String): RssArticle?

    @Query("select origin, sum(1 - read) as unread, max(`order`) as updated from (" + articleRows + ") group by origin")
    fun counts(): Flow<List<RssCount>>

    @Query(articleRows + " order by a.`order` desc")
    fun timeline(): Flow<List<RssArticle>>

    @Query(articleRows + " where a.origin = :origin and a.sort = :sort order by a.`order` desc")
    fun flowByOriginSort(origin: String, sort: String): Flow<List<RssArticle>>

    @Query("select coalesce(min(`order`), 0) from rssArticles where origin = :origin and sort = :sort")
    fun oldestOrder(origin: String, sort: String): Long

    @Query("update rssArticles set content = :body where origin = :origin and link = :link")
    fun saveBody(origin: String, link: String, body: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(vararg rssArticle: RssArticle)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun append(vararg rssArticle: RssArticle)

    @Update
    fun update(vararg rssArticle: RssArticle)

    @Query("update rssArticles set origin = :origin where origin = :oldOrigin")
    fun updateOrigin(origin: String, oldOrigin: String)

    @Query("delete from rssArticles where origin = :origin")
    fun delete(origin: String)

}
