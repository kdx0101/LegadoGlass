package io.legado.app.ui.book.read

import android.graphics.drawable.Drawable
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import io.legado.app.ui.book.read.page.provider.ChapterProvider
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.help.config.ReadBookConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ReadingSample(size: Int, spacing: Int, weight: Int) {
    val config = ReadBookConfig.durConfig
    val base = ReadBookConfig.textColor
    val palette = LetteringPaint.palette()
    val scheme = LetteringScheme.decode(if (ReadBookConfig.followsTheme) null else config.currentLettering, base, palette)
    fun brush(colors: List<Color>): Brush = if (colors.size == 1) SolidColor(colors.first())
        else Brush.horizontalGradient(colors)
    fun slot(i: Int) = brush(scheme.colors(i, palette).map { Color(it) })
    val dialogue = if (ReaderHighlight.styles[0].mode == 0) slot(0) else
        brush(List(13) { Color(ReaderHighlight.color(0, it / 12f, base)) })
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    val bg by produceState<Drawable?>(null, bounds, config.curBgStr(), config.curBgType()) {
        if (bounds.width > 0 && bounds.height > 0) {
            kotlinx.coroutines.delay(90)
            value = withContext(Dispatchers.IO) { ReadBookConfig.readingBackground(bounds.width, bounds.height) }
        }
    }
    val body = TextStyle(brush = slot(0), fontSize = size.sp, lineHeight = (size + spacing + 3).sp,
        fontFamily = ChapterProvider.contentPaint.typeface?.let { FontFamily(it) },
        letterSpacing = ReadBookConfig.letterSpacing.em,
        fontWeight = when (weight) { 1 -> FontWeight.Bold; 2 -> FontWeight.Light; else -> FontWeight.Normal })
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).onSizeChanged { bounds = it }) {
        AndroidView(factory = { View(it) }, modifier = Modifier.matchParentSize(), update = { it.background = bg })
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text("第十二章  雾里行舟", style = TextStyle(brush = slot(1), fontSize = 17.sp,
                fontFamily = ChapterProvider.titlePaint.typeface?.let { FontFamily(it) }, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("远山隐入薄雾，水面渐静。", style = body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("“明天再出发吧。”", style = body.copy(brush = dialogue), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
