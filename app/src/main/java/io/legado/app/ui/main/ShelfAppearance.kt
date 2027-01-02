package io.legado.app.ui.main

import android.content.SharedPreferences
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.legado.app.R

internal enum class ShelfOption(val title: String, val initial: Int = 1, vararg val choices: String) {
    Recent("最近阅读卡片（网格、列表）"), Summary("书架汇总"), Filters("状态筛选栏"),
    Unread("未读章节数"), Updates("章节更新标识"), Progress("阅读进度"),
    Finished("完结标识"), Cached("已缓存标识",0),
    Columns("每行数量",0,"3 本","4 本","5 本"), Lines("书名行数",1,"1 行","2 行"), GridCoverOnly("仅封面",0),
    Radius("封面圆角",1,"小","标准","大"), Shadow("封面阴影"),
    Density("列表密度",1,"紧凑","标准","宽松"), ListSwipe("左滑快捷操作",0,"置顶＋移组","置顶＋更多","移组＋更多"), Author("作者"), Latest("最新章节"),
    Labels("书籍标签"), Time("新章检测时间"), Source("书源名称",0),
    Angle("倾斜角度",1,"25°","42°","55°"), Size("封面大小",1,"小","标准","大"),
    Depth("景深效果"), CarouselBinding("立体书封细节"), Motion("滑动动画"), Card("底部信息卡"),
    PhysicalColumns("每层书籍数量",0,"3 本","4 本"), PhysicalRecent("顶部最近阅读"), PhysicalMaterial("层板材质",0,"水墨玻璃","古木","极简"),
    PhysicalBinding("书封样式",0,"精装硬壳","柔面平装","水墨古籍"), PhysicalTitle("层板下方书名"),
    PhysicalProgress("层板下方进度",0), GroupedSpines("分组展示",0,"封面","书脊","书夹")
}

internal class ShelfStyle(private val prefs: SharedPreferences) {
    private val values = mutableStateMapOf<ShelfOption,Int>()
    operator fun get(option: ShelfOption) = values[option]
        ?: prefs.getInt("style_${option.name}",option.initial).coerceIn(0,maxOf(1,option.choices.lastIndex))
    fun show(option: ShelfOption) = get(option) == 1
    fun set(option: ShelfOption, value: Int) {
        values[option] = value
        prefs.edit().putInt("style_${option.name}",value).apply()
    }
}

internal val LocalShelf = staticCompositionLocalOf<ShelfStyle> { error("Missing shelf style") }

private enum class StyleSection(val title: String, val icon: Int, val detail: String, val options: List<ShelfOption>) {
    Common("通用设置",R.drawable.ic_settings,"阅读卡片、筛选、角标与书籍信息",listOf(
        ShelfOption.Recent,ShelfOption.Summary,ShelfOption.Filters,ShelfOption.Unread,ShelfOption.Updates,ShelfOption.Progress,
        ShelfOption.Finished,ShelfOption.Cached,ShelfOption.Author,ShelfOption.Latest,ShelfOption.Labels,
        ShelfOption.Time,ShelfOption.Source,ShelfOption.Radius,ShelfOption.Shadow)),
    Grid("网格",R.drawable.ic_shelf_grid,"列数与书名行数",listOf(
        ShelfOption.Columns,ShelfOption.Lines,ShelfOption.GridCoverOnly)),
    ListMode("列表",R.drawable.ic_shelf_list,"紧凑、标准与宽松",listOf(
        ShelfOption.Density,ShelfOption.ListSwipe)),
    Carousel("3D 轮播",R.drawable.ic_shelf_depth,"角度、景深与动画",listOf(
        ShelfOption.Angle,ShelfOption.Size,ShelfOption.Depth,ShelfOption.CarouselBinding,ShelfOption.Motion,ShelfOption.Card)),
    Physical("立体书架",R.drawable.ic_shelf_physical,"立体书脊、个性层板与独立列数",listOf(
        ShelfOption.PhysicalColumns,ShelfOption.PhysicalRecent,ShelfOption.PhysicalMaterial,ShelfOption.PhysicalBinding,
        ShelfOption.PhysicalTitle,ShelfOption.PhysicalProgress)),
    Grouped("分组书架",R.drawable.ic_groups,"封面、书脊与书夹",listOf(ShelfOption.GroupedSpines))
}

