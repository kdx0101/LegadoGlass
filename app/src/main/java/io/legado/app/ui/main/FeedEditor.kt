package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssSource
import kotlinx.coroutines.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import io.legado.app.ui.association.ImportRssSourceDialog
import io.legado.app.ui.qrcode.QrCodeResult
import io.legado.app.utils.GSON
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
internal fun FeedEditor(host: MainActivity, source: RssSource, close: () -> Unit, remove: () -> Unit) {
    val adding = source.sourceUrl.isEmpty()
    var mode by rememberSaveable { mutableStateOf(if (adding) "添加订阅" else "管理订阅") }
    var name by rememberSaveable { mutableStateOf(source.sourceName) }
    var group by rememberSaveable { mutableStateOf(source.sourceGroup.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(source.sourceUrl) }
    var enabled by rememberSaveable { mutableStateOf(source.enabled) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun preview(text: String, config: Boolean = false) {
        val raw = text.trim().removePrefix("\uFEFF").trim()
        if (!config && rssWebUrl(raw) != null && !raw.endsWith(".json", true)) {
            url = raw
            mode = "订阅地址"
            return
        }
        if (raw.isBlank() || !(raw.startsWith("[") || raw.startsWith("{") ||
                raw.startsWith("<") || rssWebUrl(raw) != null)) {
            error = "未识别到订阅地址或配置"
            return
        }
        scope.launch {
            try {
                val input = withContext(Dispatchers.Default) {
                    if (raw.startsWith("<")) {
                        val sources = parseOutlines(raw)
                        require(sources.isNotEmpty())
                        GSON.toJson(sources)
                    } else raw
                }
                if (input.toByteArray().size > 400000) {
                    error = "配置过大，请分批导入"
                    return@launch
                }
                if (!host.supportFragmentManager.isStateSaved) {
                    ImportRssSourceDialog(input).show(host.supportFragmentManager, "rssImport")
                    close()
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                error = "未找到可导入的订阅源"
            }
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    requireNotNull(host.contentResolver.openInputStream(uri)).bufferedReader().use { input ->
                        val buf = CharArray(8192)
                        buildString {
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                require(length + n <= 2000000)
                                append(buf, 0, n)
                            }
                        }
                    }
                }
                preview(text, true)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                error = "文件过大或无法读取，请选择 JSON 或 OPML 文件"
            }
        }
    }
    val qr = rememberLauncherForActivityResult(QrCodeResult()) { it?.let { result -> preview(result) } }
    InkSheet({ if (!saving) close() }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(mode, fontSize = 21.sp, color = Ink, fontFamily = FontFamily.Serif)
            if (mode == "添加订阅") {
                SettingsLink("添加 RSS / Atom 地址", R.drawable.ic_add) { mode = "订阅地址" }
                SettingsLink("网络导入", R.drawable.ic_outline_cloud_24, "订阅源配置链接") { mode = "网络导入" }
                SettingsLink("本地导入", R.drawable.ic_folder_outline, "JSON / OPML") { file.launch(arrayOf("*/*")) }
                SettingsLink("剪贴板导入", R.drawable.ic_copy) {
                    val clip = host.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
                    preview(clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty())
                }
                SettingsLink("二维码导入", R.drawable.ic_scan) { qr.launch(null) }
                Text("订阅规则可能包含脚本，请仅导入可信配置。", color = Ink.copy(.65f), fontSize = 13.sp)
            } else {
                val network = mode == "网络导入"
                InkInput(url, if (network) "配置链接" else "订阅地址") { url = it }
                if (!network) {
                    InkInput(name, "名称（留空自动识别）") { name = it }
                    InkInput(group, "分组（选填）") { group = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("启用订阅", Modifier.weight(1f), color = Ink)
                        InkToggle(enabled) { enabled = it }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!adding) TextButton(remove, enabled = !saving) { Text("删除", color = MaterialTheme.colorScheme.error) }
                    Spacer(Modifier.weight(1f))
                    TextButton({
                        if (!adding) close() else { mode = "添加订阅"; error = null; url = "" }
                    }, enabled = !saving) { Text(if (adding) "返回" else "取消", color = Ink) }
                    Button(enabled = !saving, colors = ButtonDefaults.buttonColors(containerColor = Jade),
                        onClick = {
                            if (network) {
                                preview(url, true)
                                return@Button
                            }
                            val address = if (!adding && url == source.sourceUrl) url else rssWebUrl(url)
                            if (address == null) {
                                error = "请输入有效的 HTTP 或 HTTPS 地址"
                                return@Button
                            }
                            saving = true
                            val draft = source.copy(sourceUrl = address, sourceGroup = group.trim(),
                                sourceName = name.trim(), enabled = enabled)
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        if (address != source.sourceUrl && draft.enabled) {
                                            val meta = try { withTimeoutOrNull(5000) { inspectFeed(address) } }
                                                catch (_: java.io.IOException) { null }
                                            if (draft.sourceName.isBlank()) draft.sourceName = meta?.first.orEmpty()
                                            draft.sourceIcon = meta?.second.orEmpty()
                                        }
                                        if (draft.sourceName.isBlank()) draft.sourceName = address.toHttpUrlOrNull()?.host ?: address
                                        saveSubscription(source, draft)
                                    }
                                    close()
                                } catch (e: Exception) {
                                    currentCoroutineContext().ensureActive()
                                    error = if (e is IllegalStateException) e.message else "保存失败，请确认地址或收藏是否冲突"
                                    saving = false
                                }
                            }
                        }) { Text(if (saving) "保存中…" else if (network) "预览" else "保存", color = Paper) }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
internal fun InkInput(value: String, label: String, lines: Int = 1, update: (String) -> Unit) {
    GlassPane(Modifier.fillMaxWidth(), 18.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), color = Jade, fontSize = 12.sp)
                if (lines > 1 || label.contains("链接") || label.contains("地址")) {
                    androidx.compose.material3.TextButton(onClick = {
                        clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let(update)
                    }) { Text("粘贴", color = Jade) }
                }
            }
            BasicTextField(value, update, Modifier.fillMaxWidth().padding(vertical = 6.dp), singleLine = lines == 1, maxLines = lines,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = if (lines == 1) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Default),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { focus.clearFocus() }),
                textStyle = LocalTextStyle.current.copy(color = Ink), cursorBrush = SolidColor(Jade))
        }
    }
}
