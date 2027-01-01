package io.legado.app.ui.main

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.legado.app.help.config.AppConfig

internal fun View.inkTick() {
    if (!InkAppearance.haptic) return
    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
}

internal fun Modifier.inkPress(source: MutableInteractionSource, glass: Boolean = false): Modifier = composed {
    if (!InkAppearance.motionEnabled || AppConfig.isEInkMode) return@composed this
    val pressed by source.collectIsPressedAsState()
    val zoom = animateFloatAsState(if (pressed) .955f else 1f,
        spring(dampingRatio = .68f, stiffness = 780f), label = "ink press")
    val scaled = graphicsLayer { scaleX = zoom.value; scaleY = zoom.value }
    if (!glass) scaled else {
        val flash = animateFloatAsState(if (pressed) .15f else 0f, tween(if (pressed) 110 else 180), label = "glass light")
        scaled.drawWithContent {
            drawContent()
            if (flash.value > .002f && size.minDimension > 0f) {
                drawRect(Brush.radialGradient(listOf(Color.White.copy(flash.value), Color.Transparent),
                    center = center, radius = size.maxDimension * .7f))
            }
        }
    }
}

internal fun Modifier.inkClick(tick: Boolean = false, action: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val view = LocalView.current
    inkPress(source).clickable(interactionSource = source, indication = null) {
        if (tick) view.inkTick()
        action()
    }
}

@Composable
internal fun InkRipple(modifier: Modifier = Modifier.size(26.dp), pull: Float? = null) {
    val tint = Jade
    val wave = if (pull == null && InkAppearance.motionEnabled && !AppConfig.isEInkMode) {
        rememberInfiniteTransition(label = "ink").animateFloat(0f, 1f,
            infiniteRepeatable(tween(1450, easing = LinearEasing)), label = "diffusion")
    } else null
    Canvas(modifier.semantics {
        progressBarRangeInfo = if (pull == null) ProgressBarRangeInfo.Indeterminate
            else ProgressBarRangeInfo(pull, 0f..1f)
    }) {
        val radius = size.minDimension * .46f
        val phase = wave?.value ?: pull ?: .65f
        drawCircle(tint, radius * .23f)
        repeat(2) { i ->
            val t = if (pull == null) (phase + i * .5f) % 1f else phase * (1f - i * .4f)
            drawCircle(tint, radius * (.24f + .76f * t),
                alpha = if (AppConfig.isEInkMode) 1f else if (pull == null) 1f - t else .85f,
                style = Stroke(width = radius * .13f))
        }
    }
}

@Composable
internal fun InkLandscape() {
    val ink = Jade
    val eink = AppConfig.isEInkMode
    Canvas(Modifier.size(116.dp, 52.dp)) {
        scale(size.width / 116f, size.height / 52f, Offset.Zero) {
            fun ridge(alpha: Float, vararg points: Float) {
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, 39f)
                    for (i in points.indices step 2) lineTo(points[i], points[i + 1])
                    lineTo(116f, 39f)
                    close()
                }
                if (eink) drawPath(path, ink, style = Stroke(width = 1f))
                else drawPath(path, androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(ink.copy(alpha), ink.copy(0f)), 12f, 41f))
            }
            drawCircle(ink.copy(.32f), 7f, Offset(78f, 12f))
            ridge(.48f, 21f, 25f, 29f, 28f, 51f, 9f, 62f, 20f, 66f, 18f, 87f, 34f)
            ridge(.82f, 27f, 17f, 48f, 34f, 58f, 31f, 65f, 34f, 90f, 20f, 97f, 26f)
            for (i in 0..2) {
                val y = 39f + i * 4f
                drawLine(ink.copy(.42f - i * .09f), Offset(16f + 13f*i,y),
                    Offset(102f - 15f*i,y), 1.1f)
            }
        }
    }
}
