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
import io.legado.app.ui.book.read.*
import io.legado.app.ui.main.InkToggle
import io.legado.app.utils.postEvent

class LetteringDialog : ReaderPagePanel() {
    override val panelTitle get() = "文字配色 · " + palettePeriod()
    override val sections = listOf("正文", "章节标题", "标题装饰")

    @Composable
    override fun Controls(tab: Int, revision: Int) {
        LetteringControls(tab, showPreview = true) { flags -> update(*flags) }
    }
}

/** One editor shared by the quick palette controls and the compatibility dialog. */
@Composable
internal fun LetteringControls(tab: Int, showPreview: Boolean = true, onChanged: (IntArray) -> Unit) {
    val config = ReadBookConfig.durConfig
    val palette = LetteringPaint.palette()
    var scheme by remember(config.currentLettering, config.curTextColor()) {
        mutableStateOf(LetteringScheme.decode(config.currentLettering, config.curTextColor(), palette))
    }
    var ornament by remember(config, ReadBookConfig.config.inkTitle) {
        mutableStateOf(ReadBookConfig.config.inkTitle)
    }
    fun commit(next: LetteringScheme) {
        scheme = next
        config.setCurTextColor(next.colors(0, palette).first())
        config.currentLettering = next.encode()
        onChanged(intArrayOf(2, 9, 6, 11))
        if (AppConfig.readBarStyleFollowPage) postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
    }
    val style = scheme.slots[tab]
    fun save(next: HighlightStyle) {
        commit(scheme.copy(slots = scheme.slots.toMutableList().apply { set(tab, next) }))
    }
    if (showPreview) ReadingColorPreview(config, ReadBookConfig.config,
        showDecoration = ornament || tab == 2, scheme = scheme)
    if (tab == 2) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("显示标题装饰", Modifier.weight(1f), fontSize = 14.sp)
            InkToggle(ornament) {
                ornament = it
                ReadBookConfig.config.inkTitle = it
                onChanged(intArrayOf(9, 6, 11))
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
        Text("点选色点换色，新增颜色会插入选中点之后",
            color = LocalContentColor.current.copy(.72f), fontSize = 12.sp)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("文字对比度保护", Modifier.weight(1f), fontSize = 14.sp)
        InkToggle(scheme.protect) { commit(scheme.copy(protect = it)) }
    }
    Text(when {
        tab == 2 && !ornament -> "装饰仅供预览，开启后才会出现在章节标题下方"
        tab != 0 && ReadBookConfig.titleMode == 2 -> "章节标题已隐藏，可在布局中恢复显示"
        else -> paletteScopeHint()
    }, fontSize = 12.sp, color = LocalContentColor.current.copy(.68f))
}
