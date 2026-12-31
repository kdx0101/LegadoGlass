package io.legado.app.ui.book.read

import android.graphics.Color
import androidx.compose.runtime.*
import io.legado.app.constant.EventBus
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.help.config.ReadBookConfig.Config
import io.legado.app.ui.main.*
import io.legado.app.utils.postEvent
import org.json.JSONArray
import org.json.JSONObject
import splitties.init.appCtx
import java.io.File
import java.util.UUID

internal class ReadingPreset(
    val id: String, var config: Config, var highlights: List<HighlightStyle>,
    matches: String, var protection: ReaderHighlight.Protection
) {
    init { config.initializeNightBackgroundEffects() }

    var matches = matches
        set(value) {
            field = value
            rules = HighlightRanges.parse(value)
        }
    var rules = HighlightRanges.parse(matches)
        private set

    fun duplicate(name: String) = ReadingPreset(UUID.randomUUID().toString(),
        config.copy(name = name), highlights, matches, protection)

    companion object {
        fun builtIn(scene: Scene): ReadingPreset {
            val dark = scene == Scene.MOON
            val palette = sceneColor(scene)
            val ink = "#%06X".format(palette.ink and 0xffffff)
            val paper = scene == Scene.PAPER
            val cfg = Config(name = scene.title, bgType = 3, bgTypeNight = 3,
                bgStr = scene.name, bgStrNight = scene.name, textColor = ink, textColorNight = ink,
                darkStatusIcon = !dark, darkStatusIconNight = !dark,
                textFont = if (paper) "serif" else "", textSize = if (paper) 21 else 20, lineSpacingExtra = if (dark) 14 else 12,
                paragraphSpacing = if (paper) 3 else 2, letterSpacing = .05f,
                titleMode = 1, titleSize = 4, titleTopSpacing = 14, titleBottomSpacing = 18,
                commentTint = palette.accent,
                titleFace = if (paper || scene == Scene.RAIN) 1 else 0,
                inkTitle = true, inkProgress = true, showHeaderLine = false, showFooterLine = false,
                paddingLeft = 18, paddingRight = 18)
            val pair = when (scene) {
                Scene.JADE -> listOf(0x17665c, 0x296580)
                Scene.PAPER -> listOf(0x72523e, 0x72523e)
                Scene.BAMBOO -> listOf(0x366638, 0x126861)
                Scene.SUNSET -> listOf(0x984323, 0x9d3547)
                Scene.RAIN -> listOf(0x235784, 0x704887)
                Scene.MOON -> listOf(0x80decb, 0x97baff, 0xcbabff)
            }.map { it or Color.BLACK }
            val dialogue = HighlightStyle(if (paper) 1 else 2, pair.first(), HighlightGradient.CUSTOM, pair)
            val title = dialogue.copy(mode = 1, solid = palette.accent)
            val lettering = LetteringScheme(listOf(title.copy(solid = palette.ink), title, dialogue), true).encode()
            cfg.letteringDay = lettering
            cfg.letteringNight = lettering
            return ReadingPreset(scene.name, cfg, listOf(dialogue, title, title.copy(mode = 0)),
                "", ReaderHighlight.Protection(true, 2, true))
        }
    }
}

internal fun sceneColor(scene: Scene) = InkStyle(scene).scheme(scene == Scene.MOON)

internal fun readingSelection(mode: Int, dark: Boolean, single: String, day: String, night: String, app: String) =
    when (mode) {
        1 -> app
        2 -> if (dark) night else day
        else -> single
    }

internal object ReadingThemes {
    const val FILE = "reading-themes.json"
    private val prefs = appCtx.getSharedPreferences("readingThemes", 0)
    private var defaults = Scene.entries.associate { it.name to ReadingPreset.builtIn(it) }
    var items by mutableStateOf(emptyList<ReadingPreset>())
        private set
    private var single by mutableStateOf("")
    private var day by mutableStateOf(Scene.JADE.name)
    private var night by mutableStateOf(Scene.MOON.name)
    private var timed by mutableStateOf(false)
    val mode get() = if (InkThemes.follow) 1 else if (timed) 2 else 0
    val active: ReadingPreset?
        get() = forPeriod(ReadingColorPeriod.current())

