package io.legado.app.ui.main

import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.R
import io.legado.app.constant.PreferKey
import io.legado.app.help.LauncherIconHelp
import io.legado.app.ui.config.ConfigActivity
import io.legado.app.ui.config.ConfigTag
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.getPrefInt
import io.legado.app.utils.getPrefString
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.putPrefInt
import io.legado.app.utils.putPrefString
import io.legado.app.utils.startActivity
import kotlin.math.roundToInt
import splitties.init.appCtx

internal object InkAppearance {
    var landscape by mutableIntStateOf(appCtx.getPrefInt("inkLandscape", 0))
    val wash get() = when (landscape) { 1 -> .48f; 2 -> 0f; else -> 1f }
    var transparency by mutableIntStateOf(appCtx.getPrefInt("inkTransparency", 10))
    var blur by mutableIntStateOf(appCtx.getPrefInt("inkBlur", 100))
    var motion by mutableStateOf(appCtx.getPrefBoolean("inkMotion", true))
    val motionEnabled get() = motion && !io.legado.app.help.config.AppConfig.isEInkMode
    var haptic by mutableStateOf(appCtx.getPrefBoolean("inkHaptic", true))

    fun save() {
        appCtx.putPrefInt("inkLandscape", landscape)
        appCtx.putPrefInt("inkTransparency", transparency)
        appCtx.putPrefInt("inkBlur", blur)
        appCtx.putPrefBoolean("inkMotion", motion)
        appCtx.putPrefBoolean("inkHaptic", haptic)
    }
}

@Composable
private fun LandscapePreview() {
    val lake = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Paper)
        .onGloballyPositioned { origin = it.positionInRoot() }) {
        LakeArt(Modifier.matchParentSize().drawWithContent {
            lake.record { this@drawWithContent.drawContent() }
            drawLayer(lake)
        })
        GlassPane(Modifier.padding(start = 14.dp, top = 34.dp, bottom = 18.dp, end = 14.dp),
            20.dp, lake, isSystemInDarkTheme(), { origin }) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ink_launch_mark), null, Modifier.size(44.dp))
                Column(Modifier.padding(start = 10.dp)) {
                    Text("墨舟", color = Ink, fontSize = 20.sp)
                    Text(stringResource(R.string.ink_launch_tagline), color = Ink.copy(.76f), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun InkSlider(value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0,
                      finish: (() -> Unit)? = null, change: (Float) -> Unit) {
    Slider(value, change, valueRange = range, steps = steps, onValueChangeFinished = finish,
        thumb = {
            Box(Modifier.size(24.dp).background(Jade, CircleShape)
                .padding(3.dp).background(Paper, CircleShape))
        },
        track = {
            val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Jade.copy(.14f))) {
                Spacer(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Jade))
            }
        })
}

@Composable
private fun GlassLevel(label: String, value: Int, max: Float, update: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = Ink, fontSize = 15.sp)
            Text("$value%", color = Jade, fontSize = 14.sp)
        }
        InkSlider(value.toFloat(), 0f..max, finish = InkAppearance::save) { update(it.roundToInt()) }
    }
}

@Composable
private fun InteractionRow(label: String, enabled: Boolean, update: (Boolean) -> Unit) {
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
    PageFrame("外观设置", back) {
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState()).padding(bottom = bottom + 20.dp)) {
            LandscapePreview()
            SettingsGroup("主题与山水") {
                ThemeSelector(host)
                SettingsLine()
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("远山", "淡墨", "素纸").forEachIndexed { i, label ->
                        val active = style.landscape == i
                        Box(Modifier.weight(1f).clip(CircleShape)
                            .background(Jade.copy(if (active) .2f else .05f))
                            .selectable(active, role = Role.RadioButton) {
                                style.landscape = i
                                style.save()
                            }.heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = if (active) Jade else Ink, fontSize = 14.sp)
                        }
                    }
                }
            }
            SettingsGroup("液态玻璃") {
                if (io.legado.app.help.config.AppConfig.isEInkMode) {
                    Text("墨水屏模式使用纯色高对比界面，透明度和模糊设置将在退出墨水屏模式后生效。",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = Ink, fontSize = 13.sp)
                }
                GlassLevel("玻璃透明度", style.transparency, 40f) { style.transparency = it }
                if (Build.VERSION.SDK_INT >= 31) {
                    GlassLevel("背景模糊", style.blur, 180f) { style.blur = it }
                }
                TextButton(onClick = {
                    style.landscape = 0
                    style.transparency = 10
                    style.blur = 100
                    style.save()
                }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("恢复默认山水与玻璃", color = Jade)
                }
            }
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
        }
    }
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
private fun IconPicker(host: MainActivity, close: () -> Unit) {
    val keys = host.resources.getStringArray(R.array.icons)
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
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                            .background(if (chosen == i) Jade.copy(.22f) else Color.Transparent)
                            .selectable(chosen == i, role = Role.RadioButton) { chosen = i }
                            .padding(6.dp), contentAlignment = Alignment.Center) {
                            AndroidView({ ImageView(it) }, Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))) {
                                it.contentDescription = if (i == 0) "默认图标" else "图标 $i"
                                it.setImageResource(images[i])
                            }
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
