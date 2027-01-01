package io.legado.app.ui.book.read

import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import io.legado.app.ui.main.inkClick
import io.legado.app.ui.main.inkPress
import io.legado.app.ui.main.inkTick
import io.legado.app.ui.main.InkAppearance
import io.legado.app.ui.main.InkToggle
import io.legado.app.ui.main.InkDoneButton
import io.legado.app.help.config.AppConfig
import io.legado.app.help.book.isImage
import io.legado.app.constant.PreferKey
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.getPrefInt
import io.legado.app.utils.putPrefInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.constant.EventBus
import io.legado.app.utils.postEvent
import io.legado.app.model.ReadBook
import io.legado.app.ui.main.InkPanel
import kotlin.math.roundToInt

internal data class Position(val url: String = "", val index: Int = 0, val count: Int = 0,
    val page: Int = 0, val max: Int = 0, val night: Boolean = false, val chapterMode: Boolean = false,
    val automatic: Boolean = true, val light: Int = 100, val nightTheme: Boolean = false, val playing: Boolean = false,
    val bookName: String = "", val author: String = "", val chapterPos: Int = 0, val autoPage: Boolean = false, val chapterTitle: String = "")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InkSlider(value: Float, max: Int, modifier: Modifier, enabled: Boolean = true,
                      change: (Float) -> Unit, finish: () -> Unit) {
    val jade = MaterialTheme.colorScheme.primary
    val ink = LocalContentColor.current
    Slider(value,change,modifier,enabled = enabled && max > 0,valueRange = 0f..max.coerceAtLeast(1).toFloat(),
        thumb = {
            Box(Modifier.size(20.dp).shadow(if (AppConfig.isEInkMode) 0.dp else 3.dp,CircleShape).background(Color.White,CircleShape)
                .border(1.dp,if (AppConfig.isEInkMode) Color.Black else jade.copy(.28f),CircleShape),contentAlignment = Alignment.Center) {
                Spacer(Modifier.size(7.dp).background(jade,CircleShape))
            }
        },
        track = { progress ->
            Box(Modifier.fillMaxWidth().height(5.dp).background(ink.copy(.13f),CircleShape)) {
                Box(Modifier.fillMaxWidth((progress.value / max.coerceAtLeast(1)).coerceIn(0f,1f))
                    .height(5.dp).background(jade,CircleShape))
            }
        },onValueChangeFinished = finish)
}