@Composable
private fun ShelfCardRow(title: String, icon: Int, detail: String? = null, action: () -> Unit) {
    val shape = RoundedCornerShape(17.dp)
    val night = isSystemInDarkTheme()
    Row(Modifier.fillMaxWidth().clip(shape)
        .background(if (night) Jade.copy(.09f) else Color.White.copy(.66f))
        .border(.7.dp,if (night) Jade.copy(.14f) else Color.White.copy(.86f),shape)
        .inkClick(true,action).heightIn(min = 55.dp).padding(horizontal = 15.dp,vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(icon),null,Modifier.size(22.dp),tint = Jade)
        Column(Modifier.weight(1f)) {
            Text(title,color = Ink,fontSize = 16.sp,fontWeight = FontWeight.Medium)
            if (detail != null) Text(detail,Modifier.padding(top = 3.dp),fontSize = 13.sp,color = Ink.copy(.65f))
        }
        Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(16.dp),tint = Ink.copy(.5f))
    }
}

@Composable
private fun ShelfSample(section: StyleSection, style: ShelfStyle, previewGroups: List<GroupedShelfSection>) {
    val radius = listOf(3, 6, 9)[style[ShelfOption.Radius]].dp
    val paper = Jade.copy(.075f)
    @Composable fun cover(modifier: Modifier) {
        Box(modifier.aspectRatio(.72f).background(Jade.copy(.22f), RoundedCornerShape(radius)),
            contentAlignment = Alignment.Center) {
            Text("墨舟", color = Jade, fontSize = 11.sp, maxLines = 1)
        }
    }
    Row(Modifier.fillMaxWidth().background(paper, RoundedCornerShape(16.dp)).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        when (section) {
            StyleSection.Grid -> repeat(3 + style[ShelfOption.Columns]) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    cover(Modifier.widthIn(max = 52.dp).fillMaxWidth())
                    if (!style.show(ShelfOption.GridCoverOnly)) Text("山间行舟记", fontSize = 11.sp, lineHeight = 15.sp, color = Ink,
                        maxLines = 1 + style[ShelfOption.Lines], overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            StyleSection.ListMode -> {
                cover(Modifier.width((38 + 6 * style[ShelfOption.Density]).dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy((2 + style[ShelfOption.Density] * 2).dp)) {
                    Text("山间行舟记", color = Ink)
                    if (style.show(ShelfOption.Author) ||
                        style.show(ShelfOption.Progress) && style[ShelfOption.Density] == 0) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (style.show(ShelfOption.Author)) Text("墨舟", Modifier.weight(1f), color = Jade, fontSize = 12.sp)
                        else Spacer(Modifier.weight(1f))
                        if (style.show(ShelfOption.Progress) && style[ShelfOption.Density] == 0)
                            Text("68%", color = Jade, fontSize = 12.sp)
                    }
                    if (style.show(ShelfOption.Progress) && style[ShelfOption.Density] > 0)
                        Text("读至第八章 · 68%", color = Jade, fontSize = 12.sp)
                    if (style[ShelfOption.Density] == 2) Text("古典 · 共12章", color = Ink.copy(.65f), fontSize = 11.sp)
                    if (style.show(ShelfOption.Latest)) Text("最新 · 第十二章 雾里行舟", color = Ink.copy(.72f), fontSize = 12.sp)
                }
            }
            StyleSection.Carousel -> {
                val angle = listOf(25f, 42f, 55f)[style[ShelfOption.Angle]]
                for (i in -1..1) cover(Modifier.width((44 + 8 * style[ShelfOption.Size]).dp).graphicsLayer {
                    rotationY = -i * angle
                    scaleX = if (i == 0) 1f else .84f
                    scaleY = scaleX
                    alpha = if (i != 0 && style.show(ShelfOption.Depth)) .62f else 1f
                })
            }
            StyleSection.Physical -> Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom) {
                    repeat(3 + style[ShelfOption.PhysicalColumns]) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                            PhysicalBookFrame("墨舟", "sample-$it", Modifier.widthIn(max = 70.dp).fillMaxWidth(),
                                style, physicalBookBinding(style[ShelfOption.PhysicalBinding]),
                                cover = { ratio ->
                                    Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(Jade.copy(.22f)),
                                        contentAlignment = Alignment.Center) {
                                        Text("墨舟", color = Jade, fontSize = 11.sp, maxLines = 1)
                                    }
                                })
                        }
                    }
                }
                PhysicalShelfLedge(Modifier.fillMaxWidth(), true, true,
                    physicalShelfMaterial(style[ShelfOption.PhysicalMaterial]))
                Row(Modifier.fillMaxWidth()) {
                    repeat(3 + style[ShelfOption.PhysicalColumns]) {
                        PhysicalShelfCaption("山间行舟记", "68%", 8, style, Modifier.weight(1f))
                    }
                }
            }
            StyleSection.Grouped -> CompositionLocalProvider(LocalShelf provides style) {
                Column(Modifier.fillMaxWidth()) {
                    val first = previewGroups.firstOrNull()
                    if (first == null) Text("书架中有书籍后即可预览实际分组", color = Ink.copy(.7f),
                        fontSize = 13.sp, modifier = Modifier.padding(10.dp))
                    else if (style[ShelfOption.GroupedSpines] == 2) Row(Modifier.fillMaxWidth()) {
                        previewGroups.take(2).forEach { group ->
                            Box(Modifier.weight(1f)) { GroupedFolderCard(group, {}, {}, interactive = false) }
                        }
                        if (previewGroups.size == 1) Spacer(Modifier.weight(1f))
                    } else {
                        Text("${first.title} · ${first.books.size} 本", color = Ink, fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        val spines = style[ShelfOption.GroupedSpines] == 1
                        val columns = groupedShelfColumns(spines, androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp)
                        Row(Modifier.fillMaxWidth()) {
                            repeat(columns) { i ->
                                Box(Modifier.weight(1f)) {
                                    if (spines) GroupedSpineCell(first.books.getOrNull(i), i, columns, Modifier)
                                    else PhysicalShelfCell(first.books.getOrNull(i), i, columns, Modifier)
                                }
                            }
                        }
                    }
                }
            }
            StyleSection.Common -> Unit
        }
    }
}

