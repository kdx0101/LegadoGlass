package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.constant.PreferKey
import io.legado.app.data.appDb
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.book.read.AdjustGlyph
import io.legado.app.ui.book.read.InkSlider
import io.legado.app.ui.book.read.TypographyPanel
import io.legado.app.ui.book.toc.rule.TxtTocRuleActivity
import io.legado.app.ui.dict.rule.DictRuleActivity
import io.legado.app.ui.replace.ReplaceRuleActivity
import io.legado.app.utils.startActivity
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Defaults that should be adjustable without opening a book.
 * Appearance, layout, narration and reader preferences belong in the reader,
 * where the effect can be seen immediately.
 */
@Composable
internal fun ReadingDefaults() {
    var panel by rememberSaveable { mutableStateOf<String?>(null) }
    var preload by remember { mutableIntStateOf(AppConfig.preDownloadNum) }
    SettingsGroup("默认阅读行为") {
        SettingsLink("默认翻页动画", R.drawable.ic_lake_open_book,
            listOf("覆盖", "滑动", "仿真", "滚动", "无动画").getOrNull(ReadBookConfig.pageAnim)) {
            panel = "animation"
        }
        SettingsLine()
        SettingsLink("预下载章节", R.drawable.ic_download_line,
            if (preload == 0) "关闭" else "${preload} 章") { panel = "preload" }
        SettingsLine()
        ToggleRow(PreferKey.showChapterComments, true, R.drawable.ic_toc,
            "本章说", "显示书源提供的章节评论入口")
        SettingsLine()
        ToggleRow(PreferKey.showParagraphComments, true, R.drawable.ic_edit,
            "段评", "显示书源提供的段落评论入口")
        SettingsLine()
        ToggleRow(PreferKey.showGodComments, true, R.drawable.ic_bookmark,
            "神评论", "显示兼容书源提供的精选评论；无评论数据时不显示")
        SettingsLine()
        ToggleRow(PreferKey.replaceEnableDefault, true, R.drawable.ic_find_replace,
            "默认正文净化", "已有书籍的单独设置优先")
    }
    when (panel) {
        "animation" -> InkSheet({ panel = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).heightIn(max = 560.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("默认翻页动画", Modifier.weight(1f), color = Ink,
                        fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    InkDoneButton({ panel = null })
                }
                Text("只影响使用默认设置的书籍，不修改已有的单书设置。",
                    color = Ink.copy(.65f), fontSize = 13.sp)
                // The global variant does not reset a currently open book's override.
                TypographyPanel(open = {}, tab = 3, select = {}, global = true)
            }
        }
        "preload" -> PreloadSheet(preload, close = { panel = null }, save = {
            AppConfig.preDownloadNum = it
            preload = it
            panel = null
        })
    }
}

@Composable
private fun PreloadSheet(initial: Int, close: () -> Unit, save: (Int) -> Unit) {
    var value by rememberSaveable { mutableIntStateOf(initial.coerceIn(0, 9999)) }
    val max = 10000
    val position = (ln(value + 1.0) / ln(10000.0) * max).toFloat()
    val summary = if (value == 0) "关闭" else "$value 章"
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false)
            .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp)) {
            Text("预下载章节", fontSize = 19.sp, color = Ink, fontWeight = FontWeight.Bold)
            Text(summary, Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp),
                fontSize = 22.sp, color = Jade, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ value-- }, Modifier.semantics { contentDescription = "减少" },
                    enabled = value > 0) { AdjustGlyph("−") }
                InkSlider(position, max, Modifier.weight(1f).semantics { contentDescription = summary },
                    change = { progress ->
                        value = (exp(progress / max * ln(10000.0)) - 1).roundToInt().coerceIn(0, 9999)
                    }, finish = {})
                IconButton({ value++ }, Modifier.semantics { contentDescription = "增加" },
                    enabled = value < 9999) { AdjustGlyph("＋") }
            }
            Text("0–9999 章，设为 0 关闭预下载", Modifier.align(Alignment.CenterHorizontally),
                color = Ink.copy(.65f), fontSize = 13.sp)
        }
        InkSheetFooter {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InkSheetSecondaryAction("取消", close, Modifier.weight(1f))
                InkSheetPrimaryAction("保存", { save(value) }, Modifier.weight(2f))
            }
        }
    }
}

@Composable
internal fun RuleSettings(host: MainActivity, back: () -> Unit) {
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val replacements by remember { appDb.replaceRuleDao.flowAll() }.collectAsStateWithLifecycle(emptyList())
    val toc by remember { appDb.txtTocRuleDao.observeAll() }.collectAsStateWithLifecycle(emptyList())
    val dictionary by remember { appDb.dictRuleDao.flowAll() }.collectAsStateWithLifecycle(emptyList())
    PageFrame("规则管理", back) {
        Column(Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState()).padding(bottom = bottom + 20.dp)) {
            SettingsGroup("正文处理") {
                SettingsLink("正文替换", R.drawable.ic_edit, "已启用 ${replacements.count { it.isEnabled }} 条") {
                    host.startActivity<ReplaceRuleActivity>()
                }
            }
            SettingsGroup("目录与查词") {
                SettingsLink("TXT 目录识别", R.drawable.ic_toc, "已启用 ${toc.count { it.enable }} 条") {
                    host.startActivity<TxtTocRuleActivity>()
                }
                SettingsLine()
                SettingsLink("字典规则", R.drawable.ic_translate, "已启用 ${dictionary.count { it.enabled }} 条") {
                    host.startActivity<DictRuleActivity>()
                }
            }
        }
    }
}
