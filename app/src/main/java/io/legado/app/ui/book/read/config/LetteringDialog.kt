package io.legado.app.ui.book.read.config

import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.constant.EventBus
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.book.read.*
import io.legado.app.ui.main.Ink
import io.legado.app.ui.main.InkToggle
import io.legado.app.utils.postEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LetteringDialog : ReaderPagePanel() {
    override val panelTitle get() = "文字配色 · " + when {
        AppConfig.isEInkMode -> "墨水屏"
        AppConfig.isNightTheme -> "夜间"
        else -> "日间"
    }
    override val sections = listOf("正文", "章节标题", "标题装饰")

    @Composable
    override fun Controls(tab: Int, revision: Int) {
        val config = ReadBookConfig.durConfig
        val palette = LetteringPaint.palette()
        var scheme by remember(config.currentLettering) {
            mutableStateOf(LetteringScheme.decode(config.currentLettering, config.curTextColor(), palette))
        }
        var ornament by remember { mutableStateOf(ReadBookConfig.config.inkTitle) }
        fun commit(next: LetteringScheme) {
            scheme = next
            config.setCurTextColor(next.colors(0, palette).first())
            config.currentLettering = next.encode()
            update(2, 9, 6, 11)
            if (AppConfig.readBarStyleFollowPage) postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
        }
        val style = scheme.slots[tab]
        fun save(next: HighlightStyle) {
            commit(scheme.copy(slots = scheme.slots.toMutableList().apply { set(tab, next) }))
        }
        Preview(config, scheme, palette, ornament || tab == 2)
        if (tab == 2) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("显示标题装饰", Modifier.weight(1f), fontSize = 14.sp)
                InkToggle(ornament) {
                    ornament = it
                    ReadBookConfig.config.inkTitle = it
                    update(9, 6, 11)
                }
            }
        }
        val modes = when (tab) {
            0 -> listOf("单色", "渐变")
            1 -> listOf("跟随正文", "单色", "渐变")
            else -> listOf("跟随标题", "单色", "渐变")
        }
        val offset = if (tab == 0) 1 else 0
        ReaderTabs(modes, style.mode - offset, Modifier.fillMaxWidth()) { save(style.copy(mode = it + offset)) }
        ColorStopEditor(tab, style, palette, ::save)
        if (style.mode == 2 && style.gradient == HighlightGradient.CUSTOM) {
            Text("点选色点换色，新增颜色会插入选中点之后", color = Ink.copy(.72f), fontSize = 12.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("文字对比度保护", Modifier.weight(1f), fontSize = 14.sp)
            InkToggle(scheme.protect) { commit(scheme.copy(protect = it)) }
        }
        Text(when {
            tab == 2 && !ornament -> "装饰仅供预览，开启后才会出现在章节标题下方"
            tab != 0 && ReadBookConfig.titleMode == 2 -> "章节标题已隐藏，可在布局中恢复显示"
            else -> "仅修改当前配色的" + panelTitle.substringAfter("· ") + "样式"
        }, fontSize = 12.sp, color = Ink.copy(.68f))
    }

    @Composable
    private fun Preview(config: ReadBookConfig.Config, scheme: LetteringScheme, palette: IntArray, show: Boolean) {
        val paper by produceState<android.graphics.Bitmap?>(null, config.curBgStr()) {
            if (config.curBgType() != 0) value = withContext(Dispatchers.IO) {
                (config.curBgDrawable(640, 240) as? BitmapDrawable)?.bitmap
            }
        }
        val image = paper
        val bg = if (image != null) image.getPixel(image.width / 2, image.height / 2)
            else runCatching { android.graphics.Color.parseColor(config.curBgStr()) }.getOrDefault(ReadBookConfig.bgMeanColor)
        fun brush(slot: Int): Brush {
            val stops = scheme.colors(slot, palette).map {
                Color(if (scheme.protect) HighlightContrast.protect(it, HighlightContrast.luminance(bg), 4.5) else it)
            }
            return if (stops.size == 1) SolidColor(stops.first()) else Brush.horizontalGradient(stops)
        }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(bg))) {
            if (image != null) Image(image.asImageBitmap(), null, Modifier.matchParentSize(),
                contentScale = ContentScale.FillBounds, alpha = ReadBookConfig.bgAlpha.coerceIn(0, 100) / 100f)
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("第一章  舟过青山", style = TextStyle(brush = brush(1), fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold))
                if (show) Text("━━  •  ━━", style = TextStyle(brush = brush(2), fontSize = 11.sp))
                Text("风过竹林，一叶小舟驶入晨雾。", style = TextStyle(brush = brush(0), fontSize = 16.sp))
            }
        }
    }
}
