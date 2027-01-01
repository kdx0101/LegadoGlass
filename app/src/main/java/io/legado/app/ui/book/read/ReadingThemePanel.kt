package io.legado.app.ui.book.read

import android.graphics.Typeface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.constant.EventBus
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.utils.postEvent
import io.legado.app.ui.main.*
import kotlinx.coroutines.*
import org.json.JSONObject

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReadingThemePanel() {
    val themes = ReadingThemes
    val livePeriod = ReadingColorPeriod.current()
    var editNight by rememberSaveable { mutableStateOf(livePeriod == ReadingColorPeriod.NIGHT) }
    val period = if (themes.mode == 2) {
        if (editNight) ReadingColorPeriod.NIGHT else ReadingColorPeriod.DAY
    } else livePeriod
    val current = themes.forPeriod(period)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var manage by rememberSaveable { mutableStateOf(false) }
    var focusId by rememberSaveable { mutableStateOf<String?>(null) }
    var followChoice by remember { mutableStateOf<Pair<String, ReadingColorPeriod>?>(null) }
    var pending by remember { mutableStateOf<ReadingPreset?>(null) }
    var pendingPeriod by rememberSaveable { mutableStateOf(period.name) }
    var transferPeriod by rememberSaveable { mutableStateOf(period.name) }
    var rename by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var removal by remember { mutableStateOf<ReadingPreset?>(null) }
    var busy by remember { mutableStateOf(false) }
    var shareOriginalLayout by remember { mutableStateOf(ReadBookConfig.shareLayout) }
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    fun edit(value: ReadingPreset, naming: Boolean = false, target: ReadingColorPeriod = period) {
        if (!naming && themes.custom.size >= 12) return message("已保存 12 套，请先删除不需要的主题")
        pending = value
        pendingPeriod = target.name
        rename = naming
        name = if (naming) value.config.name else ""
    }
    fun choose(id: String) {
        if (themes.mode == 1) {
            if (current?.id != id) followChoice = id to period
        } else themes.choose(id, period)
    }
    fun managePreset(id: String? = null) {
        focusId = id
        manage = true
    }
    fun transfer(action: suspend () -> Unit) {
        scope.launch {
            busy = true
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message("操作失败，请检查主题文件或背景图片")
            } finally {
                busy = false
            }
        }
    }
    val export = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) transfer {
            // The document picker may return after recreation: use the captured target slot.
            val preset = themes.snapshot(ReadingColorPeriod.valueOf(transferPeriod))
            withContext(Dispatchers.IO) {
                val data = preset.json(true).toString().toByteArray()
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(data) }
            }
            message("阅读主题已导出")
        }
    }
    val import = rememberLauncherForActivityResult(GetContent()) { uri ->
        if (uri != null) transfer {
            val target = ReadingColorPeriod.valueOf(transferPeriod)
            val preset = withContext(Dispatchers.IO) {
                val json = StringBuilder()
                requireNotNull(context.contentResolver.openInputStream(uri)).bufferedReader().use { reader ->
                    val chunk = CharArray(8192)
                    while (true) {
                        val count = reader.read(chunk)
                        if (count < 0) break
                        require(json.length + count <= 7_000_000)
                        json.append(chunk, 0, count)
                    }
                }
                decodePreset(JSONObject(json.toString()), true)
            }
            edit(preset, target = target)
            name = preset.config.name.take(20)
        }
    }
    ReaderTabs(listOf("独立主题", "跟随应用", "日夜分别"), themes.mode, Modifier.fillMaxWidth()) { next ->
        if (!busy) {
            if (next == 2 && themes.mode != 2) editNight = livePeriod == ReadingColorPeriod.NIGHT
            themes.switchMode(next)
        }
    }
    val dayTheme = themes.forPeriod(ReadingColorPeriod.DAY)
    val nightTheme = themes.forPeriod(ReadingColorPeriod.NIGHT)
    // Linked mode uses the same two cards as its period selector instead of an
    // additional set of tabs. In other modes the cards report what will be used.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(ReadingColorPeriod.DAY to dayTheme, ReadingColorPeriod.NIGHT to nightTheme).forEach { (slot, adopted) ->
            val original = ReadBookConfig.paletteConfig(slot).name.ifBlank { "默认配色" }
            val title = adopted?.config?.name?.ifBlank { "阅读主题" } ?: "原有排版 · $original"
            ThemePeriodCard(slot, title, livePeriod == slot,
                themes.mode == 2 && period == slot,
                themes.mode == 2 && !busy, Modifier.weight(1f)) {
                editNight = slot == ReadingColorPeriod.NIGHT
            }
        }
    }
    val hint = when (themes.mode) {
        1 -> "按应用日夜山水场景选择阅读主题；自定义阅读参数仍保留"
        2 -> "点选上方日间或夜间分别选择主题；不改变当前阅读模式"
        else -> "同一阅读主题共用字体与布局，日夜背景及文字配色独立保存"
    }
    Text(hint, color = Ink.copy(.72f), fontSize = 12.sp)
    if (themes.mode != 0 && dayTheme != null && nightTheme != null) {
        Text(if (dayTheme.id == nightTheme.id) "日夜共用同一主题的字体与布局，背景与文字配色分别保存"
            else "日夜分别使用各自主题的字体与布局，背景与文字配色分别保存",
            color = Ink.copy(.65f), fontSize = 12.sp)
    }
    if (dayTheme == null || nightTheme == null) {
        Row(Modifier.fillMaxWidth()
            .background(Jade.copy(.055f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("原有配色共用排版", fontSize = 14.sp)
                Text(if (shareOriginalLayout) "原有配色共用字体与布局；日夜配色独立"
                    else "原有配色按各套方案保存字体与布局",
                    color = Ink.copy(.65f), fontSize = 12.sp)
            }
            InkToggle(shareOriginalLayout) {
                if (!busy) {
                    shareOriginalLayout = it
                    ReadBookConfig.shareLayout = it
                    ReadBookConfig.save()
                    if (ReadingThemes.active == null) {
                        postEvent(EventBus.UP_CONFIG, arrayListOf(1, 2, 8, 10, 5, 9, 11))
                        postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
                    }
                }
            }
        }
    }
    Scene.entries.chunked(3).forEach { group ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            group.forEach { scene ->
                val preset = themes.preview(scene)
                ThemeTile(preset, current == preset, period, Modifier.weight(1f), enabled = !busy,
                    onManage = { managePreset(preset.id) }) { choose(scene.name) }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton({ choose("") }, enabled = !busy) {
            Text(if (current == null) "✓ 原有排版" else "原有排版")
        }
        Spacer(Modifier.weight(1f))
        if (current != null && current.id in Scene.entries.map { it.name }) {
            TextButton({ removal = current }, enabled = !busy) { Text("恢复默认") }
        }
    }
    Text("我的主题", color = Ink, fontSize = 14.sp)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val labels = listOf("保存当前", "管理", "导入", "导出")
        val compact = maxWidth < 300.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
        val rows = if (compact) listOf(0..1, 2..3) else listOf(labels.indices)
        Column {
            rows.forEach { indices ->
                Row(Modifier.fillMaxWidth()) {
                    indices.forEach { index ->
                        val enabled = !busy && (index !in listOf(0, 2) || themes.custom.size < 12)
                        TextButton(onClick = {
                            when (index) {
                                0 -> edit(themes.snapshot(period), target = period)
                                1 -> managePreset()
                                2 -> { transferPeriod = period.name; import.launch("*/*") }
                                3 -> { transferPeriod = period.name; export.launch("墨舟阅读主题.json") }
                            }
                        }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = enabled,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)) { Text(labels[index]) }
                    }
                }
            }
        }
    }
    Text("已保存 ${themes.custom.size}/12 · 长按主题管理", fontSize = 12.sp, color = Ink.copy(.65f))
    if (themes.custom.isEmpty()) {
        Text("暂无自定义主题，可保存当前或导入主题。", color = Ink.copy(.65f), fontSize = 12.sp)
    } else {
        themes.custom.chunked(3).forEach { group ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                group.forEach { item ->
                    ThemeTile(item, item == current, period, Modifier.weight(1f), enabled = !busy,
                        onManage = { managePreset(item.id) }) { choose(item.id) }
                }
                repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    if (manage) {
        val focused = focusId?.let { id -> themes.custom.firstOrNull { it.id == id }
            ?: Scene.entries.firstOrNull { it.name == id }?.let { themes.preview(it) } }
        val list = if (focused == null) themes.custom else listOf(focused)
        InkSheet({ manage = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (focused == null) "管理我的主题" else "管理主题", Modifier.weight(1f), fontSize = 19.sp)
                    InkDoneButton({ manage = false }, lightweight = true)
                }
                Text("保存副本和排序不会改变正在使用的主题；删除正在使用的主题将恢复默认选择。", fontSize = 12.sp, color = Ink.copy(.65f))
                if (list.isEmpty()) Text("暂无自定义主题", color = Ink.copy(.65f))
                list.forEach { item ->
                    val index = themes.custom.indexOfFirst { it.id == item.id }
                    val builtin = index < 0
                    Column(Modifier.fillMaxWidth().background(Jade.copy(.045f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text((if (item == current) "✓ " else "") + item.config.name,
                            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = if (item == current) Jade else Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!builtin) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                TextButton({ themes.move(item.id, -1) }, enabled = !busy && index > 0) { Text("上移") }
                                TextButton({ themes.move(item.id, 1) }, enabled = !busy && index < themes.custom.lastIndex) { Text("下移") }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            if (!builtin) TextButton({ manage = false; edit(item, true) }, enabled = !busy) { Text("改名") }
                            TextButton({ manage = false; edit(item, target = period) },
                                enabled = !busy && themes.custom.size < 12) { Text("复制") }
                            TextButton({ manage = false; removal = item }, enabled = !busy) { Text(if (builtin) "恢复默认" else "删除") }
                        }
                    }
                }
            }
        }
    }
    followChoice?.let { (id, target) ->
        InkConfirm("切换为独立主题", "当前阅读主题跟随应用。手动选择将退出联动，已保存的日夜主题不会丢失。",
            "切换", { followChoice = null }) {
            themes.choose(id, target)
            followChoice = null
        }
    }
    Text("主题文件包含日夜背景、文字配色及高亮规则。外部字体需在目标设备重新选择。",
        color = Ink.copy(.65f), fontSize = 12.sp)
    pending?.let { preset ->
        InkSheet({ pending = null }) {
            Column(Modifier.padding(18.dp)) {
                InkInput(name, "阅读主题名称") { name = it.take(20) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton({ pending = null }) { Text("取消") }
                    TextButton({
                        val title = name.trim()
                        if (themes.custom.any { it.config.name == title && (!rename || it.id != preset.id) }) {
                            message("名称已存在")
                        } else {
                            if (rename) themes.rename(preset.id, title) else themes.add(preset.duplicate(title), ReadingColorPeriod.valueOf(pendingPeriod), apply = false)
                            pending = null
                        }
                    }, enabled = name.isNotBlank()) { Text("保存") }
                }
            }
        }
    }
    removal?.let { item ->
        val reset = item.id in Scene.entries.map { it.name }
        InkConfirm(if (reset) "恢复内置主题" else "删除阅读主题",
            if (reset) "将丢弃「${item.config.name}」的自定义修改。" else "确定删除「${item.config.name}」？若正在使用，将切回原有或默认主题。",
            if (reset) "恢复" else "删除", { removal = null }) {
            themes.remove(item.id)
            removal = null
        }
    }
}

