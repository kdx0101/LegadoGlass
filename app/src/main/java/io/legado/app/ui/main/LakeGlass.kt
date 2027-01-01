package io.legado.app.ui.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import io.legado.app.help.config.AppConfig
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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

/**
 * Sample the recorded scene only for elevated controls. The signed rounded-rect
 * distance gives curved refraction and a narrow, directional glass rim.
 */
private const val LENS = """
uniform shader scene;
uniform float2 bounds;
uniform float radius;
uniform float power;
uniform float gleam;
uniform float pixel;
half4 main(float2 p) {
    float2 center = p - bounds * 0.5;
    float2 q = abs(center) - (bounds * 0.5 - radius);
    float2 outer = max(q, float2(0.0));
    float depth = radius - length(outer) - min(max(q.x, q.y), 0.0);
    float band = max(pixel * 4.0, radius * 0.45);
    float edge = 1.0 - smoothstep(0.0, band, depth);
    float2 n = sign(center) * outer / max(0.01, length(outer));
    half4 color = scene.eval(p - n * edge * min(radius, pixel * 18.0) * power);
    float shine = gleam * (0.56 - 0.35 * n.y - 0.09 * n.x)
        * (1.0 - smoothstep(0.0, pixel * 2.2, depth));
    return mix(color, half4(color.a), half(clamp(shine, 0.0, 0.8)));
}
"""

@RequiresApi(31)
private fun lensEffect(size: IntSize, radius: Float, blur: Float, density: Float,
                       material: GlassMaterial): androidx.compose.ui.graphics.RenderEffect? {
    val soft = if (blur > .01f) RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP) else null
    if (Build.VERSION.SDK_INT < 33) return soft?.asComposeRenderEffect()
    return runCatching {
        val shader = RuntimeShader(LENS)
        shader.setFloatUniform("bounds", size.width.toFloat(), size.height.toFloat())
        shader.setFloatUniform("radius", radius.coerceIn(0.1f, minOf(size.width, size.height) / 2f))
        shader.setFloatUniform("pixel", density)
        shader.setFloatUniform("power", if (material == GlassMaterial.CLEAR) .78f else .42f)
        shader.setFloatUniform("gleam", if (material == GlassMaterial.CLEAR) .74f else .45f)
        val lens = RenderEffect.createRuntimeShaderEffect(shader, "scene")
        (if (soft == null) lens else RenderEffect.createChainEffect(lens, soft)).asComposeRenderEffect()
    }.getOrElse { soft?.asComposeRenderEffect() }
}

/** Screen-space source coordinates allow a modal hosted in another Compose window to sample the page. */
internal class InkBackdrop(val layer: GraphicsLayer, val screenOrigin: () -> Offset)
internal val LocalInkBackdrop = staticCompositionLocalOf<InkBackdrop?> { null }
internal fun glassScreenPosition(view: android.view.View, rootPosition: Offset): Offset {
    val location = IntArray(2)
    view.getLocationOnScreen(location)
    return rootPosition + Offset(location[0].toFloat(), location[1].toFloat())
}

