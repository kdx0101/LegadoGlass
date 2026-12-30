package io.legado.app.ui.book.read.config

import android.content.DialogInterface
import android.os.Bundle
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.R
import io.legado.app.constant.EventBus
import io.legado.app.constant.PreferKey
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.model.ReadBook
import io.legado.app.ui.book.read.ReadBookActivity
import io.legado.app.ui.main.Ink
import io.legado.app.ui.main.InkToggle
import io.legado.app.ui.main.Jade
import io.legado.app.ui.main.inkClick
import io.legado.app.ui.widget.number.NumberPickerDialog
import io.legado.app.utils.canvasrecorder.CanvasRecorderFactory
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.getPrefString
import io.legado.app.utils.postEvent
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.putPrefString
import io.legado.app.ui.book.read.ReaderTabs
import io.legado.app.utils.ChineseUtils
import com.github.liuyueyi.quick.transfer.constants.TransType

class MoreConfigDialog : ReaderPagePanel() {
    override val panelTitle = "阅读偏好"
    override val sections = listOf("屏幕", "翻页", "正文", "进阶")
    private val reader get() = activity as? ReadBookActivity

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        reader?.let { it.bottomDialog++ }
        super.onFragmentCreated(view, savedInstanceState)
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        reader?.let { it.bottomDialog-- }
    }

    @Composable
    override fun Controls(tab: Int, revision: Int) {
        when (tab) {
            0 -> {
                Group("方向与常亮") {
                    Choice("屏幕方向", PreferKey.screenOrientation, R.array.screen_direction_title,
                        R.array.screen_direction_value) { reader?.setOrientation() }
                    Choice("屏幕常亮", PreferKey.keepLight, R.array.screen_time_out,
                        R.array.screen_time_out_value) { postEvent(PreferKey.keepLight, true) }
                }
                Group("系统栏") {
                    val hidden = Toggle("隐藏状态栏", PreferKey.hideStatusBar) {
                        ReadBookConfig.hideStatusBar = it
                        update(0, 2)
                    }
                    if (!hidden) Choice("状态栏背景保护", PreferKey.statusBarProtection,
                        R.array.reader_status_protection_names, R.array.reader_status_protection_values) { update(0) }
                    Toggle("隐藏导航栏", PreferKey.hideNavigationBar) {
                        ReadBookConfig.hideNavigationBar = it
                        update(0, 2)
                    }
                }
                Group("横屏与平板") {
                    Choice("双页显示", PreferKey.doublePageHorizontal, R.array.double_page_title,
                        R.array.double_page_value) { update(10, 5) }
                }
            }
            1 -> {
                Group("触屏操作") {
                    Link("点击区域", "自定义") {
                        ClickActionConfigDialog().show(childFragmentManager, "readerClickRegions")
                    }
                    val system = ViewConfiguration.get(requireContext()).scaledTouchSlop
                    var distance by remember { mutableIntStateOf(AppConfig.pageTouchSlop) }
                    Link("滑动翻页距离", if (distance == 0) "系统默认 · $system px" else "$distance px") {
                        NumberPickerDialog(requireContext())
                            .setTitle(getString(R.string.page_touch_slop_dialog_title))
                            .setMaxValue(9999).setMinValue(0).setValue(distance).show {
                                distance = it
                                AppConfig.pageTouchSlop = it
                                update(4)
                            }
                    }
                    Toggle("关闭滚动模式点击动画", PreferKey.noAnimScrollPage) {
                        reader?.let { ReadBook.callBack?.upPageAnim() }
                    }
                }
                Group("按键与鼠标") {
                    if (Toggle("音量键翻页", PreferKey.volumeKeyPage, true)) {
                        Toggle("朗读时也允许音量键翻页", PreferKey.volumeKeyPageOnPlay, true)
                    }
                    Toggle("长按按键连续翻页", PreferKey.keyPageOnLongPress)
                    Toggle("鼠标滚轮翻页", PreferKey.mouseWheelPage, true)
                    Link("自定义翻页键") { PageKeyDialog(requireContext()).show() }
                }
            }
            2 -> {
                Group("文字转换") {
                    var conversion by remember { mutableIntStateOf(AppConfig.chineseConverterType) }
                    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("简繁转换", Modifier.weight(1f), color = Ink, fontSize = 15.sp)
                        ReaderTabs(listOf("原文", "简体", "繁体"), conversion, Modifier.fillMaxWidth(.68f)) {
                            conversion = it
                            AppConfig.chineseConverterType = it
                            ChineseUtils.unLoad(*TransType.entries.toTypedArray())
                            update(5)
                        }
                    }
                }
                Group("选文与插图") {
                    if (Toggle("允许选择文字", PreferKey.textSelectAble, true) {
                            postEvent(PreferKey.textSelectAble, it)
                        }) {
                        Toggle("展开选文菜单", PreferKey.expandTextMenu) { reader?.textActionMenu?.upMenu() }
                    }
                    Toggle("点击插图预览", PreferKey.previewImageByClick)
                }
            }
            3 -> {
                Group("阅读行为") {
                    Toggle("自动换源", PreferKey.autoChangeSource, true)
                    Toggle("阅读时禁用返回键", "disableReturnKey")
                    Toggle("菜单跟随纯色背景", PreferKey.readBarStyleFollowPage) {
                        postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
                    }
                }
                Group("屏幕适配") {
                    Toggle("延伸到刘海区域", PreferKey.readBodyToLh, true) {
                        ReadBookConfig.readBodyToLh = it
                        reader?.recreate()
                    }
                    Toggle("避开屏幕开孔", PreferKey.paddingDisplayCutouts) { update(2) }
                }
                Group("性能") {
                    Toggle("插图抗锯齿", PreferKey.antiAlias) { update(8, 5) }
                    if (CanvasRecorderFactory.isSupport) Toggle("优化正文绘制", PreferKey.optimizeRender) {
                        if (reader != null) {
                            ReadBook.callBack?.upPageAnim(true)
                            update(8, 5)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Group(title: String, body: @Composable ColumnScope.() -> Unit) {
        Text(title, Modifier.padding(start = 6.dp, top = 6.dp), color = Jade,
            fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp))
            .background(MaterialTheme.colorScheme.surface.copy(.64f))
            .padding(horizontal = 14.dp, vertical = 3.dp), content = body)
    }

    @Composable
    private fun Toggle(label: String, key: String, default: Boolean = false,
                       changed: (Boolean) -> Unit = {}): Boolean {
        var checked by remember(key) { mutableStateOf(requireContext().getPrefBoolean(key, default)) }
        fun save(value: Boolean) {
            checked = value
            requireContext().putPrefBoolean(key, value)
            changed(value)
        }
        Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = ::save)
            .heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f).padding(vertical = 12.dp),
                color = Ink, fontSize = 15.sp)
            InkToggle(checked)
        }
        return checked
    }

    @Composable
    private fun Link(label: String, summary: String = "", onClick: () -> Unit) {
        Row(Modifier.fillMaxWidth().inkClick(action = onClick).heightIn(min = 50.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = Ink, fontSize = 15.sp)
            if (summary.isNotBlank()) Text(summary, Modifier.widthIn(max = 142.dp),
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = Jade, fontSize = 13.sp)
            Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(18.dp), tint = Jade)
        }
    }

    @Composable
    private fun Choice(label: String, key: String, labelsId: Int, valuesId: Int, changed: () -> Unit) {
        val names = resources.getStringArray(labelsId)
        val values = resources.getStringArray(valuesId)
        var selected by remember(key) {
            mutableIntStateOf(values.indexOf(requireContext().getPrefString(key, values.first()).orEmpty()).coerceAtLeast(0))
        }
        var expanded by rememberSaveable(key) { mutableStateOf(false) }
        Link(label, names[selected]) { expanded = !expanded }
        if (expanded) {
            Column(Modifier.fillMaxWidth().background(Jade.copy(.07f), RoundedCornerShape(14.dp))) {
                names.forEachIndexed { i, name ->
                    Row(Modifier.fillMaxWidth().inkClick(tick = true) {
                        expanded = false
                        if (i != selected) {
                            selected = i
                            requireContext().putPrefString(key, values[i])
                            changed()
                        }
                    }.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), color = if (i == selected) Jade else Ink, fontSize = 14.sp)
                        if (i == selected) Icon(painterResource(R.drawable.ic_check), "已选",
                            Modifier.size(18.dp), tint = Jade)
                    }
                }
            }
        }
    }
}
