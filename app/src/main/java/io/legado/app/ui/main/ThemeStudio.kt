package io.legado.app.ui.main

import android.app.TimePickerDialog
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.book.read.HighlightPicker
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun SceneArt(style: InkStyle, night: Boolean, modifier: Modifier, header: Boolean, preview: Boolean = false, thumbnail: Boolean = false) {
    val base = Color(remember(style.scene, night) { style.scheme(night).paper })
    Box(modifier.background(base)) {
        if (style.strength == 0) return@Box
        val photo by produceState<android.graphics.Bitmap?>(null, style.photo, thumbnail) {
            value = null
            if (style.photo.isNotEmpty()) value = withContext(Dispatchers.IO) { InkThemes.bitmap(style.photo, if (thumbnail) 4 else 1) }
        }
        val mismatch = night != (style.scene == Scene.MOON)
        val alpha = style.strength / 100f * when {
            style.photo.isNotEmpty() -> if (night) .48f else .68f
            mismatch -> .42f
            else -> .94f
        }
        val image = photo
        if (image != null) {
            Image(image.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alpha = alpha)
        } else if (style.photo.isEmpty()) {
            Image(painterResource(style.scene.image), null, Modifier.matchParentSize(),
                contentScale = ContentScale.FillBounds, alpha = alpha)
        }
        if (preview) return@Box
        Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to base.copy(.90f), .21f to base.copy(if (header) .54f else .28f),
            .47f to base.copy(.06f), (if (header) .9f else .78f) to base
        )))
        if (header) Spacer(Modifier.matchParentSize().background(
            Brush.horizontalGradient(listOf(base.copy(.56f), Color.Transparent))))
    }
}

