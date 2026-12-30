package io.legado.app.ui.book.read

import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import io.legado.app.ui.main.inkClick
import io.legado.app.ui.main.inkPress
import io.legado.app.ui.main.inkTick
import io.legado.app.ui.main.InkAppearance
import io.legado.app.ui.main.InkToggle
import io.legado.app.help.config.AppConfig
import io.legado.app.utils.ChineseUtils
import com.github.liuyueyi.quick.transfer.constants.TransType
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
    brightness: (Int) -> Unit, closeOptions: () -> Unit, preview: (Boolean) -> Unit, actions: (Int) -> Unit) {
    val night = state.night && !AppConfig.isEInkMode
    val ink = if (AppConfig.isEInkMode) Color.Black else io.legado.app.ui.main.Ink
    val jade = if (AppConfig.isEInkMode) Color.Black else io.legado.app.ui.main.Jade
    var panel by remember(state.url) { mutableIntStateOf(-1) }
    var tab by androidx.compose.runtime.saveable.rememberSaveable(state.url) { mutableIntStateOf(0) }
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
                        tool("排版", null) { tab = if (AppConfig.isEInkMode) 0 else 5; panel = 2 }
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
                var expanded by remember(panel, tab) { mutableStateOf(false) }
                val adjustable = panel == 2 && tab == 0
                val handle = if (adjustable) Modifier.pointerInput(expanded) {
                    var dy = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dy = 0f },
                        onDragEnd = {
                            if (dy < -18.dp.toPx()) expanded = true
                            if (dy > 18.dp.toPx()) {
                                if (expanded) expanded = false else close()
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
                            Row(Modifier.then(handle), verticalAlignment = Alignment.CenterVertically) {
                                Text(when (panel) { 1 -> "阅读亮度"; 2 -> typographyTitles[tab]; else -> "自动翻页速度" },
                                    Modifier.weight(1f),fontSize = 21.sp,fontWeight = FontWeight.Bold)
                                if (panel == 2) Text("完成", Modifier.clip(CircleShape).background(jade.copy(.12f))
                                    .inkClick { close() }.padding(horizontal = 17.dp, vertical = 9.dp), color = jade)
                                else ReaderIconAction(R.drawable.ic_baseline_close, "关闭", ink, click = ::close)
                            }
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
                                2 -> TypographyPanel(::open, tab, { tab = it }, compact = adjustable && !expanded,
                                    expand = { expanded = !expanded })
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

@Composable
private fun BoxScope.BackgroundThumbnail(config: ReadBookConfig.Config, index: Int) {
    val type = config.curBgType()
    val source = config.curBgStr()
    val width = with(LocalDensity.current) { 62.dp.roundToPx() }
    val height = with(LocalDensity.current) { 78.dp.roundToPx() }
    key(type, source, width, height, config.inkMask, config.inkBrightness, config.inkBlur) {
        var loading by remember { mutableStateOf(true) }
        val preview by produceState<ImageBitmap?>(null) {
            value = withContext(Dispatchers.IO) {
                val drawable = config.curBgDrawable(width, height) as? BitmapDrawable
                drawable?.bitmap?.asImageBitmap()
            }
            loading = false
        }
        val image = preview
        when {
            image != null -> {
                Image(image, "背景图 $index", Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                Text("图 $index", Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp)
                    .background(Color.Black.copy(.52f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
                    color = Color.White, fontSize = 11.sp, lineHeight = 14.sp)
            }
            loading -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else -> Text("图片不可用", color = MaterialTheme.colorScheme.onSurface,
                fontSize = 11.sp, lineHeight = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

internal val typographyTitles = listOf("字体与排版", "背景与配色", "页面布局", "翻页动画", "高亮", "阅读主题")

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
    var revision by remember { mutableIntStateOf(0) }
    Column {
        if (!global) {
            val tabs = if (AppConfig.isEInkMode) listOf(0, 1, 2, 3, 4) else listOf(5, 0, 1, 2, 4, 3)
            val names = listOf("字体", "配色", "布局", "翻页", "高亮", "主题")
            ReaderTabs(tabs.map { names[it] }, tabs.indexOf(tab), Modifier.fillMaxWidth()) { select(tabs[it]) }
        }
        val scroll = key(tab) { rememberScrollState() }
        val limit = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * .46f).dp
        Column(Modifier.weight(1f, fill = false).then(if (tab == 5) Modifier.heightIn(max = limit) else Modifier).verticalScroll(scroll)
            .padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (tab) {
                5 -> ReadingThemePanel()
                0 -> key(revision) {
                    var sampleSize by remember { mutableIntStateOf(ReadBookConfig.textSize) }
                    var sampleSpacing by remember { mutableIntStateOf(ReadBookConfig.lineSpacingExtra) }
                    var weight by remember { mutableIntStateOf(ReadBookConfig.textBold) }
                    if (!compact) ReadingSample(sampleSize, sampleSpacing, weight)
                    StyleGroup {
                        Row(Modifier.fillMaxWidth().inkClick { open(10) }.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("Aa  ", color = jade, fontSize = 19.sp)
                            Text("正文字体", Modifier.weight(1f))
                            Text(if (ReadBookConfig.textFont == "serif") "系统衬线" else ReadBookConfig.textFont.substringAfterLast('/').ifBlank { "系统默认" },
                                Modifier.widthIn(max = 142.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, color = jade)
                            Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(20.dp))
                        }
                        HorizontalDivider(color = jade.copy(.12f))
                        var face by remember { mutableIntStateOf(ReadBookConfig.config.titleFace) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("标题字体", Modifier.weight(1f))
                            ReaderTabs(listOf("正文", "衬线", "黑体"), face, Modifier.fillMaxWidth(.68f)) {
                                face = it
                                ReadBookConfig.config.titleFace = it
                                refreshStyle()
                            }
                        }
                        StyleControl("字号", ReadBookConfig.textSize, 5..60, onPreview = { sampleSize = it }) { ReadBookConfig.textSize = it }
                        StyleControl("行距", ReadBookConfig.lineSpacingExtra, 0..48, onPreview = { sampleSpacing = it }) { ReadBookConfig.lineSpacingExtra = it }
                        Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("字重", Modifier.weight(1f))
                            val values = listOf(2, 0, 1)
                            ReaderTabs(listOf("细体", "常规", "粗体"), values.indexOf(weight), Modifier.fillMaxWidth(.65f)) {
                                weight = values[it]
                                ReadBookConfig.textBold = weight
                                refreshStyle()
                            }
                        }
                    }
                    if (!global) {
                        Text(if (compact) "更多排版  ﹀" else "收起排版  ︿",
                            Modifier.align(Alignment.CenterHorizontally).inkClick { expand() }
                                .padding(horizontal = 24.dp, vertical = 8.dp), color = jade)
                    }
                    if (!compact) {
                    StyleGroup {
                        StyleControl("字距", (ReadBookConfig.letterSpacing * 100).roundToInt(), -50..50,
                            { (it / 100f).toString() }) { ReadBookConfig.letterSpacing = it / 100f }
                        StyleControl("段距", ReadBookConfig.paragraphSpacing, 0..50) { ReadBookConfig.paragraphSpacing = it }
                        StyleControl("缩进", ReadBookConfig.paragraphIndent.length, 0..4) {
                            ReadBookConfig.paragraphIndent = "　".repeat(it)
                        }
                    }
                    StyleGroup {
                        var conversion by remember { mutableIntStateOf(AppConfig.chineseConverterType) }
                        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("简繁转换", Modifier.weight(1f), fontSize = 14.sp)
                            ReaderTabs(listOf("原文", "简体", "繁体"), conversion, Modifier.fillMaxWidth(.68f)) {
                                conversion = it
                                AppConfig.chineseConverterType = it
                                ChineseUtils.unLoad(*TransType.entries.toTypedArray())
                                postEvent(EventBus.UP_CONFIG, arrayListOf(5))
                            }
                        }
                    }
                    TextButton({
                        val defaults = ReadBookConfig.Config()
                        with(ReadBookConfig) {
                            config.titleFace = defaults.titleFace
                            textFont = defaults.textFont
                            textBold = defaults.textBold
                            textSize = defaults.textSize
                            letterSpacing = defaults.letterSpacing
                            lineSpacingExtra = defaults.lineSpacingExtra
                            paragraphSpacing = defaults.paragraphSpacing
                            paragraphIndent = defaults.paragraphIndent
                        }
                        revision++
                        refreshStyle()
                    }, Modifier.align(Alignment.CenterHorizontally)) { Text("恢复默认排版") }
                    }
                }
                1 -> ColorSchemes { open(2) }
                2 -> ReaderLayoutCards(open)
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

@Composable
private fun StyleGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary.copy(.055f),
        RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 4.dp), content = content)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColorSchemes(edit: () -> Unit) {
    val jade = MaterialTheme.colorScheme.primary
    val themed = ReadingThemes.active
    if (themed != null) {
        StyleGroup {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(themed.config.name, Modifier.weight(1f))
                TextButton(edit) { Text("编辑主题配色") }
            }
        }
        BackgroundEffects(themed.config)
        return
    }
    var choice by remember { mutableIntStateOf(ReadBookConfig.styleSelect) }
    val configs = ReadBookConfig.configList
    var order by remember { mutableStateOf(configs.toList()) }
    var effects by remember { mutableIntStateOf(0) }
    var sorting by remember { mutableStateOf(false) }
    val strip = rememberLazyListState(initialFirstVisibleItemIndex = choice.coerceAtLeast(0))
    LaunchedEffect(choice) {
        if (strip.layoutInfo.visibleItemsInfo.none { it.index == choice }) strip.scrollToItem(choice.coerceAtLeast(0))
    }
    fun select(index: Int) {
        choice = index
        ReadBookConfig.styleSelect = index
        postEvent(EventBus.UP_CONFIG, arrayListOf(1, 2, 8, 5))
        postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
        ReadBookConfig.save()
    }
    StyleGroup {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ReadBookConfig.getConfig(choice).name.ifBlank { "配色 " + (choice + 1) },
                Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(edit) { Text("编辑当前配色") }
        }
        LazyRow(state = strip,
            horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            itemsIndexed(order) { i, config ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val solid = config.curBgType() == 0
                val paper = if (solid) {
                    runCatching { Color(android.graphics.Color.parseColor(config.curBgStr())) }
                        .getOrDefault(MaterialTheme.colorScheme.surface)
                } else jade.copy(.09f)
                val shape = RoundedCornerShape(14.dp)
                Box(Modifier.size(62.dp, 78.dp).clip(shape).background(paper)
                    .border(if (choice == i) 2.dp else 1.dp, if (choice == i) jade else jade.copy(.2f), shape)
                    .combinedClickable(onClick = { select(i) }, onLongClick = {
                        select(i)
                        edit()
                    }), contentAlignment = Alignment.Center) {
                    if (solid) Text("文", color = Color(config.curTextColor()))
                    else key(if (choice == i) effects else 0) { BackgroundThumbnail(config, i + 1) }
                    if (choice == i) Icon(painterResource(R.drawable.ic_check), "当前配色",
                        Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp)
                            .background(jade, CircleShape).padding(2.dp), tint = Color.White)
                }
                Text(config.name.ifBlank { "配色 " + (i + 1) }, Modifier.width(62.dp).padding(top = 4.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (choice == i) jade else LocalContentColor.current.copy(.72f))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({
                val selected = ReadBookConfig.durConfig
                configs.add(selected.copy(name = selected.name.ifBlank { "配色" } + " 副本"))
                order = configs.toList()
                select(configs.lastIndex)
            }) { Text("复制配色") }
            TextButton({ sorting = true }) { Text("调整顺序") }
        }
    }
    if (sorting) {
        io.legado.app.ui.main.InkSheet({ sorting = false }) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("长按拖动排序", Modifier.weight(1f), fontSize = 19.sp)
                    TextButton({ sorting = false }) { Text("完成", color = jade) }
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    itemsIndexed(order, key = { _, item -> System.identityHashCode(item) }) { i, item ->
                        val currentIndex by rememberUpdatedState(i)
                        Row(Modifier.fillMaxWidth().height(54.dp).pointerInput(item) {
                            var distance = 0f
                            detectDragGesturesAfterLongPress(onDragStart = { distance = 0f }) { event, delta ->
                                event.consume()
                                distance += delta.y
                                if (kotlin.math.abs(distance) >= size.height * .65f) {
                                    val from = currentIndex
                                    val to = (from + if (distance > 0) 1 else -1).coerceIn(configs.indices)
                                    ReadBookConfig.moveStyle(from, to)
                                    order = configs.toList()
                                    choice = ReadBookConfig.styleSelect
                                    distance = 0f
                                }
                            }
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_toc), "拖动", Modifier.size(20.dp), tint = jade)
                            Text(item.name.ifBlank { "配色 " + (i + 1) }, Modifier.weight(1f).padding(start = 10.dp))
                            if (choice == i) Icon(painterResource(R.drawable.ic_check), "当前", tint = jade)
                        }
                    }
                }
            }
        }
    }
    BackgroundEffects(ReadBookConfig.durConfig) { effects++ }
    LegacyColorControls(configs, ::select, edit)
}

@Composable
private fun BackgroundEffects(active: ReadBookConfig.Config, changed: () -> Unit = {}) {
    if (active.curBgType() != 0) key(active.curBgStr()) {
        StyleGroup {
            fun adjust(write: () -> Unit) {
                write()
                changed()
                ReadBookConfig.save()
                postEvent(EventBus.UP_CONFIG, arrayListOf(1, 9, 6))
            }
            val measure = active.inkBrightness.coerceIn(50, 150)
            io.legado.app.ui.book.read.config.PageMeasure("亮度", measure, 150, 50) { adjust { active.inkBrightness = it } }
            io.legado.app.ui.book.read.config.PageMeasure("模糊", active.inkBlur, 25) { adjust { active.inkBlur = it } }
            io.legado.app.ui.book.read.config.PageMeasure("遮罩", active.inkMask, 100) { adjust { active.inkMask = it } }
        }
    }
}

@Composable
private fun LegacyColorControls(configs: MutableList<ReadBookConfig.Config>, select: (Int) -> Unit, edit: () -> Unit) {
    val jade = MaterialTheme.colorScheme.primary
    StyleGroup {
        Row(Modifier.fillMaxWidth().inkClick {
            configs.add(ReadBookConfig.Config())
            select(configs.lastIndex)
            edit()
        }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            AdjustGlyph("+")
            Text("新增配色", Modifier.weight(1f).padding(start = 10.dp))
            Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(18.dp), tint = jade)
        }
        HorizontalDivider(color = jade.copy(.12f))
        var shared by remember { mutableStateOf(ReadBookConfig.shareLayout) }
        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("所有配色共用排版")
                Text(if (shared) "切换配色时保持字体与间距" else "每套配色单独保存排版",
                    color = LocalContentColor.current.copy(.65f), fontSize = 12.sp)
            }
            InkToggle(shared) {
                shared = it
                ReadBookConfig.shareLayout = it
                postEvent(EventBus.UP_CONFIG, arrayListOf(1, 2, 8, 10, 5))
                ReadBookConfig.save()
            }
        }
    }
}

@Composable
private fun StyleControl(title: String, initial: Int, range: IntRange,
                         label: (Int) -> String = { it.toString() }, onPreview: (Int) -> Unit = {}, applySetting: (Int) -> Unit) {
    var current by remember { mutableIntStateOf(initial.coerceIn(range)) }
    val jade = MaterialTheme.colorScheme.primary
    fun save(value: Int) {
        current = value.coerceIn(range)
        onPreview(current)
        applySetting(current)
        refreshStyle()
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 15.sp)
        IconButton({ save(current-1) }, enabled = current > range.first) { AdjustGlyph("−") }
        InkSlider((current-range.first).toFloat(), range.last-range.first, Modifier.weight(1f),
            change = { current = range.first + it.roundToInt(); onPreview(current) }) { save(current) }
        IconButton({ save(current+1) }, enabled = current < range.last) { AdjustGlyph("＋") }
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