@Composable
internal fun ShelfAppearance(style: ShelfStyle, activeMode: String? = null,
    previewGroups: List<GroupedShelfSection> = emptyList(),
    onGroupPresentation: (Int) -> Unit = { style.set(ShelfOption.GroupedSpines, it) },
    close: () -> Unit) {
    val active = when (activeMode) {
        "grid" -> StyleSection.Grid
        "list" -> StyleSection.ListMode
        "carousel" -> StyleSection.Carousel
        "physical" -> StyleSection.Physical
        "grouped" -> StyleSection.Grouped
        else -> null
    }
    var section by androidx.compose.runtime.saveable.rememberSaveable(activeMode) { mutableStateOf(active) }
    InkSheet(close) {
        val current = section
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (current != null) Box(Modifier.size(44.dp).inkClick(true) { section = if (current == StyleSection.Common) active else null },
                contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_arrow_back),"返回书架样式",Modifier.size(21.dp),tint = Jade)
            }
            Text(current?.title ?: "书架样式",Modifier.weight(1f).padding(end = 8.dp),fontSize = 20.sp,color = Ink,fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            InkDoneButton(close)
        }
        key(current) {
            Column(Modifier.fillMaxWidth().weight(1f,false).verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current != null && current != StyleSection.Common) {
                    ShelfSample(current, style, previewGroups)
                    ShelfCardRow("通用外观",R.drawable.ic_settings,"封面、角标、书籍信息") { section = StyleSection.Common }
                }
                if (current == null) {
                    StyleSection.values().forEach { item ->
                        ShelfCardRow(item.title,item.icon,item.detail) { section = item }
                    }
                } else {
                    if (current == StyleSection.Grouped) Text(
                        "封面每层 3 本；书脊数量随屏幕宽度变化；书夹每行两组。可直接预览实际分组。",
                        Modifier.padding(vertical = 5.dp), color = Ink.copy(.75f), fontSize = 13.sp)
                    current.options.forEach { option ->
                        if (current == StyleSection.Grid && option == ShelfOption.Lines && style.show(ShelfOption.GridCoverOnly))
                            return@forEach
                        val toggle = option.choices.isEmpty()
                        val selected = style[option]
                        fun select(value: Int) {
                            if (option == ShelfOption.GroupedSpines) onGroupPresentation(value)
                            else style.set(option, value)
                        }
                        @Composable fun picks(modifier: Modifier = Modifier, spread: Boolean = false) {
                            Row(modifier.background(Jade.copy(.09f),CircleShape).padding(3.dp)) {
                                option.choices.forEachIndexed { i, label ->
                                    Box((if (spread) Modifier.weight(1f) else Modifier)
                                        .background(Jade.copy(if (i == selected) .19f else 0f),CircleShape)
                                        .inkClick(true) { select(i) }.heightIn(min = 40.dp)
                                        .padding(horizontal = if (spread) 4.dp else 9.dp,vertical = 7.dp),
                                        contentAlignment = Alignment.Center) {
                                        Text(label,fontSize = 13.sp,color = if (i == selected) Jade else Ink.copy(.72f),
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                        if (!toggle && option.choices.sumOf { it.length } > 10) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(option.title,color = Ink,fontSize = 15.sp)
                                picks(Modifier.fillMaxWidth(), spread = true)
                            }
                        } else Row(Modifier.fillMaxWidth().heightIn(min = 50.dp)
                            .then(if (toggle) Modifier.inkClick(true) { select(1-selected) } else Modifier),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(option.title,Modifier.weight(1f),color = Ink,fontSize = 15.sp)
                            if (toggle) InkToggle(selected == 1) else picks()
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ShelfImport(close: () -> Unit, local: () -> Unit, scan: () -> Unit, remote: () -> Unit,
    addUrl: (String) -> Unit) {
    var showUrl by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val link = input.trim()
    val uri = remember(link) { runCatching { android.net.Uri.parse(link.substringBefore(",{")) }.getOrNull() }
    val scheme = uri?.scheme
    val valid = (scheme.equals("http", true) || scheme.equals("https", true)) && !uri?.host.isNullOrBlank()
    InkSheet({ if (showUrl) showUrl = false else close() }) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (!showUrl) {
                Text("书籍导入",Modifier.padding(bottom = 6.dp),color = Ink,fontSize = 20.sp,fontWeight = FontWeight.Bold)
                ShelfCardRow("本地书籍",R.drawable.ic_folder_outline,"浏览文件，选择一本或多本书") { close(); local() }
                ShelfCardRow("扫描文件夹",R.drawable.ic_search,"选择目录，查找其中及子目录中的书籍") { close(); scan() }
                ShelfCardRow("远程书籍",R.drawable.ic_outline_cloud_24,"从远程服务器浏览并导入") { close(); remote() }
                ShelfCardRow("小说网址",R.drawable.ic_web_outline,"粘贴详情页网址，自动匹配已导入的书源") { showUrl = true }
            } else {
                Text("通过网址添加", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("需要已导入且启用的对应网站书源。", color = Ink.copy(.7f), fontSize = 13.sp)
                InkInput(input, "小说详情网址", lines = 3) { input = it }
                if (input.isNotBlank() && !valid) Text("请填写完整的 HTTP 或 HTTPS 网址", color = MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton({ showUrl = false }) { Text("返回") }
                    Button({ close(); addUrl(link) }, enabled = valid) { Text("匹配书源") }
                }
            }
        }
    }
}

@Composable
internal fun ShelfPopup(close: () -> Unit, manage: () -> Unit, groups: () -> Unit,
    importFile: () -> Unit, cache: () -> Unit, appearance: () -> Unit, order: String, sort: () -> Unit) {
    Popup(Alignment.TopEnd, IntOffset(0,with(LocalDensity.current) { 48.dp.roundToPx() }),
        onDismissRequest = close, properties = PopupProperties(focusable = true)) {
        val reveal = remember { Animatable(if (InkAppearance.motionEnabled) 0f else 1f) }
        LaunchedEffect(Unit) { reveal.animateTo(1f,tween(170)) }
        InkPanel(isSystemInDarkTheme(), Modifier.width(254.dp).padding(6.dp).graphicsLayer {
            transformOrigin = TransformOrigin(1f,0f)
            alpha = reveal.value
            scaleX = .92f + .08f * alpha
            scaleY = scaleX
        }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                ShelfCardRow("书籍管理",R.drawable.ic_lake_open_book) { close(); manage() }
                ShelfCardRow("分组管理",R.drawable.ic_groups) { close(); groups() }
                ShelfCardRow("书架排序",R.drawable.ic_shelf_list, order) { close(); sort() }
                ShelfCardRow("书籍导入",R.drawable.ic_folder_outline) { close(); importFile() }
                ShelfCardRow("批量缓存",R.drawable.ic_download_line) { close(); cache() }
                ShelfCardRow("书架样式",R.drawable.ic_settings) { close(); appearance() }
            }
        }
    }
}
