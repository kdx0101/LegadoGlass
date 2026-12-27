package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import io.legado.app.data.entities.Book
import io.legado.app.ui.book.import.local.ImportBookActivity
import io.legado.app.ui.book.manage.BookshelfManageActivity
import io.legado.app.ui.book.manage.BookshelfManageViewModel
import io.legado.app.utils.startActivity

@Composable
internal fun ShelfManager(host: MainActivity, books: List<Book>, markAll: () -> Unit, close: () -> Unit) {
    val manager: BookshelfManageViewModel = viewModel()
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var marking by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val chosen = books.filter { it.bookUrl in selected }
    val all = books.isNotEmpty() && chosen.size == books.size
    Dialog(onDismissRequest = close) {
        InkPanel(isSystemInDarkTheme(),Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("书籍管理", Modifier.weight(1f), color = Ink, fontSize = 21.sp,
                        fontWeight = FontWeight.Bold)
                    TextButton(onClick = {
                        close()
                        io.legado.app.ui.book.group.GroupManageDialog()
                            .show(host.supportFragmentManager, "shelfGroups")
                    }) { Text("分组", color = Jade) }
                    TextButton(onClick = close) { Text("完成", color = Jade) }
                }
                if (books.isNotEmpty()) {
                    TextButton(onClick = { marking = true }) { Text("全部标为已读",color = Jade) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("已选 ${chosen.size} / ${books.size}", Modifier.weight(1f),
                            color = Ink.copy(.7f), fontSize = 14.sp)
                        TextButton(onClick = {
                            selected = if (all) emptySet() else books.map { it.bookUrl }.toSet()
                        }) { Text(if (all) "取消全选" else "全选", color = Jade) }
                    }
                    LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 350.dp)) {
                        items(books, key = { it.bookUrl }) { book ->
                            val checked = book.bookUrl in selected
                            Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                                selected = if (it) selected + book.bookUrl else selected - book.bookUrl
                            }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                Jacket(book.name, book.author, book.getDisplayCover(), book.origin, Modifier.width(40.dp))
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(book.name, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(book.durChapterTitle ?: book.author.ifBlank { "未读" },
                                        fontSize = 13.sp, color = Ink.copy(.65f), maxLines = 1,
                                        overflow = TextOverflow.Ellipsis)
                                }
                                InkCheck(checked)
                            }
                        }
                    }
                } else {
                    Text("书架还是空的", Modifier.padding(vertical = 16.dp), color = Ink)
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Ink.copy(.1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = {
                        close()
                        host.startActivity<BookshelfManageActivity>()
                    }) { Text("批量管理", color = Jade) }
                    if (chosen.isEmpty()) {
                        TextButton(onClick = {
                            close()
                            host.startActivity<ImportBookActivity>()
                        }) { Text("导入书籍", color = Jade) }
                    } else {
                        TextButton(onClick = { confirm = true }) {
                            Text("移出书架", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
    if (marking) {
        InkConfirm("全部标为已读？","清除书架全部 ${books.size} 本书当前的未读数和更新提示，保留阅读位置和进度。新章节仍会提醒。",
            "标为已读",close = { marking = false },destructive = false) {
            markAll()
            marking = false
            close()
        }
    }
    if (confirm && chosen.isNotEmpty()) {
        InkConfirm("移出书架？","将移出选中的 ${chosen.size} 本书及其阅读记录，保留本地原文件。",
            "移出",close = { confirm = false }) {
            manager.deleteBook(chosen, deleteOriginal = false)
            confirm = false
            selected = emptySet()
        }
    }
}