@Composable
internal fun GlassPane(
    modifier: Modifier = Modifier, radius: Dp = InkGlass.cardRadius.dp,
    source: GraphicsLayer? = null, dark: Boolean = isSystemInDarkTheme(),
    sourceOrigin: (() -> Offset)? = null,
    navigation: Boolean = false,
    surface: GlassSurface = if (navigation) GlassSurface.DOCK else if (source != null) GlassSurface.FLOATING else GlassSurface.CARD,
    style: InkStyle = InkThemes.style(dark),
    screenSpace: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius)
    if (AppConfig.isEInkMode) {
        Box(modifier.clip(shape).background(Color.White).border(1.dp, Color.Black, shape), content = content)
        return
    }
    val elevated = surface != GlassSurface.CARD
    val live = source != null && elevated && Build.VERSION.SDK_INT >= 31
    val scheme = remember(style, dark) { style.scheme(dark) }
    val clear = style.material == GlassMaterial.CLEAR
    val tint = Color(glassSurfaceTint(scheme, dark, surface))
    val alpha = glassTintAlpha(style.transparency, live, surface, style.material)
    val shadow = (style.shadow + 10) / 20
    val elevation = when (surface) {
        GlassSurface.DOCK -> (shadow * 1.5f).dp
        GlassSurface.FLOATING -> shadow.dp
        GlassSurface.CONTROL -> (shadow / 3f).dp
        GlassSurface.CARD -> ((style.shadow + 50) / 100).dp
    }
    val rim = if (elevated) Color.White.copy(alpha = if (dark) .15f else .74f)
        else Color(scheme.accent).copy(if (dark) .16f else .10f)
    Box(modifier.shadow(elevation, shape, ambientColor = Color(0x55436368),
        spotColor = Color(0x55334441)).clip(shape).border(1.dp, rim, shape)) {
        if (live && source != null) {
            var position by remember { mutableStateOf(Offset.Zero) }
            var pixels by remember { mutableStateOf(IntSize.Zero) }
            val density = androidx.compose.ui.platform.LocalDensity.current
            val view = androidx.compose.ui.platform.LocalView.current
            val blur = style.blur
            val effect = remember(pixels, radius, density, surface, blur, style.material) {
                if (pixels == IntSize.Zero || pixels.width < 1 || pixels.height < 1) null else with(density) {
                    lensEffect(pixels, radius.toPx(), glassBlurDp(style.material, surface).dp.toPx() * blur / 100f,
                        this.density, style.material)
                }
            }
            Spacer(Modifier.matchParentSize().onGloballyPositioned {
                position = it.positionInRoot()
                pixels = it.size
            }.graphicsLayer { renderEffect = effect }.drawBehind {
                val origin = if (screenSpace) glassScreenPosition(view, position) else position
                val offset = origin - (sourceOrigin?.invoke() ?: Offset.Zero)
                translate(-offset.x, -offset.y) { drawLayer(source) }
            })
        }
        if (elevated) {
            Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                tint.copy(alpha = (alpha + .015f).coerceAtMost(1f)),
                tint.copy(alpha = (alpha - .025f).coerceAtLeast(0f)),
                tint.copy(alpha = alpha)))))
            val high = if (dark) (if (clear) .28f else .19f) else (if (clear) .93f else .72f)
            Spacer(Modifier.matchParentSize().border(if (surface == GlassSurface.CONTROL) .8.dp else 1.25.dp,
                Brush.linearGradient(listOf(Color.White.copy(high), Color.Transparent,
                    Color(scheme.accent).copy(if (dark) .18f else .12f), Color.White.copy(high * .58f))), shape))
            Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color.White.copy(if (dark) .035f else if (clear) .19f else .12f),
                .25f to Color.Transparent, .84f to Color.Transparent,
                1f to Color(scheme.accent).copy(if (dark) .07f else .035f))))
        } else {
            Spacer(Modifier.matchParentSize().background(tint.copy(alpha)))
        }
        content()
    }
}

/** Lightweight gradient and rim for moving control thumbs, no background capture. */
@Composable
internal fun Modifier.glassSelection(tint: Color, shape: Shape = androidx.compose.foundation.shape.CircleShape,
                                     dark: Boolean = isSystemInDarkTheme(), style: InkStyle = InkThemes.style(dark)): Modifier {
    if (AppConfig.isEInkMode) return this.background(tint, shape)
    val clear = style.material == GlassMaterial.CLEAR
    val boost = if (clear) .10f else .05f
    return this.background(Brush.verticalGradient(listOf(
        tint.copy(alpha = (tint.alpha + boost).coerceAtMost(1f)),
        tint, tint.copy(alpha = (tint.alpha * .83f).coerceIn(0f, 1f))
    )), shape).border(.8.dp, Brush.verticalGradient(listOf(
        Color.White.copy(if (dark) .24f else .82f), Color.Transparent,
        tint.copy(alpha = (tint.alpha * .40f).coerceIn(0f, 1f)))), shape)
}

