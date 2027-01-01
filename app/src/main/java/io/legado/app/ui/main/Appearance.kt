package io.legado.app.ui.main

import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.R
import io.legado.app.constant.PreferKey
import io.legado.app.help.LauncherIconHelp
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.config.ConfigActivity
import io.legado.app.ui.config.ConfigTag
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.getPrefInt
import io.legado.app.utils.putPrefInt
import io.legado.app.utils.getPrefString
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.putPrefString
import io.legado.app.utils.startActivity
import kotlin.math.roundToInt
import splitties.init.appCtx

internal object InkAppearance {
    val wash get() = InkThemes.current.strength / 100f
    val transparency get() = InkThemes.current.transparency
    val blur get() = InkThemes.current.blur
    var motion by mutableStateOf(appCtx.getPrefBoolean("inkMotion", true))
    val motionEnabled get() = motion && !io.legado.app.help.config.AppConfig.isEInkMode
    var haptic by mutableStateOf(appCtx.getPrefBoolean("inkHaptic", true))

    fun save() {
        InkThemes.save()
        appCtx.putPrefBoolean("inkMotion", motion)
        appCtx.putPrefBoolean("inkHaptic", haptic)
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun InkSlider(value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0,
                      finish: (() -> Unit)? = null, change: (Float) -> Unit) {
    Slider(value, change, valueRange = range, steps = steps, onValueChangeFinished = finish,
        thumb = {
            GlassSliderThumb(Jade, 24.dp)
        },
        track = {
            val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Jade.copy(.14f))) {
                Spacer(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Jade))
            }
        })
}

@Composable
internal fun GlassLevel(label: String, value: Int, max: Float, update: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = Ink, fontSize = 15.sp)
            Text("$value%", color = Jade, fontSize = 14.sp)
        }
        InkSlider(value.toFloat(), 0f..max, finish = InkAppearance::save) { update(it.roundToInt()) }
    }
}

@Composable
internal fun InteractionRow(label: String, enabled: Boolean, update: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) {
        update(it)
        InkAppearance.save()
    }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Ink, fontSize = 15.sp)
        InkToggle(enabled)
    }
}

@Composable
internal fun AppearancePage(host: MainActivity, back: () -> Unit) {
    val style = InkAppearance
    var font by remember { mutableIntStateOf(host.getPrefInt(PreferKey.fontScale, 0)) }
    var icons by remember { mutableStateOf(false) }
    var fonts by remember { mutableStateOf(false) }
    var resetAppearance by remember { mutableStateOf(false) }
    PageFrame("外观设置", back) {
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottom + 20.dp)) {
            ThemeStudio(host)
            SettingsGroup("封面") {
                SettingsLink("封面设置", R.drawable.ic_lake_open_book) {
                    host.startActivity<ConfigActivity> { putExtra("configTag", ConfigTag.COVER_CONFIG) }
                }
            }
            SettingsGroup("界面与启动") {
                SettingsLink("界面字号", R.drawable.ic_settings,
                    if (font == 0) "跟随系统" else "${font * 10}%") { fonts = true }
                SettingsLine()
                SettingsLink("启动页", R.drawable.ic_image) {
                    host.startActivity<ConfigActivity> { putExtra("configTag", ConfigTag.WELCOME_CONFIG) }
                }
                if (Build.VERSION.SDK_INT >= 26) {
                    SettingsLine()
                    SettingsLink("应用图标", R.drawable.ic_image) { icons = true }
                }
            }
            SettingsGroup("交互反馈") {
                if (io.legado.app.help.config.AppConfig.isEInkMode) {
                    Text("墨水屏模式下关闭过渡和按压动效，退出后恢复你的设置。",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = Ink, fontSize = 13.sp)
                }
                InteractionRow("过渡与按压动效", style.motion) { style.motion = it }
                SettingsLine()
                InteractionRow("轻触反馈", style.haptic) { style.haptic = it }
            }
            TextButton(onClick = { resetAppearance = true },
                Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                Text("恢复默认外观", color = Ink.copy(.76f), fontSize = 14.sp)
            }
        }
    }
    if (resetAppearance) AppearanceResetSheet { resetAppearance = false }
    if (fonts) InkSheet({ fonts = false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
            var draft by remember { mutableIntStateOf(font) }
            Text("界面字号", color = Ink, fontSize = 19.sp)
            Text("以墨为海，执卷为舟", Modifier.padding(vertical = 18.dp), color = Ink,
                fontSize = if (draft == 0) (16 * android.content.res.Resources.getSystem().configuration.fontScale /
                    androidx.compose.ui.platform.LocalDensity.current.fontScale).sp
                else (1.6f * draft / androidx.compose.ui.platform.LocalDensity.current.fontScale).sp)
            Text(if (draft == 0) "跟随系统" else "${draft * 10}%", color = Jade)
            InkSlider(if (draft == 0) 7f else draft.toFloat(), 7f..16f, steps = 8) {
                draft = it.roundToInt().let { n -> if (n == 7) 0 else n }
            }
            TextButton(onClick = {
                fonts = false
                if (font != draft) {
                    font = draft
                    host.putPrefInt(PreferKey.fontScale, draft)
                    host.recreate()
                }
            }) { Text("应用字号", color = Jade) }
        }
    }
    if (icons) IconPicker(host) { icons = false }
}

