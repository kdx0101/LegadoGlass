package io.legado.app.ui.book.read

import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import io.legado.app.ui.main.inkClick
import io.legado.app.ui.main.InkToggle
import io.legado.app.help.config.AppConfig
import io.legado.app.utils.ChineseUtils
import com.github.liuyueyi.quick.transfer.constants.TransType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import androidx.compose.foundation.*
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
    val bookName: String = "", val author: String = "", val chapterPos: Int = 0, val autoPage: Boolean = false)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InkSlider(value: Float, max: Int, modifier: Modifier, enabled: Boolean = true,
                      change: (Float) -> Unit, finish: () -> Unit) {
    val jade = MaterialTheme.colorScheme.primary
    val ink = LocalContentColor.current
    Slider(value,change,modifier,enabled = enabled && max > 0,valueRange = 0f..max.coerceAtLeast(1).toFloat(),
        thumb = {
            Box(Modifier.size(20.dp).shadow(3.dp,CircleShape).background(Color.White,CircleShape)
                .border(1.dp,jade.copy(.28f),CircleShape),contentAlignment = Alignment.Center) {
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
    val ink = if (state.night) Color(0xffebf6f4) else Color(0xff16292a)
    val jade = if (state.night) Color(0xff80daca) else Color(0xff007268)
    InkPanel(state.night, Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) {
                Icon(painterResource(R.drawable.ic_arrow_right), "返回", Modifier.size(24.dp).rotate(180f), tint = ink)
            }
            Text(state.bookName, Modifier.weight(1f).inkClick(action = details)
                .heightIn(min = 44.dp).wrapContentHeight().padding(vertical = 9.dp),
                color = ink, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
                style = LocalTextStyle.current.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            IconButton(search) {
                Icon(painterResource(R.drawable.ic_search), "全文搜索", Modifier.size(24.dp), tint = ink)
            }
            IconButton(bookmark) {
                Icon(painterResource(if (marked) R.drawable.ic_ink_bookmark_filled else R.drawable.ic_bookmark),
                    if (marked) "取消书签" else "添加书签", Modifier.size(26.dp), tint = if (marked) jade else ink)
            }
            IconButton(options) {
                Icon(painterResource(R.drawable.ic_more), "阅读选项", Modifier.size(23.dp), tint = ink)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderDock(state: Position, step: (Int) -> Unit, seek: (Int) -> Unit,
    brightness: (Int) -> Unit, closeOptions: () -> Unit, preview: (Boolean) -> Unit, actions: (Int) -> Unit) {
    val ink = if (state.night) Color(0xffebf6f4) else Color(0xff16292a)
    val jade = if (state.night) Color(0xff80daca) else Color(0xff007268)
    var panel by remember(state.url) { mutableIntStateOf(-1) }
    var tab by androidx.compose.runtime.saveable.rememberSaveable(state.url) { mutableIntStateOf(0) }
    var sliding by remember(state.url,state.index,state.max) { mutableStateOf<Float?>(null) }
    val current = sliding ?: state.page.toFloat()
    LaunchedEffect(panel) { if (panel > 0) closeOptions() }
    if (panel == 2) DisposableEffect(Unit) {
        preview(true)
        onDispose { preview(false) }
    }
    MaterialTheme(colorScheme = if (state.night) darkColorScheme(primary = jade,onSurface = ink, surface = Color(0xff304b4b))
        else lightColorScheme(primary = jade,onSurface = ink, surface = Color.White)) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            InkPanel(state.night,Modifier.padding(12.dp).fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 12.dp,vertical = 10.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp,vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        val chapter = if (state.chapterMode) current.roundToInt() else state.index
                        Text(if (state.count > 0) "第 ${chapter+1} 章  /  共 ${state.count} 章" else "阅读进度",
                            Modifier.weight(1f),color = ink.copy(.8f),fontSize = 13.sp)
                        Text(if (state.chapterMode) "章节进度" else "本章  ${current.roundToInt()+1} / ${state.max+1} 页",
                            color = jade,fontSize = 13.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ step(-1) },enabled = state.index > 0) {
                            Icon(painterResource(R.drawable.ic_arrow_right),"上一章",Modifier.size(26.dp).rotate(180f))
                        }
                        InkSlider(current,state.max,Modifier.weight(1f),change = { sliding = it }) {
                            sliding?.let { seek(it.roundToInt()) }
                            sliding = null
                        }
                        IconButton({ step(1) },enabled = state.index < state.count-1) {
                            Icon(painterResource(R.drawable.ic_arrow_right),"下一章",Modifier.size(26.dp))
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = jade.copy(.12f))
                    @Composable fun RowScope.tool(name: String, icon: Int?, click: () -> Unit) {
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                            .inkClick(tick = true, action = click).padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.height(27.dp), contentAlignment = Alignment.Center) {
                                if (icon == null) Text("Aa", fontSize = 20.sp, fontWeight = FontWeight.Medium)
                                else Icon(painterResource(icon), null, Modifier.size(23.dp),
                                    tint = ink)
                            }
                            Text(name, fontSize = 13.sp)
                        }
                    }
                    Row {
                        tool("目录", R.drawable.ic_toc) { actions(0) }
                        tool("亮度", R.drawable.ic_daytime) { panel = 1 }
                        tool("排版", null) { tab = 0; panel = 2 }
                        tool(if (state.nightTheme) "日间" else "夜间",
                            if (state.nightTheme) R.drawable.ic_daytime else R.drawable.ic_brightness) { actions(6) }
                        tool(if (state.playing) "听书" else "朗读",
                            if (state.playing) R.drawable.ic_pause_24dp else R.drawable.ic_read_aloud) { actions(11) }
                        tool("更多", R.drawable.ic_more) { panel = 3 }
                    }
                }
            }
            if (panel > 0) {
                fun close() { panel = -1 }
                fun open(n: Int) { close(); actions(n) }
                ModalBottomSheet(onDismissRequest = { close() },containerColor = Color.Transparent,
                    scrimColor = Color(0xff0d2428).copy(if (panel == 2) .04f else .24f),dragHandle = null,
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                    InkPanel(state.night,Modifier.fillMaxWidth().padding(12.dp)) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp,vertical = 12.dp)) {
                            Spacer(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp)
                                .background(ink.copy(.24f),CircleShape))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(listOf("章节目录","阅读亮度",typographyTitles[tab],"阅读工具")[panel],
                                    Modifier.weight(1f),fontSize = 21.sp,fontWeight = FontWeight.Bold)
                                if (panel == 2) Text("完成", Modifier.clip(CircleShape).background(jade.copy(.12f))
                                    .inkClick { close() }.padding(horizontal = 17.dp, vertical = 9.dp), color = jade)
                                else IconButton({ close() }) {
                                    Icon(painterResource(R.drawable.ic_baseline_close),"关闭",Modifier.size(20.dp))
                                }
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
                                2 -> TypographyPanel(::open, tab, { tab = it })
                                3 -> ReaderTools(state, ::open) { target ->
                                    tab = target
                                    panel = 2
                                }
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
    key(type, source, width, height) {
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

internal val typographyTitles = listOf("字体与排版", "背景与配色", "翻页动画", "高亮")

@Composable
internal fun TypographyPanel(open: (Int) -> Unit, tab: Int, select: (Int) -> Unit, global: Boolean = false) {
    val jade = MaterialTheme.colorScheme.primary
    var revision by remember { mutableIntStateOf(0) }
    Column {
        if (!global) {
            ReaderTabs(listOf("字体", "配色", "翻页", "高亮"), tab, Modifier.fillMaxWidth(), select)
        }
        val scroll = key(tab) { rememberScrollState() }
        Column(Modifier.weight(1f, fill = false).verticalScroll(scroll)
            .padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (tab) {
                0 -> key(revision) {
                    StyleGroup {
                        Row(Modifier.fillMaxWidth().inkClick { open(10) }.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("Aa  ", color = jade, fontSize = 19.sp)
                            Text("正文字体", Modifier.weight(1f))
                            Text(ReadBookConfig.textFont.substringAfterLast('/').ifBlank { "系统默认" },
                                Modifier.widthIn(max = 142.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, color = jade)
                            Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(20.dp))
                        }
                        HorizontalDivider(color = jade.copy(.12f))
                        StyleControl("字号", ReadBookConfig.textSize, 5..60) { ReadBookConfig.textSize = it }
                        var weight by remember { mutableIntStateOf(ReadBookConfig.textBold) }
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
                    StyleGroup {
                        StyleControl("字距", (ReadBookConfig.letterSpacing * 100).roundToInt(), -50..50,
                            { (it / 100f).toString() }) { ReadBookConfig.letterSpacing = it / 100f }
                        StyleControl("行距", ReadBookConfig.lineSpacingExtra, 0..48) { ReadBookConfig.lineSpacingExtra = it }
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
                1 -> ColorSchemes { open(2) }
                3 -> HighlightPanel()
                2 -> {
                    var anim by remember { mutableIntStateOf(if (global) ReadBookConfig.pageAnim else ReadBook.book?.getPageAnim() ?: ReadBookConfig.pageAnim) }
                    listOf("覆盖", "滑动", "仿真", "滚动", "无动画").forEachIndexed { i, label ->
                        Row(Modifier.fillMaxWidth().inkClick {
                            anim = i
                            if (!global) ReadBook.book?.setPageAnim(-1)
                            ReadBookConfig.pageAnim = i
                            postEvent(EventBus.UP_CONFIG, arrayListOf(12, 5))
                            ReadBookConfig.save()
                        }.padding(14.dp)) {
                            Text(label, Modifier.weight(1f))
                            if (anim == i) Icon(painterResource(R.drawable.ic_check), "已选择", Modifier.size(20.dp), tint = jade)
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

@Composable
private fun ColorSchemes(edit: () -> Unit) {
    val jade = MaterialTheme.colorScheme.primary
    var choice by remember { mutableIntStateOf(ReadBookConfig.styleSelect) }
    val configs = ReadBookConfig.configList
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
        LazyRow(state = rememberLazyListState(initialFirstVisibleItemIndex = choice.coerceAtLeast(0)),
            horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            itemsIndexed(configs) { i, config ->
                val solid = config.curBgType() == 0
                val paper = if (solid) {
                    runCatching { Color(android.graphics.Color.parseColor(config.curBgStr())) }
                        .getOrDefault(MaterialTheme.colorScheme.surface)
                } else jade.copy(.09f)
                val shape = RoundedCornerShape(14.dp)
                Box(Modifier.size(62.dp, 78.dp).clip(shape).background(paper)
                    .border(if (choice == i) 2.dp else 1.dp, if (choice == i) jade else jade.copy(.2f), shape)
                    .inkClick { select(i) }, contentAlignment = Alignment.Center) {
                    if (solid) Text("文", color = Color(config.curTextColor()))
                    else BackgroundThumbnail(config, i + 1)
                    if (choice == i) Icon(painterResource(R.drawable.ic_check), "当前配色",
                        Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp)
                            .background(jade, CircleShape).padding(2.dp), tint = Color.White)
                }
            }
        }
    }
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
                         label: (Int) -> String = { it.toString() }, applySetting: (Int) -> Unit) {
    var current by remember { mutableIntStateOf(initial.coerceIn(range)) }
    val jade = MaterialTheme.colorScheme.primary
    fun save(value: Int) {
        current = value.coerceIn(range)
        applySetting(current)
        refreshStyle()
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 15.sp)
        IconButton({ save(current-1) }, enabled = current > range.first) { AdjustGlyph("−") }
        InkSlider((current-range.first).toFloat(), range.last-range.first, Modifier.weight(1f),
            change = { current = range.first + it.roundToInt() }) { save(current) }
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
