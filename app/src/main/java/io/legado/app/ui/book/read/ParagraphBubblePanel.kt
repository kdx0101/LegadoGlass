package io.legado.app.ui.book.read

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.book.read.page.entities.column.ParagraphBubblePainter
import io.legado.app.ui.book.read.page.entities.column.commentBackgroundDark
import io.legado.app.ui.book.read.page.entities.column.paragraphBubbleInk
import io.legado.app.ui.main.InkSheet
import io.legado.app.ui.main.InkSheetFooter
import io.legado.app.ui.main.InkSheetPrimaryAction

@Composable
internal fun ParagraphBubblePanel() {
    var selected by remember { mutableStateOf(ParagraphBubbleSetting.style) }
    var open by remember { mutableStateOf(false) }
    val ink = MaterialTheme.colorScheme.onSurface
    val primary = MaterialTheme.colorScheme.primary
    val dark = commentBackgroundDark()
    val tint = paragraphBubbleInk(dark)
    val paper = ReadBookConfig.bgMeanColor.takeIf { it ushr 24 == 255 }?.let { Color(it) }
        ?: if (dark) Color(0xff202827) else Color(0xfff4f5ef)
    val eink = AppConfig.isEInkMode
    val shape = RoundedCornerShape(15.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(primary.copy(.07f))
        .clickable(role = Role.Button, onClickLabel = "选择段评气泡样式") { open = true }
        .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text("段评气泡", fontSize = 15.sp)
            Text(selected.label, fontSize = 12.sp, color = ink.copy(.68f))
        }
        BadgePreview(selected, paper, tint, dark, eink, Modifier.width(68.dp).height(36.dp))
        Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(18.dp), tint = primary)
    }
    if (open) InkSheet({ open = false }) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("段评气泡样式", fontSize = 21.sp)
            Text("全局生效，颜色自动适配阅读背景；切换样式不改变段评入口。", fontSize = 12.sp, color = ink.copy(.7f))
            ParagraphBubbleStyle.entries.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { style ->
                        val active = style == selected
                        Column(Modifier.weight(1f).clip(shape).background(primary.copy(if (active) .10f else .04f))
                            .border(1.dp, primary.copy(if (active) .85f else .12f), shape)
                            .selectable(active, role = Role.RadioButton) {
                                selected = style
                                ParagraphBubbleSetting.select(style)
                            }.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            BadgePreview(style, paper, tint, dark, eink, Modifier.fillMaxWidth().height(46.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(style.label, color = if (active) primary else ink, fontSize = 14.sp)
                                if (active) Icon(painterResource(R.drawable.ic_check), "已选",
                                    Modifier.size(14.dp), tint = primary)
                            }
                        }
                    }
                }
            }
            Text("只有图片且无法读取评论数的书源，保留原气泡与真实数字。", fontSize = 12.sp, color = ink.copy(.62f))
        }
        InkSheetFooter { InkSheetPrimaryAction("完成", { open = false }, Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun BadgePreview(style: ParagraphBubbleStyle, paper: Color, tint: Int, dark: Boolean,
                         eink: Boolean, modifier: Modifier) {
    val painter = remember { ParagraphBubblePainter() }
    Canvas(modifier.clip(RoundedCornerShape(10.dp)).background(paper)) {
        val font = minOf(size.height * .72f, size.width / 2.1f)
        val width = font * 1.85f
        drawIntoCanvas { canvas ->
            painter.draw(canvas.nativeCanvas, (size.width - width) / 2f, (size.width + width) / 2f,
                size.height / 2f, font, "36", style, tint, dark, eink)
        }
    }
}
