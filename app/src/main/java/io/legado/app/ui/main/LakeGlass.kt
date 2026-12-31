package io.legado.app.ui.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import io.legado.app.help.config.AppConfig
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.material3.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.*

private const val LENS = """
uniform shader scene;
uniform float2 bounds;
uniform float radius;
half4 main(float2 p) {
    float2 center = p - bounds * 0.5;
    float2 q = abs(center) - (bounds * 0.5 - radius);
    float2 outer = max(q, float2(0.0));
    float depth = radius - length(outer) - min(max(q.x, q.y), 0.0);
    float edge = 1.0 - smoothstep(0.0, max(0.01, radius * 0.55), depth);
    float2 n = sign(center) * outer / max(1.0, length(outer));
    half4 sampleColor = scene.eval(p - n * edge * radius * 0.28);
    float gleam = (0.45 - 0.32 * n.y) * (1.0 - smoothstep(0.0, 3.5, depth));
    return mix(sampleColor, half4(1.0), half(gleam));
}
"""

@RequiresApi(31)
private fun lensEffect(size: IntSize, radius: Float, blur: Float): androidx.compose.ui.graphics.RenderEffect {
    val soft = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
    if (Build.VERSION.SDK_INT < 33) return soft.asComposeRenderEffect()
    return runCatching {
        val shader = RuntimeShader(LENS)
        shader.setFloatUniform("bounds", size.width.toFloat(), size.height.toFloat())
        shader.setFloatUniform("radius", radius)
        RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader,"scene"), soft)
            .asComposeRenderEffect()
    }.getOrDefault(soft.asComposeRenderEffect())
}

@Composable
internal fun GlassPane(
    modifier: Modifier = Modifier, radius: Dp = InkGlass.cardRadius.dp,
    source: GraphicsLayer? = null, dark: Boolean = isSystemInDarkTheme(),
    sourceOrigin: (() -> Offset)? = null,
    navigation: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius)
    if (AppConfig.isEInkMode) {
        Box(modifier.clip(shape).background(Color.White).border(1.dp, Color.Black, shape), content = content)
        return
    }
    val elevated = navigation || source != null
    val live = source != null && Build.VERSION.SDK_INT >= 31
    val tint = if (dark) Color(InkThemes.darkColors.glass) else if (navigation) Color.White else Color(InkThemes.lightColors.glass)
    val alpha = glassTintAlpha(InkAppearance.transparency, live, navigation)
    // Ordinary cards are readable and visually flat; navigation and actual floating
    // surfaces retain the layered glass effect and stronger shadow.
    val elevation = when {
        navigation -> (2 * InkGlass.shadow).dp
        elevated -> InkGlass.shadow.dp
        else -> InkGlass.cardShadow.dp
    }
    val rim = if (elevated) Color.White.copy(alpha = if (dark) .085f else .92f)
        else Jade.copy(if (dark) .16f else .10f)
    Box(modifier.shadow(elevation, shape, ambientColor = Color(0x55436368),
        spotColor = Color(0x66436368)).clip(shape).border(1.dp, rim, shape)) {
        if (source != null && Build.VERSION.SDK_INT >= 31) {
            var position by remember { mutableStateOf(Offset.Zero) }
            var pixels by remember { mutableStateOf(IntSize.Zero) }
            val density = androidx.compose.ui.platform.LocalDensity.current
            val blur = InkAppearance.blur
            val effect = remember(pixels, radius, density, navigation, blur) {
                if (pixels == IntSize.Zero || blur == 0) null else with(density) {
                    lensEffect(pixels, radius.toPx(), (if (navigation) 19.dp else 7.dp).toPx() * blur / 100f)
                }
            }
            Spacer(Modifier.matchParentSize().onGloballyPositioned {
                position = it.positionInRoot()
                pixels = it.size
            }.graphicsLayer { renderEffect = effect }.drawBehind {
                val offset = position - (sourceOrigin?.invoke() ?: Offset.Zero)
                translate(-offset.x,-offset.y) { drawLayer(source) }
            })
        }
        if (elevated) {
            Spacer(Modifier.matchParentSize().background(Brush.linearGradient(listOf(
                (if (dark) Color(InkThemes.darkColors.glass) else tint).copy(alpha = alpha),
                tint.copy(alpha = alpha - (if (navigation) .015f else .08f)),
                tint.copy(alpha = alpha)))))
        } else {
            // Same quiet surface as the Android View list cards, with no stacked gradients.
            Spacer(Modifier.matchParentSize().background(tint.copy(alpha)))
        }
        if (navigation) {
            val rim = if (dark) .10f else .94f
            Spacer(Modifier.matchParentSize().border(1.5.dp,Brush.linearGradient(listOf(
                Color.White.copy(rim),tint.copy(.08f),Color.White.copy(rim * .74f)
            )),shape))
            Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                Color.White.copy(if (dark) .06f else .35f),Color.Transparent,Color(0x1057adac)
            ))))
        }
        content()
    }
}

