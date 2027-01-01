package io.legado.app.ui.main

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R
import io.legado.app.model.ReadAloud
import io.legado.app.model.ReadBook
import io.legado.app.service.BaseReadAloudService
import io.legado.app.utils.startActivityForBook

internal fun novelProgress(index: Int, total: Int, position: Int, length: Int): Float {
    if (total <= 0 || index < 0) return 0f
    val fraction = if (length <= 0) 0f else (position.toFloat() / length).coerceIn(0f, 1f)
    return ((index + fraction) / total).coerceIn(0f, 1f)
}

@Composable
internal fun MiniPlayer(host: MainActivity, now: BaseReadAloudService.PlayerState, modifier: Modifier) {
    val book = ReadBook.book?.takeIf { it.bookUrl == now.bookUrl }
    val progress by produceState(0f, now) {
        do {
            val chapter = ReadBook.curTextChapter
            if (chapter != null && chapter.isCompleted && book != null && ReadBook.book?.bookUrl == now.bookUrl) {
                val index = ReadBook.durChapterIndex
                val length = chapter.pages.lastOrNull()?.let { it.chapterPosition + it.charSize } ?: 0
                value = novelProgress(index, book.totalChapterNum, ReadBook.durChapterPos, length)
            }
            if (!now.playing) break
            kotlinx.coroutines.delay(1500)
        } while (true)
    }
    val backdrop = LocalInkBackdrop.current
    GlassPane(modifier.widthIn(max = 450.dp).fillMaxWidth(), 26.dp, source = backdrop?.layer,
        sourceOrigin = backdrop?.screenOrigin, navigation = true, screenSpace = backdrop != null) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (book != null) Jacket(book.name, book.author, book.getDisplayCover(), book.origin,
                Modifier.width(32.dp).inkClick { host.startActivityForBook(book) })
            else Icon(painterResource(R.drawable.ic_read_aloud), null, Modifier.size(21.dp), tint = Jade)
            Column(Modifier.weight(1f).inkClick {
                ReadBook.book?.takeIf { it.bookUrl == now.bookUrl }?.let { host.startActivityForBook(it) }
            }.padding(horizontal = 10.dp)) {
                Text(now.title, color = Ink, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (now.playing) now.chapter.ifBlank { "正在朗读" } else "已暂停 · " + now.chapter,
                    fontSize = 12.sp, lineHeight = 16.sp, color = Jade, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (book != null && book.totalChapterNum > 0) LinearProgressIndicator(progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp), color = Jade, trackColor = Jade.copy(.14f))
            }
            IconButton({ if (now.playing) ReadAloud.pause(host) else ReadAloud.resume(host) }) {
                Icon(painterResource(if (now.playing) R.drawable.ic_pause_24dp else R.drawable.ic_play_24dp),
                    if (now.playing) "暂停朗读" else "继续朗读", tint = Jade)
            }
            IconButton({ ReadAloud.stop(host) }) {
                Icon(painterResource(R.drawable.ic_baseline_close), "停止朗读", tint = Ink)
            }
        }
    }
}
