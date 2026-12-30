package io.legado.app.ui.book.read

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import io.legado.app.ui.main.InkPanel
import splitties.init.appCtx
import kotlin.math.roundToInt

internal object RecentInkColors {
    private val prefs = appCtx.getSharedPreferences("readerRecentColors", 0)
    var colors by mutableStateOf(prefs.getString("colors", "").orEmpty()
        .split(",").mapNotNull { parseInkHex(it) }.distinct().take(8))
        private set

    fun add(color: Int) {
        colors = mergeRecentInkColors(colors, color)
        prefs.edit().putString("colors", colors.joinToString(",") { it.hexRgb() }).apply()
    }
}

@Composable
internal fun HighlightPicker(initial: Int, cancel: () -> Unit, apply: (Int) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var rgb by rememberSaveable { mutableIntStateOf(initial) }
    var hex by rememberSaveable { mutableStateOf(initial.hexRgb()) }
    fun update(value: Int) {
        rgb = value
        hex = value.hexRgb()
    }
    val valid = parseInkHex(hex) != null
    Dialog(onDismissRequest = cancel) {
        InkPanel(isSystemInDarkTheme(), Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = cancel) { Text("取消") }
                    Text("自定义选色", Modifier.weight(1f), fontSize = 18.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    TextButton(enabled = valid, onClick = { RecentInkColors.add(rgb); apply(rgb) }) { Text("确定") }
                }
                ReaderTabs(listOf("网格", "光谱", "滑块"), tab, Modifier.fillMaxWidth()) { tab = it }
                when (tab) {
                    0 -> ColorGrid(rgb, ::update)
                    1 -> Spectrum(rgb, ::update)
                    else -> Channels(rgb, ::update)
                }
                if (RecentInkColors.colors.isNotEmpty()) {
                    Text("最近使用", fontSize = 12.sp, color = LocalContentColor.current.copy(.7f))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RecentInkColors.colors.forEach { color ->
                            Box(Modifier.size(36.dp).clip(CircleShape).clickable { update(color) }
                                .padding(3.dp).background(Color(color), CircleShape)
                                .border(1.dp, LocalContentColor.current.copy(.25f), CircleShape)
                                .semantics { contentDescription = "最近颜色 #" + color.hexRgb() })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(50.dp).clip(CircleShape).background(Color(rgb))
                        .border(1.dp, LocalContentColor.current.copy(.25f), CircleShape)
                        .clickable { update(initial) }.semantics { contentDescription = "恢复原色" })
                    OutlinedTextField(hex, { input ->
                        val digits = input.trim().removePrefix("#")
                        if (digits.length <= 6 && digits.all { it.digitToIntOrNull(16) != null }) {
                            hex = digits.uppercase()
                            parseInkHex(hex)?.let { rgb = it }
                        }
                    }, Modifier.weight(1f), singleLine = true, isError = !valid,
                        label = { Text(if (valid) "十六进制" else "请输入六位色值") },
                        prefix = { Text("#") }, shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
                }
                Text("“风停了，我们去看海吧。”", Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                    .padding(12.dp), color = Color(rgb), fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun ColorGrid(rgb: Int, update: (Int) -> Unit) {
    val grid = remember {
        List(9) { row ->
            List(10) { col ->
                if (row == 0) Color.hsv(0f, 0f, 1f - col / 9f)
                else Color.hsv(col * 36f, minOf(.94f, row * .22f), 1f - maxOf(0, row - 4) * .16f)
            }
        }
    }
    Column(Modifier.clip(RoundedCornerShape(14.dp))) {
        grid.forEach { colors ->
            Row {
                colors.forEach { color ->
                    val value = color.toArgb()
                    Box(Modifier.weight(1f).height(22.dp).background(color)
                        .semantics { contentDescription = "#${value.hexRgb()}" }
                        .clickable { update(value) }, contentAlignment = Alignment.Center) {
                        if (value == rgb) Box(Modifier.size(15.dp).border(2.dp,
                            if (color.luminance() > .35f) Color.Black else Color.White, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun Spectrum(rgb: Int, update: (Int) -> Unit) {
    val hsv = remember { FloatArray(3).also { AndroidColor.colorToHSV(rgb, it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1]) }
    var brightness by remember { mutableFloatStateOf(hsv[2]) }
    var last by remember { mutableIntStateOf(rgb) }
    LaunchedEffect(rgb) {
        if (last != rgb) {
            AndroidColor.colorToHSV(rgb, hsv)
            hue = hsv[0]
            saturation = hsv[1]
            brightness = hsv[2]
            last = rgb
        }
    }
    fun commit() {
        last = Color.hsv(hue, saturation, brightness).toArgb()
        update(last)
    }
    Column {
        val spectrum = remember { Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) }) }
        Canvas(Modifier.fillMaxWidth().height(152.dp).clip(RoundedCornerShape(14.dp))
            .semantics { contentDescription = "拖动选择色相和饱和度" }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun move(pos: Offset) {
                        hue = (pos.x / size.width).coerceIn(0f, 1f) * 360f
                        saturation = 1f - (pos.y / size.height).coerceIn(0f, 1f)
                        commit()
                    }
                    down.consume()
                    move(down.position)
                    do {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        move(change.position)
                    } while (change.pressed)
                }
            }) {
            drawRect(spectrum)
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(0f), Color.White)))
            drawRect(Color.Black.copy(1f - brightness))
            val center = Offset(hue / 360f * size.width, (1f - saturation) * size.height)
            drawCircle(Color.Black.copy(.6f), 9.dp.toPx(), center, style = Stroke(4.dp.toPx()))
            drawCircle(Color.White, 9.dp.toPx(), center, style = Stroke(2.dp.toPx()))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("明度", fontSize = 14.sp)
            Slider(brightness, { brightness = it; commit() }, Modifier.weight(1f).padding(horizontal = 10.dp))
            Text("${(brightness * 100).roundToInt()}%", fontSize = 13.sp)
        }
    }
}

@Composable
private fun Channels(rgb: Int, update: (Int) -> Unit) {
    Column(Modifier.height(200.dp), verticalArrangement = Arrangement.SpaceEvenly) {
        listOf("红", "绿", "蓝").forEachIndexed { index, label ->
            val shift = 16 - index * 8
            val value = rgb ushr shift and 255
            val color = listOf(Color(0xffcd4951), Color(0xff218463), Color(0xff347ccc))[index]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label)
                Slider(value.toFloat(), { newValue ->
                    update((rgb and (255 shl shift).inv()) or (newValue.roundToInt() shl shift))
                }, Modifier.weight(1f).padding(horizontal = 10.dp).semantics { contentDescription = label },
                    valueRange = 0f..255f, colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color))
                Text(value.toString(), Modifier.width(32.dp), fontSize = 14.sp)
            }
        }
    }
}