@Composable
internal fun ThemeStudio(host: MainActivity) {
    val themes = InkThemes
    val actualNight = isSystemInDarkTheme()
    val mode = AppConfig.themeMode
    val canEditBoth = appearanceAllowsPeriodSelection(mode)
    // The editor's period is not the application's runtime day/night mode.
    var selectedNight by rememberSaveable(mode) { mutableStateOf(actualNight) }
    val night = appearanceEditingNight(mode, actualNight, selectedNight)
    val periodLabel = if (night) "夜间" else "日间"
    val style = themes.style(night)
    // Keep file-picker actions bound to the period selected when they were launched.
    var photoNight by rememberSaveable { mutableStateOf(night) }
    var importNight by rememberSaveable { mutableStateOf(night) }
    var exportNight by rememberSaveable { mutableStateOf(night) }
    var exportBoth by rememberSaveable { mutableStateOf(false) }
    var choosingExport by remember { mutableStateOf(false) }
    var colorNight by rememberSaveable { mutableStateOf(night) }
    val scope = rememberCoroutineScope()
    var picker by remember { mutableStateOf(false) }
    var saveDraft by remember { mutableStateOf<Pair<Boolean, AppearanceThemePair>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    fun notify(message: String) = Toast.makeText(host, message, Toast.LENGTH_SHORT).show()
    fun transfer(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notify("操作失败，请检查文件格式、大小和读写权限")
            } finally {
                busy = false
            }
        }
    }
    val resolver = host.contentResolver
    val photo = rememberLauncherForActivityResult(GetContent()) { uri ->
        if (uri != null) {
            val target = photoNight
            transfer {
                val (id, tint) = withContext(Dispatchers.IO) {
                    themes.photo { requireNotNull(resolver.openInputStream(uri)) }
                }
                themes.select(target, themes.style(target).copy(photo = id, color = tint, strength = 100))
                notify("已提取照片主色，可继续调整")
            }
        }
    }
    val export = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val snapshot = themes.snapshotPair()
            val target = exportNight
            val both = exportBoth
            transfer {
                withContext(Dispatchers.IO) {
                    val data = (if (both) themes.encodePair(snapshot) else themes.encode(snapshot.style(target)))
                        .toString().toByteArray()
                    requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(data) }
                }
                notify("主题已导出")
            }
        }
    }
    val importTheme = rememberLauncherForActivityResult(GetContent()) { uri ->
        if (uri != null) {
            val target = importNight
            transfer {
                val imported: Pair<AppearanceThemePair?, InkStyle?> = withContext(Dispatchers.IO) {
                    requireNotNull(resolver.openInputStream(uri)).bufferedReader().use { reader ->
                        val buffer = CharArray(8192)
                        val json = StringBuilder()
                        while (true) {
                            val n = reader.read(buffer)
                            if (n < 0) break
                            require(json.length + n < 9_000_000)
                            json.append(buffer, 0, n)
                        }
                        val root = JSONObject(json.toString())
                        if (root.optString("format") == InkThemes.PAIR_FORMAT) {
                            themes.decodePair(root) to null
                        } else null to themes.decode(root)
                    }
                }
                val pair = imported.first
                if (pair != null) {
                    themes.selectPair(pair)
                    notify("已应用日夜成套主题，不改变当前模式")
                } else {
                    themes.select(target, requireNotNull(imported.second))
                    notify("已应用到" + (if (target) "夜间" else "日间") + "主题")
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        ThemeSelector(host)
        if (AppConfig.themeMode == "4") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf(true, false).forEach { morning ->
                    val time = if (morning) themes.dawn else themes.dusk
                    TextButton(onClick = {
                        TimePickerDialog(host, { _, hour, minute ->
                            val value = hour * 60 + minute
                            if (value == (if (morning) themes.dusk else themes.dawn)) {
                                notify("日间和夜间开始时间不能相同")
                            } else {
                                if (morning) themes.dawn = value else themes.dusk = value
                                themes.save()
                                themes.checkClock()
                            }
                        }, time / 60, time % 60, true).show()
                    }) {
                        Text((if (morning) "日间 " else "夜间 ") +
                            "%02d:%02d".format(time / 60, time % 60), color = Jade)
                    }
                }
            }
        }
    }
    if (AppConfig.isEInkMode) {
        Text("墨水屏使用高对比纯色，退出后恢复山水与玻璃效果。", Modifier.padding(16.dp), color = Ink)
        return
    }
    if (canEditBoth) {
        SettingsGroup("编辑外观") {
            PersonalTabs(listOf("日间", "夜间"), if (night) 1 else 0,
                { selectedNight = it == 1 }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp))
            Text("当前使用${if (actualNight) "夜间" else "日间"}外观 · 此处仅切换编辑对象，不改变应用模式",
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Ink.copy(.72f), fontSize = 12.sp)
        }
    }
    SettingsGroup("${periodLabel}主题") {
        Scene.values().toList().chunked(3).forEach { row ->
            Row(Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { scene ->
                    val active = style.scene == scene && style.photo.isEmpty()
                    val shape = RoundedCornerShape(15.dp)
                    Column(Modifier.weight(1f).clip(shape)
                        .border(if (active) 2.dp else 1.dp, if (active) Jade else Ink.copy(.10f), shape)
                        .selectable(active, role = Role.RadioButton) {
                            themes.select(night, style.copy(scene = scene, photo = "", color = null, strength = 100))
                        }, horizontalAlignment = Alignment.CenterHorizontally) {
                        val thumbnail = remember(scene) {
                            android.graphics.BitmapFactory.decodeResource(host.resources, scene.image,
                                android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }).asImageBitmap()
                        }
                        Image(thumbnail, null, Modifier.fillMaxWidth().height(58.dp),
                            contentScale = ContentScale.Crop)
                        Text(scene.title, Modifier.padding(vertical = 7.dp),
                            color = if (active) Jade else Ink, fontSize = 13.sp)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton({ photoNight = night; photo.launch("image/*") }, enabled = !busy) {
                Text(if (style.photo.isBlank()) "相册背景" else "更换照片", color = Jade)
            }
            TextButton({ colorNight = night; picker = true }) { Text("自定主色", color = Jade) }
            TextButton({ themes.select(night, style.copy(strength = if (style.strength == 0) 100 else 0)) }) {
                Text(if (style.strength == 0) "显示山水" else "纯色背景", color = Jade)
            }
        }
        GlassLevel("背景浓度", style.strength, 100f) { themes.select(night, style.copy(strength = it), false) }
        InteractionRow("阅读主题跟随应用", themes.follow) {
            io.legado.app.ui.book.read.ReadingThemes.switchMode(if (it) 1 else 0)
        }
        Text("仅联动日夜山水场景，阅读字体与自定义配色仍在排版中调整。",
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Ink.copy(.65f), fontSize = 12.sp)
    }
    SettingsGroup("${periodLabel}液态玻璃") {
        PersonalTabs(GlassMaterial.entries.map { it.label }, style.material.ordinal, { selected ->
            themes.select(night, style.copy(material = GlassMaterial.entries[selected]))
        }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp))
        Text(if (style.material == GlassMaterial.CLEAR) "控件更通透，边缘折射更清晰；正文与普通卡片保持水墨纸质。"
            else "柔和雾面，悬浮控件保留细腻高光。",
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Ink.copy(.72f), fontSize = 12.sp)
        GlassPreviewGroup(style, night) {
            GlassLevel("透明度", style.transparency, 40f) { themes.select(night, style.copy(transparency = it), false) }
            if (Build.VERSION.SDK_INT >= 31) {
                GlassLevel("背景模糊", style.blur, 180f) { themes.select(night, style.copy(blur = it), false) }
            }
            GlassLevel("卡片圆角", style.radius, 140f) { themes.select(night, style.copy(radius = it), false) }
            GlassLevel("阴影", style.shadow, 180f) { themes.select(night, style.copy(shadow = it), false) }
        }
        val canResetGlass = style != style.resetGlass()
        TextButton({ themes.select(night, themes.style(night).resetGlass()) },
            Modifier.align(Alignment.CenterHorizontally), enabled = canResetGlass) {
            Text("恢复玻璃默认参数", color = if (canResetGlass) Jade else Ink.copy(.38f))
        }
    }
    SettingsGroup("我的主题") {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)) {
            val labels = listOf("保存当前", "管理", "导入", "导出")
            val compact = maxWidth < 300.dp * LocalDensity.current.fontScale
            val rows = if (compact) listOf(0..1, 2..3) else listOf(labels.indices)
            Column {
                rows.forEach { indices ->
                    Row(Modifier.fillMaxWidth()) {
                        indices.forEach { index ->
                            val enabled = !busy || index == 1
                            TextButton(onClick = {
                                when (index) {
                                    0 -> saveDraft = night to themes.snapshotPair()
                                    1 -> manage = true
                                    2 -> { importNight = night; importTheme.launch("*/*") }
                                    3 -> { exportNight = night; choosingExport = true }
                                }
                            }, Modifier.weight(1f).heightIn(min = 48.dp), enabled = enabled,
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)) {
                                Text(labels[index], color = if (enabled) Jade else Ink.copy(.4f))
                            }
                        }
                    }
                }
            }
        }
        Text("已保存 ${themes.savedCount}/8" + if (busy) " · 处理中…" else "",
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Ink.copy(.72f), fontSize = 12.sp)
        if (style.photo.isNotBlank()) Text("导出文件包含当前背景照片",
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Ink.copy(.72f), fontSize = 12.sp)
        themes.saved.forEach { (name, value) ->
            SettingsLine()
            SavedAppearanceRow(name, value, null, night, style == value, enabled = !busy) {
                themes.select(night, value)
            }
        }
        themes.savedPairs.forEach { (name, value) ->
            SettingsLine()
            SavedAppearanceRow(name, value.day, value.night, night, themes.snapshotPair() == value, enabled = !busy) {
                themes.selectPair(value)
            }
        }
    }
    saveDraft?.let { (targetNight, snapshot) ->
        SaveAppearanceThemeSheet(targetNight, snapshot) { saveDraft = null }
    }
    if (choosingExport) {
        AppearanceExportSheet(exportNight, { choosingExport = false }) { both ->
            exportBoth = both
            choosingExport = false
            export.launch(if (both) "墨舟-日夜主题.json" else "墨舟-${if (exportNight) "夜间" else "日间"}主题.json")
        }
    }
    if (manage) ManageAppearanceThemesSheet { manage = false }
    if (picker) {
        val targetStyle = themes.style(colorNight)
        HighlightPicker(targetStyle.color ?: (targetStyle.scene.accent or -0x1000000), { picker = false }) {
            themes.select(colorNight, themes.style(colorNight).copy(color = it))
            picker = false
        }
    }
}