@Composable
internal fun InkPanel(night: Boolean, modifier: Modifier, backdrop: InkBackdrop? = null,
                      content: @Composable BoxScope.() -> Unit) {
    if (AppConfig.isEInkMode) {
        GlassPane(modifier, InkGlass.panelRadius.dp, content = content)
        return
    }
    val style = InkThemes.style(night)
    val radius = (26 * style.radius / 100).dp
    // Home modal windows can sample the actual content layer, rather than an unrelated scene image.
    if (backdrop != null && Build.VERSION.SDK_INT >= 31) {
        GlassPane(modifier, radius, backdrop.layer, night, backdrop.screenOrigin,
            surface = GlassSurface.FLOATING, style = style, screenSpace = true, content = content)
        return
    }
    val lake = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val paper = Color(style.scheme(night).paper)
    Box(modifier, propagateMinConstraints = true) {
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(radius)).onGloballyPositioned {
            origin = it.positionInRoot()
        }.drawWithContent {
            if (Build.VERSION.SDK_INT >= 31) {
                lake.record { this@drawWithContent.drawContent() }
                drawLayer(lake)
            } else drawContent()
        }.background(paper)) {
            SceneArt(style, night, Modifier.fillMaxSize(), header = false)
        }
        GlassPane(Modifier.fillMaxWidth(), radius, lake, night, { origin },
            surface = GlassSurface.FLOATING, style = style, content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InkSheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val backdrop = LocalInkBackdrop.current
    ModalBottomSheet(onDismissRequest = close,containerColor = Color.Transparent,
        scrimColor = Color(0xff102b2a).copy(InkGlass.modalDim),dragHandle = null,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // Respect already-consumed Material sheet insets, but also keep the rounded
        // glass and its actions clear of the navigation bar and IME on older devices.
        InkPanel(isSystemInDarkTheme(), Modifier.widthIn(max = 640.dp).fillMaxWidth()
            .navigationBarsPadding().imePadding().padding(InkGlass.sheetGap.dp), backdrop = backdrop) {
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
    val backdrop = LocalInkBackdrop.current
    Dialog(onDismissRequest = close) {
        InkPanel(isSystemInDarkTheme(),Modifier.widthIn(max = 360.dp).fillMaxWidth(), backdrop = backdrop) {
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

/** Moving capsule shared by settings, library and the novel reader. */
@Composable
internal fun InkSegments(labels: List<String>, selected: Int, modifier: Modifier,
                         track: Color, selectedFill: Color, selectedText: Color, normalText: Color,
                         minimumHeight: Dp = 0.dp, strong: Boolean = false,
                         select: (Int) -> Unit) {
    if (labels.isEmpty()) return
    val shape = androidx.compose.foundation.shape.CircleShape
    val view = androidx.compose.ui.platform.LocalView.current
    Box(modifier.clip(shape).background(track).padding(4.dp)
        .then(Modifier.selectableGroup())) {
        if (selected in labels.indices) BoxWithConstraints(Modifier.matchParentSize()) {
            val width = maxWidth / labels.size
            val offset by animateDpAsState(width * selected,
                if (InkAppearance.motionEnabled) spring(.83f, 520f) else snap(), label = "glass segment")
            Spacer(Modifier.offset(x = offset).width(width).fillMaxHeight().padding(horizontal = 1.dp)
                .glassSelection(selectedFill, shape))
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                Box(Modifier.weight(1f).heightIn(min = minimumHeight).clip(shape)
                    .selectable(active, role = Role.Tab) { if (!active) view.inkTick(); select(index) }
                    .padding(horizontal = 2.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = if (active) selectedText else normalText, fontSize = 14.sp,
                        fontWeight = if (strong && active) FontWeight.Bold else FontWeight.Normal,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

@Composable
internal fun GlassSliderThumb(accent: Color, size: Dp = 24.dp) {
    val eink = AppConfig.isEInkMode
    val shape = androidx.compose.foundation.shape.CircleShape
    Box(Modifier.size(size).shadow(if (eink) 0.dp else 2.dp, shape)
        .glassSelection(if (eink) Color.White else Paper, shape)
        .border(1.dp, if (eink) Color.Black else accent.copy(.30f), shape),
        contentAlignment = Alignment.Center) {
        Spacer(Modifier.size(size / 3f).background(accent, shape))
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
        Box(Modifier.size(48.dp,32.dp).glassSelection(tint, trackShape)
            .then(if (eink) Modifier.border(1.dp, Color.Black, trackShape) else Modifier)) {
            val thumbShape = RoundedCornerShape(13.dp)
            Spacer(Modifier.offset(x = position,y = 3.dp).size(26.dp)
                .then(if (eink) Modifier.background(thumb, thumbShape) else
                    Modifier.shadow(2.dp, thumbShape).glassSelection(thumb, thumbShape, dark = dark)))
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
