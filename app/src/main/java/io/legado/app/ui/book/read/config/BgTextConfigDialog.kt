package io.legado.app.ui.book.read.config

import android.content.DialogInterface
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.constant.AppLog
import io.legado.app.constant.EventBus
import io.legado.app.help.DefaultData
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.help.http.newCallResponseBody
import io.legado.app.help.http.okHttpClient
import io.legado.app.lib.dialogs.SelectItem
import io.legado.app.ui.book.read.*
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.ui.main.*
import io.legado.app.utils.*
import io.legado.app.utils.compress.ZipUtils
import splitties.init.appCtx
import java.io.File
import java.io.FileOutputStream

/** Secondary management and picture selection; the high-frequency controls live on the color tab. */
class BgTextConfigDialog : ReaderPagePanel() {
    companion object {
        const val BG_COLOR = 122
        fun backgrounds(period: ReadingColorPeriod = ReadingColorPeriod.current()) = BgTextConfigDialog().apply {
            arguments = Bundle().apply {
                putBoolean("backgrounds", true)
                putString("colorPeriod", period.name)
            }
        }

        fun manage(period: ReadingColorPeriod = ReadingColorPeriod.current()) = BgTextConfigDialog().apply {
            arguments = Bundle().apply {
                putBoolean("manageOnly", true)
                putString("colorPeriod", period.name)
            }
        }
    }

    private var backgroundPeriod by mutableStateOf<ReadingColorPeriod?>(null)
    private val editPeriod get() = backgroundPeriod ?: ReadingColorPeriod.current()

    private val backgroundsOnly get() = arguments?.getBoolean("backgrounds") == true
    private val manageOnly get() = arguments?.getBoolean("manageOnly") == true
    override val panelTitle get() = when {
        backgroundsOnly && ReadingThemes.forPeriod(editPeriod) != null -> "主题背景 · " + editPeriod.label
        backgroundsOnly -> "背景图片 · " + editPeriod.label
        else -> "配色管理 · " + editPeriod.label
    }
    override val sections get() = when {
        backgroundsOnly -> listOf("背景图片")
        manageOnly -> if (ReadingThemes.forPeriod(editPeriod) != null) listOf("背景图片") else listOf("管理配色")
        ReadingThemes.active != null -> listOf("背景图片")
        else -> listOf("管理配色", "背景图片")
    }
    private val configFileName = "readConfig.zip"
    private val importFormNet = "网络导入"
    private var busy by mutableStateOf(false)
    private var networkImport by mutableStateOf(false)
    private var counted = false

    private val selectBgImage = registerForActivityResult(HandleFileContract()) { result ->
        result.uri?.let(::setBgFromUri)
    }
    private val selectExportDir = registerForActivityResult(HandleFileContract()) { result ->
        result.uri?.let(::exportConfig)
    }
    private val selectImportDoc = registerForActivityResult(HandleFileContract()) { result ->
        result.uri?.let { uri ->
            if (uri.path == "/$importFormNet") networkImport = true else importConfig(uri)
        }
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        backgroundPeriod = (savedInstanceState?.getString("colorPeriod") ?: arguments?.getString("colorPeriod"))
            ?.let { runCatching { ReadingColorPeriod.valueOf(it) }.getOrNull() }
        (activity as? ReadBookActivity)?.let {
            if (!counted) { it.bottomDialog++; counted = true }
        }
        super.onFragmentCreated(view, savedInstanceState)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("colorPeriod", editPeriod.name)
        super.onSaveInstanceState(outState)
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        if (counted) {
            (activity as? ReadBookActivity)?.let { it.bottomDialog-- }
            counted = false
        }
    }

    private fun changed(vararg flags: Int, affectsReader: Boolean = ReadBookConfig.paletteEditAffectsReader(editPeriod)) {
        ReadBookConfig.savePalette(editPeriod)
        val effective = if (affectsReader) flags else intArrayOf()
        update(*effective)
        if (effective.isNotEmpty() && AppConfig.readBarStyleFollowPage)
            postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
    }

