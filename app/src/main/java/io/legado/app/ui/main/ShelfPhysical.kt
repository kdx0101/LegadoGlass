package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.help.config.AppConfig
import kotlin.math.abs

/** A continuous ledge: adjacent lazy grid cells draw adjoining segments. */
@Composable
internal fun PhysicalShelfLedge(modifier: Modifier, first: Boolean, last: Boolean,
    material: PhysicalShelfMaterial = PhysicalShelfMaterial.Glass) {
    val eink = AppConfig.isEInkMode
    val dark = isSystemInDarkTheme()
    val jade = Jade
    val paper = Paper
    val ink = Ink
    Canvas(modifier.height(12.dp)) {
        val start = if (first) 5.dp.toPx() else 0f
        val end = if (last) size.width - 5.dp.toPx() else size.width
        val width = (end - start).coerceAtLeast(0f)
        if (width == 0f) return@Canvas
        val lip = size.height * .57f
        // Keep the same measured shelf height for every material. E-ink uses crisp
        // monochrome edges, with no gradients or shadows, regardless of selection.
        if (!eink && material == PhysicalShelfMaterial.Wood) {
            val top = if (dark) Color(0xff78543c) else Color(0xffd4b28a)
            val grain = if (dark) Color(0xffa27b55) else Color(0xffaa7950)
            val face = if (dark) Color(0xff4b3529) else Color(0xff9b6943)
            val depth = size.height * .76f
            drawRect(Brush.verticalGradient(listOf(top, grain, face), startY = 0f, endY = depth),
                Offset(start, 0f), Size(width, depth))
            // Fine horizontal wood grain stays continuous across adjacent book cells.
            listOf(.17f, .34f, .51f).forEachIndexed { i, fraction ->
                val y = depth * fraction
                drawLine(if (i == 1) face.copy(.28f) else top.copy(.48f),
                    Offset(start, y), Offset(end, y), .45.dp.toPx())
            }
            drawRect(Brush.verticalGradient(listOf(face.copy(.28f), Color.Transparent),
                startY = depth, endY = size.height), Offset(start, depth), Size(width, size.height - depth))
            drawLine(top.copy(.8f), Offset(start, .5.dp.toPx()), Offset(end, .5.dp.toPx()), .65.dp.toPx())
            drawLine(face, Offset(start, depth), Offset(end, depth), .7.dp.toPx())
            if (first) drawLine(face, Offset(start, 0f), Offset(start, depth), .65.dp.toPx())
            if (last) drawLine(face, Offset(end, 0f), Offset(end, depth), .65.dp.toPx())
            return@Canvas
        }
        if (!eink && material == PhysicalShelfMaterial.Minimal) {
            val edge = ink.copy(if (dark) .28f else .16f)
            val surface = paper.copy(.94f)
            val depth = 2.dp.toPx()
            drawRect(surface, Offset(start, 0f), Size(width, depth))
            drawLine(edge, Offset(start, depth), Offset(end, depth), .7.dp.toPx())
            if (first) drawLine(edge, Offset(start, 0f), Offset(start, depth), .6.dp.toPx())
            if (last) drawLine(edge, Offset(end, 0f), Offset(end, depth), .6.dp.toPx())
            return@Canvas
        }
        if (!eink) {
            drawRect(Brush.verticalGradient(listOf(jade.copy(.16f), Color.Transparent),
                startY = lip, endY = size.height), topLeft = Offset(start, lip),
                size = Size(width, size.height - lip))
            drawRect(Brush.verticalGradient(listOf(paper.copy(if (dark) .55f else .75f),
                jade.copy(if (dark) .25f else .12f), jade.copy(if (dark) .36f else .29f)),
                startY = 0f, endY = lip), topLeft = Offset(start, 0f), size = Size(width, lip))
        } else drawRect(Color.White, Offset(start, 0f), Size(width, lip))
        drawLine(if (eink) ink else Color.White.copy(if (dark) .24f else .85f),
            Offset(start, .5.dp.toPx()), Offset(end, .5.dp.toPx()), .7.dp.toPx())
        drawLine(if (eink) ink else jade.copy(.5f), Offset(start, lip), Offset(end, lip), .8.dp.toPx())
        if (first) drawLine(if (eink) ink else jade.copy(.35f), Offset(start, 0f), Offset(start, lip), .7.dp.toPx())
        if (last) drawLine(if (eink) ink else jade.copy(.35f), Offset(end, 0f), Offset(end, lip), .7.dp.toPx())
    }
}

