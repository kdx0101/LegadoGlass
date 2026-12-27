package io.legado.app.ui.main

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.ui.book.bookmark.BookmarkDialog
import io.legado.app.utils.sendToClip
import io.legado.app.utils.startActivityForBook

@Composable
internal fun Excerpts(host: MainActivity, books: List<Book>, back: () -> Unit) {
    val marks by remember { appDb.bookmarkDao.flowAll() }.collectAsStateWithLifecycle(emptyList())
    val clips = remember(marks) { marks.filter { it.content.isNotBlank() }.sortedByDescending { it.time } }
    val index = remember(books) { books.associateBy { it.name to it.author } }
    PageFrame("我的书摘",back) {
        LazyColumn(Modifier.fillMaxSize(),contentPadding = PaddingValues(bottom = 124.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (clips.isEmpty()) item { InkStatus("选中正文后点击「书摘」，或给已有书签添加笔记") }
            items(clips,key = { it.time }) { mark ->
                val book = index[mark.bookName to mark.bookAuthor]
                val note = mark.content.takeUnless { it == "书摘" }.orEmpty()
                val source = "《${mark.bookName}》 · ${mark.chapterName}"
                val text = listOf(mark.bookText,note,source).filter { it.isNotBlank() }.joinToString("\n")
                InkPanel(isSystemInDarkTheme(),Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(18.dp),verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text(source,color = Jade,fontSize = 14.sp,fontWeight = FontWeight.Medium)
                        if (mark.bookText.isNotBlank()) Text(mark.bookText,color = Ink,fontSize = 16.sp,lineHeight = 25.sp)
                        if (note.isNotBlank()) Text(note,color = Ink.copy(.72f),fontSize = 14.sp)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                            @Composable fun action(label: String, click: () -> Unit) {
                                Text(label,Modifier.inkClick(true,click).padding(vertical = 12.dp),color = Jade,fontSize = 14.sp)
                            }
                            if (book != null) action("原文") {
                                host.startActivityForBook(book) {
                                    putExtra("shelfChapter",mark.chapterIndex)
                                    putExtra("shelfPosition",mark.chapterPos)
                                }
                            }
                            action("笔记") { BookmarkDialog(mark.copy(),0).show(host.supportFragmentManager,"excerpt") }
                            action("复制") { host.sendToClip(text) }
                            action("分享") {
                                host.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT,text)
                                },"分享书摘"))
                            }
                        }
                    }
                }
            }
        }
    }
}