@Composable
internal fun ReaderHeader(state: Position, back: () -> Unit, details: () -> Unit,
                          search: () -> Unit, bookmark: () -> Unit, options: () -> Unit) {
    val marked = key(state.bookName, state.author, state.index, state.chapterPos) {
        remember {
            io.legado.app.data.appDb.bookmarkDao.watchQuickMark(
                state.bookName, state.author, state.index, state.chapterPos
            )
        }.collectAsState(initial = false).value
    }
    val night = state.night && !AppConfig.isEInkMode
    val ink = if (AppConfig.isEInkMode) Color.Black else io.legado.app.ui.main.Ink
    val jade = if (AppConfig.isEInkMode) Color.Black else io.legado.app.ui.main.Jade
    // Reserve the same two-line title area for every book; grow with system font size.
    val headerHeight = maxOf(64.dp, with(LocalDensity.current) { 44.sp.toDp() } + 16.dp)
    InkPanel(night, Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(headerHeight).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ReaderIconAction(R.drawable.ic_arrow_right, "返回", ink, rotation = 180f, click = back)
            Box(Modifier.weight(1f).fillMaxHeight().inkClick(tick = true, action = details)
                .padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                Text(state.bookName, color = ink, fontSize = 16.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = LocalTextStyle.current.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            ReaderIconAction(R.drawable.ic_search, "全文搜索", ink, click = search)
            ReaderIconAction(if (marked) R.drawable.ic_ink_bookmark_filled else R.drawable.ic_bookmark,
                if (marked) "取消书签" else "添加书签", if (marked) jade else ink, click = bookmark)
            ReaderIconAction(R.drawable.ic_more, "阅读选项", ink, click = options)
        }
    }
}

/** A single touch target and icon scale for the reader's recurring toolbar actions. */
@Composable
private fun ReaderIconAction(icon: Int, label: String, tint: Color, enabled: Boolean = true,
                             rotation: Float = 0f, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val view = LocalView.current
    Box(Modifier.size(48.dp).clip(CircleShape).inkPress(source)
        .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button) {
            view.inkTick()
            click()
        }, contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, Modifier.size(24.dp).rotate(rotation),
            tint = if (enabled) tint else tint.copy(alpha = .38f))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun ReaderDock(state: Position, step: (Int) -> Unit, seek: (Int) -> Unit,
    brightness: (Int) -> Unit, closeOptions: () -> Unit, preview: (Boolean) -> Unit,
    reopenTypography: Boolean = false, consumeReopen: () -> Unit = {}, actions: (Int) -> Unit) {
    val night = state.night && !AppConfig.isEInkMode
    val ink = if (AppConfig.isEInkMode) Color.Black else io.legado.app.ui.main.Ink
    val jade = if (AppConfig.isEInkMode) Color.Black else io.legado.app.ui.main.Jade
    var panel by remember(state.url) { mutableIntStateOf(-1) }
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(validTypographyTab(context.getPrefInt("readerLastTypographyTab", 0))) }
    val typographyStates = key(state.url) { rememberSaveableStateHolder() }
    var fontExpanded by rememberSaveable(state.url) { mutableStateOf(false) }
    var layoutExpanded by rememberSaveable(state.url) { mutableStateOf(false) }
    fun chooseTypographyTab(value: Int) {
        tab = validTypographyTab(value)
        context.putPrefInt("readerLastTypographyTab", tab)
    }
    LaunchedEffect(reopenTypography) {
        if (reopenTypography) {
            // The child was launched from the current tab; do not force the font tab.
            chooseTypographyTab(tab)
            panel = 2
            consumeReopen()
        }
    }
    var sliding by remember(state.url,state.index,state.max) { mutableStateOf<Float?>(null) }
    var undo by remember(state.url) { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(undo) {
        if (undo != null) {
            kotlinx.coroutines.delay(8000)
            undo = null
        }
    }
    val current = sliding ?: state.page.toFloat()
    val targetIndex = if (sliding != null && state.chapterMode) current.roundToInt() else -1
    val targetTitle by key(state.url, targetIndex) {
        produceState<String?>(null) {
            if (targetIndex >= 0) {
                kotlinx.coroutines.delay(90)
                value = withContext(Dispatchers.IO) {
                    io.legado.app.data.appDb.bookChapterDao.getChapter(state.url, targetIndex)?.title
                }
            }
        }
    }
    LaunchedEffect(panel) { if (panel > 0) closeOptions() }
    if (panel == 2) DisposableEffect(Unit) {
        preview(true)
        onDispose { preview(false) }
    }
    MaterialTheme(colorScheme = if (night) darkColorScheme(primary = jade,onSurface = ink, surface = Color(io.legado.app.ui.main.InkThemes.darkColors.glass))
        else lightColorScheme(primary = jade,onSurface = ink, surface = Color.White)) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            InkPanel(night,Modifier.padding(12.dp).fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 12.dp,vertical = 10.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp,vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(state.chapterTitle.ifBlank { "第 " + (state.index + 1) + " 章" },
                            Modifier.weight(1f).inkClick { actions(0) }.padding(vertical = 7.dp),
                            color = ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (state.chapterMode) "全书  " + (state.index + 1) + " / " + state.count + " 章"
                            else "本章  " + (state.page + 1) + " / " + (state.max + 1) + " 页",
                            Modifier.inkClick(tick = true) { actions(16) }.padding(start = 8.dp, top = 7.dp, bottom = 7.dp),
                            color = jade, fontSize = 13.sp, maxLines = 1)
                        val autoLabel = if (state.autoPage) "停止自动翻页，当前每页 ${ReadBookConfig.autoReadSpeed} 秒" else "开启自动翻页"
                        val autoSource = remember { MutableInteractionSource() }
                        val autoView = LocalView.current
                        Box(Modifier.size(48.dp).clip(CircleShape).inkPress(autoSource)
                            .combinedClickable(interactionSource = autoSource, indication = null,
                                role = Role.Button, onClickLabel = autoLabel,
                                onClick = { autoView.inkTick(); actions(5) },
                                onLongClickLabel = "调整自动翻页速度",
                                onLongClick = { autoView.inkTick(); panel = 3 }),
                            contentAlignment = Alignment.Center) {
                            Icon(painterResource(if (state.autoPage) R.drawable.ic_pause_24dp else R.drawable.ic_reader_turn),
                                autoLabel, Modifier.size(32.dp)
                                    .background(if (state.autoPage) jade else jade.copy(.09f), CircleShape)
                                    .padding(6.dp), tint = if (state.autoPage) MaterialTheme.colorScheme.surface else jade)
                        }
                    }
                    if (sliding != null || undo != null) androidx.compose.ui.window.Popup(
                        alignment = Alignment.TopCenter,
                        offset = IntOffset(0, with(LocalDensity.current) { (-44).dp.roundToPx() })
                    ) {
                    if (sliding != null) {
                        Text(targetTitle?.takeIf { it.isNotBlank() } ?: ("第 " + (current.roundToInt() + 1) + if (state.chapterMode) " 章" else " 页"),
                            Modifier.widthIn(max = 280.dp).background(jade, CircleShape)
                                .padding(horizontal = 14.dp, vertical = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.surface)
                    } else undo?.let { origin ->
                        Text("返回原位置", Modifier.clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface).inkClick {
                                undo = null
                                ReadBook.openChapter(origin.first, origin.second)
                            }.padding(horizontal = 14.dp, vertical = 5.dp), color = jade)
                    }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ReaderIconAction(R.drawable.ic_arrow_right, "上一章", ink,
                            enabled = state.index > 0, rotation = 180f) { step(-1) }
                        InkSlider(current,state.max,Modifier.weight(1f),change = { sliding = it }) {
                            sliding?.roundToInt()?.takeIf { it != state.page }?.let {
                                undo = state.index to state.chapterPos
                                seek(it)
                            }
                            sliding = null
                        }
                        ReaderIconAction(R.drawable.ic_arrow_right, "下一章", ink,
                            enabled = state.index < state.count - 1) { step(1) }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = jade.copy(.12f))
                    @Composable fun RowScope.tool(name: String, icon: Int?, click: () -> Unit) {
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                            .inkClick(tick = true, action = click).heightIn(min = 54.dp).padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.height(27.dp), contentAlignment = Alignment.Center) {
                                if (icon == null) Text("Aa", fontSize = 20.sp, fontWeight = FontWeight.Medium)
                                else Icon(painterResource(icon), null, Modifier.size(24.dp),
                                    tint = ink)
                            }
                            Text(name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row {
                        tool("目录", R.drawable.ic_toc) { actions(0) }
                        tool("亮度", R.drawable.ic_daytime) { panel = 1 }
                        tool("排版", null) { tab = validTypographyTab(context.getPrefInt("readerLastTypographyTab", 0)); panel = 2 }
                        tool(if (state.nightTheme) "日间" else "夜间",
                            if (state.nightTheme) R.drawable.ic_daytime else R.drawable.ic_brightness) { actions(6) }
                        tool(if (state.playing) "听书" else "朗读",
                            if (state.playing) R.drawable.ic_pause_24dp else R.drawable.ic_read_aloud) { actions(11) }
                        tool("偏好", R.drawable.ic_settings) { actions(3) }
                    }
                }
            }
            if (panel > 0) {
                fun close() { panel = -1 }
                fun open(n: Int) { close(); actions(n) }
                val expanded = if (tab == 2) layoutExpanded else fontExpanded
                fun setExpanded(value: Boolean) {
                    if (tab == 2) layoutExpanded = value else fontExpanded = value
                }
                val adjustable = panel == 2 && (tab == 0 || tab == 2)
                val handle = if (adjustable) Modifier.pointerInput(tab, expanded) {
                    var dy = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dy = 0f },
                        onDragEnd = {
                            if (dy < -18.dp.toPx()) setExpanded(true)
                            if (dy > 18.dp.toPx()) {
                                if (expanded) setExpanded(false) else close()
                            }
                        }
                    ) { event, amount -> event.consume(); dy += amount }
                } else Modifier
                ModalBottomSheet(onDismissRequest = { close() },containerColor = Color.Transparent,
                    scrimColor = Color(0xff0d2428).copy(if (AppConfig.isEInkMode) 0f else if (panel == 2) .04f else io.legado.app.ui.main.InkGlass.modalDim),dragHandle = null,
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                    InkPanel(night,Modifier.fillMaxWidth().padding(12.dp).then(if (adjustable && InkAppearance.motionEnabled) Modifier.animateContentSize() else Modifier)) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp,vertical = 12.dp)) {
                            Box(Modifier.fillMaxWidth().height(16.dp).then(handle), contentAlignment = Alignment.Center) {
                                Spacer(Modifier.width(36.dp).height(4.dp).background(ink.copy(.24f),CircleShape))
                            }
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(handle), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(when (panel) { 1 -> "阅读亮度"; 2 -> typographyTitles[tab]; else -> "自动翻页速度" },
                                    Modifier.weight(1f),fontSize = 21.sp,fontWeight = FontWeight.Bold,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (panel == 2) InkDoneButton(::close, accent = jade, lightweight = true)
                                else ReaderIconAction(R.drawable.ic_baseline_close, "关闭", ink, click = ::close)
                            }
                            if (panel == 2) Spacer(Modifier.height(10.dp))
                            when(panel) {
                                1 -> {
                                    var light by remember(state.light) { mutableFloatStateOf(state.light.toFloat()) }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("跟随系统",Modifier.weight(1f))
                                        io.legado.app.ui.main.InkToggle(state.automatic,{ actions(1) })
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(painterResource(R.drawable.ic_brightness),null,Modifier.size(20.dp))
                                        InkSlider(light,255,Modifier.weight(1f).padding(horizontal = 12.dp),
                                            !state.automatic,{ light = it }) { brightness(light.roundToInt()) }
                                        Text(if(state.automatic) "自动" else "${(light/2.55f).roundToInt()}%",fontSize = 14.sp)
                                    }
                                }
                                2 -> typographyStates.SaveableStateProvider("typography") {
                                    TypographyPanel(::open, tab, ::chooseTypographyTab, compact = adjustable && !expanded,
                                        expand = { setExpanded(!expanded) })
                                }
                                3 -> AutoPageSpeed()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReaderTabs(names: List<String>, selected: Int, modifier: Modifier, select: (Int) -> Unit) {
    val jade = MaterialTheme.colorScheme.primary
    Row(modifier.clip(CircleShape).background(jade.copy(.08f)).padding(4.dp)) {
        names.forEachIndexed { i, label ->
            val active = i == selected
            Text(label, Modifier.weight(1f).clip(CircleShape)
                .background(if (active) MaterialTheme.colorScheme.surface else Color.Transparent)
                .inkClick(tick = true) { select(i) }.padding(vertical = 9.dp), fontSize = 14.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                color = if (active) jade else LocalContentColor.current,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

private fun refreshStyle() {
    postEvent(EventBus.UP_CONFIG, arrayListOf(8, 5))
    ReadBookConfig.save()
}

internal val typographyTitles = listOf("字体设置", "背景与配色", "页面布局", "翻页设置", "高亮", "阅读主题")
// Keep stable tab ids, including for callers opening an individual setting directly.
private fun typographyTabs() = if (AppConfig.isEInkMode) listOf(0, 2, 1, 4, 3) else listOf(0, 2, 1, 4, 3, 5)
private fun validTypographyTab(tab: Int) = tab.takeIf { it in typographyTabs() } ?: 0

@Composable
private fun AutoPageSpeed() {
    var seconds by remember { mutableIntStateOf(ReadBookConfig.autoReadSpeed.coerceIn(1, 120)) }
    StyleGroup {
        io.legado.app.ui.book.read.config.PageMeasure("每页秒数", seconds, 120, 1) {
            seconds = it
            ReadBookConfig.autoReadSpeed = it
        }
        Text("长按进度条右侧的自动翻页按钮可调节速度",
            Modifier.padding(bottom = 8.dp), fontSize = 12.sp, color = LocalContentColor.current.copy(.68f))
    }
}

@Composable
internal fun TypographyPanel(open: (Int) -> Unit, tab: Int, select: (Int) -> Unit, global: Boolean = false,
    compact: Boolean = false, expand: () -> Unit = {}) {
    val jade = MaterialTheme.colorScheme.primary
    var revision by rememberSaveable { mutableIntStateOf(0) }
    val tabStates = rememberSaveableStateHolder()
    Column {
        if (!global) {
            val tabs = typographyTabs()
            val names = listOf("字体", "配色", "布局", "翻页", "高亮", "主题")
            ReaderTabs(tabs.map { names[it] }, tabs.indexOf(tab), Modifier.fillMaxWidth()) { select(tabs[it]) }
        }
        tabStates.SaveableStateProvider(tab) {
            val scroll = rememberScrollState()
            val limit = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp *
                (if (tab == 2 && !compact) .62f else .46f)).dp
            Column(Modifier.weight(1f, fill = false).then(if (tab == 5 || tab == 2 || tab == 4) Modifier.heightIn(max = limit) else Modifier).verticalScroll(scroll)
                .padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (tab) {
                    5 -> ReadingThemePanel()
                    0 -> key(revision) {
                        var sample by remember { mutableStateOf(ReadBookConfig.config.copy()) }
                        if (!global) {
                            Text(if (compact) "预览与恢复默认  ﹀" else "收起预览  ︿",
                                Modifier.align(Alignment.CenterHorizontally).inkClick { expand() }
                                    .padding(horizontal = 24.dp, vertical = 8.dp), color = jade)
                        }
                        if (!compact) ReadingSample(sample)
                        StyleGroup {
                            Row(Modifier.fillMaxWidth().inkClick { open(10) }.heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("Aa  ", color = jade, fontSize = 19.sp)
                                Text("正文字体", Modifier.weight(1f))
                                Text(if (ReadBookConfig.textFont == "serif") "系统衬线" else ReadBookConfig.textFont.substringAfterLast('/').ifBlank {
                                    when (AppConfig.systemTypefaces) {
                                        1 -> "系统衬线"
                                        2 -> "系统等宽"
                                        else -> "系统默认"
                                    }
                                },
                                    Modifier.widthIn(max = 142.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, color = jade)
                                Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(20.dp))
                            }
                            StyleControl("正文字号", ReadBookConfig.textSize, 5..60, onPreview = { sample = sample.copy(textSize = it) }) { ReadBookConfig.textSize = it }
                            StyleControl("正文字重", ReadBookConfig.textWeight, 100..900, step = 10,
                                onPreview = { weight ->
                                    sample = if (weight == ReadBookConfig.textWeight) sample.copy(
                                        textWeight = ReadBookConfig.config.textWeight, textBold = ReadBookConfig.config.textBold)
                                    else sample.withTextWeight(weight)
                                }) { ReadBookConfig.textWeight = it }
                            Text("可变字体支持细调，普通字体按系统可用字重显示",
                                color = LocalContentColor.current.copy(alpha = .62f), fontSize = 12.sp,
                                modifier = Modifier.padding(bottom = 8.dp))
                        }
                        StyleGroup {
                            Row(Modifier.fillMaxWidth().inkClick { open(20) }.heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("Aa  ", color = jade, fontSize = 19.sp)
                                Text("标题字体", Modifier.weight(1f))
                                Text(ReadBookConfig.config.titleCustomFont.ifBlank {
                                    when (ReadBookConfig.config.titleFace) {
                                        1 -> "系统衬线"
                                        2 -> "系统无衬线"
                                        3 -> "系统等宽"
                                        else -> "跟随正文"
                                    }
                                }, Modifier.widthIn(max = 142.dp), maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, color = jade)
                                Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(20.dp))
                            }
                            StyleControl("字号增量", ReadBookConfig.titleSize, 0..10, { "+$it" },
                                onPreview = { sample = sample.copy(titleSize = it) }) {
                                ReadBookConfig.titleSize = it
                            }
                        }
                        if (!compact) {
                        TextButton({
                            val defaults = ReadBookConfig.Config()
                            with(ReadBookConfig) {
                                config.titleFace = defaults.titleFace
                                config.titleCustomFont = defaults.titleCustomFont
                                titleSize = defaults.titleSize
                                textFont = defaults.textFont
                                textBold = defaults.textBold
                                textSize = defaults.textSize
                            }
                            revision++
                            refreshStyle()
                        }, Modifier.align(Alignment.CenterHorizontally)) { Text("恢复默认字体") }
                        }
                    }
                    1 -> ReaderPalettePanel(open, onThemes = { select(5) })
                    2 -> key(revision) {
                        var sample by remember { mutableStateOf(ReadBookConfig.config.copy()) }
                        var justify by remember { mutableStateOf(ReadBookConfig.textFullJustify) }
                        if (!global) {
                            Text(if (compact) "查看排版预览  ﹀" else "收起预览  ︿",
                                Modifier.align(Alignment.CenterHorizontally).inkClick { expand() }
                                    .padding(horizontal = 24.dp, vertical = 8.dp), color = jade)
                        }
                        if (!compact) ReadingSample(sample, justify)
                        Text("段落排版", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        StyleGroup {
                            StyleControl("行距", ReadBookConfig.lineSpacingExtra, 0..48,
                                onPreview = { sample = sample.copy(lineSpacingExtra = it) }) {
                                ReadBookConfig.lineSpacingExtra = it
                            }
                            StyleControl("字距", (ReadBookConfig.letterSpacing * 100).roundToInt(), -50..50,
                                { (it / 100f).toString() },
                                onPreview = { sample = sample.copy(letterSpacing = it / 100f) }) { ReadBookConfig.letterSpacing = it / 100f }
                            StyleControl("段距", ReadBookConfig.paragraphSpacing, 0..50,
                                onPreview = { sample = sample.copy(paragraphSpacing = it) }) {
                                ReadBookConfig.paragraphSpacing = it
                            }
                            StyleControl("首行缩进", ReadBookConfig.paragraphIndent.length, 0..4,
                                { "$it 字" }, onPreview = { sample = sample.copy(paragraphIndent = "　".repeat(it)) }) {
                                ReadBookConfig.paragraphIndent = "　".repeat(it)
                            }
                            TextButton({
                                val defaults = ReadBookConfig.Config()
                                with(ReadBookConfig) {
                                    lineSpacingExtra = defaults.lineSpacingExtra
                                    letterSpacing = defaults.letterSpacing
                                    paragraphSpacing = defaults.paragraphSpacing
                                    paragraphIndent = defaults.paragraphIndent
                                }
                                revision++
                                refreshStyle()
                            }, Modifier.align(Alignment.CenterHorizontally)) { Text("恢复默认间距") }
                            HorizontalDivider(color = jade.copy(.12f))
                            CollapsedLayoutGroup("对齐方式") {
                                Text("以下对齐设置适用于全部书籍", color = LocalContentColor.current.copy(.65f), fontSize = 12.sp)
                                LayoutPreference("中文排版优化", PreferKey.useZhLayout)
                                LayoutPreference("两端对齐", PreferKey.textFullJustify, true) { justify = it }
                                LayoutPreference("底部对齐", PreferKey.textBottomJustify, true)
                            }
                        }
                        if (ReadBook.book?.isImage != true) {
                            StyleGroup {
                                CollapsedLayoutGroup("正文下划线") { UnderlinePanel() }
                            }
                        }
                        StyleGroup {
                            CollapsedLayoutGroup("章节标题") {
                                var mode by remember { mutableIntStateOf(ReadBookConfig.titleMode) }
                                ReaderTabs(listOf("靠左", "居中", "隐藏"), mode, Modifier.fillMaxWidth()) {
                                    mode = it
                                    ReadBookConfig.titleMode = it
                                    sample = sample.copy(titleMode = it)
                                    refreshStyle()
                                }
                                if (mode != 2) {
                                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("标题装饰", Modifier.weight(1f))
                                        InkToggle(sample.inkTitle) {
                                            ReadBookConfig.config.inkTitle = it
                                            sample = sample.copy(inkTitle = it)
                                            // The decoration occupies its own space after the final title line.
                                            refreshStyle()
                                        }
                                    }
                                    if (sample.inkTitle) {
                                        val colorConfig = ReadBookConfig.durConfig
                                        val palette = LetteringPaint.palette()
                                        val colors = LetteringScheme.decode(colorConfig.currentLettering, ReadBookConfig.textColor, palette)
                                            .colors(2, palette)
                                        val decoration = TitleDecorationStyle.fromId(sample.inkTitleStyle)
                                        ReaderTabs(TitleDecorationStyle.entries.map { it.label }, decoration.ordinal,
                                            Modifier.fillMaxWidth()) { choice ->
                                            val style = TitleDecorationStyle.entries[choice]
                                            ReadBookConfig.config.inkTitleStyle = style.id
                                            sample = sample.copy(inkTitleStyle = style.id)
                                            refreshStyle()
                                        }
                                        TitleDecorationPreview(decoration, colors, colorConfig.currentLettering != null,
                                            Modifier.fillMaxWidth()) {
                                            val titleColors = LetteringScheme.decode(colorConfig.currentLettering,
                                                ReadBookConfig.textColor, palette).colors(1, palette)
                                            val brush = if (titleColors.size == 1) SolidColor(Color(titleColors.first()))
                                                else Brush.horizontalGradient(titleColors.map { Color(it) })
                                            Text("第十二章  雾里行舟", Modifier.fillMaxWidth(),
                                                style = androidx.compose.ui.text.TextStyle(brush = brush,
                                                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                                                    textAlign = if (sample.titleMode == 1)
                                                        androidx.compose.ui.text.style.TextAlign.Center
                                                    else androidx.compose.ui.text.style.TextAlign.Start),
                                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    StyleControl("标题上距", ReadBookConfig.titleTopSpacing, 0..100,
                                        onPreview = { sample = sample.copy(titleTopSpacing = it) }) {
                                        ReadBookConfig.titleTopSpacing = it
                                    }
                                    StyleControl("标题下距", ReadBookConfig.titleBottomSpacing, 0..100,
                                        onPreview = { sample = sample.copy(titleBottomSpacing = it) }) {
                                        ReadBookConfig.titleBottomSpacing = it
                                    }
                                }
                            }
                        }
                        ReaderLayoutCards(open)
                    }
                    4 -> HighlightPanel()
                    3 -> {
                        if (!global) AutoPageSpeed()
                        val book = ReadBook.book
                        var anim by remember(global, book?.bookUrl) {
                            mutableIntStateOf(if (global) ReadBookConfig.pageAnim else book?.config?.pageAnim ?: -1)
                        }
                        if (!global) Text("仅设置当前书籍；其他书籍继续使用默认翻页动画。",
                            color = LocalContentColor.current.copy(.65f), fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                        val choices = buildList {
                            if (!global) add(-1 to "跟随默认")
                            addAll(listOf("覆盖", "滑动", "仿真", "滚动", "无动画").mapIndexed { i, label -> i to label })
                        }
                        choices.forEach { (value, label) ->
                            Row(Modifier.fillMaxWidth().inkClick {
                                if (global) {
                                    ReadBookConfig.pageAnim = value
                                    ReadBookConfig.save()
                                } else {
                                    book?.setPageAnim(value)
                                    ReadBook.saveRead()
                                }
                                anim = value
                                postEvent(EventBus.UP_CONFIG, arrayListOf(12, 5))
                            }.padding(14.dp)) {
                                Text(label, Modifier.weight(1f))
                                if (anim == value) Icon(painterResource(R.drawable.ic_check), "已选择", Modifier.size(20.dp), tint = jade)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsedLayoutGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().inkClick { expanded = !expanded }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 15.sp)
        Icon(painterResource(R.drawable.ic_arrow_right), if (expanded) "收起" else "展开",
            Modifier.size(18.dp).rotate(if (expanded) 90f else 0f), tint = MaterialTheme.colorScheme.primary)
    }
    if (expanded) Column(verticalArrangement = Arrangement.spacedBy(5.dp), content = content)
}

@Composable
private fun LayoutPreference(label: String, key: String, default: Boolean = false, changed: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    var checked by remember(key) { mutableStateOf(context.getPrefBoolean(key, default)) }
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp)
        InkToggle(checked) {
            checked = it
            context.putPrefBoolean(key, it)
            changed(it)
            postEvent(EventBus.UP_CONFIG, arrayListOf(5))
        }
    }
}

@Composable
private fun StyleGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary.copy(.055f),
        RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 4.dp), content = content)
}

@Composable
private fun StyleControl(title: String, initial: Int, range: IntRange,
                         label: (Int) -> String = { it.toString() }, onPreview: (Int) -> Unit = {},
                         step: Int = 1, applySetting: (Int) -> Unit) {
    var current by remember(initial, range) { mutableIntStateOf(initial.coerceIn(range)) }
    var applied by remember(initial, range) { mutableIntStateOf(initial) }
    val jade = MaterialTheme.colorScheme.primary
    fun save(value: Int) {
        current = value.coerceIn(range)
        onPreview(current)
        if (current == applied) return
        applySetting(current)
        applied = current
        refreshStyle()
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 15.sp)
        IconButton({ save(current-step) }, enabled = current > range.first) { AdjustGlyph("−") }
        InkSlider((current-range.first).toFloat(), range.last-range.first, Modifier.weight(1f),
            change = { current = (range.first + (it / step).roundToInt() * step).coerceIn(range); onPreview(current) }) { save(current) }
        IconButton({ save(current+step) }, enabled = current < range.last) { AdjustGlyph("＋") }
        Text(label(current), color = jade, fontSize = 14.sp, modifier = Modifier.width(42.dp))
    }
}

@Composable
internal fun AdjustGlyph(symbol: String) {
    val jade = MaterialTheme.colorScheme.primary
    Box(Modifier.size(29.dp).background(jade.copy(.10f), CircleShape), contentAlignment = Alignment.Center) {
        Text(symbol, fontSize = 18.sp, color = jade)
    }
}