@Composable
internal fun InkPanel(night: Boolean, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    if (AppConfig.isEInkMode) {
        GlassPane(modifier, InkGlass.panelRadius.dp, content = content)
        return
    }
    val lake = rememberGraphicsLayer()
    val paper = Paper
    Box(modifier,propagateMinConstraints = true) {
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(InkGlass.panelRadius.dp)).drawWithContent {
            lake.record { this@drawWithContent.drawContent() }
            drawLayer(lake)
        }.background(paper)) {
            LakeArt(Modifier.fillMaxSize())
        }
        GlassPane(Modifier.fillMaxWidth(),InkGlass.panelRadius.dp,lake,night) {
            Spacer(Modifier.matchParentSize().background(paper.copy(.28f)))
            content()
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InkSheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = close,containerColor = Color.Transparent,
        scrimColor = Color(0xff102b2a).copy(InkGlass.modalDim),dragHandle = null,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // Respect already-consumed Material sheet insets, but also keep the rounded
        // glass and its actions clear of the navigation bar and IME on older devices.
        InkPanel(isSystemInDarkTheme(), Modifier.widthIn(max = 640.dp).fillMaxWidth()
            .navigationBarsPadding().imePadding().padding(InkGlass.sheetGap.dp)) {
            Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp)) {
                Spacer(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp)
                    .size(36.dp, 4.dp).background(if (AppConfig.isEInkMode) Ink else Ink.copy(.32f), RoundedCornerShape(2.dp)))
                content()
            }
        }
    }
}

@Composable
internal fun InkConfirm(title: String, message: String, label: String, close: () -> Unit, destructive: Boolean = true, accept: () -> Unit) {
    Dialog(onDismissRequest = close) {
        InkPanel(isSystemInDarkTheme(),Modifier.widthIn(max = 360.dp).fillMaxWidth()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(title,color = Ink,fontSize = 20.sp,fontWeight = FontWeight.Bold)
                Text(message,color = Ink.copy(.84f),lineHeight = 23.sp)
                Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val accent = if (destructive && !AppConfig.isEInkMode) MaterialTheme.colorScheme.error else Jade
                    val button = Modifier.weight(1f).heightIn(min = InkGlass.actionHeight.dp)
                    val shape = RoundedCornerShape(24.dp)
                    TextButton(close, button.background(Ink.copy(.07f), shape)) { Text("取消",color = Ink) }
                    TextButton(accept, button.background(accent.copy(.14f), shape)) { Text(label,color = accent) }
                }
            }
        }
    }
}

@Composable
internal fun InkToggle(checked: Boolean, change: ((Boolean) -> Unit)? = null) {
    val eink = AppConfig.isEInkMode
    val dark = isSystemInDarkTheme() && !eink
    val track = when {
        eink -> if (checked) Color.Black else Color.White
        checked -> Color(if (dark) InkPalette.mint else InkPalette.jade)
        dark -> Color(0xff607571)
        else -> Color(0xff7c9590)
    }
    val thumb = when {
        eink && !checked -> Color.Black
        dark && checked -> Color(InkPalette.deep)
        else -> Color.White
    }
    val tint by animateColorAsState(track,
        animationSpec = if (InkAppearance.motionEnabled) spring() else snap(), label = "track")
    val position by animateDpAsState(if (checked) 19.dp else 3.dp,
        if (InkAppearance.motionEnabled) spring(.76f, 650f) else snap(), label = "thumb")
    val view = androidx.compose.ui.platform.LocalView.current
    val input = if (change == null) Modifier else Modifier.toggleable(checked, role = Role.Switch) {
        view.inkTick()
        change(it)
    }
    Box(Modifier.size(50.dp,48.dp).then(input),
        contentAlignment = Alignment.Center) {
        val trackShape = RoundedCornerShape(InkGlass.controlRadius.dp)
        Box(Modifier.size(48.dp,32.dp).background(tint, trackShape)
            .then(if (eink) Modifier.border(1.dp, Color.Black, trackShape) else Modifier)) {
            val thumbShape = RoundedCornerShape(13.dp)
            Spacer(Modifier.offset(x = position,y = 3.dp).size(26.dp)
                .then(if (eink) Modifier.background(thumb, thumbShape) else
                    Modifier.shadow(2.dp, thumbShape).background(
                        Brush.verticalGradient(if (dark && checked) listOf(thumb, Color(0xff284244))
                        else listOf(Color.White, Color(0xffdeeeec))), thumbShape)))
        }
    }
}

@Composable
internal fun InkCheck(checked: Boolean) {
    val fill by animateColorAsState(if (checked) Jade else Color.Transparent,
        animationSpec = if (InkAppearance.motionEnabled) spring() else snap(), label = "check")
    val circle = RoundedCornerShape(12.dp)
    Box(Modifier.size(24.dp).background(fill,circle).border(1.dp,
        if (checked || AppConfig.isEInkMode) Jade else Ink.copy(.5f),circle),contentAlignment = Alignment.Center) {
        if (checked) Icon(androidx.compose.ui.res.painterResource(io.legado.app.R.drawable.ic_check),
            null, Modifier.size(18.dp),tint = Paper)
    }
}

@Composable
internal fun InkStatus(message: String, loading: Boolean = false, action: String? = null,
                      showLandscape: Boolean = !loading, onAction: (() -> Unit)? = null) {
    GlassPane(Modifier.fillMaxWidth().padding(vertical = 6.dp), 22.dp, dark = isSystemInDarkTheme()) {
        Column(Modifier.fillMaxWidth().padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (loading) InkRipple() else if (showLandscape) InkLandscape()
            Text(message, color = if (AppConfig.isEInkMode) Ink else Ink.copy(InkGlass.secondaryTextAlpha), fontSize = 14.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (action != null && onAction != null) TextButton(onClick = onAction) {
                Text(action, color = Jade, fontWeight = FontWeight.Medium)
            }
        }
    }
}
