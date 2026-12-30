package io.legado.app.ui.main

import android.content.SharedPreferences
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.help.AppWebDav.BackupUpload
import io.legado.app.help.config.AppConfig

@Composable
internal fun PersonalShortcuts(offline: Int?, open: (String) -> Unit, cache: () -> Unit) {
    val marks by remember { appDb.bookmarkDao.totalCount() }.collectAsStateWithLifecycle(null)
    val history by remember { appDb.readRecordDao.titleCount() }.collectAsStateWithLifecycle(null)
    val unread by remember { appDb.rssArticleDao.unreadCount() }.collectAsStateWithLifecycle(null)
    GlassPane(Modifier.fillMaxWidth().padding(bottom = 18.dp), 23.dp, dark = isSystemInDarkTheme()) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Shortcut("书签书摘", R.drawable.ic_bookmark, marks?.let { "$it 条" }) { open("collection") }
            Shortcut("阅读记录", R.drawable.ic_history, history?.let { "$it 本" }) { open("readingHistory") }
            Shortcut("离线缓存", R.drawable.ic_download_line, offline?.let { "$it 本" }, action = cache)
            Shortcut("RSS 订阅", R.drawable.ic_bottom_rss_feed_e, unread?.let { if (it == 0) "无未读" else "$it 未读" },
                dot = (unread ?: 0) > 0) { open("rss") }
        }
    }
}

@Composable
private fun RowScope.Shortcut(title: String, icon: Int, detail: String?, dot: Boolean = false, action: () -> Unit) {
    Column(Modifier.weight(1f).fillMaxHeight().semantics { role = Role.Button }
        .inkClick(true, action).padding(vertical = 13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(34.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(23.dp), tint = Jade)
            if (dot) Spacer(Modifier.align(Alignment.TopEnd).size(6.dp).background(Jade, CircleShape))
        }
        Text(title, Modifier.padding(top = 6.dp), color = Ink, fontSize = 13.sp, lineHeight = 18.sp)
        Text(detail ?: "—", color = if (dot) Jade else Ink.copy(.65f), fontSize = 11.sp,
            lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal data class BackupStatus(val local: Long, val upload: BackupUpload?, val hasDirectory: Boolean) {
    val cloud get() = when (upload) {
        BackupUpload.SUCCESS -> "云端已备份"
        BackupUpload.OFFLINE -> "离线未上传"
        BackupUpload.UNAVAILABLE -> "云端未连接"
        BackupUpload.FAILED -> "上传失败"
        else -> null
    }
    val summary get() = when {
        local > 0 -> "本地 ${DateUtils.getRelativeTimeSpanString(local)}" + (cloud?.let { " · $it" } ?: "")
        hasDirectory -> "已设置目录"
        else -> "未设置目录"
    }
}

@Composable
internal fun backupStatus(host: MainActivity): BackupStatus {
    val prefs = remember(host) { host.getSharedPreferences("lake_backup_status", 0) }
    fun read(): BackupStatus {
        val result = prefs.getString("upload", null)
        return BackupStatus(prefs.getLong("localSuccess", 0L),
            BackupUpload.entries.firstOrNull { it.name == result }, !AppConfig.backupPath.isNullOrBlank())
    }
    var status by remember(prefs) { mutableStateOf(read()) }
    LifecycleResumeEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> status = read() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        status = read()
        onPauseOrDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return status
}
