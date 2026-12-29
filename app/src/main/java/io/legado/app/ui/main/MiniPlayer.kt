package io.legado.app.ui.main

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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

@Composable
internal fun MiniPlayer(host: MainActivity, now: BaseReadAloudService.PlayerState, modifier: Modifier) {
    GlassPane(modifier.widthIn(max = 450.dp).fillMaxWidth(), 26.dp, navigation = true) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_read_aloud), null, Modifier.size(21.dp), tint = Jade)
            Column(Modifier.weight(1f).inkClick {
                ReadBook.book?.takeIf { it.bookUrl == now.bookUrl }?.let { host.startActivityForBook(it) }
            }.padding(horizontal = 10.dp)) {
                Text(now.title, color = Ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (now.playing) now.chapter.ifBlank { "正在朗读" } else "已暂停 · " + now.chapter,
                    fontSize = 12.sp, color = Jade, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
