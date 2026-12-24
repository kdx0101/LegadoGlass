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
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.*
import io.legado.app.data.entities.Book

internal fun Modifier.shelfFade(top: Dp, bottom: Dp, paper: Color) = drawWithCache {
    val fade = Brush.verticalGradient(
        0f to paper.copy(alpha = 0f), .52f to paper.copy(alpha = .94f), 1f to paper,
        startY = (size.height - (bottom + 102.dp).toPx()).coerceAtLeast(0f),
        endY = size.height
    )
    val status = Brush.verticalGradient(0f to paper, .72f to paper.copy(.95f), 1f to paper.copy(0f),
        endY = (top + 9.dp).toPx())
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
internal fun ShelfListRow(book: Book, first: Boolean, last: Boolean, current: Boolean, action: Modifier) {
    val entry = ShelfEntry(book)
    val top = if (first) 19.dp else 0.dp
    val bottom = if (last) 19.dp else 0.dp
    val unread = book.unread
    val dark = isSystemInDarkTheme()
    val secondary = Ink.copy(.72f)
    val surface = if (dark) Color(0xff192b2c) else Color.White
    // Contiguous lazy rows share one surface, including when only a window of the list is composed.
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)
        .padding(top = if (first) 7.dp else 0.dp)
        .clip(RoundedCornerShape(top,top,bottom,bottom)).background(surface).then(action)
        .padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Jacket(book.name,book.author,book.getDisplayCover(),book.origin,Modifier.width(62.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(book.name,Modifier.weight(1f).padding(end = 7.dp),color = Ink,
                        fontWeight = FontWeight.SemiBold,fontSize = 16.sp,lineHeight = 21.sp,
                        style = androidx.compose.material3.LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
                        maxLines = 2,overflow = TextOverflow.Ellipsis)
                    if (unread > 0) Row(Modifier.background(Jade.copy(.11f), CircleShape)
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
                        if (book.author.isNotBlank()) Text(book.author,Modifier.weight(1f,fill = false),
                            color = secondary,fontSize = 13.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                        if (entry.completed) ListTag("完结") else if (entry.ongoing) ListTag("连载中")
                        if (current && entry.read > 0) ListTag("在读",true)
                    }
                    Text(if (entry.read == 0) "待读" else "已读 ${(book.progress*100).toInt()}%",
                        color = secondary,fontSize = 12.sp,maxLines = 1)
                }
                val info = listOfNotNull(
                    entry.labels.firstOrNull { it != "已完结" && it != "连载中" },
                    if (entry.read > 0) "读至第${entry.read}章" else null,
                    if (entry.total > 0) "共${entry.total}章" else null
                )
                if (info.isNotEmpty()) Text(info.joinToString(" · "),color = secondary,
                    fontSize = 12.sp,lineHeight = 16.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ListTag("最新",true)
                    Text(entry.latest ?: "暂无章节信息",Modifier.weight(1f).padding(start = 7.dp),
                        color = Ink.copy(.9f),fontSize = 13.sp,lineHeight = 18.sp,
                        maxLines = 1,overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (!last) HorizontalDivider(Modifier.padding(start = 76.dp),thickness = 1.dp,color = Ink.copy(.09f))
    }
}
