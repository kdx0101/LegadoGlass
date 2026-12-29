package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jeremyliao.liveeventbus.LiveEventBus
import io.legado.app.BuildConfig
import io.legado.app.R
import io.legado.app.constant.PreferKey
import io.legado.app.help.AppFreezeMonitor
import io.legado.app.help.DispatchersMonitor
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.LocalConfig
import io.legado.app.model.ImageProvider
import io.legado.app.ui.config.ConfigViewModel
import io.legado.app.ui.config.DirectLinkUploadConfig
import io.legado.app.ui.file.FileManageActivity
import io.legado.app.utils.LogUtils
import io.legado.app.utils.postEvent
import io.legado.app.utils.putPrefString
import io.legado.app.utils.removePref
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.startActivity
import io.legado.app.utils.toastOnUi

private data class NumberEdit(
    val title: String, val current: Int, val minimum: Int, val maximum: Int,
    val default: Int, val defaultLabel: String = "恢复默认", val save: (Int) -> Unit
)

@Composable
private fun NumberEditSheet(edit: NumberEdit, close: () -> Unit) {
    var input by remember(edit) { mutableStateOf(
        if (edit.current == Int.MAX_VALUE) "" else edit.current.toString()
    ) }
    val value = input.toIntOrNull()?.takeIf { it in edit.minimum..edit.maximum }
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp, vertical = 7.dp)) {
            SheetTitle(edit.title, if (edit.maximum == Int.MAX_VALUE) "至少 ${edit.minimum}，可恢复不限。"
                else "范围：${edit.minimum}–${edit.maximum}")
            OutlinedTextField(input, { if (it.all(Char::isDigit)) input = it },
                Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = input.isNotEmpty() && value == null,
                label = { Text("数值") })
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ edit.save(edit.default); close() }) { Text(edit.defaultLabel, color = Jade) }
                Spacer(Modifier.weight(1f))
                TextButton(close) { Text("取消") }
                Button({ value?.let(edit.save); close() }, enabled = value != null) { Text("保存") }
            }
        }
    }
}

@Composable
internal fun NetworkToolsPage(host: MainActivity, back: () -> Unit) {
    var number by remember { mutableStateOf<NumberEdit?>(null) }
    var threads by remember { mutableIntStateOf(AppConfig.threadCount) }
    var lines by remember { mutableIntStateOf(AppConfig.sourceEditMaxLine) }
    var ua by remember { mutableStateOf(AppConfig.userAgent) }
    var editingUa by remember { mutableStateOf(false) }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    fun changeThreads(value: Int) {
        AppConfig.threadCount = value
        threads = value
        postEvent(PreferKey.threadCount, "")
    }
    fun changeLines(value: Int) {
        AppConfig.sourceEditMaxLine = value
        lines = value
    }
    PageFrame("网络与书源工具", back) {
        Column(Modifier.fillMaxSize().shelfFade(0.dp, bottom, Paper)
            .verticalScroll(rememberScrollState()).padding(bottom = bottom + 112.dp)) {
            SettingsGroup("网络") {
                SettingsLink("并发任务数", R.drawable.ic_network_check, "$threads") {
                    number = NumberEdit("并发任务数", threads, 1, 999, 16, save = ::changeThreads)
                }
                SettingsLine()
                SettingsLink("User-Agent", R.drawable.ic_web_outline, ua) { editingUa = true }
                SettingsLine()
                ToggleRow(PreferKey.cronet, false, R.drawable.ic_web_outline, "Cronet 网络引擎",
                    "切换网络实现，重启应用后生效")
            }
            SettingsGroup("书源编辑") {
                SettingsLink("编辑器文本行数", R.drawable.ic_edit,
                    if (lines == Int.MAX_VALUE) "不限" else "$lines 行") {
                    number = NumberEdit("书源编辑器文本行数", lines, 10, Int.MAX_VALUE, Int.MAX_VALUE,
                        "恢复不限", ::changeLines)
                }
                SettingsLine()
                SettingsLink("直链上传规则", R.drawable.ic_outline_cloud_24, "编辑与测试分享上传接口") {
                    host.showDialogFragment<DirectLinkUploadConfig>()
                }
            }
        }
    }
    number?.let { NumberEditSheet(it) { number = null } }
    if (editingUa) InkSheet({ editingUa = false }) {
        var draft by remember { mutableStateOf(ua) }
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp, vertical = 6.dp)) {
            SheetTitle("User-Agent", "用于书源网络请求。若请求失败，可恢复默认标识。")
            OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp), minLines = 2, maxLines = 5)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({
                    host.removePref(PreferKey.userAgent)
                    ua = AppConfig.userAgent
                    editingUa = false
                }) { Text("恢复默认", color = Jade) }
                Spacer(Modifier.weight(1f))
                TextButton({ editingUa = false }) { Text("取消") }
                Button({
                    if (draft.isBlank()) host.removePref(PreferKey.userAgent)
                    else host.putPrefString(PreferKey.userAgent, draft.trim())
                    ua = AppConfig.userAgent
                    editingUa = false
                }) { Text("保存") }
            }
        }
    }
}

