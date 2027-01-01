package io.legado.app.data.dao

import androidx.room.*
import io.legado.app.data.entities.Bookmark
import kotlinx.coroutines.flow.Flow


@Dao
interface BookmarkDao {
    @Query("SELECT COUNT(*) FROM bookmarks")
    fun totalCount(): Flow<Int>


    @Query("""SELECT EXISTS(SELECT 1 FROM bookmarks WHERE bookName = :name
        AND bookAuthor = :author AND chapterIndex = :chapter AND chapterPos = :position)""")
    fun hasPosition(name: String, author: String, chapter: Int, position: Int): Boolean

    @Query("""SELECT EXISTS(SELECT 1 FROM bookmarks WHERE bookName = :name
        AND bookAuthor = :author AND chapterIndex = :chapter AND chapterPos = :position AND content = '')""")
    fun watchQuickMark(name: String, author: String, chapter: Int, position: Int): Flow<Boolean>

    @Query("""DELETE FROM bookmarks WHERE bookName = :name AND bookAuthor = :author
        AND chapterIndex = :chapter AND chapterPos = :position AND content = ''""")
    fun removeQuickMark(name: String, author: String, chapter: Int, position: Int): Int

    @Transaction
    fun toggleQuickMark(mark: Bookmark): Boolean {
        if (removeQuickMark(mark.bookName, mark.bookAuthor, mark.chapterIndex, mark.chapterPos) > 0) return false
        insert(mark)
        return true
    }

    @Transaction
    fun addAtPosition(mark: Bookmark): Boolean {
        if (hasPosition(mark.bookName, mark.bookAuthor, mark.chapterIndex, mark.chapterPos)) return false
        insert(mark)
        return true
    }

    @get:Query(
        """
        select * from bookmarks order by bookName collate localized, bookAuthor collate localized, chapterIndex, chapterPos
    """
    )
    val all: List<Bookmark>

    @Query("select * from bookmarks order by bookName collate localized, bookAuthor collate localized, chapterIndex, chapterPos")
    fun flowAll(): Flow<List<Bookmark>>

    @Query(
        """select * from bookmarks 
        where bookName = :bookName and bookAuthor = :bookAuthor 
        order by chapterIndex"""
    )
    fun flowByBook(bookName: String, bookAuthor: String): Flow<List<Bookmark>>

    @Query(
        """SELECT * FROM bookmarks 
        where bookName = :bookName and bookAuthor = :bookAuthor 
        and chapterName like '%'||:key||'%' or content like '%'||:key||'%'
        order by chapterIndex"""
    )
    fun flowSearch(bookName: String, bookAuthor: String, key: String): Flow<List<Bookmark>>

    @Query(
        """select * from bookmarks 
        where bookName = :bookName and bookAuthor = :bookAuthor 
        order by chapterIndex"""
    )
    fun getByBook(bookName: String, bookAuthor: String): List<Bookmark>

    @Query(
        """SELECT * FROM bookmarks 
        where bookName = :bookName and bookAuthor = :bookAuthor 
        and chapterName like '%'||:key||'%' or content like '%'||:key||'%'
        order by chapterIndex"""
    )
    fun search(bookName: String, bookAuthor: String, key: String): List<Bookmark>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(vararg bookmark: Bookmark)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertIfAbsent(bookmark: Bookmark)

    @Update
    fun update(bookmark: Bookmark)

    @Delete
    fun delete(vararg bookmark: Bookmark)

}
