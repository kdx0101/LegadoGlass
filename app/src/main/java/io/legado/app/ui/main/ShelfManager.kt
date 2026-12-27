package io.legado.app.ui.main

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookGroup
import io.legado.app.ui.book.group.GroupEditDialog

internal fun inShelfGroup(bits: Long, id: Long, mask: Long) = when (id) {
    -1L -> true
    0L -> (bits and mask) == 0L
    else -> (bits and id) != 0L
}

@Composable
internal fun ShelfGroups(host: MainActivity, groups: List<BookGroup>, books: List<Book>,
    selected: Long, mask: Long, close: () -> Unit, sort: () -> Unit, choose: (Long) -> Unit) {
    val rows = listOf(-1L to "全部书籍") + groups.map { it.groupId to it.groupName } + (0L to "未分组")
    InkSheet(close) {
        SheetTitle("切换书架","一本书可以同时属于多个分组")
        LazyColumn(Modifier.weight(1f,false)) {
            items(rows,key = { it.first }) { (id,name) ->
                Row(Modifier.fillMaxWidth().inkClick(true) { choose(id); close() }
                    .padding(horizontal = 22.dp,vertical = 14.dp),verticalAlignment = Alignment.CenterVertically) {
                    Text(name,Modifier.weight(1f),color = if (id == selected) Jade else Ink)
                    Text(books.count { inShelfGroup(it.group,id,mask) }.toString(),Modifier.padding(end = 12.dp),color = Jade)
                    InkCheck(id == selected)
                }
            }
        }
        Text("排序方式",Modifier.fillMaxWidth().inkClick(true) { close(); sort() }.padding(horizontal = 22.dp,vertical = 14.dp),color = Jade)
        Text("＋ 新建分组",Modifier.fillMaxWidth().inkClick(true) {
            close()
            GroupEditDialog().show(host.supportFragmentManager,"newShelfGroup")
        }.padding(22.dp),color = Jade)
    }
}
