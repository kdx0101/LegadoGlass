package io.legado.app.ui.book.read

import android.graphics.Typeface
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.book.read.page.provider.ChapterProvider
import io.legado.app.utils.textHeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Local draft: slider movements preview immediately without relaying out the actual chapter. */
@Composable
internal fun ReadingSample(layout: ReadBookConfig.Config, justify: Boolean = ReadBookConfig.textFullJustify) {
    val colorConfig = ReadBookConfig.durConfig
    val base = ReadBookConfig.textColor
    val palette = LetteringPaint.palette()
    val scheme = LetteringScheme.decode(colorConfig.currentLettering, base, palette)
    fun brush(colors: List<Color>): Brush = if (colors.size == 1) SolidColor(colors.first())
        else Brush.horizontalGradient(colors)
    fun slot(i: Int) = brush(scheme.colors(i, palette).map { Color(it) })
    val dialogue = if (ReaderHighlight.styles[0].mode == 0) slot(0) else
        brush(List(13) { Color(ReaderHighlight.color(0, it / 12f, base)) })

    val systemFace = AppConfig.systemTypefaces
    val typeface by key(layout.textFont, systemFace) {
        produceState<Typeface?>(ChapterProvider.typeface) {
            value = withContext(Dispatchers.IO) { ChapterProvider.previewTypeface(layout.textFont, systemFace) }
        }
    }
    val paints = remember(typeface, layout.textSize, layout.titleSize, layout.textBold, layout.textWeight, layout.letterSpacing,
        layout.titleFace, layout.titleCustomFont) { ChapterProvider.previewPaints(typeface, layout) }
    val density = LocalDensity.current
    val titleHeight = with(density) { paints.first.textHeight.toSp().value }
    val bodyHeight = with(density) { paints.second.textHeight.toSp().value }
    val lineFactor = layout.lineSpacingExtra.coerceIn(0, 48) / 10f
    val body = TextStyle(brush = slot(0), fontSize = with(density) { paints.second.textSize.coerceAtLeast(1f).toSp() },
        lineHeight = (bodyHeight * lineFactor).coerceAtLeast(1f).sp,
        fontFamily = paints.second.typeface?.let { FontFamily(it) },
        letterSpacing = layout.letterSpacing.em,
        textAlign = if (justify) TextAlign.Justify else TextAlign.Start)
    val title = TextStyle(brush = slot(1), fontSize = with(density) { paints.first.textSize.coerceAtLeast(1f).toSp() },
        lineHeight = (titleHeight * lineFactor).coerceAtLeast(1f).sp,
        fontFamily = paints.first.typeface?.let { FontFamily(it) },
        letterSpacing = layout.letterSpacing.em,
        textAlign = if (layout.titleMode == 1) TextAlign.Center else TextAlign.Start)
    val paragraphGap = with(density) { (paints.second.textHeight * layout.paragraphSpacing.coerceIn(0, 50) / 10f).toDp() }

    var bounds by remember { mutableStateOf(IntSize.Zero) }
    val bg by produceState<Drawable?>(null, bounds, colorConfig.curBgStr(), colorConfig.curBgType(), colorConfig.currentBackgroundEffects) {
        if (bounds.width > 0 && bounds.height > 0) {
            kotlinx.coroutines.delay(90)
            value = withContext(Dispatchers.IO) { ReadBookConfig.readingBackground(bounds.width, bounds.height) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).onSizeChanged { bounds = it }) {
        AndroidView(factory = { View(it) }, modifier = Modifier.matchParentSize(), update = { it.background = bg })
        // Preserve the relative page margins on compact sheets, while leaving enough width to read.
        val left = layout.paddingLeft.coerceIn(0, 100)
        val right = layout.paddingRight.coerceIn(0, 100)
        val horizontalScale = minOf(1f, (maxWidth.value - 40f).coerceAtLeast(1f) / (left + right).coerceAtLeast(1))
        Column(Modifier.fillMaxWidth().padding(
            start = (left * horizontalScale).dp, end = (right * horizontalScale).dp,
            top = layout.paddingTop.coerceIn(0, 200).dp, bottom = layout.paddingBottom.coerceIn(0, 100).dp)) {
            if (layout.titleMode != 2) {
                Spacer(Modifier.height(layout.titleTopSpacing.coerceAtLeast(0).dp))
                var titleCenter by remember(layout.titleMode) { mutableFloatStateOf(.5f) }
                Text("第十二章  雾里行舟", Modifier.fillMaxWidth(), style = title,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, onTextLayout = { result ->
                        if (result.lineCount > 0 && result.size.width > 0) {
                            val line = result.lineCount - 1
                            titleCenter = ((result.getLineLeft(line) + result.getLineRight(line)) /
                                (2f * result.size.width)).coerceIn(0f, 1f)
                        }
                    })
                if (layout.inkTitle) {
                    TitleDecorationPreview(TitleDecorationStyle.fromId(layout.inkTitleStyle),
                        scheme.colors(2, palette), colorConfig.currentLettering != null,
                        Modifier.fillMaxWidth(), centerFraction = titleCenter)
                }
                Spacer(Modifier.height(layout.titleBottomSpacing.coerceAtLeast(0).dp + paragraphGap))
            }
            Text(layout.paragraphIndent + "远山隐入薄雾，水面渐静。风从竹林深处吹过，一叶小舟沿着河岸缓缓前行。晨光漫过天边，山水间仿佛只剩下这一刻的宁静。",
                Modifier.fillMaxWidth(), style = body, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(paragraphGap))
            Text(layout.paragraphIndent + "“明天再出发吧。”他望向远方，又轻轻合上了手中的书。",
                Modifier.fillMaxWidth(), style = body.copy(brush = dialogue), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
