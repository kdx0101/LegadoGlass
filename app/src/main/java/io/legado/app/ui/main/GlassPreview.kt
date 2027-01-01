package io.legado.app.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R
import kotlin.math.roundToInt

@Composable
internal fun GlassPreviewGroup(style: InkStyle, night: Boolean, controls: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 560.dp
        val previewWidth = if (wide) maxWidth * .46f else maxWidth
        val height = 168.dp
        var shift by remember { mutableIntStateOf(0) }
        val previewPixels = with(androidx.compose.ui.platform.LocalDensity.current) { height.roundToPx() }
        // Track the unshifted group, never the translated preview itself.
        Box(Modifier.fillMaxWidth().onGloballyPositioned { group ->
            val clipped = group.boundsInRoot()
            if (!clipped.isEmpty) {
                shift = (clipped.top - group.positionInRoot().y).roundToInt()
                    .coerceIn(0, (group.size.height - previewPixels).coerceAtLeast(0))
            }
        }) {
            Column(Modifier.fillMaxWidth().padding(
                top = if (wide) 0.dp else height,
                start = if (wide) previewWidth else 0.dp
            ), content = controls)
            GlassSample(style, night, Modifier.offset { IntOffset(0, shift) }
                .width(previewWidth).height(height))
        }
    }
}

@Composable
private fun GlassSample(style: InkStyle, night: Boolean, modifier: Modifier) {
    val layer = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val scheme = remember(style, night) { style.scheme(night) }
    val ink = Color(scheme.ink)
    val jade = Color(glassAccent(style, night, android.os.Build.VERSION.SDK_INT >= 31, GlassSurface.DOCK))
    Box(modifier.background(Color(scheme.paper)).padding(8.dp).clip(RoundedCornerShape(18.dp))
        .clearAndSetSemantics { contentDescription = "液态玻璃效果预览" }
        // Keep the sample inert and let the parent handle vertical scrolling.
        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
        SceneArt(style, night, Modifier.matchParentSize().onGloballyPositioned { origin = it.positionInRoot() }.drawWithContent {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            } else drawContent()
        }, header = false, preview = true)
        GlassPane(Modifier.align(Alignment.TopCenter).padding(top = 16.dp)
            .fillMaxWidth(.84f).height(54.dp), (18 * style.radius / 100).dp, layer, night, { origin }, surface = GlassSurface.FLOATING, style = style) {
            Row(Modifier.fillMaxSize().padding(horizontal = 15.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_lake_open_book), null, Modifier.size(21.dp), tint = jade)
                Text("继续阅读", Modifier.weight(1f).padding(horizontal = 10.dp),
                    color = ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(painterResource(R.drawable.ic_play_24dp), null, Modifier.size(20.dp), tint = jade)
            }
        }
        GlassPane(Modifier.align(Alignment.BottomCenter).padding(bottom = 15.dp)
            .fillMaxWidth(.90f).height(46.dp), 23.dp, layer, night, { origin }, navigation = true, style = style) {
            Row(Modifier.fillMaxSize().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("书架" to R.drawable.ic_lake_tab_books, "发现" to R.drawable.ic_lake_tab_explore,
                    "我的" to R.drawable.ic_lake_tab_person).forEachIndexed { i, (name, icon) ->
                    val tint = if (i == 0) jade else ink
                    Row(Modifier.weight(1f).fillMaxHeight()
                        .then(if (i == 0) Modifier.glassSelection(jade.copy(.16f), CircleShape, style = style, dark = night) else Modifier),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(icon), null, Modifier.size(15.dp), tint = tint)
                        Text(name, Modifier.padding(start = 4.dp), color = tint,
                            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
