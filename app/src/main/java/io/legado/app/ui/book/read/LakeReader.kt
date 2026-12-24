package io.legado.app.ui.book.read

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
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookChapter
import io.legado.app.ui.main.InkPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal data class Position(val url: String = "", val index: Int = 0, val count: Int = 0,
    val page: Int = 0, val max: Int = 0, val night: Boolean = false, val chapterMode: Boolean = false,
    val automatic: Boolean = true, val light: Int = 100, val nightTheme: Boolean = false)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InkSlider(value: Float, max: Int, modifier: Modifier, enabled: Boolean = true,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderDock(state: Position, step: (Int) -> Unit, seek: (Int) -> Unit,
    jump: (Int) -> Unit, brightness: (Int) -> Unit, actions: (Int) -> Unit) {
    val ink = if (state.night) Color(0xffebf6f4) else Color(0xff16292a)
    val jade = if (state.night) Color(0xff80daca) else Color(0xff007268)
    var panel by remember(state.url) { mutableIntStateOf(-1) }
    var sliding by remember(state.url,state.index,state.max) { mutableStateOf<Float?>(null) }
    val current = sliding ?: state.page.toFloat()
    MaterialTheme(colorScheme = if (state.night) darkColorScheme(primary = jade,onSurface = ink)
        else lightColorScheme(primary = jade,onSurface = ink)) {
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
                    Row {
                        listOf("目录","亮度","排版","更多").forEachIndexed { n, name ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable {
                                if (n == 0 && state.url.isBlank()) actions(0) else panel = n
                            }.padding(vertical = 5.dp),horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.height(27.dp),contentAlignment = Alignment.Center) {
                                    when(n) {
                                        2 -> Text("Aa",fontSize = 20.sp,fontWeight = FontWeight.Medium)
                                        3 -> Text("•••",fontSize = 17.sp)
                                        else -> Icon(painterResource(if(n==0) R.drawable.ic_toc else R.drawable.ic_brightness),
                                            null,Modifier.size(23.dp))
                                    }
                                }
                                Text(name,fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            if (panel >= 0) {
                fun close() { panel = -1 }
                fun open(n: Int) { close(); actions(n) }
                ModalBottomSheet(onDismissRequest = { close() },containerColor = Color.Transparent,
                    scrimColor = Color(0xff0d2428).copy(.27f),dragHandle = null,
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                    InkPanel(state.night,Modifier.fillMaxWidth().padding(12.dp)) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp,vertical = 12.dp)) {
                            Spacer(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp)
                                .background(ink.copy(.24f),CircleShape))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(listOf("章节目录","阅读亮度","阅读排版","阅读工具")[panel],
                                    Modifier.weight(1f),fontSize = 21.sp,fontWeight = FontWeight.Bold)
                                if (panel == 0) TextButton({ open(0) }) { Text("搜索与书签") }
                                if (panel == 2) TextButton({ open(2) }) { Text("字体与配色") }
                                IconButton({ close() }) {
                                    Icon(painterResource(R.drawable.ic_baseline_close),"关闭",Modifier.size(20.dp))
                                }
                            }
                            when(panel) {
                                0 -> ChapterRows(state) { index ->
                                    close()
                                    if (index != state.index) jump(index)
                                }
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
                                    TextButton({ open(6) }) { Text(if(state.nightTheme) "切换日间模式" else "切换夜间模式") }
                                }
                                2 -> TypographyPanel()
                                3 -> Column(Modifier.verticalScroll(rememberScrollState())) {
                                    listOf(4 to "全文搜索",5 to "自动翻页",7 to "替换规则",3 to "更多设置").forEach { (id,label) ->
                                        Row(Modifier.fillMaxWidth().clickable { open(id) }.padding(vertical = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Text(label,Modifier.weight(1f))
                                            Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(21.dp),tint = jade)
                                        }
                                    }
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
private fun ChapterRows(state: Position, select: (Int) -> Unit) {
    val chapters by produceState<List<BookChapter>?>(null,state.url,state.count) {
        value = withContext(Dispatchers.IO) { appDb.bookChapterDao.getChapterList(state.url) }
    }
    val rows = chapters
    val jade = MaterialTheme.colorScheme.primary
    val ink = LocalContentColor.current
    if (rows == null) LinearProgressIndicator()
    else if (rows.isEmpty()) Text("暂无章节",Modifier.padding(20.dp))
    else {
        val active = remember(rows,state.index) { rows.indexOfFirst { it.index == state.index }.coerceAtLeast(0) }
        val list = rememberLazyListState((active-2).coerceAtLeast(0))
        val scope = rememberCoroutineScope()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("共 ${rows.size} 章",Modifier.weight(1f),color = ink.copy(.65f),fontSize = 14.sp)
            TextButton({ scope.launch { list.scrollToItem((active-2).coerceAtLeast(0)) } }) { Text("定位当前章") }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp),state = list) {
            items(rows) { chapter ->
                val chosen = chapter.index == state.index
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                    .background(if(chosen) jade.copy(.13f) else Color.Transparent)
                    .clickable { select(chapter.index) }.padding(horizontal = 12.dp,vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(chapter.title,Modifier.weight(1f),maxLines = 2,overflow = TextOverflow.Ellipsis,
                        fontSize = 15.sp,color = if(chosen) jade else ink)
                    if(chosen) Text("在读",color = jade,fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun TypographyPanel() {
    var choice by remember { mutableIntStateOf(ReadBookConfig.styleSelect) }
    val jade = MaterialTheme.colorScheme.primary
    Column(Modifier.verticalScroll(rememberScrollState())) {
        val configs = ReadBookConfig.configList
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp),contentPadding = PaddingValues(vertical = 8.dp)) {
            itemsIndexed(configs) { i, config ->
                val paper = runCatching { Color(android.graphics.Color.parseColor(config.curBgStr())) }
                    .getOrDefault(MaterialTheme.colorScheme.surface)
                Box(Modifier.size(54.dp,44.dp).clip(RoundedCornerShape(14.dp)).background(paper)
                    .border(if (choice == i) 2.dp else 1.dp,if(choice == i) jade else jade.copy(.2f),RoundedCornerShape(14.dp))
                    .clickable {
                        if (choice != i) {
                            choice = i
                            ReadBookConfig.styleSelect = i
                            postEvent(EventBus.UP_CONFIG,arrayListOf(1,2,8,5))
                            postEvent(EventBus.UPDATE_READ_ACTION_BAR,true)
                            ReadBookConfig.save()
                        }
                    },contentAlignment = Alignment.Center) {
                    Text(if(config.curBgType() == 0) "文" else "图 ${i+1}",color = Color(config.curTextColor()),fontSize = 17.sp)
                }
            }
        }
        key(choice) {
            StyleControl("字号",ReadBookConfig.textSize,10..54) { ReadBookConfig.textSize = it }
            StyleControl("行距",ReadBookConfig.lineSpacingExtra,0..48) { ReadBookConfig.lineSpacingExtra = it }
            StyleControl("段距",ReadBookConfig.paragraphSpacing,0..50) { ReadBookConfig.paragraphSpacing = it }
        }
    }
}

@Composable
private fun StyleControl(title: String, initial: Int, range: IntRange, applySetting: (Int) -> Unit) {
    var current by remember { mutableIntStateOf(initial) }
    fun save(value: Int) {
        current = value.coerceIn(range)
        applySetting(current)
        postEvent(EventBus.UP_CONFIG,arrayListOf(8,5))
        ReadBookConfig.save()
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
        Text(title,fontSize = 15.sp)
        IconButton({ save(current-1) },enabled = current > range.first) { Text("−",fontSize = 20.sp) }
        InkSlider((current-range.first).toFloat(),range.last-range.first,Modifier.weight(1f),
            change = { current = range.first + it.roundToInt() }) { save(current) }
        IconButton({ save(current+1) },enabled = current < range.last) { Text("＋",fontSize = 20.sp) }
        Text(current.toString(),color = MaterialTheme.colorScheme.primary,fontSize = 14.sp,modifier = Modifier.width(24.dp))
    }
}
