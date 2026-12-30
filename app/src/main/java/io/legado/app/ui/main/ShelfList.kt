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
        Row(Modifier.fillMaxWidth().padding(vertical = (5 + 4 * densityIndex).dp),
            verticalAlignment = Alignment.CenterVertically) {
            Jacket(book.name,book.author,book.getDisplayCover(),book.origin,Modifier.width((50 + 7 * densityIndex).dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    ShelfFlags(entry,Modifier.padding(end = 4.dp),showFinished = false)
                    ShelfTitle(book.name, 17.sp, 22.sp, Modifier.weight(1f).padding(end = 7.dp))
                    if (style.show(ShelfOption.Unread) && unread > 0) Row(Modifier.background(Jade.copy(.11f), CircleShape)
                        .clearAndSetSemantics { contentDescription = "未读 $unread 章" }
                        .padding(horizontal = 8.dp,vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.size(5.dp).background(Jade.copy(.75f),CircleShape))
                        Text(unread.toString(),Modifier.padding(start = 4.dp),color = Jade,fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,lineHeight = 16.sp,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.weight(1f),verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (style.show(ShelfOption.Author) && book.author.isNotBlank()) Text(book.author,Modifier.weight(1f,fill = false),
                            color = secondary,fontSize = 13.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                        if (style.show(ShelfOption.Labels)) {
                            if (entry.completed && style.show(ShelfOption.Finished)) ListTag("完结") else if (entry.ongoing) ListTag("连载中")
                        }

                    }
                    if (style.show(ShelfOption.Progress) && entry.read == 0) Text("待读",
                        color = secondary,fontSize = 12.sp,maxLines = 1)
                }
                val info = listOfNotNull(
                    if (!style.show(ShelfOption.Labels)) null else entry.labels.firstOrNull { it != "已完结" && it != "连载中" },
                    book.wordCount?.trim()?.takeIf { it.any(Char::isDigit) }?.let { if (it.endsWith("字")) it else "${it}字" },
                    if (entry.total > 0) "共${entry.total}章" else null
                )
                if (densityIndex == 2 && info.isNotEmpty()) Text(info.joinToString(" · "),color = secondary,
                    fontSize = 12.sp,lineHeight = 16.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                if (style.show(ShelfOption.Progress) && entry.read > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    if (reading) ListTag("在读", true)
                    Text(entry.endLabel ?: "读至第${entry.read}章",Modifier.padding(start = if (reading) 6.dp else 0.dp),color = Jade,fontSize = 12.sp,lineHeight = 16.sp)
                    ReadTrack(entry,Modifier.padding(start = 9.dp).weight(1f).height(3.dp))
                    Text(entry.percent, Modifier.padding(start = 7.dp), color = Jade, fontSize = 12.sp)
                }
                if (style.show(ShelfOption.Latest) || (style.show(ShelfOption.Updates) && entry.hasUpdates)) Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .combinedClickable(onClickLabel = "定位最新章", onClick = { tools.latest(book) },
                            onLongClick = { tools.open(entry) }).heightIn(min = 32.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (style.show(ShelfOption.Updates) && entry.hasUpdates) ChapterUpdateBadge(entry.updateCount) else ListTag("最新",true)
                    if (style.show(ShelfOption.Latest)) Text(entry.latest ?: "暂无章节信息",Modifier.weight(1f).padding(start = 7.dp),
                        color = Ink,fontSize = 13.5.sp,lineHeight = 19.sp,
                        maxLines = 1,overflow = TextOverflow.Ellipsis)
                }
                if (style.show(ShelfOption.Source) && book.originName.isNotBlank())
                    Text(book.originName,color = secondary,fontSize = 12.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                if (style.show(ShelfOption.Time) && book.latestChapterTime > 0) {
                    val stamp = androidx.compose.runtime.remember(book.latestChapterTime) {
                        java.text.SimpleDateFormat("MM-dd HH:mm",java.util.Locale.CHINA)
                            .format(java.util.Date(book.latestChapterTime))
                    }
                    Text("更新于 $stamp",color = secondary,fontSize = 11.sp,lineHeight = 14.sp)
                }
            }
        }
        if (!last) HorizontalDivider(Modifier.padding(start = (64 + 7 * densityIndex).dp),
            thickness = if (eink) 1.dp else .6.dp, color = Ink.copy(if (eink) .5f else .075f))
    }
}
