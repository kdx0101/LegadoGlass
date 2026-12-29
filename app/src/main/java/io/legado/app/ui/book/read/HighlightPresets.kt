package io.legado.app.ui.book.read

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.main.InkInput
import io.legado.app.ui.main.InkSheet

@Composable
internal fun HighlightPresets(style: HighlightStyle, save: (HighlightStyle) -> Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) {
        Text(if (AppConfig.isNightTheme) "夜间配色 · 管理方案" else "日间配色 · 管理方案")
    }
    if (!open) return
    val prefs = LocalContext.current.getSharedPreferences("ink_highlight_presets", 0)
    var names by remember { mutableStateOf(prefs.all.keys.sorted()) }
    var editing by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    val name = input.trim()
    InkSheet({ open = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            InkInput(input, if (editing == null) "保存当前配色为新方案" else "修改方案名称") { input = it.take(30) }
            Row {
                TextButton(enabled = name.isNotEmpty() && name !in names, onClick = {
                    val old = editing
                    val value = if (old == null) style.encode() else prefs.getString(old, null)
                    val writer = prefs.edit()
                    if (old != null) writer.remove(old)
                    writer.putString(name, value).apply()
                    names = prefs.all.keys.sorted()
                    editing = null
                    input = ""
                }) { Text(if (editing == null) "保存副本" else "确认改名") }
                if (editing != null) TextButton(onClick = { editing = null; input = "" }) { Text("取消") }
                if (name in names && name != editing) Text("名称已存在", Modifier.padding(12.dp))
            }
            names.forEach { key ->
                Row(Modifier.fillMaxWidth()) {
                    TextButton(modifier = Modifier.weight(1f), onClick = {
                        save(HighlightStyle.decode(prefs.getString(key, null), 2, ReaderHighlight.names.indices))
                        open = false
                    }) { Text(key, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    TextButton(onClick = { editing = key; input = key }) { Text("改名") }
                    TextButton(onClick = {
                        if (editing == key) { editing = null; input = "" }
                        prefs.edit().remove(key).apply()
                        names = prefs.all.keys.sorted()
                    }) { Text("删除") }
                }
            }
        }
    }
}
