package io.legado.app.data.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/** One cached article can be listed in multiple categories of the same source. */
@Entity(
    tableName = "rssArticleCategories",
    primaryKeys = ["origin", "link", "sort"],
    foreignKeys = [ForeignKey(
        entity = RssArticle::class,
        parentColumns = ["origin", "link"],
        childColumns = ["origin", "link"],
        onDelete = ForeignKey.CASCADE,
        onUpdate = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["origin", "sort"])]
)
data class RssArticleCategory(
    val origin: String,
    val link: String,
    val sort: String,
    val order: Long
)
