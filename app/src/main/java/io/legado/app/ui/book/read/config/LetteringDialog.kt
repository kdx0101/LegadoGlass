package io.legado.app.ui.book.read.config

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import io.legado.app.constant.EventBus
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.ui.book.read.*
import io.legado.app.ui.main.InkToggle
import io.legado.app.utils.postEvent

class LetteringDialog : ReaderPagePanel() {
    override val panelTitle get() = "文字配色 · " + palettePeriod()
    override val sections = listOf("正文", "章节标题", "标题装饰", "显示")

    @Composable
    override fun Controls(tab: Int, revision: Int) {
        if (tab == 3) {
            val config = ReadBookConfig.durConfig
            val scheme = LetteringScheme.decode(config.currentLettering, config.curTextColor(), LetteringPaint.palette())
            LetteringProtectionControl(config, scheme) { flags -> update(*flags) }
        } else LetteringControls(tab, showPreview = true) { flags -> update(*flags) }
    }
}

/** One editor shared by the quick palette controls and the compatibility dialog. */
@Composable
internal fun LetteringControls(tab: Int, showPreview: Boolean = true,
    period: ReadingColorPeriod = ReadingColorPeriod.current(), onChanged: (IntArray) -> Unit) {
    val config = ReadBookConfig.paletteConfig(period)
    val layout = ReadBookConfig.paletteLayout(period)
    val palette = LetteringPaint.palette(period)
    var scheme by remember(period, config.lettering(period), config.curTextColor(period)) {
        mutableStateOf(LetteringScheme.decode(config.lettering(period), config.curTextColor(period), palette))
    }
    val ornament = layout.inkTitle
    fun commit(next: LetteringScheme) {
        scheme = next
        writeLetteringScheme(config, next, period, onChanged)
    }
    val style = scheme.slots[tab]
    fun save(next: HighlightStyle) {
        commit(scheme.copy(slots = scheme.slots.toMutableList().apply { set(tab, next) }))
    }
    if (showPreview) ReadingColorPreview(config, layout,
        showDecoration = ornament || tab == 2, period = period, scheme = scheme)
    val modes = when (tab) {
        0 -> listOf("单色", "渐变")
        1 -> listOf("跟随正文", "单色", "渐变")
        else -> listOf("跟随标题", "单色", "渐变")
    }
    val offset = if (tab == 0) 1 else 0
    ReaderTabs(modes, style.mode - offset, Modifier.fillMaxWidth()) { save(style.copy(mode = it + offset)) }
    ColorStopEditor(tab, style, palette, ::save)
    if (style.mode == 2 && style.gradient == HighlightGradient.CUSTOM) {
        Text("点选色点换色，新增颜色会插入选中点之后",
            color = LocalContentColor.current.copy(.72f), fontSize = 12.sp)
    }
    Text(when {
        tab == 2 && !ornament -> "装饰仅供预览，可在布局 → 章节标题开启"
        tab != 0 && layout.titleMode == 2 -> "章节标题已隐藏，可在布局中恢复显示"
        else -> paletteScopeHint(period)
    }, fontSize = 12.sp, color = LocalContentColor.current.copy(.68f))
}

private fun writeLetteringScheme(config: ReadBookConfig.Config, scheme: LetteringScheme,
    period: ReadingColorPeriod, onChanged: (IntArray) -> Unit) {
    config.setCurTextColor(scheme.colors(0, LetteringPaint.palette(period)).first(), period)
    config.setLettering(period, scheme.encode())
    onChanged(intArrayOf(2, 9, 6, 11))
    if (AppConfig.readBarStyleFollowPage && ReadBookConfig.paletteEditAffectsReader(period)) {
        postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
    }
}

@Composable
internal fun LetteringProtectionControl(config: ReadBookConfig.Config, scheme: LetteringScheme,
    period: ReadingColorPeriod = ReadingColorPeriod.current(), onChanged: (IntArray) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("文字对比度保护", fontSize = 14.sp)
            Text("正文、章节标题及装饰共用", fontSize = 12.sp, color = LocalContentColor.current.copy(.65f))
        }
        InkToggle(scheme.protect) {
            writeLetteringScheme(config, scheme.copy(protect = it), period, onChanged)
        }
    }
}
