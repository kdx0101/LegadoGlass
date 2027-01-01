package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

internal fun Modifier.shelfFade(top: Dp, bottom: Dp, paper: Color) = drawWithCache {
    val fade = Brush.verticalGradient(
        0f to paper.copy(alpha = 0f), .52f to paper.copy(alpha = .94f), 1f to paper,
        startY = (size.height - (bottom + (PRIMARY_DOCK_OCCUPIED + 28).dp).toPx()).coerceAtLeast(0f),
        endY = size.height
    )
    // Keep scrolling text fully hidden behind the system icons, then fade below the inset.
    val status = Brush.verticalGradient(listOf(paper, paper.copy(0f)),
        startY = top.toPx(), endY = (top + 16.dp).toPx())
    onDrawWithContent {
        drawContent()
        if (top > 0.dp) drawRect(status)
        drawRect(fade)
    }
}

@Composable
private fun ListTag(label: String, accent: Boolean = false) {
    Text(label, Modifier.background(if (accent) Jade.copy(.12f) else Ink.copy(.065f),
        RoundedCornerShape(6.dp)).padding(horizontal = 6.dp,vertical = 2.dp),
        color = if (accent) Jade else Ink.copy(.74f),fontSize = 11.sp,lineHeight = 14.sp,maxLines = 1)
}

