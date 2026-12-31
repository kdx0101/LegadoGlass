package io.legado.app.ui.book.read.config

import android.os.Bundle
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
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.help.config.TipAppearance
import io.legado.app.ui.book.read.*
import io.legado.app.ui.main.*
import io.legado.app.ui.font.FontSelectDialog
import androidx.compose.ui.text.style.TextOverflow
import io.legado.app.help.config.ReadTipConfig as Tips

class TipConfigDialog : ReaderPagePanel() {
    override val panelTitle = "页眉与页脚"
    override val sections = listOf("页眉", "页脚")
    // Keep the appearance editing target when switching header/footer tabs.
    private var editingPeriod by mutableStateOf<ReadingColorPeriod?>(null)
    private val slots = listOf(
        Tips::tipHeaderLeft, Tips::tipHeaderMiddle, Tips::tipHeaderRight,
        Tips::tipFooterLeft, Tips::tipFooterMiddle, Tips::tipFooterRight
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        editingPeriod = savedInstanceState?.getString("tipAppearancePeriod")?.let {
            runCatching { ReadingColorPeriod.valueOf(it) }.getOrNull()
        } ?: ReadingColorPeriod.current()
        childFragmentManager.setFragmentResultListener(FontSelectDialog.TIP_FONT_CHANGED, this) { _, _ ->
            // FontSelectDialog has already saved and, if needed, refreshed the live reader.
            update()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("tipAppearancePeriod", editingPeriod?.name)
    }

    @Composable
    override fun Controls(tab: Int, revision: Int) {
        val section = tab.coerceIn(sections.indices)
        Text("显示与内容", fontWeight = FontWeight.Medium, fontSize = 14.sp)
        Positions(section, revision)
        // Appearance remains available even when the corresponding tip is hidden.
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Ink.copy(.10f))
        AppearanceControls(section == 0, revision)
    }

    @Composable
    private fun AppearanceControls(header: Boolean, revision: Int) {
        val current = ReadingColorPeriod.current()
        val period = if (current == ReadingColorPeriod.E_INK) current else
            editingPeriod?.takeUnless { it == ReadingColorPeriod.E_INK } ?: current
        val config = ReadBookConfig.paletteLayout(period)
        fun save(vararg flags: Int, sharedLayoutEdit: Boolean) {
            ReadBookConfig.savePalette(period)
            update(*(if (ReadBookConfig.paletteEditAffectsReader(period, sharedLayoutEdit)) flags else intArrayOf()))
        }
        Text("样式", fontWeight = FontWeight.Medium, fontSize = 14.sp)
        PalettePeriodTabs(period) { editingPeriod = it }
        if (period != current) {
            Text("仅编辑" + period.label + "样式，不切换阅读模式；上方显示和内容仍针对当前阅读。",
                fontSize = 12.sp, color = Ink.copy(.65f))
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("页眉页脚共用样式")
                Text(if (config.separateTipStyles) "正在独立编辑" + (if (header) "页眉" else "页脚")
                    else "修改样式同时应用到页眉和页脚",
                    fontSize = 12.sp, color = Ink.copy(.65f))
            }
            InkToggle(!config.separateTipStyles) { shared ->
                config.switchTipStyles(!shared)
                save(2, 10, 5, 6, sharedLayoutEdit = true)
            }
        }
        val target = if (config.separateTipStyles) header else null
        val style = config.tipAppearance(target)
        fun write(metricsChanged: Boolean = false, sharedLayoutEdit: Boolean = true,
            transform: (TipAppearance) -> TipAppearance) {
            val previous = config.tipAppearance(target)
            val next = transform(previous)
            if (next == previous) return
            config.writeTipAppearance(target, next)
            if (metricsChanged) save(2, 10, 5, 6, sharedLayoutEdit = sharedLayoutEdit)
            else save(2, 6, sharedLayoutEdit = sharedLayoutEdit)
        }
        key(period, target) {
            Row(Modifier.fillMaxWidth().inkClick {
                FontSelectDialog.forTips(period, target).show(childFragmentManager, "tipFont")
            }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("字体", Modifier.weight(1f))
                Text(style.customFont.ifBlank {
                    when (style.face) {
                        1 -> "系统无衬线"
                        2 -> "系统衬线"
                        3 -> "系统等宽"
                        else -> "跟随正文"
                    }
                }, Modifier.widthIn(max = 160.dp), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, color = Jade)
                Text("  ›", color = Jade)
            }
            val weights = listOf(1, 0, 2)
            Text("字重", fontWeight = FontWeight.Medium, fontSize = 14.sp)
            ReaderTabs(listOf("细体", "常规", "粗体"), weights.indexOf(style.weight).coerceAtLeast(0),
                Modifier.fillMaxWidth()) { val weight = weights[it]; write(true) { latest -> latest.copy(weight = weight) } }
            PageMeasure("字号", style.size.coerceIn(9, 18), 18, 9) { val size = it; write(true) { latest -> latest.copy(size = size) } }
            Text("颜色与效果", fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text("文字与分隔线颜色按日夜分别保存；字体、字号和效果随排版主题保存。",
                color = Ink.copy(.65f), fontSize = 12.sp)
            ColorSetting("文字颜色", style.textColor(period), listOf(0)) {
                val color = it
                write(sharedLayoutEdit = false) { latest -> latest.withTextColor(period, color) }
            }
            ColorSetting("分隔线颜色", style.dividerColor(period), listOf(-1, 0)) {
                val color = it
                write(sharedLayoutEdit = false) { latest -> latest.withDividerColor(period, color) }
            }
            PageMeasure("不透明度", style.opacity.coerceIn(0, 100), 100) { val opacity = it; write { latest -> latest.copy(opacity = opacity) } }
            PageMeasure("底色圆角", style.radius.coerceIn(0, 24), 24) { val radius = it; write { latest -> latest.copy(radius = radius) } }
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
            }
        }
        if (picking) {
            HighlightPicker(if (value in defaults) 0xff508988.toInt() else value, { picking = false }) {
                write(it)
                picking = false
            }
        }
    }
}
