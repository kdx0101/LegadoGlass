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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.main.*
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun ReadingThemePanel() {
    val themes = ReadingThemes
    val current = themes.active
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var manage by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<ReadingPreset?>(null) }
    var rename by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var removal by remember { mutableStateOf<ReadingPreset?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    fun edit(value: ReadingPreset, naming: Boolean = false) {
        if (!naming && themes.custom.size >= 12) return message("已保存 12 套，请先删除不需要的主题")
        pending = value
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
            val preset = themes.snapshot()
            withContext(Dispatchers.IO) {
                val data = preset.json(true).toString().toByteArray()
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(data) }
            }
            message("阅读主题已导出")
        }
    }
    val import = rememberLauncherForActivityResult(GetContent()) { uri ->
        if (uri != null) transfer {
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
            edit(preset)
            name = preset.config.name.take(20)
        }
    }
    ReaderTabs(listOf("独立设置", "跟随应用", "日夜联动"), themes.mode, Modifier.fillMaxWidth(), themes::switchMode)
    val hint = when (themes.mode) {
        1 -> "当前跟随应用主题，手动选取将切回独立设置"
        2 -> if (AppConfig.isNightTheme) "正在设置夜间主题" else "正在设置日间主题"
        else -> "同一主题共用排版，日夜配色独立保存"
    }
    Text(hint, color = Ink.copy(.72f), fontSize = 12.sp)
    Scene.entries.chunked(3).forEach { group ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            group.forEach { scene ->
                val preset = themes.preview(scene)
                ThemeTile(preset, current == preset, Modifier.weight(1f)) { themes.choose(scene.name) }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton({ themes.choose("") }) { Text(if (current == null) "✓ 原有排版" else "原有排版") }
        Spacer(Modifier.weight(1f))
        if (current != null && current.id in Scene.entries.map { it.name }) {
            TextButton({ removal = current }) { Text("重置") }
        }
        TextButton({ edit(themes.snapshot()) }) { Text("另存为") }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth.value / LocalDensity.current.fontScale < 320f
        val fileActions: @Composable () -> Unit = {
            TextButton({ import.launch("*/*") }, enabled = !busy && themes.custom.size < 12) { Text("导入") }
            TextButton({ export.launch("墨舟阅读主题.json") }, enabled = !busy) { Text("导出当前") }
        }
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("我的主题", Modifier.weight(1f), color = Ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (themes.custom.isNotEmpty()) {
                    if (manage) InkDoneButton({ manage = false }, lightweight = true)
                    else TextButton({ manage = true }) { Text("管理") }
                }
                if (!stacked) fileActions()
            }
            if (stacked) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) { fileActions() }
        }
    }
    themes.custom.chunked(3).forEach { group ->
        if (!manage) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            group.forEach { item ->
                ThemeTile(item, item == current, Modifier.weight(1f)) { themes.choose(item.id) }
            }
            repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
        } else group.forEach { item ->
            Text(item.config.name, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("上移" to { themes.move(item.id, -1) }, "下移" to { themes.move(item.id, 1) },
                    "改名" to { edit(item, true) }, "复制" to { edit(item) },
                    "删除" to { removal = item }).forEach { (label, action) ->
                    Text(label, Modifier.clickable { action() }.padding(vertical = 12.dp, horizontal = 5.dp),
                        color = Jade, fontSize = 14.sp)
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
                            if (rename) themes.rename(preset.id, title) else themes.add(preset.duplicate(title))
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
private fun ThemeTile(preset: ReadingPreset, selected: Boolean, modifier: Modifier, click: () -> Unit) {
    val c = preset.config
    val shape = RoundedCornerShape(14.dp)
    val base = c.curTextColor()
    val palette = ReaderHighlight.palette(base)
    val scheme = LetteringScheme.decode(c.currentLettering, base, palette)
    val dialogue = preset.highlights.first()
    val colors = when (dialogue.mode) {
        1 -> listOf(Color(palette.resolveInk(dialogue.solid)))
        2 -> dialogue.gradient.resolve(dialogue.custom).map { Color(palette.resolveInk(it)) }
        else -> scheme.colors(0, palette).map { Color(it) }
    }
    fun brush(stops: List<Color>) = if (stops.size > 1) Brush.horizontalGradient(stops) else SolidColor(stops.first())
    val image by produceState<ImageBitmap?>(null, preset, c.curBgType(), c.curBgStr(),
        c.currentBackgroundEffects, palettePeriod()) {
        value = null
        if (c.curBgType() == 0) return@produceState
        value = withContext(Dispatchers.IO) {
            (c.curBgDrawable(320, 210) as? android.graphics.drawable.BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    val paper = if (c.curBgType() == 0) Color(android.graphics.Color.parseColor(c.curBgStr()))
        else if (androidx.core.graphics.ColorUtils.calculateLuminance(base) > .45) Color(0xff13212c) else Color(0xfff7f8f4)
    val family = remember(c.textFont) {
        when {
            c.textFont == "serif" -> FontFamily.Serif
            c.textFont.isBlank() -> FontFamily.Default
            else -> runCatching { FontFamily(Typeface.createFromFile(c.textFont)) }.getOrDefault(FontFamily.Default)
        }
    }
    Column(modifier.clip(shape).background(Jade.copy(if (selected) .12f else .045f))
        .border(if (selected) 2.dp else 1.dp, if (selected) Jade else Ink.copy(.12f), shape)
        .selectable(selected, onClick = click), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(66.dp).background(paper), contentAlignment = Alignment.Center) {
            image?.let { Image(it, null, Modifier.matchParentSize(), alpha = c.currentBackgroundEffects.alpha.coerceIn(0, 100) / 100f,
                contentScale = androidx.compose.ui.layout.ContentScale.FillBounds) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("山水之间", style = TextStyle(brush = brush(scheme.colors(0, palette).map { Color(it) }),
                    fontFamily = family, fontSize = (c.textSize * .65f).coerceIn(11f, 16f).sp,
                    fontWeight = when (c.textBold) {
                        1 -> androidx.compose.ui.text.font.FontWeight.Bold
                        2 -> androidx.compose.ui.text.font.FontWeight.Light
                        else -> androidx.compose.ui.text.font.FontWeight.Normal
                    }), maxLines = 1)
                Text("「皆是文章」", style = TextStyle(brush = brush(colors), fontFamily = family, fontSize = 12.sp), maxLines = 1)
            }
        }
        Text(c.name, Modifier.padding(vertical = 6.dp, horizontal = 3.dp), maxLines = 1,
            overflow = TextOverflow.Ellipsis, color = if (selected) Jade else Ink, fontSize = 13.sp)
    }
}
