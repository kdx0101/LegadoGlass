package io.legado.app.ui.book.read.config

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.book.read.*
import io.legado.app.ui.main.*
import io.legado.app.help.config.ReadTipConfig as Tips

class TipConfigDialog : ReaderPagePanel() {
    override val panelTitle = "页眉与页脚"
    override val sections = listOf("页眉", "页脚", "标题", "配色")
    private val slots = listOf(
        Tips::tipHeaderLeft, Tips::tipHeaderMiddle, Tips::tipHeaderRight,
        Tips::tipFooterLeft, Tips::tipFooterMiddle, Tips::tipFooterRight
    )

    @Composable
    override fun Controls(tab: Int, revision: Int) {
        when (tab) {
            0, 1 -> Positions(tab, revision)
            2 -> {
                Text("章节标题", fontWeight = FontWeight.Medium)
                ReaderTabs(listOf("靠左", "居中", "隐藏"), ReadBookConfig.titleMode, Modifier.fillMaxWidth()) {
                    ReadBookConfig.titleMode = it
                    update(5)
                }
                if (ReadBookConfig.titleMode != 2) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("水墨标题装饰", Modifier.weight(1f))
                        InkToggle(ReadBookConfig.config.inkTitle) {
                            ReadBookConfig.config.inkTitle = it
                            update(5)
                        }
                    }
                    PageMeasure("字号增量", ReadBookConfig.titleSize, 10) {
                        ReadBookConfig.titleSize = it
                        update(8, 5)
                    }
                    PageMeasure("标题上距", ReadBookConfig.titleTopSpacing, 100) {
                        ReadBookConfig.titleTopSpacing = it
                        update(8, 5)
                    }
                    PageMeasure("标题下距", ReadBookConfig.titleBottomSpacing, 100) {
                        ReadBookConfig.titleBottomSpacing = it
                        update(8, 5)
                    }
                }
            }
            3 -> {
                val config = ReadBookConfig.config
                PageMeasure("字号", config.inkTipsSize.coerceIn(9, 18), 18, 9) {
                    config.inkTipsSize = it.coerceAtLeast(9)
                    update(2, 10, 5)
                }
                PageMeasure("不透明度", config.inkTipsOpacity, 100) {
                    config.inkTipsOpacity = it
                    update(2)
                }
                PageMeasure("底色圆角", config.inkTipsRadius, 24) {
                    config.inkTipsRadius = it
                    update(2)
                }
                ColorSetting("页眉与页脚文字", Tips.tipColor, listOf(0)) { Tips.tipColor = it }
                ColorSetting("分隔线", Tips.tipDividerColor, listOf(-1, 0)) { Tips.tipDividerColor = it }
            }
        }
    }

    @Composable
    private fun Positions(tab: Int, revision: Int) {
        val header = tab == 0
        val mode = if (header) Tips::headerMode else Tips::footerMode
        val modes = if (header) listOf("自动", "显示", "隐藏") else listOf("显示", "隐藏")
        ReaderTabs(modes, mode.get(), Modifier.fillMaxWidth()) {
            mode.set(it)
            update(2)
        }
        if (!header) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("本章进度细线", Modifier.weight(1f))
                InkToggle(ReadBookConfig.config.inkProgress) {
                    ReadBookConfig.config.inkProgress = it
                    update(2, 6)
                }
            }
        }
        if (mode.get() == modes.lastIndex) return
        if (header && mode.get() == 0) {
            Text("系统状态栏显示时，自动隐藏页眉", color = Ink.copy(.65f), fontSize = 12.sp)
        }
        var position by rememberSaveable { mutableIntStateOf(0) }
        val names = Tips.tipNames
        val fields = slots.drop(tab * 3).take(3)
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("左侧", "居中", "右侧").forEachIndexed { i, label ->
                val selected = position == i
                val shape = RoundedCornerShape(14.dp)
                Column(Modifier.weight(1f).clip(shape).background(Jade.copy(if (selected) .15f else .05f))
                    .border(1.dp, if (selected) Jade.copy(.5f) else Color.Transparent, shape)
                    .inkClick { position = i }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, fontSize = 12.sp, color = if (selected) Jade else Ink.copy(.65f))
                    Text(names.getOrNull(Tips.tipValues.indexOf(fields[i].get())) ?: "空白",
                        fontSize = 13.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
                }
            }
        }
        val target = fields[position]
        names.indices.chunked(3).forEach { indices ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                indices.forEach { i ->
                    val value = Tips.tipValues[i]
                    val active = target.get() == value
                    Text(names[i], Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                        .background(Jade.copy(if (active) .2f else .065f)).inkClick(tick = true) {
                            if (value != Tips.none) {
                                slots.filter { it.get() == value }.forEach { it.set(Tips.none) }
                            }
                            target.set(value)
                            update(2, 6)
                        }.padding(vertical = 10.dp), fontSize = 13.sp,
                        color = if (active) Jade else Ink, textAlign = TextAlign.Center)
                }
            }
        }
        Text("选择已用内容会将它移到当前位置", color = Ink.copy(.65f), fontSize = 12.sp)
    }

    @Composable
    private fun ColorSetting(label: String, value: Int, defaults: List<Int>, write: (Int) -> Unit) {
        var picking by rememberSaveable { mutableStateOf(false) }
        val selected = defaults.indexOf(value).let { if (it < 0) defaults.size else it }
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            if (selected == defaults.size) {
                Box(Modifier.size(22.dp).background(Color(value), CircleShape)
                    .border(1.dp, Ink.copy(.2f), CircleShape).inkClick { picking = true })
            }
        }
        val options = if (defaults.size == 1) listOf("跟随正文", "自定义")
            else listOf("默认", "跟随正文", "自定义")
        ReaderTabs(options, selected, Modifier.fillMaxWidth()) {
            if (it == defaults.size) picking = true else {
                write(defaults[it])
                update(2)
            }
        }
        if (picking) {
            HighlightPicker(if (value in defaults) 0xff508988.toInt() else value, { picking = false }) {
                write(it)
                picking = false
                update(2)
            }
        }
    }
}
