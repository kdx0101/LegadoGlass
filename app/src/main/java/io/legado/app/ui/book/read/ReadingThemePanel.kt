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
    ReaderTabs(listOf("独立设置", "跟随应用", "日夜联动"), themes.mode, Modifier.fillMaxWidth()) { next ->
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
        1 -> "随应用日夜主题切换；手动选取主题将切回独立设置"
        2 -> "点选上方日间或夜间设置主题；不切换当前阅读模式"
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
                ThemeTile(preset, current == preset, period, Modifier.weight(1f), enabled = !busy) {
                    themes.choose(scene.name, period)
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton({ themes.choose("", period) }, enabled = !busy) {
            Text(if (current == null) "✓ 原有排版" else "原有排版")
        }
        Spacer(Modifier.weight(1f))
        if (manage) InkDoneButton({ manage = false }, lightweight = true)
        else TextButton({ manage = true }) { Text("主题管理") }
    }
    if (manage) {
        // All less frequent operations share a single management entry.
        Column(Modifier.fillMaxWidth().background(Jade.copy(.06f), RoundedCornerShape(14.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(if (themes.mode == 2) "当前管理 · " + period.label else "当前主题管理",
                Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = Jade, fontSize = 13.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton({ edit(themes.snapshot(period), target = period) }, enabled = !busy) { Text("另存为") }
                TextButton({ transferPeriod = period.name; export.launch("墨舟阅读主题.json") }, enabled = !busy) {
                    Text("导出主题")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton({ transferPeriod = period.name; import.launch("*/*") },
                    enabled = !busy && themes.custom.size < 12) { Text("导入主题") }
                if (current != null && current.id in Scene.entries.map { it.name }) {
                    TextButton({ removal = current }, enabled = !busy) { Text("恢复默认") }
                }
            }
        }
    }
    Text("我的主题", color = Ink, fontSize = 14.sp)
    if (themes.custom.isEmpty()) {
        if (manage) Text("暂无自定义主题，可另存或导入主题。", color = Ink.copy(.65f), fontSize = 12.sp)
    } else if (!manage) {
        themes.custom.chunked(3).forEach { group ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                group.forEach { item ->
                    ThemeTile(item, item == current, period, Modifier.weight(1f), enabled = !busy) {
                        themes.choose(item.id, period)
                    }
                }
                repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    } else {
        themes.custom.forEachIndexed { index, item ->
            Column(Modifier.fillMaxWidth().background(Jade.copy(.045f), RoundedCornerShape(14.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text((if (item == current) "✓ " else "") + item.config.name,
                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    color = if (item == current) Jade else Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton({ themes.move(item.id, -1) }, enabled = !busy && index > 0) { Text("上移") }
                    TextButton({ themes.move(item.id, 1) }, enabled = !busy && index < themes.custom.lastIndex) { Text("下移") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton({ edit(item, true) }, enabled = !busy) { Text("改名") }
                    TextButton({ edit(item, target = period) }, enabled = !busy && themes.custom.size < 12) { Text("复制") }
                    TextButton({ removal = item }, enabled = !busy) { Text("删除") }
                }
            }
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
                            if (rename) themes.rename(preset.id, title) else themes.add(preset.duplicate(title), ReadingColorPeriod.valueOf(pendingPeriod))
                            pending = null
                        }
                    }, enabled = name.isNotBlank()) { Text(if (rename) "保存" else "保存并应用") }
                }
            }
        }
    }
    removal?.let { item ->
        val reset = item.id in Scene.entries.map { it.name }
        InkConfirm(if (reset) "恢复内置主题" else "删除阅读主题",
            if (reset) "将丢弃「${item.config.name}」的自定义修改。" else "确定删除「${item.config.name}」？",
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

@Composable
private fun ThemeTile(preset: ReadingPreset, selected: Boolean, period: ReadingColorPeriod,
    modifier: Modifier, enabled: Boolean = true, click: () -> Unit) {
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
    val paper = if (backgroundType == 0) Color(android.graphics.Color.parseColor(background))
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
        .selectable(selected, enabled = enabled, onClick = click), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(66.dp).background(paper), contentAlignment = Alignment.Center) {
            image?.let { Image(it, null, Modifier.matchParentSize(), alpha = effects.alpha.coerceIn(0, 100) / 100f,
                contentScale = androidx.compose.ui.layout.ContentScale.FillBounds) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("山水之间", style = TextStyle(brush = brush(scheme.colors(0, palette).map { Color(it) }),
                    fontFamily = family, fontSize = (c.textSize * .65f).coerceIn(11f, 16f).sp), maxLines = 1)
                Text("「皆是文章」", style = TextStyle(brush = brush(colors), fontFamily = family, fontSize = 12.sp), maxLines = 1)
            }
        }
        Text(c.name, Modifier.padding(vertical = 6.dp, horizontal = 3.dp), maxLines = 1,
            overflow = TextOverflow.Ellipsis, color = if (selected) Jade else Ink, fontSize = 13.sp)
    }
}
