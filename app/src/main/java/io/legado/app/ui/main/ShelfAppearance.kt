package io.legado.app.ui.main

import android.content.SharedPreferences
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.legado.app.R

internal enum class ShelfOption(val title: String, val initial: Int = 1, vararg val choices: String) {
    Recent("最近阅读卡片（宫格、列表）"), Summary("书架汇总"), Filters("筛选与排序"),
    Unread("未读章节数"), Updates("章节更新标识"), Progress("阅读进度"),
    Columns("每行数量",0,"3 本","4 本","5 本"), Lines("书名行数",1,"1 行","2 行"),
    Radius("封面圆角",1,"小","标准","大"), Shadow("封面阴影"),
    Density("列表密度",1,"紧凑","标准","宽松"), Author("作者"), Latest("最新章节"),
    Labels("书籍标签"), Time("更新时间"),
    Angle("倾斜角度",1,"25°","42°","55°"), Size("封面大小",1,"小","标准","大"),
    Depth("景深效果"), Motion("滑动动画"), Card("底部信息卡")
}

internal class ShelfStyle(private val prefs: SharedPreferences) {
    private val values = mutableStateMapOf<ShelfOption,Int>()
    operator fun get(option: ShelfOption) = values[option]
        ?: prefs.getInt("style_${option.name}",option.initial).coerceIn(0,maxOf(1,option.choices.lastIndex))
    fun show(option: ShelfOption) = get(option) == 1
    fun set(option: ShelfOption, value: Int) {
        values[option] = value
        prefs.edit().putInt("style_${option.name}",value).apply()
    }
}

internal val LocalShelf = staticCompositionLocalOf<ShelfStyle> { error("Missing shelf style") }

@Composable
internal fun ShelfAppearance(style: ShelfStyle, close: () -> Unit) {
    InkSheet(close) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("书架外观",Modifier.weight(1f),fontSize = 20.sp,color = Ink,fontWeight = FontWeight.Bold)
            Text("完成",Modifier.inkClick(true,close).padding(vertical = 12.dp),color = Jade)
        }
        Column(Modifier.fillMaxWidth().weight(1f,false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            for (option in ShelfOption.values()) {
                val group = when(option) {
                    ShelfOption.Recent -> "通用"
                    ShelfOption.Columns -> "九宫格"
                    ShelfOption.Density -> "列表"
                    ShelfOption.Angle -> "3D 轮播"
                    else -> null
                }
                if (group != null) Text(group,Modifier.padding(top = 14.dp,bottom = 6.dp),color = Jade,
                    fontSize = 14.sp,fontWeight = FontWeight.Bold)
                val toggle = option.choices.isEmpty()
                val selected = style[option]
                Row(Modifier.fillMaxWidth().heightIn(min = 50.dp)
                    .then(if (toggle) Modifier.inkClick(true) { style.set(option,1-selected) } else Modifier),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(option.title,Modifier.weight(1f),color = Ink,fontSize = 15.sp)
                    if (toggle) InkToggle(selected == 1)
                    else Row(Modifier.background(Jade.copy(.09f),CircleShape).padding(3.dp)) {
                        option.choices.forEachIndexed { i, label ->
                            Text(label,Modifier.background(Jade.copy(if (i == selected) .19f else 0f),CircleShape)
                                .inkClick(true) { style.set(option,i) }.padding(horizontal = 10.dp,vertical = 8.dp),
                                fontSize = 13.sp,color = if (i == selected) Jade else Ink.copy(.72f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ShelfPopup(close: () -> Unit, manage: () -> Unit, refresh: () -> Unit,
    importFile: () -> Unit, groups: () -> Unit, history: () -> Unit, cache: () -> Unit, appearance: () -> Unit) {
    Popup(Alignment.TopEnd, IntOffset(0,with(LocalDensity.current) { 48.dp.roundToPx() }),
        onDismissRequest = close, properties = PopupProperties(focusable = true)) {
        val reveal = remember { Animatable(if (InkAppearance.motion) 0f else 1f) }
        LaunchedEffect(Unit) { reveal.animateTo(1f,tween(170)) }
        InkPanel(isSystemInDarkTheme(), Modifier.width(302.dp).padding(6.dp).graphicsLayer {
            transformOrigin = TransformOrigin(1f,0f)
            alpha = reveal.value
            scaleX = .92f + .08f * alpha
            scaleY = scaleX
        }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
                @Composable fun RowScope.item(label: String, icon: Int, action: () -> Unit) {
                    Column(Modifier.weight(1f).inkClick(true) { close(); action() }.padding(vertical = 11.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(painterResource(icon),null,Modifier.size(23.dp),tint = Jade)
                        Text(label,Modifier.padding(top = 6.dp),color = Ink,fontSize = 13.sp)
                    }
                }
                Row {
                    item("书籍管理",R.drawable.ic_shelf_grid,manage)
                    item("检查更新",R.drawable.ic_refresh_black_24dp,refresh)
                    item("本地导入",R.drawable.ic_folder_outline,importFile)
                }
                Row {
                    item("分组管理",R.drawable.ic_groups,groups)
                    item("阅读记录",R.drawable.ic_history,history)
                    item("离线缓存",R.drawable.ic_download_line,cache)
                }
                Spacer(Modifier.fillMaxWidth().padding(horizontal = 12.dp,vertical = 5.dp).height(1.dp).background(Jade.copy(.15f)))
                Row(Modifier.fillMaxWidth().inkClick(true) { close(); appearance() }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_settings),null,Modifier.size(20.dp),tint = Jade)
                    Text("书架外观",Modifier.weight(1f).padding(start = 10.dp),color = Ink,fontSize = 15.sp)
                    Icon(painterResource(R.drawable.ic_arrow_right),null,Modifier.size(17.dp),tint = Ink.copy(.55f))
                }
            }
        }
    }
}
