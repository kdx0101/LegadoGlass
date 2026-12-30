package io.legado.app.ui.book.read

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.graphics.ColorUtils
import io.legado.app.R
import io.legado.app.constant.EventBus
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.book.read.config.LetteringControls
import io.legado.app.ui.book.read.config.LetteringProtectionControl
import io.legado.app.ui.book.read.config.PageMeasure
import io.legado.app.ui.main.inkClick
import io.legado.app.utils.getMeanColor
import io.legado.app.utils.postEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun palettePeriod() = when {
    AppConfig.isEInkMode -> "墨水屏"
    AppConfig.isNightTheme -> "夜间"
    else -> "日间"
}

internal fun paletteScopeHint(): String = when {
    ReadingThemes.active == null -> "仅修改当前" + palettePeriod() + "配色"
    ReadingThemes.mode == 1 -> "跟随应用：修改当前阅读主题，同一主题会保留改动"
    ReadingThemes.mode == 2 -> "日夜联动：正在编辑" + palettePeriod() + "主题；同一主题共用改动"
    else -> "独立主题：切换日夜仍使用这套主题"
}

private data class PreviewPaper(val image: Bitmap?, val base: Int)

/** Render the selected paper through the reader's background pipeline and color contrast policy. */
@Composable
internal fun ReadingColorPreview(
    config: ReadBookConfig.Config,
    layout: ReadBookConfig.Config,
    showDecoration: Boolean = layout.inkTitle && layout.titleMode != 2,
    scheme: LetteringScheme = LetteringScheme.decode(config.currentLettering, config.curTextColor(), LetteringPaint.palette()),
    compact: Boolean = false,
    revision: Int = 0
) {
    val palette = LetteringPaint.palette()
    val type = config.curBgType()
    val source = config.curBgStr()
    val alpha = layout.bgAlpha.coerceIn(0, 100)
    val fallback = if (type == 0) runCatching { android.graphics.Color.parseColor(source) }
        .getOrDefault(ReadBookConfig.bgMeanColor) else ReadBookConfig.bgMeanColor
    val paper by produceState<PreviewPaper?>(null, type, source, config.inkBrightness,
        config.inkBlur, config.inkMask, compact, palettePeriod()) {
        value = null
        if (type != 0) {
            val snapshot = config.copy()
            value = withContext(Dispatchers.IO) {
                val bg = snapshot.curBgDrawable(if (compact) 150 else 640, if (compact) 180 else 280)
                val bitmap = (bg as? BitmapDrawable)?.bitmap
                PreviewPaper(bitmap, bitmap?.getMeanColor() ?: (bg as? ColorDrawable)?.color ?: fallback)
            }
        }
    }
    val img = if (type == 0) null else paper?.image
    val base = if (type == 0) fallback else paper?.base ?: fallback
    val protect = config.currentLettering != null && scheme.protect
    fun brush(slot: Int, y: Float): Brush {
        val colors = scheme.colors(slot, palette)
        val stops = colors.mapIndexed { i, raw ->
            val x = if (colors.size == 1) .5f else .18f + .64f * i / colors.lastIndex
            val background = if (img != null && !img.isRecycled) {
                val pixel = img.getPixel((x * (img.width - 1)).toInt(), (y * (img.height - 1)).toInt())
                ColorUtils.compositeColors(ColorUtils.setAlphaComponent(pixel, alpha * 255 / 100), base)
            } else base
            Color(if (protect) HighlightContrast.protect(raw, HighlightContrast.luminance(background), 4.5) else raw)
        }
        return if (stops.size == 1) SolidColor(stops.first()) else Brush.horizontalGradient(stops)
    }
    val shape = RoundedCornerShape(if (compact) 12.dp else 16.dp)
    Box(Modifier.fillMaxWidth().clip(shape).background(Color(base))) {
        img?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(),
            contentScale = ContentScale.FillBounds, alpha = alpha / 100f) }
        Column(Modifier.fillMaxWidth().padding(if (compact) 7.dp else 15.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 7.dp)) {
            Text(if (compact) "山水" else "第一章  舟过青山",
                style = TextStyle(brush = brush(1, .22f), fontSize = if (compact) 12.sp else 19.sp,
                    fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showDecoration) Text("━━ • ━━",
                style = TextStyle(brush = brush(2, .48f), fontSize = if (compact) 8.sp else 11.sp),
                maxLines = 1, overflow = TextOverflow.Clip)
            Text(if (compact) "一叶舟" else "风过竹林，一叶小舟驶入晨雾。",
                style = TextStyle(brush = brush(0, .76f), fontSize = if (compact) 11.sp else 15.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The color tab is intentionally independent of the typography and theme managers. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReaderPalettePanel(open: (Int) -> Unit, onThemes: () -> Unit) {
    var revision by remember { mutableIntStateOf(0) }
    var editing by remember { mutableIntStateOf(-1) }
    var pickingBackground by remember { mutableStateOf(false) }
    val theme = ReadingThemes.active
    val config = remember(revision, theme) { ReadBookConfig.durConfig }
    val layout = ReadBookConfig.config
    val jade = MaterialTheme.colorScheme.primary
    val ink = LocalContentColor.current
    val scheme = LetteringScheme.decode(config.currentLettering, config.curTextColor(), LetteringPaint.palette())
    fun changed(vararg flags: Int) {
        revision++
        ReadBookConfig.save()
        postEvent(EventBus.UP_CONFIG, ArrayList(flags.toList()))
    }
    fun select(index: Int) {
        if (index !in ReadBookConfig.configList.indices) return
        ReadBookConfig.styleSelect = index
        editing = -1
        changed(1, 2, 8, 5, 9, 11)
        postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(config.name.ifBlank { "当前配色" }, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(palettePeriod() + if (theme == null) " · 配色" else " · 阅读主题",
                    color = jade, fontSize = 12.sp)
            }
            if (theme == null) TextButton({ open(2) }) { Text("管理配色") }
            else TextButton(onThemes) { Text("主题管理") }
        }
        ReadingColorPreview(config, layout, showDecoration = (layout.inkTitle && layout.titleMode != 2) || editing == 2,
            scheme = scheme, revision = revision)
        Text(paletteScopeHint(), fontSize = 12.sp, color = ink.copy(.7f))
        if (layout.titleMode == 2) Text("章节标题当前已隐藏，预览仅供配色参考",
            fontSize = 12.sp, color = ink.copy(.68f))
        if (editing >= 0) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ editing = -1 }) { Text("‹ 返回配色") }
                Spacer(Modifier.weight(1f))
                TextButton({ editing = -1 }) { Text("完成") }
            }
            ReaderTabs(listOf("正文", "章节标题", "标题装饰"), editing, Modifier.fillMaxWidth()) { editing = it }
            key(editing) {
                LetteringControls(editing, showPreview = false) { flags -> changed(*flags) }
            }
        } else {
            PaletteCard {
                val names = listOf("正文颜色", "章节标题颜色", "标题装饰颜色")
                names.forEachIndexed { i, name ->
                    val colors = scheme.colors(i, LetteringPaint.palette()).map { Color(it) }
                    val style = scheme.slots[i]
                    val label = when (style.mode) {
                        0 -> if (i == 1) "跟随正文" else "跟随标题"
                        2 -> "渐变"
                        else -> "#" + scheme.colors(i, LetteringPaint.palette()).first().hexRgb()
                    }
                    PaletteColorRow(name, label, colors) { editing = i }
                    HorizontalDivider(color = jade.copy(.13f))
                }
                LetteringProtectionControl(config, scheme) { flags -> changed(*flags) }
                HorizontalDivider(color = jade.copy(.13f))
                val background = if (config.curBgType() == 0) runCatching {
                    android.graphics.Color.parseColor(config.curBgStr())
                }.getOrDefault(ReadBookConfig.bgMeanColor) else ReadBookConfig.bgMeanColor
                PaletteColorRow("背景颜色", if (config.curBgType() == 0) "#" + background.hexRgb() else "图片背景",
                    listOf(Color(background))) { pickingBackground = true }
                HorizontalDivider(color = jade.copy(.13f))
                Row(Modifier.fillMaxWidth().inkClick { open(17) }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("背景图片", Modifier.weight(1f))
                    Text(if (config.curBgType() != 0) "已启用" else "选择图片", color = jade, fontSize = 13.sp)
                    Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(19.dp), tint = jade)
                }
                if (pickingBackground) HighlightPicker(background, { pickingBackground = false }) {
                    config.setCurBg(0, "#" + it.hexRgb())
                    pickingBackground = false
                    changed(1, 9, 6, 11)
                    if (AppConfig.readBarStyleFollowPage) postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
                }
            }
            PaletteBackgroundEffects(config) { flags -> changed(*flags) }
            if (theme == null) {
                Text("快速切换配色", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                val styles = remember(revision) { ReadBookConfig.configList.toList() }
                val selected = ReadBookConfig.styleSelect.coerceIn(0, styles.lastIndex.coerceAtLeast(0))
                val strip = rememberLazyListState(initialFirstVisibleItemIndex = selected)
                LaunchedEffect(selected, styles.size) {
                    if (styles.isNotEmpty() && strip.layoutInfo.visibleItemsInfo.none { it.index == selected })
                        strip.scrollToItem(selected)
                }
                LazyRow(state = strip, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(styles) { i, style ->
                        val shape = RoundedCornerShape(14.dp)
                        Column(Modifier.width(86.dp).clip(shape)
                            .border(if (i == selected) 2.dp else 1.dp,
                                jade.copy(if (i == selected) 1f else .18f), shape)
                            .combinedClickable(onClick = { select(i) }, onLongClick = { select(i); editing = 0 })
                            .padding(5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            ReadingColorPreview(style, if (ReadBookConfig.shareLayout) layout else style,
                                compact = true, revision = revision)
                            Text((if (i == selected) "✓ " else "") + style.name.ifBlank { "配色 " + (i + 1) },
                                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (i == selected) jade else ink.copy(.75f))
                        }
                    }
                }
            }
        }
    }
}