@Composable
private fun SaveAppearanceThemeSheet(night: Boolean, snapshot: AppearanceThemePair, close: () -> Unit) {
    val themes = InkThemes
    var name by remember { mutableStateOf("") }
    var both by rememberSaveable { mutableStateOf(false) }
    val clean = name.trim()
    val duplicate = themes.hasSavedName(clean)
    val full = themes.savedCount >= 8
    val canSave = clean.isNotBlank() && !duplicate && !full
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("保存当前主题", color = Ink, fontSize = 19.sp)
            AppearanceScopeTabs(night, both) { both = it }
            Text("保存背景、配色和玻璃参数，不会改变正在使用的外观。",
                color = Ink.copy(.72f), fontSize = 13.sp)
            InkInput(name, "主题名称") { name = it.take(16) }
            Text(when {
                full -> "已达到 8 个主题上限，请先管理已有主题。"
                duplicate -> "该名称已存在，请换一个名称。"
                else -> "已保存 ${themes.savedCount}/8"
            }, color = Ink.copy(.72f), fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val shape = RoundedCornerShape(24.dp)
                TextButton(close, Modifier.weight(1f).heightIn(min = 48.dp).background(Ink.copy(.07f), shape)) {
                    Text("取消", color = Ink)
                }
                TextButton({
                    if (canSave) {
                        if (both) themes.bookmarkPair(clean, snapshot)
                        else themes.bookmark(clean, snapshot.style(night))
                        close()
                    }
                }, Modifier.weight(1f).heightIn(min = 48.dp).background(Jade.copy(.10f), shape), enabled = canSave) {
                    Text("保存主题", color = if (canSave) Jade else Ink.copy(.38f))
                }
            }
        }
    }
}

