package io.legado.app.data.dao

import androidx.room.*
import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssArticleCategory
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
    @Query("""delete from rssArticles where (:origin is null or rssArticles.origin = :origin)
        and exists (select 1 from rssReadRecords r
        where r.record = rssArticles.origin || char(10) || rssArticles.link and r.read = 1
        and r.readTime > 0 and r.readTime < :before)
        and not exists (select 1 from rssStars f where f.origin = rssArticles.origin and f.link = rssArticles.link)""")
    fun trimRead(before: Long, origin: String? = null): Int


    @Query("select * from rssArticles where origin = :origin and link = :link")
    fun get(origin: String, link: String): RssArticle?

    @Query("select origin, sum(1 - read) as unread, max(`order`) as updated from (" + articleRows + ") group by origin")
    fun counts(): Flow<List<RssCount>>

    @Query("select count(*) from (" + articleRows + ") where read = 0")
    fun unreadCount(): Flow<Int>

    @Query(articleRows + " order by a.`order` desc")
    fun timeline(): Flow<List<RssArticle>>

    @Query("""select a.origin, a.link, c.sort, a.title, c.`order`, null as content, null as description,
        a.image, a.`group`, a.pubDate, null as variable, coalesce(r.read, 0) as read
        from rssArticleCategories c
        join rssArticles a on a.origin = c.origin and a.link = c.link
        join rssSources s on s.sourceUrl = a.origin and s.enabled = 1
        left join rssReadRecords r on r.record = a.origin || char(10) || a.link
        where c.origin = :origin and c.sort = :sort order by c.`order` desc""")
    fun flowByOriginSort(origin: String, sort: String): Flow<List<RssArticle>>

    @Query("select coalesce(min(`order`), 0) from rssArticleCategories where origin = :origin and sort = :sort")
    fun oldestOrder(origin: String, sort: String): Long

    @Query("update rssArticles set content = :body where origin = :origin and link = :link")
    fun saveBody(origin: String, link: String, body: String)

    // REPLACE would delete the article and cascade away its other category memberships.
    @Upsert
    fun insert(vararg rssArticle: RssArticle)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun append(vararg rssArticle: RssArticle)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun replaceCategories(vararg category: RssArticleCategory)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun appendCategories(vararg category: RssArticleCategory)

    @Update
    fun update(vararg rssArticle: RssArticle)

    @Query("update rssArticles set origin = :origin where origin = :oldOrigin")
    fun updateOrigin(origin: String, oldOrigin: String)

    @Query("delete from rssArticles where origin = :origin")
    fun delete(origin: String)

}
