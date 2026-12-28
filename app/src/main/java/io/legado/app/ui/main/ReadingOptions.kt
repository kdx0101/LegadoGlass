package io.legado.app.ui.main

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.constant.PreferKey
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.book.read.TypographyPanel
import io.legado.app.ui.book.read.typographyTitles
import io.legado.app.ui.book.read.InkSlider
import io.legado.app.ui.book.read.AdjustGlyph
import io.legado.app.ui.book.read.config.*
import io.legado.app.ui.book.toc.rule.TxtTocRuleActivity
import io.legado.app.ui.dict.rule.DictRuleActivity
import io.legado.app.ui.font.FontSelectDialog
import io.legado.app.ui.replace.ReplaceRuleActivity
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.startActivity

internal enum class ReadingSettingsSection(val title: String) {
    COMMON("阅读设置"),
    ADVANCED("更多阅读设置"),
    RULES("规则管理")
}

@Composable
internal fun ReadingOptions(
    host: MainActivity,
    section: ReadingSettingsSection,
    back: () -> Unit,
    openAdvanced: () -> Unit = {}
) {
    var panel by rememberSaveable { mutableIntStateOf(-1) }
    var speed by remember { mutableIntStateOf(ReadBookConfig.autoReadSpeed) }
    var preload by remember { mutableIntStateOf(AppConfig.preDownloadNum) }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    PageFrame(section.title, back) {
        Column(Modifier.fillMaxSize().shelfFade(0.dp, bottom, Paper)
            .verticalScroll(rememberScrollState()).padding(bottom = bottom + 112.dp)) {
            when (section) {
                ReadingSettingsSection.RULES -> {
                    val replacements by remember { appDb.replaceRuleDao.flowAll() }.collectAsStateWithLifecycle(emptyList())
                    val toc by remember { appDb.txtTocRuleDao.observeAll() }.collectAsStateWithLifecycle(emptyList())
                    val dictionary by remember { appDb.dictRuleDao.flowAll() }.collectAsStateWithLifecycle(emptyList())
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
                ReadingSettingsSection.COMMON -> {
                    SettingsGroup("正文外观") {
                        SettingsLink("字体与排版", R.drawable.ic_edit) { panel = 0 }
                        SettingsLine()
                        SettingsLink("背景与配色", R.drawable.ic_image) { panel = 1 }
                        SettingsLine()
                        SettingsLink("高亮", R.drawable.ic_translate, "对话、提示与自定义") { panel = 4 }
                    }
                    SettingsGroup("阅读方式") {
                        SettingsLink("翻页动画", R.drawable.ic_lake_open_book) { panel = 3 }
                        SettingsLine()
                        SettingsLink("朗读设置", R.drawable.ic_read_aloud) { host.showDialogFragment<ReadAloudConfigDialog>() }
                    }
                    SettingsGroup("其他") {
                        SettingsLink("更多阅读设置", R.drawable.ic_more, "布局、评论与预下载", openAdvanced)
                    }
                }
                ReadingSettingsSection.ADVANCED -> {
                    SettingsGroup("页面布局") {
                        SettingsLink("页面边距", R.drawable.ic_shelf_depth) { host.showDialogFragment<PaddingConfigDialog>() }
                        SettingsLine()
                        SettingsLink("页眉与页脚", R.drawable.ic_reader_margins) { host.showDialogFragment<TipConfigDialog>() }
                    }
                    SettingsGroup("阅读控制") {
                        SettingsLink("自动翻页速度", R.drawable.ic_timer_black_24dp, "每页 ${speed} 秒") { panel = 5 }
                        SettingsLine()
                        SettingsLink("阅读偏好", R.drawable.ic_settings, "屏幕、翻页、正文与进阶") { host.showDialogFragment<MoreConfigDialog>() }
                        SettingsLine()
                        SettingsLink("预下载章节", R.drawable.ic_download_line,
                            if (preload == 0) "关闭" else "${preload} 章") { panel = 6 }
                    }
                    SettingsGroup("内容显示") {
                        ToggleRow(PreferKey.showChapterComments,true,R.drawable.ic_toc,"本章说","显示书源提供的章节评论入口")
                        SettingsLine()
                        ToggleRow(PreferKey.showParagraphComments,true,R.drawable.ic_edit,"段评","显示书源提供的段落评论入口")
                        SettingsLine()
                        ToggleRow(PreferKey.replaceEnableDefault,true,R.drawable.ic_find_replace,"默认正文净化","已有书籍的单独设置优先")
                    }
                }
            }
        }
    }
    if (panel < 0) return
    val palette = if (isSystemInDarkTheme()) darkColorScheme(primary = Jade, surface = Paper, onSurface = Ink)
        else lightColorScheme(primary = Jade, surface = Paper, onSurface = Ink)
    MaterialTheme(colorScheme = palette) {
        CompositionLocalProvider(LocalContentColor provides Ink) {
            InkSheet({ panel = -1 }) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).heightIn(max = 560.dp)) {
                    if (panel in typographyTitles.indices) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(typographyTitles[panel], Modifier.weight(1f), color = Ink, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                            TextButton({ panel = -1 }) { Text("完成") }
                        }
                        TypographyPanel(tab = panel, select = { panel = it }, global = true, open = { action ->
                            panel = -1
                            when (action) {
                                10 -> host.showDialogFragment<FontSelectDialog>()
                                2 -> host.showDialogFragment<BgTextConfigDialog>()
                            }
                        })
                    } else {
                        val auto = panel == 5
                        val range = if (auto) 1..120 else 0..9999
                        var value by rememberSaveable(panel) {
                            mutableIntStateOf((if (auto) speed else preload).coerceIn(range))
                        }
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
                            Text(if (auto) "自动翻页速度" else "预下载章节", fontSize = 19.sp,
                                color = Ink, fontWeight = FontWeight.Bold)
                            val summary = if (auto) "每页 $value 秒" else if (value == 0) "关闭" else "$value 章"
                            Text(summary, Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp),
                                fontSize = 22.sp, color = Jade, fontWeight = FontWeight.Medium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton({ value-- }, Modifier.semantics { contentDescription = "减少" },
                                    enabled = value > range.first) { AdjustGlyph("−") }
                                // Give small preload counts more travel while retaining the full range.
                                val max = if (auto) 119 else 10000
                                val position = if (auto) (value - 1).toFloat()
                                    else (ln(value + 1.0) / ln(10000.0) * max).toFloat()
                                InkSlider(position, max, Modifier.weight(1f).semantics {
                                    contentDescription = summary
                                }, change = { progress ->
                                    value = if (auto) progress.roundToInt() + 1 else
                                        (exp(progress / max * ln(10000.0)) - 1).roundToInt().coerceIn(range)
                                }, finish = {})
                                IconButton({ value++ }, Modifier.semantics { contentDescription = "增加" },
                                    enabled = value < range.last) { AdjustGlyph("＋") }
                            }
                            Text(if (auto) "1–120 秒，时间越短翻页越快" else "0–9999 章，设为 0 关闭预下载",
                                Modifier.align(Alignment.CenterHorizontally), color = Ink.copy(.65f), fontSize = 13.sp)
                            Row(Modifier.align(Alignment.End).padding(top = 8.dp)) {
                                TextButton({ panel = -1 }) { Text("取消") }
                                TextButton({
                                    if (auto) {
                                        ReadBookConfig.autoReadSpeed = value
                                        speed = value
                                    } else {
                                        AppConfig.preDownloadNum = value
                                        preload = value
                                    }
                                    panel = -1
                                }) { Text("保存") }
                            }
                        }
                    }
                }
            }
        }
    }
}
