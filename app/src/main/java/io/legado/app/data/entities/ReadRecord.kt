package io.legado.app.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity

@Entity(tableName = "readRecord", primaryKeys = ["deviceId", "bookName"])
data class ReadRecord(
    var deviceId: String = "",
    var bookName: String = "",
    @ColumnInfo(defaultValue = "0")
    var readTime: Long = 0L,
    @ColumnInfo(defaultValue = "0")
    var lastRead: Long = System.currentTimeMillis()
)

// Local calendar date as an epoch day, independent of subsequent timezone changes.
@Entity(tableName = "dailyReading", primaryKeys = ["day", "bookName"])
data class DailyReading(val day: Long, val bookName: String, val millis: Long)


// No foreign key: personal history survives deletion/refresh of a book or its catalogue.
// Source and chapter URL together prevent newly inserted chapters from inheriting old visits.
@Entity(tableName = "chapterReading", primaryKeys = ["bookUrl", "chapterUrl"],
    indices = [androidx.room.Index(value = ["lastRead"]), androidx.room.Index(value = ["recordTitle"])])
data class ChapterReading(
    val bookUrl: String,
    val chapterUrl: String,
    val bookName: String,
    val author: String,
    val recordTitle: String,
    val chapterTitle: String,
    val lastRead: Long,
    val position: Int
)
