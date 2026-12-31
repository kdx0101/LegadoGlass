package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import io.legado.app.R
import io.legado.app.data.entities.SearchBook

private val tagSeparator = Regex("""[,，、|/\s·]+""")
private val ratingText = Regex("""(?:评分|得分)\s*[:：]?\s*(10(?:\.0)?|[0-9](?:\.\d+)?)(?![\d.])""")
private val scoreToken = Regex("""(?:10\.0|[0-9]\.\d+)分?""")
private val categoryText = Regex("""(?:书籍分类|作品分类|分类)\s*[:：]\s*([\p{L}]{2,10})""")
private val stateText = Regex("""(?:书籍状态|连载状态|作品状态|状态)\s*[:：]\s*(已?完[结本]|连载中?)""")

internal class BookFacts(kind: String?, intro: String?) {
    private val tags = kind.orEmpty().split(tagSeparator).distinct()
    private val state = stateText.find(intro.orEmpty())?.groupValues?.get(1)
        ?: tags.firstOrNull { it in listOf("连载","连载中","已完结","已完本","完结","完本") }
    val status = state?.let { if (it.startsWith("连载")) "连载中" else "已完结" }
    val category = categoryText.find(intro.orEmpty())?.groupValues?.get(1)
        ?: tags.firstOrNull { it != state && it.length in 2..8 && it.all(Char::isLetter) }
    val rating = (ratingText.find(kind.orEmpty()) ?: ratingText.find(intro.orEmpty()))
        ?.groupValues?.get(1) ?: tags.firstOrNull { scoreToken.matches(it) }?.removeSuffix("分")
}

@Composable
internal fun Rating(score: String, large: Boolean = false) {
    val gold = if (isSystemInDarkTheme()) Color(0xffffcc74) else Color(0xffbe8425)
    val stars = (score.toFloatOrNull() ?: return) / 2f
    Row(Modifier.clearAndSetSemantics { contentDescription = "评分 $score 分" },
        verticalAlignment = Alignment.CenterVertically) {
        repeat(5) { i ->
            Box(Modifier.size(if (large) 20.dp else 13.dp)) {
                Icon(painterResource(R.drawable.ic_star),null,Modifier.fillMaxSize(),tint = gold.copy(.25f))
                Box(Modifier.fillMaxWidth((stars-i).coerceIn(0f,1f)).fillMaxHeight().clip(androidx.compose.ui.graphics.RectangleShape)) {
                    Icon(painterResource(R.drawable.ic_star),null,
                        Modifier.wrapContentSize(Alignment.CenterStart,unbounded = true)
                            .size(if (large) 20.dp else 13.dp),tint = gold)
                }
            }
        }
        Text(score,Modifier.padding(start = 3.dp),color = gold,fontSize = if (large) 17.sp else 13.sp,
            fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun FactTag(text: String, status: Boolean = false, large: Boolean = false) {
    Text(text, Modifier.background(Jade.copy(if (status) .19f else .085f),CircleShape)
        .padding(horizontal = if (large) 10.dp else 7.dp,vertical = if (large) 4.dp else 2.dp),
        fontSize = if (large) 14.sp else 12.sp, lineHeight = if (large) 18.sp else 16.sp,
        color = Jade, maxLines = 1, fontWeight = FontWeight.Medium)
}

internal fun matchRanges(label: String, keyword: String): List<IntRange> = buildList {
    if (keyword.isBlank()) return@buildList
    var start = label.indexOf(keyword, ignoreCase = true)
    while (start >= 0) {
        val end = start + keyword.length
        add(start until end)
        start = label.indexOf(keyword, end, ignoreCase = true)
    }
}

@Composable
internal fun searchLabel(label: String, keyword: String): androidx.compose.ui.text.AnnotatedString {
    val accent = Jade
    return androidx.compose.runtime.remember(label, keyword, accent) {
        androidx.compose.ui.text.buildAnnotatedString {
            append(label)
            matchRanges(label, keyword).forEach {
                addStyle(androidx.compose.ui.text.SpanStyle(color = accent, fontWeight = FontWeight.Bold), it.first, it.last + 1)
            }
        }
    }
}

@Composable
internal fun DiscoveryBook(book: SearchBook, rank: Int?, first: Boolean, last: Boolean,
    saved: Boolean = false, sourceCount: Int? = null, keyword: String = "", hold: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null, actions: (@Composable () -> Unit)? = null, open: () -> Unit) {
    val facts = remember(book.kind,book.intro) { BookFacts(book.kind,book.intro) }
    val top = if (first) 23.dp else 0.dp
    val bottom = if (last) 23.dp else 0.dp
    val shape = RoundedCornerShape(top,top,bottom,bottom)
    Column(Modifier.fillMaxWidth().clip(shape)
        .background(if (isSystemInDarkTheme()) Color(InkThemes.darkColors.glass) else Color.White.copy(.84f))
        .combinedClickable(role = Role.Button,onLongClick = hold,onClick = open).padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp),verticalAlignment = Alignment.CenterVertically) {
            Box {
                Jacket(book.name,book.author,book.coverUrl,book.origin,Modifier.width(60.dp),.74f)
                if (rank != null) {
                    val shade = when (rank) {
                        1 -> Color(0xfff7dda5)
                        2 -> Color(0xffdbe2e9)
                        3 -> Color(0xffecc9ae)
                        else -> Color(0xffeaeeef)
                    }
                    Text(rank.toString(),Modifier.background(shade.copy(.95f),
                        RoundedCornerShape(topStart = 7.dp,bottomEnd = 9.dp))
                        .padding(horizontal = 7.dp,vertical = 2.dp),
                        color = Color(0xff413932),fontWeight = FontWeight.Bold,fontSize = 12.sp)
                }
            }
            Column(Modifier.weight(1f).padding(start = 14.dp),verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(searchLabel(book.name, keyword),color = Ink,fontSize = 16.sp,lineHeight = 21.sp,fontWeight = FontWeight.Bold,
                    style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
                    maxLines = 2,overflow = TextOverflow.Ellipsis)
                if (book.author.isNotBlank()) Text(searchLabel(book.author, keyword),color = Ink.copy(.74f),
                    fontSize = 13.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                if (facts.rating != null || facts.category != null || facts.status != null) Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    facts.rating?.let { Rating(it) }
                    facts.category?.let { FactTag(it) }
                    facts.status?.let { FactTag(it,status = true) }
                }
                if (sourceCount != null) {
                    val summary = listOfNotNull(
                        book.wordCount?.takeIf { it.isNotBlank() },
                        if (sourceCount > 1) "${sourceCount} 个书源" else book.originName).joinToString(" · ")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (saved) FactTag("已在书架", status = true)
                        Text(summary, color = Jade, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (facts.rating == null || sourceCount != null) {
                    (book.latestChapterTitle?.takeIf { it.any(Char::isLetterOrDigit) } ?: book.wordCount?.takeIf { sourceCount == null && it.isNotBlank() })?.let {
                        val chapter = it.contains('第') && (it.contains('章') || it.contains('回') || it.contains('节'))
                        Text(if (sourceCount != null && chapter) "最新 · $it" else it,
                            color = Ink.copy(.66f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (trailing != null) trailing() else Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(17.dp),tint = Ink.copy(.55f))
        }
        actions?.invoke()
        if (!last) HorizontalDivider(Modifier.padding(start = 79.dp),thickness = .7.dp,color = Ink.copy(.09f))
    }
}