@Composable
internal fun StorageAdvanced(host: MainActivity) {
    val model: ConfigViewModel = viewModel()
    var cacheMb by remember { mutableIntStateOf(AppConfig.bitmapCacheSize) }
    var retain by remember { mutableIntStateOf(AppConfig.imageRetainNum) }
    var number by remember { mutableStateOf<NumberEdit?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    SettingsGroup("高级维护") {
        SettingsLink("应用文件管理", R.drawable.ic_folder_outline, "浏览应用文件目录") {
            host.startActivity<FileManageActivity>()
        }
        SettingsLine()
        SettingsLink("位图内存缓存", R.drawable.ic_image, "$cacheMb MB") {
            number = NumberEdit("位图内存缓存大小（MB）", cacheMb, 1, 1024, 50) {
                AppConfig.bitmapCacheSize = it
                ImageProvider.bitmapLruCache.resize(ImageProvider.cacheSize)
                cacheMb = it
            }
        }
        SettingsLine()
        SettingsLink("图片章节保留数", R.drawable.ic_image, if (retain == 0) "不限制" else "$retain 章") {
            number = NumberEdit("已读图片章节保留数", retain, 0, 999, 0) {
                AppConfig.imageRetainNum = it
                retain = it
            }
        }
        SettingsLine()
        SettingsLink("清理 WebView 数据", R.drawable.ic_clear_all) { confirm = "web" }
        SettingsLine()
        SettingsLink("压缩数据库", R.drawable.ic_folder_outline, "整理数据库占用空间") { confirm = "db" }
    }
    number?.let { NumberEditSheet(it) { number = null } }
    when (confirm) {
        "web" -> InkConfirm("清理 WebView 数据？", "会清除内置网页的本地数据，可能需要重新登录书源；完成后应用会重启。",
            "确认清理", { confirm = null }) {
            confirm = null
            model.clearWebViewData()
        }
        "db" -> InkConfirm("压缩数据库？", "整理数据库文件以释放不再使用的空间；不会主动删除书架或阅读记录。",
            "确认压缩", { confirm = null }, destructive = false) {
            confirm = null
            model.shrinkDatabase()
        }
    }
}

@Composable
internal fun DiagnosticPreferences(host: MainActivity) {
    ToggleRow(PreferKey.recordLog, false, R.drawable.ic_history, "记录详细日志",
        "排查书源请求和运行异常；开启后会增加日志占用") { checked ->
        AppConfig.recordLog = checked
        LogUtils.upLevel()
        LogUtils.logDeviceInfo()
        LiveEventBus.config().enableLogger(BuildConfig.DEBUG || checked)
        AppFreezeMonitor.init(host.applicationContext)
        DispatchersMonitor.init()
    }
    SettingsLine()
    ToggleRow(PreferKey.recordHeapDump, false, R.drawable.ic_toc, "内存转储",
        "仅用于排查内存溢出；可能占用较多存储空间")
}

@Composable
internal fun BackupPasswordPreference(host: MainActivity) {
    var editing by remember { mutableStateOf(false) }
    SettingsLink("备份加密密码", R.drawable.ic_lock_outline, "跨设备恢复须使用相同密码") { editing = true }
    if (editing) InkSheet({ editing = false }) {
        var password by remember { mutableStateOf("") }
        var repeated by remember { mutableStateOf("") }
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp, vertical = 7.dp)) {
            SheetTitle("修改备份加密密码", "仅用于备份敏感信息的加解密，不是应用锁。旧备份仍需原密码，请妥善保管。")
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(),
                label = { Text("新密码") }, shape = RoundedCornerShape(18.dp), singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(repeated, { repeated = it }, Modifier.fillMaxWidth(),
                label = { Text("再次输入新密码") }, shape = RoundedCornerShape(18.dp), singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                isError = repeated.isNotEmpty() && repeated != password)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton({ editing = false }) { Text("取消") }
                Button({
                    LocalConfig.password = password
                    host.toastOnUi("备份加密密码已更新")
                    editing = false
                }, enabled = password.isNotEmpty() && password == repeated) { Text("保存") }
            }
        }
    }
}
