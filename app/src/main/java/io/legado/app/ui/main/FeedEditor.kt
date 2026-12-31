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
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssSource
import kotlinx.coroutines.*
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import io.legado.app.help.source.removeSortCache
import io.legado.app.model.SharedJsScope
import io.legado.app.ui.login.SourceLoginActivity
import io.legado.app.utils.NetworkUtils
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
    // RssSource.equals compares only the URL; editing a rule on the same source must recompose.
    var rules by rememberSaveable(source.sourceUrl) {
        mutableStateOf(source.copy(), referentialEqualityPolicy())
    }
    var ruleAddress by rememberSaveable { mutableStateOf(false) }
    var ruleTab by rememberSaveable { mutableIntStateOf(0) }
    var testing by remember { mutableStateOf(false) }
    var testJob by remember { mutableStateOf<Job?>(null) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var confirmTest by remember { mutableStateOf(false) }
    var confirmLogin by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val normalMode = if (adding) "订阅地址" else "管理订阅"
    fun openRules() {
        ruleAddress = true
        ruleTab = 0
        error = null
        testResult = null
        mode = "高级规则"
    }
    fun draft(): RssSource? {
        val address = rssDraftAddress(url, source.sourceUrl, ruleAddress)
        if (address == null) {
            error = if (ruleAddress) "请输入有效的网址或高级地址规则" else "请输入有效的 HTTP 或 HTTPS 地址"
            return null
        }
        return buildRssDraft(rules, address, name, group, enabled)
    }
    fun save(login: Boolean = false) {
        if (saving || testing) return
        val updated = draft() ?: return
        if (login) {
            if (updated.loginUrl.isNullOrBlank()) {
                error = "请填写登录地址或登录脚本"
                return
            }
            if (updated.loginUi.isNullOrBlank()) {
                val loginAddress = NetworkUtils.getAbsoluteURL(updated.sourceUrl, updated.loginUrl!!)
                if (rssWebUrl(loginAddress) == null) {
                    error = "网页登录需要 HTTP(S) 地址；脚本登录请填写登录 UI"
                    return
                }
            } else if (updated.loginUi() == null) {
                error = "登录 UI 必须是有效的 JSON 配置"
                return
            }
        }
        val inspect = !ruleAddress && !updated.singleUrl && updated.sourceUrl != source.sourceUrl && updated.enabled
        saving = true
        error = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (inspect) {
                        val meta = try { withTimeoutOrNull(5000) { inspectFeed(updated.sourceUrl) } }
                            catch (_: java.io.IOException) { null }
                        if (updated.sourceName.isBlank()) updated.sourceName = meta?.first.orEmpty()
                        updated.sourceIcon = meta?.second.orEmpty()
                    }
                    if (updated.sourceName.isBlank()) {
                        updated.sourceName = rssWebUrl(updated.sourceUrl)?.toHttpUrlOrNull()?.host ?: updated.sourceUrl
                    }
                    // A rule can keep the same category text while changing the JS library or headers.
                    if (ruleAddress || source.sourceUrl != updated.sourceUrl) {
                        source.removeSortCache()
                        updated.removeSortCache()
                        if (source.jsLib != updated.jsLib) SharedJsScope.remove(source.jsLib)
                    }
                    if (ruleAddress || !updated.equal(source)) updated.lastUpdateTime = System.currentTimeMillis()
                    saveSubscription(source, updated)
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                error = if (e is IllegalStateException) e.message else "保存失败，请确认地址或收藏是否冲突"
                saving = false
                return@launch
            }
            if (login) {
                try {
                    host.startActivity(Intent(host, SourceLoginActivity::class.java)
                        .putExtra("type", "rssSource").putExtra("key", updated.sourceUrl))
                } catch (_: android.content.ActivityNotFoundException) {
                    android.widget.Toast.makeText(host, "订阅已保存，无法打开登录页面", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            close()
        }
    }
    fun testRules() {
        if (saving || testing) return
        val updated = draft() ?: return
        testing = true
        error = null
        testResult = null
        testJob = scope.launch {
            try {
                testResult = withContext(Dispatchers.IO) {
                    withTimeoutOrNull(35000) { probeRssDraft(updated) }
                } ?: "测试超时，请检查网络或订阅规则"
            } catch (e: CancellationException) {
                testResult = "测试已取消"
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                // Rule exceptions can embed request URLs, headers and credentials. Keep the status local and concise.
                testResult = "测试失败：${e.javaClass.simpleName}，请检查地址、网络或规则"
            } finally {
                testing = false
                testJob = null
            }
        }
    }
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
    InkSheet({
        if (!saving && !testing) {
            if (mode == "高级规则") mode = normalMode else close()
        }
    }) {
        Text(mode, Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            fontSize = 21.sp, color = Ink, fontFamily = FontFamily.Serif)
        when (mode) {
            "添加订阅" -> {
                Column(Modifier.weight(1f, fill = false).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsLink("新建规则源", R.drawable.ic_edit, "自定义分类、列表与网页规则") { openRules() }
                    SettingsLink("添加网页", R.drawable.ic_add, "直接访问网站或单页") {
                        rules = rules.copy(singleUrl = true)
                        mode = "订阅地址"
                    }
                    SettingsLink("添加 RSS / Atom", R.drawable.ic_bottom_rss_feed_e, "兼容标准订阅格式") {
                        rules = rules.copy(singleUrl = false)
                        mode = "订阅地址"
                    }
                    SettingsLink("网络导入", R.drawable.ic_outline_cloud_24, "订阅源配置链接") { mode = "网络导入" }
                    SettingsLink("本地导入", R.drawable.ic_folder_outline, "JSON / OPML") { file.launch(arrayOf("*/*")) }
                    SettingsLink("剪贴板导入", R.drawable.ic_copy) {
                        val clip = host.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
                        preview(clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty())
                    }
                    SettingsLink("二维码导入", R.drawable.ic_scan) { qr.launch(null) }
                    Text("订阅规则可能包含脚本，请仅导入可信配置。", color = Ink.copy(.65f), fontSize = 13.sp)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
            "高级规则" -> {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PersonalTabs(listOf("基础", "列表", "正文", "请求"), ruleTab, {
                        if (!saving && !testing) { ruleTab = it; testResult = null; error = null }
                    }, Modifier.fillMaxWidth())
                }
                key(ruleTab) {
                    val scroll = rememberScrollState()
                    LaunchedEffect(error, testResult) {
                        // Make a validation result visible while preserving the save area.
                        if (error != null || testResult != null) scroll.scrollTo(0)
                    }
                    Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(scroll)
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        testResult?.let { Text(it, color = Ink, fontSize = 13.sp) }
                        Text("进阶配置 · 仅信任来源的规则。启用后刷新会执行请求及脚本。",
                            color = Ink.copy(.65f), fontSize = 13.sp)
                        RssRuleFields(
                            ruleTab, rules, url, name, group, enabled,
                            changeUrl = { if (!saving && !testing) { url = it; testResult = null } },
                            changeName = { if (!saving && !testing) { name = it; testResult = null } },
                            changeGroup = { if (!saving && !testing) { group = it; testResult = null } },
                            changeEnabled = { if (!saving && !testing) { enabled = it; testResult = null } },
                            change = { if (!saving && !testing) { rules = it; testResult = null } }
                        )
                    }
                }
                InkSheetFooter {
                    if (!rules.loginUrl.isNullOrBlank()) {
                        TextButton({ confirmLogin = true }, enabled = !saving && !testing,
                            modifier = Modifier.align(Alignment.End)) {
                            Text("保存并登录", color = Jade)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        InkSheetSecondaryAction("返回", { mode = normalMode; error = null },
                            Modifier.weight(1f), enabled = !saving && !testing)
                        InkSheetSecondaryAction(if (testing) "取消测试" else "测试规则",
                            { if (testing) testJob?.cancel() else confirmTest = true },
                            Modifier.weight(1.5f), enabled = !saving)
                        InkSheetPrimaryAction(if (saving) "保存中…" else "保存", { save() },
                            Modifier.weight(1.5f), enabled = !saving && !testing)
                    }
                }
            }
            else -> {
                val network = mode == "网络导入"
                val scroll = rememberScrollState()
                LaunchedEffect(error) { if (error != null) scroll.scrollTo(0) }
                Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(scroll)
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    InkInput(url, if (network) "配置链接" else if (rules.singleUrl) "网页地址" else "订阅地址", lines = if (!network && ruleAddress) 3 else 1) { url = it }
                    if (!network) {
                        InkInput(name, if (rules.singleUrl) "名称（留空使用域名）" else "名称（留空自动识别）") { name = it }
                        InkInput(group, "分组（选填）") { group = it }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("直接打开网页", Modifier.weight(1f), color = Ink)
                            InkToggle(rules.singleUrl) { rules = rules.copy(singleUrl = it) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("启用订阅", Modifier.weight(1f), color = Ink)
                            InkToggle(enabled) { enabled = it }
                        }
                        SettingsLink("高级规则", R.drawable.ic_edit, if (ruleAddress) "已展开进阶配置" else "列表 · 正文 · 登录") { openRules() }
                    }
                }
                InkSheetFooter {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!adding) TextButton(remove, enabled = !saving) {
                            Text("删除", color = MaterialTheme.colorScheme.error)
                        }
                        InkSheetSecondaryAction(if (adding) "返回" else "取消", {
                            if (!adding) close() else {
                                mode = "添加订阅"
                                error = null
                                url = ""
                                name = source.sourceName
                                group = source.sourceGroup.orEmpty()
                                enabled = source.enabled
                                rules = source.copy()
                                ruleAddress = false
                            }
                        }, Modifier.weight(1f), enabled = !saving)
                        InkSheetPrimaryAction(if (saving) "保存中…" else if (network) "预览" else "保存",
                            { if (network) preview(url, true) else save() },
                            Modifier.weight(2f), enabled = !saving)
                    }
                }
            }
        }
    }
    if (confirmTest) InkConfirm("测试订阅规则",
        "将实际请求订阅地址并运行已填写的规则脚本，可能使用现有登录状态。测试器不会主动保存订阅或文章，请只测试可信规则。",
        "开始测试", { confirmTest = false }, destructive = false) {
        confirmTest = false
        testRules()
    }
    if (confirmLogin) InkConfirm("保存并登录",
        "先保存当前订阅配置，再打开登录页面。登录规则可能运行脚本，请确认来源可信。",
        "继续", { confirmLogin = false }, destructive = false) {
        confirmLogin = false
        save(login = true)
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