    fun forPeriod(period: ReadingColorPeriod): ReadingPreset? {
        if (period == ReadingColorPeriod.E_INK || AppConfig.isEInkMode || ReadBookConfig.isComic) return null
        val modeNow = mode
        if (modeNow == 0 && single.isEmpty()) return null
        val dark = modeNow != 0 && period == ReadingColorPeriod.NIGHT
        val id = readingSelection(modeNow, dark, single, day, night,
            if (modeNow == 1) InkThemes.style(dark).scene.name else "")
        return items.firstOrNull { it.id == id } ?: defaults[id]
    }

    init {
        prefs.getString("data", null)?.let { runCatching { load(JSONObject(it), false) } }
    }

    fun preview(scene: Scene) = items.firstOrNull { it.id == scene.name } ?: defaults.getValue(scene.name)

    private fun pack(portable: Boolean) = JSONObject().apply {
        put("single", single)
        put("day", day)
        put("night", night)
        put("timed", timed)
        put("items", JSONArray().apply { items.forEach { put(it.json(portable)) } })
    }

    private fun load(root: JSONObject, portable: Boolean) {
        val array = root.getJSONArray("items")
        require(array.length() <= 18)
        val restored = List(array.length()) { i -> decodePreset(array.getJSONObject(i), portable) }
        require(restored.distinctBy { it.id }.size == restored.size)
        defaults = Scene.entries.associate { it.name to ReadingPreset.builtIn(it) }
        items = restored
        single = root.optString("single")
        day = root.optString("day", Scene.JADE.name)
        night = root.optString("night", Scene.MOON.name)
        timed = root.optBoolean("timed")
    }

    fun backup(file: File) = file.writeText(pack(true).toString())
    fun restore(file: File) {
        require(file.length() <= 128_000_000)
        load(JSONObject(file.readText()), true)
        save()
    }

    fun save() = savePreset(active)

    fun savePreset(preset: ReadingPreset?) {
        preset?.let { current ->
            current.config.initializeNightBackgroundEffects()
            if (current.id in defaults && current !in items) items = items + current
        }
        prefs.edit().putString("data", pack(false).toString()).apply()
    }

    private fun refresh() {
        save()
        postEvent(EventBus.UP_CONFIG, arrayListOf(1, 2, 8, 10, 5, 9, 11))
        postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
    }

    fun switchMode(next: Int) {
        InkThemes.follow = next == 1
        InkThemes.save()
        timed = next == 2
        refresh()
    }

    fun choose(id: String) {
        if (mode == 1) {
            InkThemes.follow = false
            InkThemes.save()
            timed = false
        }
        if (!timed) single = id else if (AppConfig.isNightTheme) night = id else day = id
        refresh()
    }

    fun snapshot(): ReadingPreset {
        active?.let { return it }
        return ReadingPreset("", ReadBookConfig.getExportConfig(),
            ReaderHighlight.styles, ReaderHighlight.input, ReaderHighlight.protection)
    }

    val custom get() = items.filter { it.id !in defaults }
    fun add(preset: ReadingPreset) {
        require(custom.size < 12)
        items = items + preset
        choose(preset.id)
    }

    fun rename(id: String, name: String) {
        items = items.map {
            if (it.id == id) ReadingPreset(id, it.config.copy(name = name), it.highlights, it.matches, it.protection)
            else it
        }
        save()
    }

    fun move(id: String, delta: Int) {
        val list = custom.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        if (from < 0 || from + delta !in list.indices) return
        list.add(from + delta, list.removeAt(from))
        items = items.filter { it.id in defaults } + list
        save()
    }

    fun remove(id: String) {
        val remaining = items.filterNot { it.id == id }
        if (id in defaults) {
            items = remaining + ReadingPreset.builtIn(Scene.valueOf(id))
        } else {
            items = remaining
            if (single == id) single = ""
            if (day == id) day = Scene.JADE.name
            if (night == id) night = Scene.MOON.name
        }
        refresh()
    }
}
