package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.help.config.AppConfig

private val hardBindings = listOf(Color(0xff36554f), Color(0xff535969), Color(0xff645448),
    Color(0xff4d5e4b), Color(0xff5d5364), Color(0xff42606b))
private val antiqueBindings = listOf(Color(0xff3c5263), Color(0xff766343), Color(0xff4f5a45),
    Color(0xff69534a), Color(0xff424e59), Color(0xff5d6254))

/** Shared real-book/appearance-preview renderer. The supplied cover is not retinted.
 * A null binding keeps the original grouped-cover geometry independent of physical appearance. */
@Composable
internal fun PhysicalBookFrame(title: String, id: String, modifier: Modifier, style: ShelfStyle,
    binding: PhysicalBookBinding?, cover: @Composable BoxScope.(Float) -> Unit,
    overlay: @Composable BoxScope.() -> Unit = {}) {
    val eink = AppConfig.isEInkMode
    val dark = isSystemInDarkTheme()
    val jade = Jade
    val ink = Ink
    val paper = Paper
    val radius = (2 + 2 * style[ShelfOption.Radius]).dp
    val shape = RoundedCornerShape(if (binding == PhysicalBookBinding.Paperback) radius * .7f else radius)
    val shadow = !eink && style.show(ShelfOption.Shadow)
    val colorIndex = (id.hashCode() and Int.MAX_VALUE) % hardBindings.size
    val bindingColor = if (binding == PhysicalBookBinding.InkClassic) antiqueBindings[colorIndex] else hardBindings[colorIndex]
    val cloth = lerp(bindingColor, if (dark) Color.Black else jade, if (dark) .18f else .09f)
    val line = if (eink) Color.Black else if (binding == null) ink.copy(.36f) else Color.Black.copy(.3f)
    val light = if (eink) Color.Black else Color.White.copy(if (dark) .19f else .40f)
    val page = if (eink) Color.White else if (dark) Color(0xffc2bba8) else Color(0xfff6eedc)
    BoxWithConstraints(modifier.aspectRatio(.73f)
        .shadow(if (shadow) 5.dp else 0.dp, shape, clip = false)) {
        val spineWidth = maxWidth * (binding?.spine ?: .105f)
        val rise = maxWidth * (binding?.rise ?: .035f)
        val base = maxWidth * (binding?.base ?: .025f)
        Canvas(Modifier.matchParentSize()) {
            val spine = spineWidth.toPx()
            val top = rise.toPx()
            val bottom = size.height - base.toPx()
            val bindingShape = Path().apply {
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
            drawPath(pages, page)
            if (binding != null && !eink) {
                // Thin warm paper lines clipped to the visible sloping page block.
                clipPath(pages) {
                    val count = if (binding == PhysicalBookBinding.Paperback) 3 else 5
                    repeat(count) { i ->
                        val f = (i + 1f) / (count + 1)
                        drawLine(Color(0xff8e8270).copy(.25f),
                            Offset(spine * .88f * f, top * f),
                            Offset(size.width, top * (1f + f * .4f)), .36.dp.toPx())
                    }
                }
                if (shadow) drawLine(Color.Black.copy(if (dark) .22f else .12f),
                    Offset(spine * .7f, size.height - .65.dp.toPx()),
                    Offset(size.width - .5.dp.toPx(), size.height - .65.dp.toPx()), 1.4.dp.toPx())
            }
            val spineColors = when {
                eink -> listOf(Color.White, Color.White)
                binding == null -> listOf(ink.copy(.9f), jade.copy(.74f), ink.copy(.82f))
                binding == PhysicalBookBinding.Paperback -> listOf(lerp(cloth, Color.Black, .12f), cloth, lerp(cloth, Color.Black, .22f))
                else -> listOf(lerp(cloth, Color.Black, .47f), lerp(cloth, Color.White, .16f), cloth, lerp(cloth, Color.Black, .28f))
            }
            drawPath(bindingShape, Brush.horizontalGradient(spineColors, startX = 0f, endX = spine.coerceAtLeast(1f)))
            drawPath(bindingShape, line, style = Stroke(.65.dp.toPx()))
            drawLine(light, Offset(spine * .27f, top * 1.65f), Offset(spine * .27f, bottom - top), .6.dp.toPx())
            drawLine(line, Offset(0f, top * 1.65f), Offset(spine * .88f, 0f), .6.dp.toPx())
            if (binding == null && !eink) drawLine(Color(0xffa3a093).copy(.5f),
                Offset(spine * .25f, top * 1.22f), Offset(size.width * .91f, top * .94f), .5.dp.toPx())
            if (binding == PhysicalBookBinding.Hardcover || binding == PhysicalBookBinding.InkClassic) {
                listOf(.13f, .87f).forEach { fraction ->
                    val y = top * 1.7f + (bottom - top * 2.7f) * fraction
                    drawLine(if (eink) Color.Black else Color(0xffe4d4ad).copy(.55f),
                        Offset(spine * .20f, y + top * .18f), Offset(spine * .86f, y), .55.dp.toPx())
                }
                if (binding == PhysicalBookBinding.InkClassic) {
                    // Traditional exposed stitching, low contrast so the actual jacket dominates.
                    repeat(4) { i ->
                        val y = top * 2 + (bottom - top * 3) * (i + 1f) / 5f
                        drawCircle(if (eink) Color.Black else Color(0xffe9d7b3).copy(.72f),
                            .7.dp.toPx(), Offset(spine * .18f, y))
                        drawLine(if (eink) Color.Black else Color(0xffe9d7b3).copy(.5f),
                            Offset(spine * .18f, y), Offset(0f, y + top * .2f), .42.dp.toPx())
                    }
                }
            }
        }
        if (binding != null && spineWidth >= 9.dp) {
            val labelSize = minOf(8.5f, (spineWidth.value * .68f) / LocalDensity.current.fontScale)
            val titleHeight = (maxHeight - rise * 2 - base - 10.dp).coerceAtLeast(0.dp)
            if (labelSize >= 5.5f) Box(Modifier.align(Alignment.CenterStart)
                .width(spineWidth).height(titleHeight)
                .clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                Text(remember(title) { verticalSpineTitle(title) },
                    color = if (eink) Color.Black else Color(0xfff3e8d4),
                    fontFamily = FontFamily.Serif, textAlign = TextAlign.Center,
                    fontSize = labelSize.sp, lineHeight = (labelSize * 1.25f).sp,
                    maxLines = (titleHeight.value /
                        (labelSize * 1.25f * LocalDensity.current.fontScale)).toInt().coerceAtLeast(1),
                    overflow = TextOverflow.Ellipsis)
            }
        }
        val faceRatio = (maxWidth - spineWidth).value / (maxHeight - rise - base).value.coerceAtLeast(1f)
        Box(Modifier.fillMaxSize().padding(start = spineWidth, top = rise, bottom = base)
            .clip(shape).background(paper)
            .border(if (binding == PhysicalBookBinding.Hardcover) .9.dp else .65.dp,
                if (eink) Color.Black else Color.White.copy(if (dark) .17f else .35f), shape)) {
            cover(faceRatio)
            if (!eink) {
                val fold = when (binding) {
                    PhysicalBookBinding.Hardcover -> .28f
                    PhysicalBookBinding.Paperback -> .14f
                    PhysicalBookBinding.InkClassic -> .22f
                    null -> .35f
                } * if (dark) .7f else 1f
                Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(
                    0f to Color.Black.copy(fold), .022f to Color.White.copy(fold * .5f),
                    .055f to Color.Black.copy(fold * .4f), .105f to Color.Transparent,
                    .98f to Color.Transparent, 1f to Color.White.copy(fold * .62f))))
            }
            overlay()
        }
    }
}