/** Shared picture controls on the color tab and the picture chooser. */
@Composable
internal fun PaletteBackgroundEffects(config: ReadBookConfig.Config, onChanged: (IntArray) -> Unit) {
    if (config.curBgType() == 0) return
    val ink = LocalContentColor.current
    Text("背景效果", fontWeight = FontWeight.Medium, fontSize = 14.sp)
    PaletteCard {
        PageMeasure("不透明度", ReadBookConfig.bgAlpha.coerceIn(0, 100), 100) {
            ReadBookConfig.bgAlpha = it
            onChanged(intArrayOf(3, 9, 6))
        }
        PageMeasure("亮度", config.inkBrightness.coerceIn(50, 150), 150, 50) {
            config.inkBrightness = it
            onChanged(intArrayOf(1, 9, 6))
        }
        PageMeasure("模糊", config.inkBlur.coerceIn(0, 25), 25) {
            config.inkBlur = it
            onChanged(intArrayOf(1, 9, 6))
        }
        PageMeasure("遮罩", config.inkMask.coerceIn(0, 100), 100) {
            config.inkMask = it
            onChanged(intArrayOf(1, 9, 6))
        }
        if (ReadingThemes.active == null && ReadBookConfig.shareLayout) Text("透明度随共用排版设置",
            fontSize = 12.sp, color = ink.copy(.65f))
    }
}

@Composable
private fun PaletteCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary.copy(.055f),
        RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 4.dp), content = content)
}

@Composable
private fun PaletteColorRow(title: String, label: String, colors: List<Color>, onClick: () -> Unit) {
    val jade = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).inkClick(tick = true, action = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), fontSize = 14.sp)
        Text(label, color = jade, fontSize = 12.sp, maxLines = 1)
        Box(Modifier.size(32.dp, 21.dp).clip(CircleShape)
            .background(if (colors.size == 1) SolidColor(colors.first()) else Brush.horizontalGradient(colors))
            .border(1.dp, LocalContentColor.current.copy(.2f), CircleShape))
        Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(18.dp), tint = jade)
    }
}
