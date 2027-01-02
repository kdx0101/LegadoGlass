package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.help.config.AppConfig

private val folderBack = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val r = (w * .065f).coerceAtMost(h * .12f)
    moveTo(0f, r)
    quadraticBezierTo(0f, 0f, r, 0f)
    lineTo(w * .44f, 0f)
    quadraticBezierTo(w * .49f, 0f, w * .53f, r)
    quadraticBezierTo(w * .56f, r * 1.6f, w * .62f, r * 1.6f)
    lineTo(w - r, r * 1.6f)
    quadraticBezierTo(w, r * 1.6f, w, r * 2.6f)
    lineTo(w, h - r)
    quadraticBezierTo(w, h, w - r, h)
    lineTo(r, h)
    quadraticBezierTo(0f, h, 0f, h - r)
    close()
}

private val folderFront = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val r = (w * .055f).coerceAtMost(h * .15f)
    moveTo(0f, r)
    quadraticBezierTo(0f, 0f, r, 0f)
    lineTo(w * .34f, 0f)
    quadraticBezierTo(w * .39f, 0f, w * .43f, r)
    quadraticBezierTo(w * .47f, r * 1.6f, w * .52f, r * 1.6f)
    lineTo(w - r, r * 1.6f)
    quadraticBezierTo(w, r * 1.6f, w, r * 2.6f)
    lineTo(w * .97f, h - r)
    quadraticBezierTo(w * .97f, h, w - r, h)
    lineTo(r, h)
    quadraticBezierTo(w * .03f, h, w * .03f, h - r)
    close()
}

/** A group overview item, not an extra bookshelf mode. Only real covers are rendered. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GroupedFolderCard(section: GroupedShelfSection, open: () -> Unit, manage: () -> Unit,
    interactive: Boolean = true) {
    val style = LocalShelf.current
    val dark = isSystemInDarkTheme()
    val eink = AppConfig.isEInkMode
    val shadow = !eink && style.show(ShelfOption.Shadow)
    val covers = remember(section.books) { groupedShelfFolderPreview(section.books) }
    val updates = section.books.count { it.hasUpdates }
    val showUpdates = updates > 0 && style.show(ShelfOption.Updates)
    val jade = Jade
    val ink = Ink
    val paper = Paper
    val border = if (eink) Color.Black else jade.copy(if (dark) .34f else .24f)
    val backColors = if (eink) listOf(Color.White, Color.White) else listOf(
        lerp(paper, jade, if (dark) .23f else .10f),
        lerp(paper, jade, if (dark) .13f else .04f))
    val frontColors = if (eink) listOf(Color.White, Color.White) else listOf(
        lerp(paper, jade, if (dark) .20f else .06f),
        lerp(paper, jade, if (dark) .34f else .12f),
        lerp(paper, jade, if (dark) .17f else .04f))
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 8.dp)) {
        val coverWidth = minOf(maxWidth * .49f, 132.dp)
        val coverHeight = coverWidth * 7f / 5f
        val space = coverHeight + 16.dp
        val step = minOf(maxWidth * .135f, 28.dp)
        val spread = (covers.size - 1).coerceAtLeast(0)
        Box(Modifier.fillMaxWidth().padding(horizontal = 2.dp)
            .semantics {
                contentDescription = "${section.title}，${section.books.size} 本" +
                    if (showUpdates) "，$updates 本更新" else ""
            }
            .then(if (interactive) Modifier.combinedClickable(role = Role.Button, onClickLabel = "打开分组",
                onLongClickLabel = "管理分组", onLongClick = manage, onClick = open) else Modifier)) {
            Box(Modifier.matchParentSize().padding(start = 3.dp, end = 3.dp, top = 6.dp, bottom = 7.dp)
                .shadow(if (shadow) 5.dp else 0.dp, folderBack, clip = false)
                .clip(folderBack).background(Brush.verticalGradient(backColors))
                .border(.75.dp, border, folderBack))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy((-22).dp)) {
                Box(Modifier.fillMaxWidth().height(space)) {
                    // Right-hand books sit behind the leading cover, fanning out without repeats.
                    for (index in covers.indices.reversed()) {
                        val entry = covers[index]
                        key(entry.book.bookUrl) {
                            ShelfJacket(entry.book, Modifier.align(Alignment.TopCenter)
                                .padding(top = (12 + index * 2).dp)
                                .offset(x = step * (index - spread / 2f))
                                .width(coverWidth * (1f - index * .045f))
                                .graphicsLayer { rotationZ = if (eink) 0f else -5f + index * 5f }
                                .zIndex((covers.size - index).toFloat()))
                        }
                    }
                }
                // A raised, translucent-looking lip overlaps the bottom of the covers.
                Column(Modifier.fillMaxWidth()
                    .shadow(if (shadow) 3.dp else 0.dp, folderFront, clip = false)
                    .clip(folderFront).background(Brush.verticalGradient(frontColors))
                    .border(.8.dp, border, folderFront)
                    .padding(start = 12.dp, end = 10.dp, top = 24.dp, bottom = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(section.title, color = ink, fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${section.books.size} 本", color = ink.copy(.70f), fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (showUpdates) Text("$updates 本更新", Modifier.align(Alignment.TopEnd).zIndex(10f)
                .padding(top = 2.dp, end = 1.dp)
                .shadow(if (shadow) 2.dp else 0.dp, CircleShape, clip = false)
                .background(if (eink) Color.White else lerp(paper, jade, if (dark) .34f else .12f), CircleShape)
                .border(.7.dp, border, CircleShape).padding(horizontal = 7.dp, vertical = 4.dp),
                color = if (eink) Color.Black else jade, fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
