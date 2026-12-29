package io.legado.app

import androidx.room.Room
import androidx.room.migration.Migration
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.legado.app.data.AppDatabase
import org.junit.Rule
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val TEST_DB = "migration-test"

    private val ALL_MIGRATIONS = arrayOf<Migration>(

    )

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java.canonicalName,
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    @Throws(IOException::class)
    fun migrateAll() {
        // Create earliest version of the database.
        helper.createDatabase(TEST_DB, 50).apply {
            close()
        }

        // Open latest version of the database. Room will validate the schema
        // once all migrations execute.
        Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
            TEST_DB
        ).addMigrations(*ALL_MIGRATIONS)
            .build().apply {
                openHelper.writableDatabase
                close()
            }
    }
    @Test
    fun migrateRssArticleCategories() {
        val name = "rss-category-migration"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(name)
        helper.createDatabase(name, 76).apply {
            execSQL("""insert into rssArticles(origin, sort, title, `order`, link, `group`, read, content)
                values('feed', 'legacy', 'title', 123, 'article', '默认分组', 0, 'cached body')""")
            execSQL("insert into rssReadRecords(record, title, readTime, read) values('feed' || char(10) || 'article', 'title', 321, 1)")
            close()
        }
        val database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            val migrated = database.openHelper.writableDatabase
            migrated.query("select origin, link, sort, `order` from rssArticleCategories").use {
                assertTrue(it.moveToFirst())
                assertEquals("feed", it.getString(0))
                assertEquals("article", it.getString(1))
                assertEquals("legacy", it.getString(2))
                assertEquals(123L, it.getLong(3))
                assertEquals(1, it.count)
            }
            migrated.query("select content from rssArticles").use {
                assertTrue(it.moveToFirst())
                assertEquals("cached body", it.getString(0))
            }
            migrated.query("select readTime from rssReadRecords").use {
                assertTrue(it.moveToFirst())
                assertEquals(321L, it.getLong(0))
            }
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }
}