/** A single real cover; the depth and pages are lightweight Compose drawing, not another image. */
@Composable
private fun PhysicalVolume(entry: ShelfEntry, modifier: Modifier, badges: Boolean, compact: Boolean) {
    val style = LocalShelf.current
    val eink = AppConfig.isEInkMode
    val dark = isSystemInDarkTheme()
    val jade = Jade
    val ink = Ink
    val paper = Paper
    val book = entry.book
    val radius = (2 + 2 * style[ShelfOption.Radius]).dp
    val shape = RoundedCornerShape(radius)
    val shadow = !eink && style.show(ShelfOption.Shadow)
    val description = buildString {
        append(book.name)
        if (book.author.isNotBlank()) append("，").append(book.author)
        if (style.show(ShelfOption.Unread) && entry.unread > 0) append("，未读 ").append(entry.unread).append(" 章")
        if (style.show(ShelfOption.Updates) && entry.hasUpdates) append("，新增 ").append(entry.updateCount).append(" 章")
        if (style.show(ShelfOption.Progress) && entry.read > 0) append("，阅读进度 ").append(entry.percent)
    }
    BoxWithConstraints(modifier.aspectRatio(.73f)
        .semantics { contentDescription = description }
        .shadow(if (shadow) 5.dp else 0.dp, shape, clip = false)) {
        val spineWidth = maxWidth * .105f
        val rise = maxWidth * .035f
        val base = maxWidth * .025f
        Canvas(Modifier.matchParentSize()) {
            val spine = spineWidth.toPx()
            val top = rise.toPx()
            val bottom = size.height - base.toPx()
            val binding = Path().apply {
                moveTo(0f, top * 1.65f)
                lineTo(spine, top)
                lineTo(spine, bottom)
                lineTo(0f, bottom - top * 1.55f)
                close()
            }
            val pages = Path().apply {
                moveTo(0f, top * 1.65f)
                lineTo(spine * .88f, 0f)
                lineTo(size.width, top)
                lineTo(spine, top)
                close()
            }
            drawPath(pages, if (eink) Color.White else if (dark) Color(0xffb9bab2) else Color(0xfff6f1df))
            drawPath(binding, Brush.horizontalGradient(
                if (eink) listOf(Color.White, Color.White) else listOf(
                    ink.copy(.9f), jade.copy(.74f), ink.copy(.82f)), startX = 0f, endX = spine.coerceAtLeast(1f)))
            drawPath(binding, if (eink) Color.Black else ink.copy(.36f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(.65.dp.toPx()))
            drawLine(if (eink) Color.Black else Color.White.copy(.33f),
                Offset(spine * .3f, top * 1.6f), Offset(spine * .3f, bottom - top), .6.dp.toPx())
            drawLine(if (eink) Color.Black else ink.copy(.3f), Offset(0f, top * 1.65f),
                Offset(spine * .88f, 0f), .6.dp.toPx())
            if (!eink) drawLine(Color(0xffa3a093).copy(.5f), Offset(spine * .25f, top * 1.22f),
                Offset(size.width * .91f, top * .94f), .5.dp.toPx())
        }
        val faceRatio = (maxWidth - spineWidth).value / (maxHeight - rise - base).value.coerceAtLeast(1f)
        Box(Modifier.fillMaxSize().padding(start = spineWidth, top = rise, bottom = base)
            .clip(shape).background(paper).border(.65.dp, if (eink) Color.Black else Color.White.copy(.28f), shape)) {
            Jacket(book.name, book.author, book.getDisplayCover(), book.origin, Modifier.fillMaxWidth(),
                ratio = faceRatio, framed = false)
            if (!eink) Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(
                0f to Color.Black.copy(.35f), .022f to Color.White.copy(.18f),
                .055f to Color.Black.copy(.13f), .105f to Color.Transparent,
                .98f to Color.Transparent, 1f to Color.White.copy(.22f))))
            if (badges) {
                val showUpdate = entry.hasUpdates && style.show(ShelfOption.Updates)
                val showUnread = entry.unread > 0 && style.show(ShelfOption.Unread)
                if (showUpdate || showUnread) {
                    val label = if (showUpdate) {
                        if (compact) "+${shelfBadgeNumber(entry.updateCount,true)}" else "更新 +${shelfBadgeNumber(entry.updateCount,true)}"
                    } else if (compact) shelfBadgeNumber(entry.unread, true) else "未读 ${shelfBadgeNumber(entry.unread,true)}"
                    Text(label, Modifier.align(Alignment.TopEnd).padding(3.dp)
                        .background(if (eink) Color.White else jade.copy(.94f), CircleShape)
                        .border(.6.dp, if (eink) Color.Black else Color.White.copy(.6f), CircleShape)
                        .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 2.dp),
                        color = if (eink) Color.Black else if (dark) paper else Color.White,
                        fontSize = if (compact) 10.sp else 11.sp, lineHeight = 15.sp,
                        fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ShelfFlags(entry, Modifier.align(Alignment.BottomStart).padding(3.dp), compact = compact)
                if (style.show(ShelfOption.Progress) && entry.read > 0)
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(Color.Black.copy(.18f))) {
                        Spacer(Modifier.fillMaxHeight().fillMaxWidth(entry.progress.coerceIn(0f, 1f)).background(jade))
                    }
            }
        }
    }
}