@Composable
private fun ManageAppearanceThemesSheet(close: () -> Unit) {
    val themes = InkThemes
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    val destructive = if (AppConfig.isEInkMode) Ink else MaterialTheme.colorScheme.error
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("管理我的主题", Modifier.weight(1f), color = Ink, fontSize = 19.sp)
                Text("${themes.savedCount}/8", color = Ink.copy(.72f), fontSize = 13.sp)
            }
            Text("删除只移除保存的主题，不改变当前使用的日间或夜间外观。", color = Ink.copy(.72f), fontSize = 13.sp)
            if (themes.savedCount == 0) {
                Text("暂无已保存主题", Modifier.padding(vertical = 20.dp), color = Ink.copy(.72f), fontSize = 14.sp)
            }
            val descriptions = themes.saved.map { (name, value) ->
                name to "${value.scene.title} · ${value.material.label}"
            } + themes.savedPairs.map { (name, value) ->
                name to "日夜成套 · ${value.day.scene.title} / ${value.night.scene.title}"
            }
            descriptions.forEach { (name, description) ->
                HorizontalDivider(color = Ink.copy(.08f))
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(name, color = Ink, fontSize = 15.sp)
                        Text(description, color = Ink.copy(.62f), fontSize = 12.sp)
                    }
                    TextButton({ pendingDelete = name }) { Text("删除", color = destructive) }
                }
                if (pendingDelete == name) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("确认删除？", Modifier.weight(1f), color = Ink, fontSize = 13.sp)
                        TextButton({ pendingDelete = null }) { Text("取消", color = Ink) }
                        TextButton({ themes.bookmark(name, null); pendingDelete = null }) {
                            Text("确认删除", color = destructive)
                        }
                    }
                }
            }
            TextButton(close, Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                Text("完成", color = Jade)
            }
        }
    }
}

@Composable
private fun AppearanceScopeTabs(night: Boolean, both: Boolean, select: (Boolean) -> Unit) {
    PersonalTabs(listOf(if (night) "仅夜间" else "仅日间", "日夜成套"), if (both) 1 else 0,
        { select(it == 1) }, Modifier.fillMaxWidth())
}

@Composable
private fun AppearanceExportSheet(night: Boolean, close: () -> Unit, export: (Boolean) -> Unit) {
    var both by rememberSaveable { mutableStateOf(false) }
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("导出主题", color = Ink, fontSize = 19.sp)
            AppearanceScopeTabs(night, both) { both = it }
            Text("包含背景照片、主色与液态玻璃参数；不包含书籍和阅读排版。",
                color = Ink.copy(.72f), fontSize = 13.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(close, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("取消") }
                TextButton({ export(both) }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("导出") }
            }
        }
    }
}

@Composable
private fun SavedAppearanceRow(name: String, first: InkStyle, second: InkStyle?, night: Boolean,
                               active: Boolean, enabled: Boolean, apply: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = apply)
        .heightIn(min = 62.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.width(96.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            AppearanceThumbnail(first, if (second != null) false else night, Modifier.weight(1f))
            second?.let { AppearanceThumbnail(it, true, Modifier.weight(1f)) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(name, color = Ink, maxLines = 2)
            Text(if (second == null) first.material.label else "日夜成套",
                color = Ink.copy(.65f), fontSize = 12.sp)
        }
        Text(if (active) "✓ 已应用" else "应用", color = if (active) Ink.copy(.60f) else Jade,
            fontSize = 12.sp)
    }
}

/** Lightweight saved-theme swatch using its actual scene, photo, palette, and glass tint. */
@Composable
private fun AppearanceThumbnail(style: InkStyle, night: Boolean, modifier: Modifier) {
    val scheme = remember(style, night) { style.scheme(night) }
    val shape = RoundedCornerShape((8 * style.radius / 100).coerceAtLeast(2).dp)
    val glass = Color(glassSurfaceTint(scheme, night, GlassSurface.CONTROL)).copy(
        alpha = glassTintAlpha(style.transparency, true, GlassSurface.CONTROL, style.material))
    Box(modifier.height(48.dp).clip(RoundedCornerShape(8.dp))) {
        SceneArt(style, night, Modifier.matchParentSize(), header = false, preview = true, thumbnail = true)
        Box(Modifier.align(Alignment.Center).fillMaxWidth(.80f).height(19.dp)
            .clip(shape).background(glass).border(1.dp, Color(scheme.accent).copy(.25f), shape),
            contentAlignment = Alignment.Center) {
            Spacer(Modifier.fillMaxWidth(.45f).height(3.dp).background(Color(scheme.accent), RoundedCornerShape(4.dp)))
        }
    }
}
