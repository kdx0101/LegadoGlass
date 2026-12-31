package io.legado.app.ui.main

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.constant.PreferKey
import io.legado.app.data.appDb
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.utils.getPrefString
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.putPrefString

private val languages = linkedMapOf("auto" to "跟随系统", "zh" to "简体中文",
    "tw" to "繁體中文", "en" to "English")

@Composable
private fun GeneralRow(icon: Int, label: String, description: String, input: Modifier,
                       checked: Boolean? = null) {
    Row(Modifier.fillMaxWidth().then(input).heightIn(min = 70.dp)
        .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsIcon(icon)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = Ink, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            Text(description, color = Ink.copy(.69f), fontSize = 12.5.sp, lineHeight = 17.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (checked != null) InkToggle(checked)
        else Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(18.dp), tint = Ink.copy(.55f))
    }
}

@Composable
internal fun ToggleRow(key: String, default: Boolean, icon: Int, label: String, description: String, changed: (Boolean) -> Unit = {}) {
    val view = LocalView.current
    val context = view.context
    var checked by remember(key) { mutableStateOf(context.getPrefBoolean(key, default)) }
    GeneralRow(icon, label, description, Modifier.toggleable(checked, role = Role.Switch) {
        view.inkTick()
        context.putPrefBoolean(key, it)
        checked = it
        changed(it)
    }, checked)
}

@Composable
internal fun GeneralSettings(host: MainActivity, back: () -> Unit) {
    var language by remember { mutableStateOf(host.getPrefString(PreferKey.language) ?: "auto") }
    var showLanguages by remember { mutableStateOf(false) }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    PageFrame("通用设置", back) {
        Column(Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState()).padding(bottom = bottom + 20.dp)) {
            SettingsGroup("启动与更新") {
                ToggleRow(PreferKey.defaultToRead, false, R.drawable.ic_lake_open_book,
                    "启动时继续阅读", "直接打开上次阅读的书籍")
                SettingsLine()
                ToggleRow(PreferKey.autoRefresh, false, R.drawable.ic_update,
                    "自动检查章节更新", "启动时检查允许更新的网络书籍")
            }
            SettingsGroup("首页") {
                ToggleRow(PreferKey.showDiscovery, true, R.drawable.ic_web_outline,
                    "显示发现页", "在底部导航中显示书源发现")
                SettingsLine()
                ToggleRow(PreferKey.showSearchHistory, true, R.drawable.ic_history,
                    "显示搜索历史", "关闭后隐藏全局搜索历史，不删除已有记录")
            }
            SettingsGroup("语言") {
                GeneralRow(R.drawable.ic_translate, "应用语言", languages[language] ?: "跟随系统",
                    Modifier.clickable(role = Role.Button) { showLanguages = true })
            }
        }
    }
    if (showLanguages) InkSheet({ showLanguages = false }) {
        SheetTitle("应用语言", "重启墨舟后生效，部分新版页面仍显示简体中文。")
        Column(Modifier.selectableGroup()) {
            languages.forEach { (code, label) ->
                val selected = language == code
                Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) {
                    if (!selected) {
                        host.window.decorView.inkTick()
                        host.putPrefString(PreferKey.language, code)
                        language = code
                    }
                    showLanguages = false
                }.padding(horizontal = 22.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), color = if (selected) Jade else Ink, fontSize = 16.sp)
                    InkCheck(selected)
                }
            }
        }
    }
}

@Composable
internal fun AdvancedSettings(open: (String) -> Unit, back: () -> Unit) {
    val rules by remember { appDb.replaceRuleDao.flowAll() }.collectAsStateWithLifecycle(emptyList())
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    PageFrame("高级设置", back) {
        Column(Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState()).padding(bottom = bottom + 20.dp)) {
            SettingsGroup("规则") {
                SettingsLink("规则管理", R.drawable.ic_toc, "替换规则 ${rules.count { it.isEnabled }} 条启用") {
                    open("rules")
                }
            }
            SettingsGroup("网络与书源") {
                SettingsLink("网络与书源工具", R.drawable.ic_network_check, "并发、网络引擎、规则调试") { open("networkTools") }
            }
            SettingsGroup("诊断") {
                SettingsLink("日志管理", R.drawable.ic_history, "运行、崩溃与诊断日志") { open("logManagement") }
            }
        }
    }
}

@Composable
internal fun SheetTitle(title: String, detail: String) {
    Text(title, Modifier.padding(horizontal = 22.dp, vertical = 8.dp), color = Ink,
        fontSize = 19.sp, fontWeight = FontWeight.Bold)
    Text(detail, Modifier.padding(horizontal = 22.dp, vertical = 6.dp), color = Ink.copy(.7f),
        fontSize = 13.sp, lineHeight = 19.sp)
}

@Composable
internal fun StoragePreferences(host: MainActivity) {
    var folder by remember { mutableStateOf(AppConfig.defaultBookTreeUri) }
    var showFolder by remember { mutableStateOf(false) }
    val directory = rememberLauncherForActivityResult(HandleFileContract()) { result ->
        result.uri?.let {
            AppConfig.defaultBookTreeUri = it.toString()
            folder = it.toString()
        }
    }
    val location = folder?.let { Uri.parse(it).lastPathSegment?.substringAfter(':') }
        ?.takeIf { it.isNotBlank() } ?: if (folder == null) "未设置" else "已设置"
    SettingsGroup("文件与缓存") {
        GeneralRow(R.drawable.ic_folder_outline, "默认书籍目录", location,
            Modifier.clickable(role = Role.Button) { showFolder = true })
        SettingsLine()
        ToggleRow(PreferKey.autoClearExpired, true, R.drawable.ic_clear_all,
            "清理过期搜索缓存", "启动时清理超过一天的搜索结果")
    }
    if (showFolder) InkSheet({ showFolder = false }) {
        SheetTitle("默认书籍目录", "用于保存本地书籍。更改目录不会移动已有文件。")
        Text("选择文件夹", Modifier.fillMaxWidth().inkClick {
            showFolder = false
            directory.launch({
                title = host.getString(R.string.select_book_folder)
                mode = HandleFileContract.DIR_SYS
            })
        }.padding(horizontal = 22.dp, vertical = 16.dp), color = Jade, fontSize = 16.sp)
        if (folder != null) Text("取消默认目录", Modifier.fillMaxWidth().inkClick {
            AppConfig.defaultBookTreeUri = null
            folder = null
            showFolder = false
        }.padding(horizontal = 22.dp, vertical = 16.dp), color = Ink, fontSize = 16.sp)
    }
}
@Composable
internal fun ReadingSettings(back: () -> Unit) {
    PageFrame("阅读默认值", back) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 20.dp)) {
            Text("字体、配色等排版请在阅读器内调整。此处管理阅读默认行为。",
                Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp), color = Ink.copy(.72f),
                fontSize = 13.sp, lineHeight = 19.sp)
            SettingsGroup("阅读习惯") {
                ToggleRow(PreferKey.showAddToShelfAlert, true, R.drawable.ic_book_has,
                    "试读结束时询问加入书架", "关闭后退出试读不会自动收藏")
            }
            ReadingDefaults()
        }
    }
}