@Composable
internal fun ShelfListRow(entry: ShelfEntry, first: Boolean, last: Boolean, current: Boolean, action: Modifier) {
    val book = entry.book
    val top = if (first) 19.dp else 0.dp
    val bottom = if (last) 19.dp else 0.dp
    val style = LocalShelf.current
    val densityIndex = style[ShelfOption.Density]
    val compact = densityIndex == 0
    val spacious = densityIndex == 2
    val unread = entry.unread
    val dark = isSystemInDarkTheme()
    val reading = current && entry.read > 0
    val eink = io.legado.app.help.config.AppConfig.isEInkMode
    val tools = LocalShelfTools.current
    val secondary = if (eink) Ink else Ink.copy(.74f)
    val surface = if (dark && !eink) Color(InkThemes.darkColors.glass) else Color.White
    // Contiguous lazy rows share one surface, including when only a window of the list is composed.
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)
        .padding(top = if (first) 7.dp else 0.dp)
        .clip(RoundedCornerShape(top,top,bottom,bottom)).background(surface)
        .background(Brush.horizontalGradient(listOf(
            Jade.copy(if (reading && !eink) .10f else 0f), Jade.copy(if (reading && !eink) .025f else 0f)))).then(action)
        .padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = (4 + 5 * densityIndex).dp),
            verticalAlignment = Alignment.CenterVertically) {
            ShelfJacket(book,Modifier.width((46 + 9 * densityIndex).dp))
            Spacer(Modifier.width(if (compact) 10.dp else 14.dp))
            Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy((2 + 2 * densityIndex).dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    ShelfFlags(entry,Modifier.padding(end = 4.dp),showFinished = false,compact = compact)
                    ShelfTitle(book.name, (16 + densityIndex).sp, (20 + densityIndex * 2).sp, Modifier.weight(1f).padding(end = 7.dp))
                    if (style.show(ShelfOption.Unread) && unread > 0) Row(Modifier.background(Jade.copy(.11f), CircleShape)
                        .clearAndSetSemantics { contentDescription = "未读 $unread 章" }
                        .padding(horizontal = 8.dp,vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.size(5.dp).background(Jade.copy(.75f),CircleShape))
                        Text(shelfBadgeNumber(unread, compact),Modifier.padding(start = 4.dp),color = Jade,fontSize = if (compact) 11.sp else 13.sp,
                            fontWeight = FontWeight.SemiBold,lineHeight = 16.sp,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                    }
                }
                val showAuthor = style.show(ShelfOption.Author) && book.author.isNotBlank()
                val showStatus = style.show(ShelfOption.Labels) && (entry.ongoing || entry.completed && style.show(ShelfOption.Finished))
                val progressLabel = if (style.show(ShelfOption.Progress)) when {
                    entry.read == 0 -> "待读"
                    compact -> entry.endLabel ?: entry.percent
                    else -> null
                } else null
                if (showAuthor || showStatus || progressLabel != null) Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.weight(1f),verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (style.show(ShelfOption.Author) && book.author.isNotBlank()) Text(book.author,Modifier.weight(1f,fill = false),
                            color = secondary,fontSize = 13.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                        if (style.show(ShelfOption.Labels)) {
                            if (entry.completed && style.show(ShelfOption.Finished)) ListTag("完结") else if (entry.ongoing) ListTag("连载中")
                        }

                    }
                    if (progressLabel != null) Text(progressLabel,
                        color = if (compact && entry.read > 0) Jade else secondary,fontSize = 12.sp,maxLines = 1)
                }
                val info = listOfNotNull(
                    if (!style.show(ShelfOption.Labels)) null else entry.labels.firstOrNull { it != "已完结" && it != "连载中" },
                    book.wordCount?.trim()?.takeIf { it.any(Char::isDigit) }?.let { if (it.endsWith("字")) it else "${it}字" },
                    if (entry.total > 0) "共${entry.total}章" else null
                )
                if (spacious && info.isNotEmpty()) Text(info.joinToString(" · "),color = secondary,
                    fontSize = 12.sp,lineHeight = 16.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                if (compact && style.show(ShelfOption.Progress) && entry.read > 0) {
                    ReadTrack(entry, Modifier.fillMaxWidth().height(3.dp))
                }
                if (!compact && style.show(ShelfOption.Progress) && entry.read > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    if (reading && !compact) ListTag("在读", true)
                    val chapter = book.durChapterTitle?.takeIf { it.any(Char::isLetterOrDigit) }
                    Text(entry.endLabel ?: if (spacious && chapter != null) "读至 $chapter" else "读至第${entry.read}章",
                        Modifier.weight(1f, fill = false).padding(start = if (reading && !compact) 6.dp else 0.dp),
                        color = Jade,fontSize = 12.sp,lineHeight = 16.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                    ReadTrack(entry,Modifier.padding(start = 9.dp).weight(1f).height(3.dp))
                    Text(entry.percent, Modifier.padding(start = 7.dp), color = Jade, fontSize = 12.sp)
                }
                if (style.show(ShelfOption.Latest) || (style.show(ShelfOption.Updates) && entry.hasUpdates)) Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .then(if (entry.supportsDirectory) Modifier.combinedClickable(onClickLabel = "定位最新章", onClick = { tools.latest(book) },
                            onLongClick = { tools.open(entry) }) else Modifier).heightIn(min = if (compact) 28.dp else 36.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (style.show(ShelfOption.Updates) && entry.hasUpdates) ChapterUpdateBadge(entry.updateCount) else ListTag("最新",true)
                    if (style.show(ShelfOption.Latest)) Text(entry.latest ?: "暂无章节信息",Modifier.weight(1f).padding(start = 7.dp),
                        color = Ink,fontSize = 13.5.sp,lineHeight = 19.sp,
                        maxLines = 1,overflow = TextOverflow.Ellipsis)
                }
                val source = book.originName.takeIf { style.show(ShelfOption.Source) && it.isNotBlank() }
                val detection = if (style.show(ShelfOption.Time) && entry.online && book.latestChapterTime > 0) {
                    val stamp = androidx.compose.runtime.remember(book.latestChapterTime) {
                        java.text.SimpleDateFormat("MM-dd HH:mm",java.util.Locale.CHINA)
                            .format(java.util.Date(book.latestChapterTime))
                    }
                    "检出新章 $stamp"
                } else null
                val meta = listOfNotNull(source, detection)
                if (meta.isNotEmpty()) Text(meta.joinToString(" · "), color = secondary,
                    fontSize = if (compact) 11.sp else 12.sp, lineHeight = 15.sp,
                    maxLines = if (spacious) 2 else 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!last) HorizontalDivider(Modifier.padding(start = (56 + 9 * densityIndex).dp),
            thickness = if (eink) 1.dp else .6.dp, color = Ink.copy(if (eink) .5f else .075f))
    }
}