@Composable
private fun AppearanceResetSheet(close: () -> Unit) {
    var selected by remember { mutableStateOf(if (AppConfig.isNightTheme) AppearanceResetScope.NIGHT else AppearanceResetScope.DAY) }
    val destructive = if (AppConfig.isEInkMode) Ink else MaterialTheme.colorScheme.error
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("恢复默认外观", color = Ink, fontSize = 19.sp)
            Text("仅重置所选外观的背景、主色和液态玻璃参数。已保存主题、阅读排版、应用图标及其他设置不受影响。",
                color = Ink.copy(.78f), fontSize = 13.sp, lineHeight = 19.sp)
            Column(Modifier.fillMaxWidth().selectableGroup()) {
                AppearanceResetScope.entries.forEach { option ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (selected == option) Jade.copy(.10f) else Color.Transparent)
                        .selectable(selected == option, role = Role.RadioButton) { selected = option }
                        .heightIn(min = 48.dp).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected == option, onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = Jade, unselectedColor = Ink.copy(.52f)))
                        Text(option.label, Modifier.weight(1f).padding(start = 12.dp), color = Ink, fontSize = 15.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val shape = RoundedCornerShape(24.dp)
                TextButton(close, Modifier.weight(1f).heightIn(min = 48.dp).background(Ink.copy(.07f), shape)) {
                    Text("取消", color = Ink)
                }
                TextButton({
                    InkThemes.resetAppearance(selected)
                    close()
                }, Modifier.weight(1f).heightIn(min = 48.dp).background(destructive.copy(.12f), shape)) {
                    Text("确认重置", color = destructive)
                }
            }
        }
    }
}

@Composable
private fun IconPicker(host: MainActivity, close: () -> Unit) {
    val keys = host.resources.getStringArray(R.array.icons)
    val names = host.resources.getStringArray(R.array.icon_names)
    val images = listOf(R.mipmap.ic_launcher, R.mipmap.launcher1, R.mipmap.launcher2,
        R.mipmap.launcher3, R.mipmap.launcher4, R.mipmap.launcher5, R.mipmap.launcher6)
    val current = keys.indexOf(host.getPrefString(PreferKey.launcherIcon)).coerceAtLeast(0)
    var chosen by remember { mutableIntStateOf(current) }
    InkSheet(close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
            Text("应用图标", color = Ink, fontSize = 19.sp)
            images.indices.chunked(4).forEach { row ->
                Row(Modifier.padding(vertical = 6.dp)) {
                    row.forEach { i ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                            .background(if (chosen == i) Jade.copy(.22f) else Color.Transparent)
                            .selectable(chosen == i, role = Role.RadioButton) { chosen = i }
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            AndroidView({ ImageView(it) }, Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))) {
                                it.contentDescription = names[i]
                                it.setImageResource(images[i])
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(names[i], color = Ink, fontSize = 12.sp,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                    if (row.size < 4) Spacer(Modifier.weight((4 - row.size).toFloat()))
                }
            }
            Text("更换后桌面可能需要刷新或重新添加快捷方式。", color = Ink.copy(.7f), fontSize = 13.sp)
            TextButton(onClick = {
                LauncherIconHelp.changeIcon(keys[chosen])
                host.putPrefString(PreferKey.launcherIcon, keys[chosen])
                close()
            }, enabled = chosen != current) { Text("确认更换") }
        }
    }
}
