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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.ui.book.read.config.LetteringControls
import io.legado.app.ui.book.read.config.LetteringProtectionControl
import io.legado.app.ui.book.read.config.PageMeasure
import io.legado.app.ui.main.inkClick
import io.legado.app.utils.getMeanColor
import io.legado.app.utils.postEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun palettePeriod(period: ReadingColorPeriod = ReadingColorPeriod.current()) = period.label

internal fun paletteScopeHint(period: ReadingColorPeriod = ReadingColorPeriod.current()): String = when {
    ReadingThemes.forPeriod(period) == null -> "正在编辑" + period.label + "配色"
    else -> "正在编辑" + period.label + "配色；背景、文字与图片效果日夜独立"
}

@Composable
internal fun PalettePeriodTabs(period: ReadingColorPeriod, select: (ReadingColorPeriod) -> Unit) {
    if (AppConfig.isEInkMode) return
    ReaderTabs(listOf("日间配色", "夜间配色"), if (period == ReadingColorPeriod.NIGHT) 1 else 0,
        Modifier.fillMaxWidth()) { select(if (it == 1) ReadingColorPeriod.NIGHT else ReadingColorPeriod.DAY) }
}

private data class PreviewPaper(val image: Bitmap?, val base: Int)

/** Render the selected paper through the reader's background pipeline and color contrast policy. */
@Composable
internal fun ReadingColorPreview(
    config: ReadBookConfig.Config,
    layout: ReadBookConfig.Config,
    showDecoration: Boolean = layout.inkTitle && layout.titleMode != 2,
    period: ReadingColorPeriod = ReadingColorPeriod.current(),
    scheme: LetteringScheme = LetteringScheme.decode(config.lettering(period), config.curTextColor(period), LetteringPaint.palette(period)),
    compact: Boolean = false,
    revision: Int = 0
) {
    val palette = LetteringPaint.palette(period)
    val type = config.curBgType(period)
    val source = config.curBgStr(period)
    val alpha = layout.paletteEffects(period).alpha.coerceIn(0, 100)
    val defaultPaper = if (period == ReadingColorPeriod.NIGHT) 0xff102223.toInt() else 0xfff7faf9.toInt()
    val fallback = if (type == 0) runCatching { android.graphics.Color.parseColor(source) }
        .getOrDefault(defaultPaper) else defaultPaper
    val paper by key(period, type, source, config.paletteEffects(period), compact) {
        produceState<PreviewPaper?>(null) {
            if (type != 0) {
                val snapshot = config.copy()
                value = withContext(Dispatchers.IO) {
                    val bg = snapshot.curBgDrawable(if (compact) 150 else 640, if (compact) 180 else 280, period)
                    val bitmap = (bg as? BitmapDrawable)?.bitmap
                    PreviewPaper(bitmap, bitmap?.getMeanColor() ?: (bg as? ColorDrawable)?.color ?: fallback)
                }
            }
        }
    }
    val img = if (type == 0) null else paper?.image
    val base = if (type == 0) fallback else paper?.base ?: fallback
    val protect = config.lettering(period) != null && scheme.protect
    fun protectedColors(slot: Int, y: Float): IntArray {
        val colors = scheme.colors(slot, palette)
        return colors.mapIndexed { i, raw ->
            val x = if (colors.size == 1) .5f else .18f + .64f * i / colors.lastIndex
            val background = if (img != null && !img.isRecycled) {
                val pixel = img.getPixel((x * (img.width - 1)).toInt(), (y * (img.height - 1)).toInt())
                ColorUtils.compositeColors(ColorUtils.setAlphaComponent(pixel, alpha * 255 / 100), base)
            } else base
            if (protect) HighlightContrast.protect(raw, HighlightContrast.luminance(background), 4.5) else raw
        }.toIntArray()
    }
    fun brush(slot: Int, y: Float): Brush {
        val stops = protectedColors(slot, y).map { Color(it) }
        return if (stops.size == 1) SolidColor(stops.first()) else Brush.horizontalGradient(stops)
    }
    val shape = RoundedCornerShape(if (compact) 12.dp else 16.dp)
    Box(Modifier.fillMaxWidth().clip(shape).background(Color(base))) {
        img?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(),
            contentScale = ContentScale.FillBounds, alpha = alpha / 100f) }
        Column(Modifier.fillMaxWidth().padding(if (compact) 7.dp else 15.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 7.dp)) {
            val titleContent: @Composable () -> Unit = {
                Text(if (compact) "山水" else "第一章  舟过青山",
                    style = TextStyle(brush = brush(1, .22f), fontSize = if (compact) 12.sp else 19.sp,
                        fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (showDecoration) {
                TitleDecorationPreview(TitleDecorationStyle.fromId(layout.inkTitleStyle),
                    protectedColors(2, .22f), config.lettering(period) != null,
                    Modifier.fillMaxWidth(), compact = compact, content = titleContent)
            } else titleContent()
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
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    var pickingBackground by remember { mutableStateOf(false) }
    val currentPeriod = ReadingColorPeriod.current()
    var period by rememberSaveable(currentPeriod) { mutableStateOf(currentPeriod) }
    val theme = ReadingThemes.forPeriod(period)
    val config = ReadBookConfig.paletteConfig(period)
    val layout = ReadBookConfig.paletteLayout(period)
    val jade = MaterialTheme.colorScheme.primary
    val ink = LocalContentColor.current
    val scheme = LetteringScheme.decode(config.lettering(period), config.curTextColor(period), LetteringPaint.palette(period))
    fun changed(vararg flags: Int, affectsReader: Boolean = ReadBookConfig.paletteEditAffectsReader(period),
        refreshBar: Boolean = false) {
        revision++
        ReadBookConfig.savePalette(period)
        if (affectsReader && flags.isNotEmpty()) {
            postEvent(EventBus.UP_CONFIG, ArrayList(flags.toList()))
            if (refreshBar) postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
        }
    }
    fun select(index: Int) {
        if (index !in ReadBookConfig.configList.indices) return
        val previousLive = ReadBookConfig.durConfig
        val oldIndex = ReadBookConfig.paletteStyleIndex(period)
        ReadBookConfig.selectPaletteStyle(period, index)
        editing = -1
        pickingBackground = false
        if (index != oldIndex) {
            changed(1, 2, 8, 5, 9, 11,
                affectsReader = previousLive !== ReadBookConfig.durConfig,
                refreshBar = true)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PalettePeriodTabs(period) {
            if (period != it) {
                period = it
                pickingBackground = false
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(config.name.ifBlank { "当前配色" }, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(palettePeriod(period) + if (theme == null) " · 配色" else " · 阅读主题",
                    color = jade, fontSize = 12.sp)
            }
            if (theme == null) TextButton({ open(when (period) {
                ReadingColorPeriod.DAY -> 21
                ReadingColorPeriod.NIGHT -> 22
                ReadingColorPeriod.E_INK -> 2
            }) }) { Text("管理配色") }
            else TextButton(onThemes) { Text("主题管理") }
        }
        ReadingColorPreview(config, layout, showDecoration = (layout.inkTitle && layout.titleMode != 2) || editing == 2,
            period = period, scheme = scheme, revision = revision)
        Text(paletteScopeHint(period) + if (period != currentPeriod) " · 不切换阅读模式" else "",
            fontSize = 12.sp, color = ink.copy(.7f))
        if (layout.titleMode == 2) Text("章节标题当前已隐藏，预览仅供配色参考",
            fontSize = 12.sp, color = ink.copy(.68f))
        // Presets stay quick to reach, even while a lettering editor is expanded.
        if (theme == null) {
            Text("快速切换配色", fontWeight = FontWeight.Medium, fontSize = 14.sp)
            val styles = remember(revision) { ReadBookConfig.configList.toList() }
            val selected = ReadBookConfig.paletteStyleIndex(period).coerceIn(0, styles.lastIndex.coerceAtLeast(0))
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
                            period = period, compact = true, revision = revision)
                        Text((if (i == selected) "✓ " else "") + style.name.ifBlank { "配色 " + (i + 1) },
                            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (i == selected) jade else ink.copy(.75f))
                    }
                }
            }
        }

        Text("文字配色", fontWeight = FontWeight.Medium, fontSize = 14.sp)
        PaletteCard {
            val names = listOf("正文颜色", "章节标题颜色", "标题装饰颜色")
            names.forEachIndexed { i, name ->
                val colors = scheme.colors(i, LetteringPaint.palette(period)).map { Color(it) }
                val style = scheme.slots[i]
                val label = when (style.mode) {
                    0 -> if (i == 1) "跟随正文" else "跟随标题"
                    2 -> "渐变"
                    else -> "#" + scheme.colors(i, LetteringPaint.palette(period)).first().hexRgb()
                }
                val expanded = editing == i
                PaletteColorRow(name, label, colors, expanded = expanded) {
                    editing = if (expanded) -1 else i
                }
                if (expanded) {
                    // Retain the other rows and preview while editing; only one editor is open.
                    key(period, i) {
                        Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LetteringControls(i, showPreview = false, period = period) { flags -> changed(*flags) }
                        }
                    }
                }
                HorizontalDivider(color = jade.copy(.13f))
            }
            LetteringProtectionControl(config, scheme, period) { flags -> changed(*flags) }
        }

        Text("阅读背景", fontWeight = FontWeight.Medium, fontSize = 14.sp)
        PaletteCard {
            val background = if (config.curBgType(period) == 0) runCatching {
                android.graphics.Color.parseColor(config.curBgStr(period))
            }.getOrDefault(ReadBookConfig.bgMeanColor) else ReadBookConfig.bgMeanColor
            PaletteColorRow("背景颜色", if (config.curBgType(period) == 0) "#" + background.hexRgb() else "图片背景",
                listOf(Color(background))) { pickingBackground = true }
            HorizontalDivider(color = jade.copy(.13f))
            Row(Modifier.fillMaxWidth().inkClick { open(when (period) {
                ReadingColorPeriod.DAY -> 18
                ReadingColorPeriod.NIGHT -> 19
                ReadingColorPeriod.E_INK -> 17
            }) }.heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("背景图片", Modifier.weight(1f))
                Text(if (config.curBgType(period) != 0) "已启用" else "选择图片", color = jade, fontSize = 13.sp)
                Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(19.dp), tint = jade)
            }
            if (pickingBackground) HighlightPicker(background, { pickingBackground = false }) {
                config.setCurBg(0, "#" + it.hexRgb(), period)
                pickingBackground = false
                changed(1, 9, 6, 11, refreshBar = AppConfig.readBarStyleFollowPage)
            }
            if (config.curBgType(period) != 0) {
                HorizontalDivider(color = jade.copy(.13f))
                Text("背景效果", Modifier.padding(top = 10.dp), fontSize = 13.sp,
                    fontWeight = FontWeight.Medium)
                PaletteBackgroundEffectControls(config, period) { flags ->
                    changed(*flags, affectsReader = flags.isNotEmpty(),
                        refreshBar = AppConfig.readBarStyleFollowPage)
                }
            }
        }
    }
}

