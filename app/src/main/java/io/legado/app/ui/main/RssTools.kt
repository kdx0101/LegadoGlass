package io.legado.app.ui.main

import android.content.SharedPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.data.appDb
import io.legado.app.data.entities.RssSource
import kotlinx.coroutines.*

@Composable
internal fun RssTools(sources: List<RssSource>, prefs: SharedPreferences, close: () -> Unit, done: (String) -> Unit) {
    var keys by remember { mutableStateOf(emptySet<String>()) }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var days by remember { mutableIntStateOf(prefs.getInt("expire", 0)) }
    val scope = rememberCoroutineScope()
    fun apply(action: String) {
        val selected = keys
        busy = true
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    appDb.runInTransaction {
                        if (action == "全部标为已读") appDb.rssReadRecordDao.markEnabledRead(System.currentTimeMillis())
                        else selected.forEach {
                            if (action == "删除") {
                                appDb.rssSourceDao.delete(it)
                                appDb.rssArticleDao.delete(it)
                            } else appDb.rssSourceDao.enable(it, action == "启用")
                        }
                    }
                }
                if (action == "全部标为已读") "已标记全部启用源的文章" else "已$action ${selected.size} 个订阅"
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                "操作失败，请重试"
            }
            done(result)
            close()
        }
    }
    InkSheet({ if (!busy) close() }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("订阅管理", Modifier.weight(1f), color = Ink, fontSize = 19.sp)
                TextButton({ confirm = "全部标为已读" }, enabled = !busy) { Text("全部标为已读") }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                item {
                    Text("已读缓存保留时间 · 不清理收藏和未读", color = Ink, fontSize = 13.sp)
                    PersonalTabs(listOf("永久", "7天", "30天", "90天"), listOf(0,7,30,90).indexOf(days), {
                        days = listOf(0,7,30,90)[it]
                        prefs.edit().putInt("expire", days).apply()
                    })
                    Text("下次进入订阅页或刷新时生效", color = Ink.copy(.67f), fontSize = 12.sp)
                    TextButton({ keys = if (keys.size == sources.size) emptySet() else sources.map { it.sourceUrl }.toSet() }) {
                        Text(if (keys.size == sources.size) "取消全选" else "全选 · 已选 ${keys.size}")
                    }
                }
                items(sources, key = { it.sourceUrl }) { source ->
                    val url = source.sourceUrl
                    val checked = url in keys
                    Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { keys = if (checked) keys - url else keys + url }
                        .heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
                        InkCheck(checked)
                        Text(source.sourceName.ifBlank { url }, Modifier.weight(1f).padding(horizontal = 10.dp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis, color = Ink)
                        if (!source.enabled) Text("已停用", color = Jade, fontSize = 12.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("启用", "停用", "删除").forEach { action ->
                    TextButton({ if (action == "删除") confirm = action else apply(action) },
                        enabled = !busy && keys.isNotEmpty()) { Text(action) }
                }
            }
        }
    }
    if (confirm.isNotBlank()) InkConfirm(confirm,
        if (confirm == "删除") "删除选中的 ${keys.size} 个订阅和列表缓存？收藏将保留。" else "将所有已启用订阅里的文章标记为已读？",
        "确认", { confirm = "" }, destructive = confirm == "删除") {
        val action = confirm
        confirm = ""
        apply(action)
    }
}
