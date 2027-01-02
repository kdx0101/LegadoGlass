package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.help.config.AppConfig

private val bindingColors = listOf(
    Color(0xff345b57), Color(0xff4f5e73), Color(0xff78554a), Color(0xff526b50),
    Color(0xff655773), Color(0xff715f46), Color(0xff315969), Color(0xff5d605d)
)

/** All cells on a page use the same height. No cover image is loaded in spine mode. */
@Composable
internal fun GroupedSpineCell(entry: ShelfEntry?, column: Int, columns: Int, action: Modifier) {
    val screen = LocalConfiguration.current.screenWidthDp
    val height = ((screen.toFloat() / columns.coerceAtLeast(1) - 4f) * 3.6f).coerceIn(118f, 190f).dp
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 3.dp)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
            if (entry == null) Spacer(Modifier.fillMaxWidth().height(height))
            else ShelfSpine(entry, Modifier.fillMaxWidth().height(height).then(action))
        }
        PhysicalShelfLedge(Modifier.fillMaxWidth(), column == 0, column == columns - 1)
    }
}

@Composable
private fun ShelfSpine(entry: ShelfEntry, modifier: Modifier) {
    val book = entry.book
    val style = LocalShelf.current
    val eink = AppConfig.isEInkMode
    val dark = isSystemInDarkTheme()
    val base = bindingColors[(book.bookUrl.hashCode() and Int.MAX_VALUE) % bindingColors.size]
    val binding = if (eink) Color.White else lerp(base, if (dark) Color.Black else Jade, if (dark) .20f else .12f)
    val lightInk = if (eink) Color.Black else Color(0xfffaf4e5)
    val shape = RoundedCornerShape((2 + style[ShelfOption.Radius]).dp)
    val shadow = !eink && style.show(ShelfOption.Shadow)
    val unread = entry.unread
    val update = entry.hasUpdates && style.show(ShelfOption.Updates)
    val badge = when {
        update -> "+${shelfBadgeNumber(entry.updateCount,true)}"
        unread > 0 && style.show(ShelfOption.Unread) -> shelfBadgeNumber(unread,true)
        else -> null
    }
    val description = buildString {
        append(book.name)
        if (book.author.isNotBlank()) append("，").append(book.author)
        if (update) append("，新增 ").append(entry.updateCount).append(" 章")
        if (unread > 0 && style.show(ShelfOption.Unread)) append("，未读 ").append(unread).append(" 章")
        if (style.show(ShelfOption.Progress) && entry.read > 0) append("，阅读进度 ").append(entry.percent)
    }
    val title = remember(book.name) { verticalSpineTitle(book.name) }
    Box(modifier.semantics { contentDescription = description }
        .shadow(if (shadow) 3.dp else 0.dp, shape, clip = false).clip(shape)
        .background(Brush.horizontalGradient(
            if (eink) listOf(Color.White, Color.White) else listOf(
                lerp(binding, Color.Black, .48f), lerp(binding, Color.White, .13f),
                binding, lerp(binding, Color.Black, .30f))))
        .border(.65.dp, if (eink) Color.Black else Color.White.copy(.28f), shape)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.fillMaxWidth(.65f).height(.8.dp).background(lightInk.copy(.55f)))
            if (badge != null) Text(badge, Modifier.padding(top = 3.dp)
                .background(if (eink) Color.White else Color.Black.copy(.23f), CircleShape)
                .padding(horizontal = 3.dp, vertical = 1.dp),
                color = lightInk, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else ShelfFlags(entry, Modifier.padding(top = 3.dp), compact = true)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 3.dp),
                contentAlignment = Alignment.Center) {
                val lineCount = (maxHeight.value / (15f * LocalDensity.current.fontScale)).toInt().coerceAtLeast(1)
                Text(title, color = lightInk, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium,
                    fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center,
                    maxLines = lineCount, overflow = TextOverflow.Ellipsis)
            }
            if (style.show(ShelfOption.Author) && book.author.isNotBlank())
                Text(book.author, color = lightInk.copy(.85f), fontSize = 9.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Spacer(Modifier.padding(top = 4.dp).fillMaxWidth(.65f).height(.8.dp).background(lightInk.copy(.55f)))
        }
        if (style.show(ShelfOption.Progress) && entry.read > 0)
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp)
                .background(lightInk.copy(.15f))) {
                Spacer(Modifier.fillMaxHeight().fillMaxWidth(entry.progress.coerceIn(0f, 1f)).background(lightInk.copy(.9f)))
            }
    }
}