/** Shared picture controls on the color tab and the picture chooser. */
@Composable
internal fun PaletteBackgroundEffects(config: ReadBookConfig.Config,
    period: ReadingColorPeriod = ReadingColorPeriod.current(), revision: Int = 0, onChanged: (IntArray) -> Unit) {
    if (config.curBgType(period) == 0) return
    Text("背景效果", fontWeight = FontWeight.Medium, fontSize = 14.sp)
    PaletteCard {
        PaletteBackgroundEffectControls(config, period, onChanged)
    }
}

@Composable
private fun PaletteBackgroundEffectControls(config: ReadBookConfig.Config, period: ReadingColorPeriod,
    onChanged: (IntArray) -> Unit) {
    val ink = LocalContentColor.current
    val layout = ReadBookConfig.paletteLayout(period)
    // The old original palette may share effects across both modes, or the same
    // layout may provide alpha to both. Inspect the actual visible effects before
    // and after instead of assuming that all inactive edits are isolated.
    fun liveEffects(): ReadBookConfig.Config.BackgroundEffects {
        val live = ReadingColorPeriod.current()
        val visiblePaper = ReadBookConfig.paletteConfig(live).paletteEffects(live)
        return visiblePaper.copy(alpha = ReadBookConfig.paletteLayout(live).paletteEffects(live).alpha)
    }
    fun change(flags: IntArray, mutate: () -> Unit) {
        val before = liveEffects()
        mutate()
        onChanged(if (before != liveEffects()) flags else intArrayOf())
    }
    key(period) {
        PageMeasure("不透明度", layout.paletteEffects(period).alpha.coerceIn(0, 100), 100) {
            change(intArrayOf(3, 9, 6)) {
                layout.setPaletteEffects(period, layout.paletteEffects(period).copy(alpha = it))
            }
        }
        PageMeasure("亮度", config.paletteEffects(period).brightness.coerceIn(50, 150), 150, 50) {
            change(intArrayOf(1, 9, 6)) {
                config.setPaletteEffects(period, config.paletteEffects(period).copy(brightness = it))
            }
        }
        PageMeasure("模糊", config.paletteEffects(period).blur.coerceIn(0, 25), 25) {
            change(intArrayOf(1, 9, 6)) {
                config.setPaletteEffects(period, config.paletteEffects(period).copy(blur = it))
            }
        }
        PageMeasure("遮罩", config.paletteEffects(period).mask.coerceIn(0, 100), 100) {
            change(intArrayOf(1, 9, 6)) {
                config.setPaletteEffects(period, config.paletteEffects(period).copy(mask = it))
            }
        }
    }
    if (ReadingThemes.forPeriod(period) == null && ReadBookConfig.shareLayout) Text("透明度随共用排版设置",
        fontSize = 12.sp, color = ink.copy(.65f))
}

@Composable
private fun PaletteCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary.copy(.055f),
        RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 4.dp), content = content)
}

@Composable
private fun PaletteColorRow(title: String, label: String, colors: List<Color>, expanded: Boolean? = null,
    onClick: () -> Unit) {
    val jade = MaterialTheme.colorScheme.primary
    val state = if (expanded != null) Modifier.semantics { stateDescription = if (expanded) "已展开" else "已收起" }
        else Modifier
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(state).inkClick(tick = true, action = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), fontSize = 14.sp)
        Text(label, color = jade, fontSize = 12.sp, maxLines = 1)
        Box(Modifier.size(32.dp, 21.dp).clip(CircleShape)
            .background(if (colors.size == 1) SolidColor(colors.first()) else Brush.horizontalGradient(colors))
            .border(1.dp, LocalContentColor.current.copy(.2f), CircleShape))
        Icon(painterResource(R.drawable.ic_arrow_right),
            expanded?.let { if (it) "收起" else "展开" },
            Modifier.size(18.dp).rotate(if (expanded == true) 90f else 0f), tint = jade)
    }
}
