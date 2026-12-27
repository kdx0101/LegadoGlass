package io.legado.app.ui.main

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.cache.DiskCache
import io.legado.app.BuildConfig
import io.legado.app.R
import io.legado.app.help.book.BookHelp
import io.legado.app.ui.about.AppLogDialog
import io.legado.app.ui.about.CrashLogsDialog
import io.legado.app.ui.book.cache.CacheActivity
import io.legado.app.ui.widget.dialog.TextDialog
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.startActivity
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.*
import java.io.File

@Composable
private fun ManagementFrame(title: String, back: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    PageFrame(title, back) {
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(Modifier.fillMaxSize().shelfFade(0.dp, bottom, Paper)
            .verticalScroll(rememberScrollState()).padding(bottom = bottom + 112.dp), content = body)
    }
}

private data class Usage(val images: Long, val books: Long, val database: Long) {
    val total get() = images + books + database
}

private suspend fun File.bytesUsed(): Long {
    val context = currentCoroutineContext()
    return walkTopDown().onFail { _, error -> throw error }.sumOf {
        context.ensureActive()
        if (it.isFile) it.length() else 0L
    }
}

@Composable
internal fun StoragePage(host: MainActivity, back: () -> Unit) {
    var usage by remember { mutableStateOf<Usage?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    fun size(bytes: Long) = Formatter.formatFileSize(host, bytes)
    LifecycleResumeEffect(Unit) {
        revision++
        onPauseOrDispose { }
    }
    LaunchedEffect(revision) {
        failed = false
        usage = null
        try {
            usage = withContext(Dispatchers.IO) {
                Usage(File(host.cacheDir, DiskCache.Factory.DEFAULT_DISK_CACHE_DIR).bytesUsed(),
                    File(BookHelp.cachePath).bytesUsed(),
                    host.getDatabasePath("main").parentFile?.bytesUsed() ?: 0L)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    ManagementFrame("数据管理", back) {
        val stats = usage
        InkPanel(isSystemInDarkTheme(), Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("分类占用合计", Modifier.weight(1f), color = Jade, fontSize = 15.sp)
                    TextButton({ revision++ }, enabled = !clearing && (failed || stats != null)) {
                        Text("重新统计", color = Jade)
                    }
                }
                Text(when {
                    failed -> "统计失败，请重试"
                    stats == null -> "正在统计…"
                    else -> size(stats.total)
                }, color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                if (stats != null) {
                    val groups = listOf("图片缓存" to stats.images, "离线书籍" to stats.books,
                        "数据库" to stats.database)
                    val colors = listOf(Jade, Ink.copy(.68f), Jade.copy(.42f))
                    Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Jade.copy(.1f))) {
                        groups.forEachIndexed { i, (_, bytes) ->
                            if (bytes > 0) Spacer(Modifier.weight(bytes.toFloat() / stats.total)
                                .fillMaxHeight().background(colors[i]))
                        }
                    }
                    groups.forEachIndexed { i, (name, bytes) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.size(9.dp).background(colors[i], CircleShape))
                            Text(name, Modifier.weight(1f).padding(start = 9.dp), color = Ink, fontSize = 14.sp)
                            Text(size(bytes), color = Ink, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        StoragePreferences(host)
        SettingsGroup("缓存管理") {
            SettingsLink("清理图片缓存", R.drawable.ic_clear_all, if (clearing) "清理中…" else null) {
                if (!clearing) confirm = true
            }
            SettingsLine()
            SettingsLink("管理离线书籍", R.drawable.ic_download_line) { host.startActivity<CacheActivity>() }
        }
        Text("仅统计上述三类数据，不含应用安装包、导入的原文件和备份。图片清理后会按需重新加载。",
            Modifier.padding(horizontal = 8.dp), color = Ink.copy(.65f), fontSize = 13.sp, lineHeight = 20.sp)
    }
    if (confirm) InkSheet({ confirm = false }) {
        SheetTitle("清理图片缓存？", "仅清理图片加载器的磁盘缓存。保留离线章节、书架、阅读进度和备份。")
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton({ confirm = false }) { Text("取消", color = Ink) }
            Button({
                confirm = false
                clearing = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { Glide.get(host.applicationContext).clearDiskCache() }
                        host.toastOnUi("图片缓存清理完成")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        host.toastOnUi("图片缓存清理失败")
                    } finally {
                        clearing = false
                        revision++
                    }
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Jade, contentColor = Paper)) {
                Text("确认清理")
            }
        }
    }
}

@Composable
internal fun PreferencesPage(back: () -> Unit, open: (String) -> Unit) {
    ManagementFrame("设置", back) {
        SettingsGroup("使用偏好") {
            SettingsLink("通用设置", R.drawable.ic_settings) { open("general") }
        }
        SettingsGroup("应用信息") {
            SettingsLink("应用管理", R.drawable.ic_update, "日志与更新") { open("application") }
            SettingsLine()
            SettingsLink("关于墨舟", R.drawable.ic_lake_open_book, BuildConfig.VERSION_NAME) { open("about") }
        }
    }
}

@Composable
internal fun AboutPage(host: MainActivity, back: () -> Unit) {
    fun document(title: String, file: String) {
        val body = host.assets.open(file).bufferedReader().use { it.readText() }
        host.showDialogFragment(TextDialog(title, body, TextDialog.Mode.MD))
    }
    ManagementFrame("关于墨舟", back) {
        InkPanel(isSystemInDarkTheme(), Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Image(painterResource(R.drawable.ink_launch_mark), null, Modifier.size(68.dp))
                Text("墨舟", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(host.getString(R.string.ink_launch_tagline), color = Jade, fontSize = 14.sp)
                Text("版本 ${BuildConfig.VERSION_NAME} · ${BuildConfig.VERSION_CODE}",
                    color = Ink.copy(.65f), fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        SettingsGroup("许可与声明") {
            SettingsLink("开源许可", R.drawable.ic_lake_open_book, "基于 Legado") {
                document("开源许可", "LICENSE.md")
            }
            SettingsLine()
            SettingsLink("原版隐私政策", R.drawable.ic_bookmark) { document("原版隐私政策", "privacyPolicy.md") }
            SettingsLine()
            SettingsLink("免责声明", R.drawable.ic_settings) { document("免责声明", "disclaimer.md") }
        }
    }
}

@Composable
internal fun ApplicationPage(host: MainActivity, back: () -> Unit) {
    var releases by remember { mutableStateOf(false) }
    ManagementFrame("应用管理", back) {
        SettingsGroup("版本与更新") {
            SettingsLink("查看墨舟更新", R.drawable.ic_update, "GitHub") { releases = true }
        }
        SettingsGroup("日志管理") {
            SettingsLink("运行日志", R.drawable.ic_history) { host.showDialogFragment<AppLogDialog>() }
            SettingsLine()
            SettingsLink("崩溃日志", R.drawable.ic_toc) { host.showDialogFragment<CrashLogsDialog>() }
        }
    }
    if (releases) InkSheet({ releases = false }) {
        SheetTitle("墨舟版本更新", "当前版本 ${BuildConfig.VERSION_NAME}。请使用有仓库权限的 GitHub 账号查看发布记录。代码提交不会自动生成安装包。")
        TextButton({
            releases = false
            val uri = Uri.parse("https://github.com/kdx0101/LegadoGlass/releases")
            runCatching { host.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                .onFailure { host.toastOnUi("无法打开 GitHub 发布页") }
        }, Modifier.padding(horizontal = 14.dp)) { Text("打开 GitHub 发布页", color = Jade) }
    }
}