@Composable
private fun ThemePeriodCard(
    period: ReadingColorPeriod, title: String, live: Boolean, selected: Boolean,
    editable: Boolean, modifier: Modifier, click: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val action = if (editable) Modifier.selectable(selected = selected, onClick = click) else Modifier
    Column(modifier.clip(shape).background(Jade.copy(if (selected) .14f else .055f))
        .border(if (selected) 2.dp else 1.dp, Jade.copy(if (selected) 1f else .2f), shape)
        .then(action).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(period.label + if (live) " · 正在阅读" else "",
            fontSize = 12.sp, color = if (selected || live) Jade else Ink.copy(.7f),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(title, fontSize = 14.sp, color = Ink,
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThemeTile(preset: ReadingPreset, selected: Boolean, period: ReadingColorPeriod,
    modifier: Modifier, enabled: Boolean = true, onManage: () -> Unit, click: () -> Unit) {
    val c = preset.config
    val shape = RoundedCornerShape(14.dp)
    val base = c.curTextColor(period)
    val palette = ReaderHighlight.palette(base)
    val scheme = LetteringScheme.decode(c.lettering(period), base, palette)
    val dialogue = preset.highlightsForPeriod(period).first()
    val colors = when (dialogue.mode) {
        1 -> listOf(Color(palette.resolveInk(dialogue.solid)))
        2 -> dialogue.gradient.resolve(dialogue.custom).map { Color(palette.resolveInk(it)) }
        else -> scheme.colors(0, palette).map { Color(it) }
    }
    fun brush(stops: List<Color>) = if (stops.size > 1) Brush.horizontalGradient(stops) else SolidColor(stops.first())
    val effects = c.paletteEffects(period)
    val backgroundType = c.curBgType(period)
    val background = c.curBgStr(period)
    val image by produceState<ImageBitmap?>(null, preset, backgroundType, background, effects, period) {
        value = null
        if (backgroundType == 0) return@produceState
        value = withContext(Dispatchers.IO) {
            (c.curBgDrawable(320, 210, period) as? android.graphics.drawable.BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    val paper = if (backgroundType == 0) Color(runCatching { android.graphics.Color.parseColor(background) }.getOrDefault(0xfff7f8f4.toInt()))
        else if (androidx.core.graphics.ColorUtils.calculateLuminance(base) > .45) Color(0xff13212c) else Color(0xfff7f8f4)
    val systemFace = AppConfig.systemTypefaces
    val baseFace = remember(c.textFont, systemFace) {
        when {
            c.textFont == "serif" -> Typeface.SERIF
            c.textFont.isBlank() -> when (systemFace) {
                1 -> Typeface.SERIF
                2 -> Typeface.MONOSPACE
                else -> Typeface.SANS_SERIF
            }
            else -> runCatching { Typeface.createFromFile(c.textFont) }.getOrDefault(Typeface.DEFAULT)
        }
    }
    val family = remember(baseFace, c.textWeight, c.textBold) { FontFamily(readerBodyTypeface(baseFace, c)) }
    Column(modifier.clip(shape).background(Jade.copy(if (selected) .12f else .045f))
        .border(if (selected) 2.dp else 1.dp, if (selected) Jade else Ink.copy(.12f), shape)
        .combinedClickable(enabled = enabled, onClick = click, onLongClick = onManage), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().heightIn(min = 96.dp).background(paper), contentAlignment = Alignment.Center) {
            image?.let { Image(it, null, Modifier.matchParentSize(), alpha = effects.alpha.coerceIn(0, 100) / 100f,
                contentScale = androidx.compose.ui.layout.ContentScale.FillBounds) }
            Column(Modifier.fillMaxWidth().padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (c.titleMode != 2) {
                    val titleContent: @Composable () -> Unit = {
                        Text("第一章", style = TextStyle(brush = brush(scheme.colors(1, palette).map { Color(it) }),
                            fontFamily = family, fontSize = ((c.textSize + c.titleSize) * .62f).coerceIn(10f, 16f).sp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (c.inkTitle) TitleDecorationPreview(TitleDecorationStyle.fromId(c.inkTitleStyle),
                        scheme.colors(2, palette), c.lettering(period) != null,
                        Modifier.fillMaxWidth(), compact = true, content = titleContent)
                    else titleContent()
                }
                Text("山水间，一叶舟。", style = TextStyle(brush = brush(scheme.colors(0, palette).map { Color(it) }),
                    fontFamily = family, fontSize = (c.textSize * .60f).coerceIn(10f, 14f).sp), maxLines = 2)
                Text("「皆是文章」", style = TextStyle(brush = brush(colors), fontFamily = family, fontSize = 11.sp), maxLines = 1)
            }
        }
        Text((if (selected) "✓ " else "") + c.name, Modifier.padding(vertical = 6.dp, horizontal = 3.dp), maxLines = 1,
            overflow = TextOverflow.Ellipsis, color = if (selected) Jade else Ink, fontSize = 13.sp)
    }
}