@Composable
internal fun PhysicalShelfCell(entry: ShelfEntry?, column: Int, columns: Int, action: Modifier,
    material: PhysicalShelfMaterial = PhysicalShelfMaterial.Glass) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 3.dp)) {
        // Identical aspect ratio and margins for empty cells, so the final ledge never breaks.
        Box(Modifier.fillMaxWidth().padding(horizontal = if (columns == 4) 7.dp else 11.dp)) {
            if (entry == null) Spacer(Modifier.fillMaxWidth().aspectRatio(.73f))
            else PhysicalVolume(entry, Modifier.fillMaxWidth().then(action), badges = true, compact = columns == 4)
        }
        PhysicalShelfLedge(Modifier.fillMaxWidth(), column == 0, column == columns - 1, material)
    }
}

@Composable
private fun PhysicalShelfHeading(title: String, caption: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(3.dp, 15.dp).background(Jade, CircleShape))
        Text(title, Modifier.weight(1f).padding(start = 7.dp), color = Ink, fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold)
        if (caption) {
            Icon(painterResource(R.drawable.ic_shelf_physical), null, Modifier.size(16.dp), tint = Jade)
            Text("立体书架", Modifier.padding(start = 4.dp), color = Jade, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PhysicalRecentShelf(recent: List<ShelfEntry>, material: PhysicalShelfMaterial, open: (ShelfEntry) -> Unit) {
    val tools = LocalShelfTools.current
    val count = recent.size
    if (count == 0) return
    val order = recent.map { it.book.bookUrl }
    var selectedUrl by rememberSaveable(order.first()) { mutableStateOf(order.first()) }
    val selected = order.indexOf(selectedUrl).coerceAtLeast(0)
    val density = LocalDensity.current
    val threshold = with(density) { 30.dp.toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    val maxShelfWidth = 560.dp
    PhysicalShelfHeading("最近阅读")
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = maxShelfWidth).fillMaxWidth().padding(horizontal = 6.dp)) {
            val width = minOf(maxWidth * (if (count == 1) .35f else .29f), 164.dp)
            val height = width / .73f
            val step = maxWidth * .177f
            Column {
                Box(Modifier.fillMaxWidth().height(height + 6.dp)
                    .draggable(rememberDraggableState { drag += it }, Orientation.Horizontal,
                        enabled = count > 1, onDragStarted = { drag = 0f },
                        onDragStopped = { velocity ->
                            val direction = when {
                                drag <= -threshold || (abs(drag) < threshold && velocity < -450f) -> 1
                                drag >= threshold || (abs(drag) < threshold && velocity > 450f) -> -1
                                else -> 0
                            }
                            if (direction != 0) selectedUrl = order[(selected + direction + count) % count]
                            drag = 0f
                        }), contentAlignment = Alignment.BottomCenter) {
                    recent.forEachIndexed { i, entry ->
                        key(entry.book.bookUrl) {
                            val position = recentVolumeOffset(i, selected, count)
                            val distance = abs(position)
                            val scale = when (distance) { 0 -> 1f; 1 -> .85f; else -> .72f }
                            PhysicalVolume(entry, Modifier.align(Alignment.BottomCenter)
                                .offset(x = step * position.toFloat()).width(width * scale)
                                .zIndex((3 - distance).toFloat())
                                .combinedClickable(role = Role.Button, onClickLabel = "继续阅读",
                                    onLongClickLabel = "书籍操作", onLongClick = { tools.open(entry) },
                                    onClick = { open(entry) }), badges = false, compact = false)
                        }
                    }
                }
                PhysicalShelfLedge(Modifier.fillMaxWidth(), true, true, material)
            }
        }
    }
    if (count > 1) Row(Modifier.fillMaxWidth().padding(vertical = 1.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        recent.forEachIndexed { index, entry ->
            Box(Modifier.size(28.dp, 32.dp).semantics { contentDescription = "选择最近阅读：${entry.book.name}" }
                .clickable(role = Role.Button) { selectedUrl = entry.book.bookUrl }, contentAlignment = Alignment.Center) {
                Spacer(Modifier.size(if (index == selected) 12.dp else 6.dp, 6.dp)
                    .background(Jade.copy(if (index == selected) 1f else .30f), CircleShape))
            }
        }
    }
}

@Composable
internal fun PhysicalShelfHeader(entries: List<ShelfEntry>, recent: List<ShelfEntry>,
    filter: Int, visibleCount: Int, choose: (Int) -> Unit, open: (ShelfEntry) -> Unit) {
    val style = LocalShelf.current
    Column(Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 2.dp)) {
        if (style.show(ShelfOption.Summary)) ShelfSummary(entries)
        if (style.show(ShelfOption.Filters)) {
            ShelfControls(entries, filter, choose)
            ShelfFilterSummary(filter, visibleCount) { choose(0) }
        }
        if (filter == 0 && style.show(ShelfOption.PhysicalRecent) && recent.isNotEmpty())
            PhysicalRecentShelf(recent, physicalShelfMaterial(style[ShelfOption.PhysicalMaterial]), open)
        if (visibleCount > 0) PhysicalShelfHeading(if (filter == 0) "全部书籍" else "筛选结果", caption = true)
    }
}