    private fun backgroundChanged(period: ReadingColorPeriod, vararg flags: Int, prefiltered: Boolean = false) {
        ReadBookConfig.savePalette(period)
        val effective = if (prefiltered || ReadBookConfig.paletteEditAffectsReader(period)) flags else intArrayOf()
        update(*effective)
        if (effective.isNotEmpty() && AppConfig.readBarStyleFollowPage)
            postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
    }

    @Composable
    override fun Controls(tab: Int, revision: Int) {
        if (sections.getOrNull(tab) == "背景图片") Backgrounds(revision)
        else Manage(revision)
        if (networkImport) {
            var address by remember { mutableStateOf("") }
            InkSheet({ networkImport = false }) {
                Column(Modifier.padding(18.dp)) {
                    Text("网络导入配色", fontWeight = FontWeight.Medium)
                    InkInput(address, "ZIP 文件链接") { address = it }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton({ networkImport = false }) { Text("取消") }
                        val url = address.trim()
                        TextButton({
                            networkImport = false
                            importNetConfig(url)
                        }, enabled = url.startsWith("https://", true) || url.startsWith("http://", true)) {
                            Text("导入")
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Manage(revision: Int) {
        val period = editPeriod
        val config = ReadBookConfig.paletteConfig(period)
        val layout = ReadBookConfig.paletteLayout(period)
        val ink = LocalContentColor.current
        val jade = MaterialTheme.colorScheme.primary
        var rename by remember { mutableStateOf(false) }
        var sorting by remember { mutableStateOf(false) }
        var restoring by remember { mutableStateOf(false) }
        var preset by remember { mutableStateOf<ReadBookConfig.Config?>(null) }
        var deleting by remember { mutableStateOf(false) }
        val configs = ReadBookConfig.configList
        Text(config.name.ifBlank { "当前配色" }, fontSize = 17.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(paletteScopeHint(period), fontSize = 12.sp, color = ink.copy(.7f))
        ReadingColorPreview(config, layout, period = period, revision = revision)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (sorting) {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("长按拖动排序", Modifier.weight(1f), fontWeight = FontWeight.Medium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                InkDoneButton({ sorting = false }, lightweight = true)
            }
            configs.toList().forEachIndexed { i, item ->
                key(System.identityHashCode(item)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).pointerInput(item) {
                        var distance = 0f
                        detectDragGesturesAfterLongPress(onDragStart = { distance = 0f }) { event, drag ->
                            event.consume()
                            distance += drag.y
                            if (kotlin.math.abs(distance) >= size.height * .65f) {
                                val from = configs.indexOfFirst { it === item }
                                if (from >= 0) {
                                    val to = (from + if (distance > 0) 1 else -1).coerceIn(configs.indices)
                                    if (from != to) {
                                        ReadBookConfig.moveStyle(from, to)
                                        update()
                                    }
                                }
                                distance = 0f
                            }
                        }
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_toc), "拖动", Modifier.size(20.dp), tint = jade)
                        Text(item.name.ifBlank { "配色 " + (i + 1) },
                            Modifier.weight(1f).padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (i == ReadBookConfig.paletteStyleIndex(period)) Icon(painterResource(R.drawable.ic_check),
                            "当前配色", Modifier.size(18.dp), tint = jade)
                        TextButton({
                            ReadBookConfig.moveStyle(i, i - 1)
                            update()
                        }, enabled = i > 0) { Text("上移") }
                        TextButton({
                            ReadBookConfig.moveStyle(i, i + 1)
                            update()
                        }, enabled = i < configs.lastIndex) { Text("下移") }
                    }
                    HorizontalDivider(color = jade.copy(.1f))
                }
            }
            return
        }
        ActionRow("新增配色", "创建并应用", !busy) {
            configs.add(ReadBookConfig.Config(name = "配色 " + (configs.size + 1)))
            ReadBookConfig.selectPaletteStyle(period, configs.lastIndex)
            changed(1, 2, 8, 5, 9, 11, affectsReader = ReadBookConfig.isComic || period == ReadingColorPeriod.current())
        }
        ActionRow("复制配色", "保留当前样式", !busy) {
            configs.add(config.copy(name = config.name.ifBlank { "配色" } + " 副本"))
            ReadBookConfig.selectPaletteStyle(period, configs.lastIndex)
            changed(1, 2, 8, 5, 9, 11, affectsReader = ReadBookConfig.isComic || period == ReadingColorPeriod.current())
        }
        ActionRow("重命名", enabled = !busy) { rename = true }
        ActionRow("调整顺序", enabled = !busy) { sorting = true }
        HorizontalDivider(color = jade.copy(.12f))
        ActionRow("导入配色", "本地或网络 ZIP", !busy) {
            selectImportDoc.launch {
                mode = HandleFileContract.FILE
                title = getString(R.string.import_str)
                allowExtensions = arrayOf("zip")
                otherActions = arrayListOf(SelectItem(importFormNet, -1))
            }
        }
        ActionRow("导出配色", "ZIP", !busy) {
            selectExportDir.launch { title = getString(R.string.export_str) }
        }
        ActionRow("恢复预设布局", enabled = !busy) { restoring = true }
        ActionRow("删除当前配色", "至少保留 5 套", !busy && configs.size > 5) { deleting = true }
        // Ink mode has no Theme tab; retain the existing scope control only there.
        if (AppConfig.isEInkMode) {
            HorizontalDivider(color = jade.copy(.12f))
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("所有配色共用排版")
                    Text(if (ReadBookConfig.shareLayout) "切换配色时保持字体与间距" else "每套配色单独保存排版",
                        color = ink.copy(.65f), fontSize = 12.sp)
                }
                InkToggle(ReadBookConfig.shareLayout) {
                    ReadBookConfig.shareLayout = it
                    changed(1, 2, 8, 10, 5, 9, 11)
                }
            }
        }
        if (rename) {
            var name by remember { mutableStateOf(config.name) }
            InkSheet({ rename = false }) {
                Column(Modifier.padding(18.dp)) {
                    Text("重命名配色", fontWeight = FontWeight.Medium)
                    InkInput(name, "配色名称") { name = it.take(80) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton({ rename = false }) { Text("取消") }
                        TextButton({
                            config.name = name.trim()
                            rename = false
                            changed()
                        }, enabled = name.isNotBlank()) { Text("保存") }
                    }
                }
            }
        }
        if (restoring) InkSheet({ restoring = false }) {
            Column(Modifier.padding(18.dp)) {
                Text("选择预设布局", fontWeight = FontWeight.Medium)
                DefaultData.readConfigs.forEach { item ->
                    ActionRow(item.name) { restoring = false; preset = item }
                }
            }
        }
        preset?.let { selected ->
            InkConfirm("恢复预设", "将替换当前配色的设置。", "恢复", { preset = null }) {
                val affects = ReadBookConfig.paletteEditAffectsReader(period) ||
                    ReadBookConfig.paletteConfig(period) === ReadBookConfig.durConfig
                ReadBookConfig.replacePaletteConfig(period, selected.copy())
                preset = null
                changed(1, 2, 8, 5, 9, 11, affectsReader = affects)
            }
        }
        if (deleting) InkConfirm("删除配色", "确定删除当前配色？", "删除", { deleting = false }) {
            deleting = false
            val affects = ReadBookConfig.paletteEditAffectsReader(period) ||
                ReadBookConfig.paletteConfig(period) === ReadBookConfig.durConfig
            if (ReadBookConfig.deletePaletteStyle(period)) changed(1, 2, 12, 5, 9, 11, affectsReader = affects)
            else toastOnUi("至少保留 5 套配色")
        }
    }

    @Composable
    private fun Backgrounds(revision: Int) {
        val period = editPeriod
        val config = ReadBookConfig.paletteConfig(period)
        val layout = ReadBookConfig.paletteLayout(period)
        val jade = MaterialTheme.colorScheme.primary
        val context = androidx.compose.ui.platform.LocalContext.current
        val assets = remember(context) { context.assets.list("bg")?.toList().orEmpty() }
        var pickingColor by remember(period) { mutableStateOf(false) }
        PalettePeriodTabs(period) { backgroundPeriod = it }
        ReadingColorPreview(config, layout, period = period, revision = revision)
        Text(paletteScopeHint(period),
            fontSize = 12.sp, color = LocalContentColor.current.copy(.68f))
        ActionRow("选择本地图片", "相册或文件", !busy) {
            selectBgImage.launch { mode = HandleFileContract.IMAGE }
        }
        ActionRow("使用纯色背景", enabled = !busy) { pickingColor = true }
        if (pickingColor) {
            val current = if (config.curBgType(period) == 0) runCatching {
                android.graphics.Color.parseColor(config.curBgStr(period))
            }.getOrDefault(ReadBookConfig.bgMeanColor) else ReadBookConfig.bgMeanColor
            HighlightPicker(current, { pickingColor = false }) {
                config.setCurBg(0, "#" + it.hexRgb(), period)
                pickingColor = false
                backgroundChanged(period, 1, 9, 6, 11)
            }
        }
        if (assets.isNotEmpty()) {
            Text("内置背景", fontWeight = FontWeight.Medium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(assets, key = { it }) { name ->
                    val selected = config.curBgType(period) == 1 && config.curBgStr(period) == name
                    val shape = RoundedCornerShape(14.dp)
                    val preview = remember(name, revision, period, config) {
                        config.copy(inkBrightness = 100, inkBlur = 0, inkMask = 0, bgAlpha = 100,
                            inkBrightnessNight = 100, inkBlurNight = 0, inkMaskNight = 0, bgAlphaNight = 100)
                            .apply { setCurBg(1, name, period) }
                    }
                    Column(Modifier.width(94.dp).clip(shape)
                        .border(if (selected) 2.dp else 1.dp, jade.copy(if (selected) 1f else .18f), shape)
                        .clickable(enabled = !busy) {
                            config.setCurBg(1, name, period)
                            backgroundChanged(period, 1, 9, 6, 11)
                        }.padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        ReadingColorPreview(preview, preview, period = period, compact = true, revision = revision)
                        Text((if (selected) "✓ " else "") + name.substringBeforeLast("."),
                            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        PaletteBackgroundEffects(config, period, revision) { flags -> backgroundChanged(period, *flags, prefiltered = true) }
        HorizontalDivider(color = jade.copy(.12f))
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("深色状态栏图标", Modifier.weight(1f))
            InkToggle(config.curStatusIconDark(period)) {
                config.setCurStatusIconDark(it, period)
                if (period == ReadingColorPeriod.current()) (activity as? ReadBookActivity)?.upSystemUiVisibility()
                backgroundChanged(period, 2)
            }
        }
    }

    @Composable
    private fun ActionRow(title: String, detail: String = "", enabled: Boolean = true, action: () -> Unit) {
        val jade = MaterialTheme.colorScheme.primary
        val ink = LocalContentColor.current
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = action)
            .heightIn(min = 48.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = ink.copy(if (enabled) 1f else .4f))
            if (detail.isNotEmpty()) Text(detail, fontSize = 12.sp, color = ink.copy(.6f))
            Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(18.dp), tint = jade.copy(if (enabled) 1f else .4f))
        }
    }

    private fun exportConfig(uri: Uri) {
        if (busy) return
        val snapshot = ReadBookConfig.getExportConfig(editPeriod)
        val exportFileName = snapshot.name.ifBlank { "readConfig" }
            .replace('/', '_').replace('\\', '_') + ".zip"
        busy = true
        execute {
            val exportFiles = arrayListOf<File>()
            val configDir = appCtx.externalCache.getFile("readConfig")
            configDir.createFolderReplace()
            val configFile = configDir.getFile("readConfig.json")
            configFile.createFileReplace()
            val fontPath = snapshot.textFont
            if (fontPath.isNotEmpty() && fontPath != "serif") {
                val fontDoc = FileDoc.fromFile(fontPath)
                val fontName = fontDoc.name
                fontDoc.openInputStream().getOrNull()?.use {
                    val fontExportFile = FileUtils.createFileIfNotExist(configDir, fontName)
                    fontExportFile.outputStream().use { out -> it.copyTo(out) }
                    snapshot.textFont = fontName
                    exportFiles.add(fontExportFile)
                }
            }
            configFile.writeText(GSON.toJson(snapshot))
            exportFiles.add(configFile)
            repeat(3) {
                val path = snapshot.getBgPath(it) ?: return@repeat
                val bgExportFile = copyBgImage(path, configDir) ?: return@repeat
                exportFiles.add(bgExportFile)
            }
            val zip = File(FileUtils.getPath(appCtx.externalCache, configFileName))
            check(ZipUtils.zipFiles(exportFiles, zip)) { "压缩配色失败" }
            val exportDir = FileDoc.fromDir(uri)
            exportDir.find(exportFileName)?.delete()
            val exportFileDoc = exportDir.createFileIfNotExist(exportFileName)
            exportFileDoc.openOutputStream().getOrThrow().use { out -> zip.inputStream().use { it.copyTo(out) } }
        }.onSuccess {
            toastOnUi("导出成功，文件名为 $exportFileName")
        }.onError {
            AppLog.put("导出失败:" + it.localizedMessage, it)
            longToast("导出失败:" + it.localizedMessage)
        }.onFinally { busy = false }
    }

    private fun copyBgImage(path: String, configDir: File): File? {
        val bgName = FileUtils.getName(path)
        val bgFile = File(path)
        if (bgFile.exists()) {
            val target = File(FileUtils.getPath(configDir, bgName))
            if (!target.exists()) {
                bgFile.copyTo(target)
                return target
            }
        }
        return null
    }

    private fun importNetConfig(url: String) = importBytes {
        okHttpClient.newCallResponseBody { url(url) }.bytes()
    }

    private fun importConfig(uri: Uri) = importBytes {
        uri.inputStream(appCtx).getOrThrow().use { it.readBytes() }
    }

    private fun importBytes(read: suspend () -> ByteArray) {
        val period = editPeriod
        if (busy || ReadingThemes.forPeriod(period) != null) return
        busy = true
        execute { ReadBookConfig.import(read()) }.onSuccess {
            val affects = ReadBookConfig.paletteEditAffectsReader(period) ||
                ReadBookConfig.paletteConfig(period) === ReadBookConfig.durConfig
            ReadBookConfig.replacePaletteConfig(period, it)
            changed(1, 2, 8, 5, 9, 11, affectsReader = affects)
            toastOnUi("导入成功")
        }.onError {
            AppLog.put("导入失败:" + it.localizedMessage, it)
            longToast("导入失败:" + it.localizedMessage)
        }.onFinally { busy = false }
    }

    private fun setBgFromUri(uri: Uri) {
        val period = editPeriod
        val target = ReadBookConfig.paletteConfig(period)
        readUri(uri) { fileDoc, inputStream ->
            kotlin.runCatching {
                val suffix = fileDoc.name.substringAfterLast(".").lowercase()
                val fileName = uri.inputStream(requireContext()).getOrThrow().use {
                    MD5Utils.md5Encode(it) + "." + suffix
                }
                val file = FileUtils.createFileIfNotExist(requireContext().externalFiles, "bg", fileName)
                FileOutputStream(file).use { outputStream -> inputStream.copyTo(outputStream) }
                target.setCurBg(2, fileName, period)
                backgroundChanged(period, 1, 9, 6, 11)
            }.onFailure { appCtx.toastOnUi(it.localizedMessage) }
        }
    }
}
