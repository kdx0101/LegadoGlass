package io.legado.app.ui.main

import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalContext
import io.legado.app.utils.GSON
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
internal fun RssTools(sources: List<RssSource>, prefs: SharedPreferences, close: () -> Unit,
                      done: (String) -> Unit, edit: (RssSource) -> Unit, summary: () -> Unit) {
    var keys by remember { mutableStateOf(emptySet<String>()) }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var days by remember { mutableIntStateOf(prefs.getInt("expire", 0)) }
    var query by remember { mutableStateOf("") }
    var status by remember { mutableIntStateOf(0) }
    var group by remember { mutableStateOf("") }
    var groupAction by remember { mutableStateOf("") }
    var groupValue by remember { mutableStateOf("") }
    var cache by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val groups = sources.flatMap(::subscriptionGroups).distinct().sorted()
    val visible = sources.filter { source ->
        (group !in groups || group in subscriptionGroups(source)) &&
            (when (status) { 1 -> source.enabled; 2 -> !source.enabled; 3 -> !source.loginUrl.isNullOrBlank(); else -> true }) &&
            (source.getDisplayNameGroup().contains(query.trim(), true) || source.sourceUrl.contains(query.trim(), true))
    }
    val visibleKeys = visible.map { it.sourceUrl }.toSet()
    LaunchedEffect(sources.map { it.sourceUrl }) { keys = keys.intersect(sources.map { it.sourceUrl }.toSet()) }
    fun apply(action: String) {
        val selected = keys
        val groupName = groupValue.trim()
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    appDb.runInTransaction {
                        val dao = appDb.rssSourceDao
                        if (action == "全部标为已读") appDb.rssReadRecordDao.markEnabledRead(System.currentTimeMillis())
                        else selected.forEach { url ->
                            when (action) {
                                "删除" -> {
                                    dao.delete(url)
                                    appDb.rssArticleDao.delete(url)
                                }
                                "启用", "停用" -> dao.enable(url, action == "启用")
                                "加入分组", "移出分组" -> dao.getByKey(url)?.let { row ->
                                    val updated = row.copy()
                                    if (action == "加入分组") updated.addGroup(groupName)
                                    else updated.removeGroup(groupName)
                                    dao.updateSource(updated)
                                }
                                else -> Unit
                            }
                        }
                    }
                }
                message = if (action == "全部标为已读") "已标记全部启用源的内容" else "已$action ${selected.size} 个订阅源"
                keys = emptySet()
                done(message)
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                message = "操作失败，请重试"
            } finally { busy = false }
        }
    }
    var exportKeys by remember { mutableStateOf(emptySet<String>()) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            busy = true
            val selected = exportKeys
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val rows = appDb.rssSourceDao.all.filter { it.sourceUrl in selected }
                        require(rows.isNotEmpty())
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
                            it.write(GSON.toJson(rows))
                        }
                    }
                    message = "订阅源已导出"
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    message = "导出失败，请重试"
                } finally { busy = false }
            }
        }
    }
    InkSheet({ if (!busy) close() }) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("订阅源管理", Modifier.weight(1f), color = Ink, fontSize = 20.sp)
                TextButton({ cache = !cache }) { Text(if (cache) "收起" else "缓存与汇总", color = Jade) }
            }
            SourceSearchField(query, "搜索名称、分组或网址") { query = it }
            PersonalTabs(listOf("全部", "启用", "停用", "登录"), status, { status = it }, Modifier.fillMaxWidth())
            if (groups.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState())) {
                (listOf("") + groups).forEach { label ->
                    TextButton({ group = label }) { Text(label.ifBlank { "全部分组" }, color = if (group == label) Jade else Ink.copy(.65f)) }
                }
            }
            if (cache) GlassPane(Modifier.fillMaxWidth(), 18.dp) {
                Column(Modifier.padding(12.dp)) {
                    Text("已读缓存保留时间 · 不清理收藏和未读", color = Ink, fontSize = 13.sp)
                    PersonalTabs(listOf("永久", "7天", "30天", "90天"), listOf(0,7,30,90).indexOf(days).coerceAtLeast(0), {
                        days = listOf(0,7,30,90)[it]
                        prefs.edit().putInt("expire", days).apply()
                    })
                    Text("下次进入订阅页或刷新时生效", color = Ink.copy(.67f), fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(summary, enabled = !busy) { Text("文章汇总", color = Jade) }
                        TextButton({ confirm = "全部标为已读" }, enabled = !busy) { Text("全部标为已读", color = Jade) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("已选 ${keys.size} · 显示 ${visible.size}", Modifier.weight(1f), color = Jade, fontSize = 13.sp)
                TextButton({
                    keys = if (visibleKeys.isNotEmpty() && keys.containsAll(visibleKeys)) keys - visibleKeys else keys + visibleKeys
                }, enabled = !busy && visible.isNotEmpty()) {
                    Text(if (visibleKeys.isNotEmpty() && keys.containsAll(visibleKeys)) "取消全选" else "选择全部", color = Jade)
                }
            }
            if (message.isNotBlank()) Text(message, color = Jade, fontSize = 13.sp)
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                if (visible.isEmpty()) item { RssNotice("没有符合条件的订阅源") }
                items(visible, key = { it.sourceUrl }) { source ->
                    val url = source.sourceUrl
                    val checked = url in keys
                    Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { keys = if (checked) keys - url else keys + url }
                        .heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                        InkCheck(checked)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(source.sourceName.ifBlank { url }, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Ink)
                            Text(subscriptionGroups(source).joinToString(" · ") + if (source.enabled) "" else " · 已停用",
                                color = Ink.copy(.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton({ edit(source) }, enabled = !busy) { Text("编辑", color = Jade) }
                    }
                }
            }
        }
        InkSheetFooter {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("启用", "停用", "分组", "导出", "删除").forEach { action ->
                    TextButton({
                        when (action) {
                            "删除", "导出" -> confirm = action
                            "分组" -> { groupAction = "加入分组"; groupValue = "" }
                            else -> apply(action)
                        }
                    }, enabled = !busy && keys.isNotEmpty()) { Text(action, color = if (action == "删除") MaterialTheme.colorScheme.error else Jade) }
                }
            }
            InkSheetPrimaryAction("完成", close, Modifier.fillMaxWidth(), enabled = !busy)
        }
    }
    if (groupAction.isNotBlank()) InkSheet({ groupAction = "" }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("批量分组 · ${keys.size} 个源", color = Ink, fontSize = 20.sp)
            PersonalTabs(listOf("加入分组", "移出分组"), if (groupAction == "加入分组") 0 else 1,
                { groupAction = if (it == 0) "加入分组" else "移出分组" }, Modifier.fillMaxWidth())
            InkInput(groupValue, "分组名称") { groupValue = it }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                groups.filterNot { it == "未分组" }.forEach { value ->
                    TextButton({ groupValue = value }) { Text(value, color = Jade) }
                }
            }
        }
        InkSheetFooter {
            InkSheetPrimaryAction("应用", {
                val action = groupAction
                groupAction = ""
                apply(action)
            }, Modifier.fillMaxWidth(), enabled = groupValue.isNotBlank() && !busy)
        }
    }
    if (confirm.isNotBlank()) InkConfirm(confirm,
        when (confirm) {
            "删除" -> "删除选中的 ${keys.size} 个订阅源和列表缓存？收藏将保留。"
            "导出" -> "导出所选订阅规则为 JSON。配置可能包含请求头或其他私密信息，请妥善保存。"
            else -> "将所有已启用订阅源的内容标记为已读？"
        }, "确认", { confirm = "" }, destructive = confirm == "删除") {
        val action = confirm
        confirm = ""
        if (action == "导出") {
            exportKeys = keys
            export.launch("订阅源.json")
        } else apply(action)
    }
}
