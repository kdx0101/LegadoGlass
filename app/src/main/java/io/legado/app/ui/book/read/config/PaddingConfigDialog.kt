package io.legado.app.ui.book.read.config

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.legado.app.help.config.ReadBookConfig as Config
import io.legado.app.ui.main.InkToggle

class PaddingConfigDialog : ReaderPagePanel() {
    override val panelTitle = "页面边距"
    override val sections = listOf("正文", "页眉", "页脚")
    private val margins = listOf(
        listOf(Config::paddingTop, Config::paddingBottom, Config::paddingLeft, Config::paddingRight),
        listOf(Config::headerPaddingTop, Config::headerPaddingBottom, Config::headerPaddingLeft, Config::headerPaddingRight),
        listOf(Config::footerPaddingTop, Config::footerPaddingBottom, Config::footerPaddingLeft, Config::footerPaddingRight)
    )

    @Composable
    override fun Controls(tab: Int, revision: Int) {
        val labels = listOf("上边距", "下边距", "左边距", "右边距")
        var linked by rememberSaveable { mutableStateOf(false) }
        margins[tab].forEachIndexed { i, field ->
            PageMeasure(labels[i], field.get(), if (tab == 0 && i == 0) 200 else 100) {
                field.set(it)
                if (linked && i >= 2) margins[tab][5 - i].set(it)
                if (tab == 0) update(10, 5) else update(2)
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("左右同步调整", Modifier.weight(1f))
            InkToggle(linked) { linked = it }
        }
        if (tab != 0) {
            val line = if (tab == 1) Config::showHeaderLine else Config::showFooterLine
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("显示分隔线", Modifier.weight(1f))
                InkToggle(line.get()) {
                    line.set(it)
                    update(2)
                }
            }
        }
    }
}
