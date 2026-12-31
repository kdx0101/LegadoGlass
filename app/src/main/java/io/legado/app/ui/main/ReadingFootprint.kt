package io.legado.app.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.help.config.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Two views of the same personal data, sharing a single destination and toolbar. */
@Composable
internal fun PersonalTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit,
                          modifier: Modifier = Modifier) {
    Row(modifier.clip(CircleShape).background(Jade.copy(.09f)).padding(4.dp)
        .selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { index, label ->
            val active = selected == index
            Box(Modifier.weight(1f).clip(CircleShape)
                .background(if (active) Jade else androidx.compose.ui.graphics.Color.Transparent)
                .selectable(active, role = Role.Tab) { onSelect(index) }
                .heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                Text(label, color = if (active) Paper else Ink, fontSize = 14.sp)
            }
        }
    }
}

@Composable
internal fun ReadingFootprint(host: MainActivity, books: List<Book>, libraryKey: Any, initialTab: Int = 0, back: () -> Unit) {
    val stats = readingStats()
    val today = currentDay()
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var manage by remember { mutableStateOf(false) }
    var clear by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(AppConfig.enableReadRecord) }
    val tabState = rememberSaveableStateHolder()
    PageFrame("阅读足迹", back) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PersonalTabs(listOf("阅读统计", "阅读记录", "章节足迹"), tab, { tab = it }, Modifier.weight(1f))
            Bubble(R.drawable.ic_more, "记录管理") { manage = true }
        }
        Spacer(Modifier.height(12.dp))
        tabState.SaveableStateProvider(tab) {
            if (tab == 0) {
                if (!enabled) {
                    InkStatus("已暂停记录阅读时长", action = "管理", showLandscape = false) { manage = true }
                    Spacer(Modifier.height(12.dp))
                }
                ReadingDetails(stats, today)
            } else if (tab == 1) {
                ReadingHistory(host, books, libraryKey, stats, today, enabled) { manage = true }
            } else {
                ChapterHistory(host, today, enabled) { manage = true }
            }
        }
    }
    if (manage) InkSheet({ manage = false }) {
        SheetTitle("记录管理", "关闭记录后仍保留已有统计、章节足迹和阅读进度。")
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("记录阅读时长与章节足迹", Modifier.weight(1f), color = Ink)
            InkToggle(enabled) {
                AppConfig.enableReadRecord = it
                enabled = it
            }
        }
        SettingRow("清空全部阅读记录", R.drawable.ic_clear_all) { manage = false; clear = true }
    }
    if (clear) InkConfirm("清空全部阅读记录？",
        "将同时删除累计时长、每日统计与章节足迹。书架和阅读进度不受影响。",
        "删除", { clear = false }) {
        clear = false
        host.lifecycleScope.launch(Dispatchers.IO) { appDb.readRecordDao.clear() }
    }
}
