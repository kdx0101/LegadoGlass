package io.legado.app.help.storage

import org.json.JSONArray
import org.json.JSONObject
import splitties.init.appCtx
import java.io.File

/** Only persistent display and shelf data. Never replay pending actions on restore. */
internal object MozhouPreferences {
    const val FILE = "mozhou-v1.json"
    private val stores = listOf("lake_shelf", "lake_discovery", "shelf_pins", "shelf_read_marks", "manual_shelf_order",
        "ink_highlight_presets", "rss_reader")

    fun write(directory: String) {
        val data = JSONObject()
        for (store in stores) {
            val values = JSONObject()
            for ((key, value) in appCtx.getSharedPreferences(store, 0).all) {
                if ((key == "revision" && store != "ink_highlight_presets") || (store == "lake_shelf" && key == "pending_check")) continue
                values.put(key, if (value is Set<*>) JSONArray(value.toList()) else value)
            }
            data.put(store, values)
        }
        val folder = File(directory)
        check(folder.isDirectory || folder.mkdirs()) { "无法创建墨舟备份目录" }
        File(folder, FILE).writeText(data.toString())
    }

    internal fun validRssSetting(key: String, value: Int): Boolean = when (key) {
        "size" -> value in 14..32
        "spacing" -> value in 4..24
        "font", "paper" -> value in 0..2
        "expire" -> value in setOf(0, 7, 30, 90)
        else -> (key.startsWith("index") || key.startsWith("offset")) && '\n' in key && value >= 0
    }

    fun restore(directory: String) {
        val file = File(directory, FILE)
        if (!file.isFile) return
        val data = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return
        for (store in stores) {
            val values = data.optJSONObject(store) ?: continue
            val prefs = appCtx.getSharedPreferences(store, 0)
            val edit = prefs.edit()
            for (key in values.keys()) {
                if (key == "revision" && store != "ink_highlight_presets") continue
                val value = values.opt(key)
                when (store) {
                    "ink_highlight_presets" -> if (key.isNotBlank() && value is String &&
                        io.legado.app.ui.book.read.HighlightStyle.decode(value, 2, 0..5).encode() == value
                    ) edit.putString(key, value)
                    "rss_reader" -> if (value is Int && validRssSetting(key, value)) edit.putInt(key, value)
                    "lake_shelf" -> when {
                        key == "current_group" && value is Number -> edit.putLong(key, value.toLong())
                        key in listOf("layout", "last_reader_book") && value is String -> edit.putString(key, value)
                        key in listOf("list_mode", "check_unknown") && value is Boolean -> edit.putBoolean(key, value)
                        (key.startsWith("style_") || key.startsWith("order_") || key in
                            listOf("shelf_sort", "list_sort", "grid_sort")) && value is Int -> edit.putInt(key, value)
                    }
                    "lake_discovery" -> when {
                        key in listOf("grid", "directory") && value is Boolean -> edit.putBoolean(key, value)
                        (key == "source" || key.startsWith("category:")) && value is String -> edit.putString(key, value)
                        key.startsWith("favorites:") && value is JSONArray ->
                            edit.putStringSet(key, (0 until value.length()).mapNotNull { value.opt(it) as? String }.toSet())
                    }
                    "shelf_pins" -> if (value is Boolean) edit.putBoolean(key, value)
                    "shelf_read_marks" -> if (value is Int && value >= 0)
                        edit.putInt(key, maxOf(value, prefs.getInt(key, 0)))
                    "manual_shelf_order" -> if (key.toLongOrNull() != null && value is String &&
                        runCatching { JSONArray(value) }.isSuccess) edit.putString(key, value)
                }
            }
            if (store.startsWith("shelf_") || store == "manual_shelf_order") edit.putLong("revision", System.nanoTime())
            check(edit.commit()) { "无法保存墨舟设置：$store" }
        }
    }
}
