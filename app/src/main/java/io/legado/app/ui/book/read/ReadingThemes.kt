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
    matches: String, var protection: ReaderHighlight.Protection,
    var nightHighlights: List<HighlightStyle>? = null
) {
    init { config.initializeNightBackgroundEffects() }

    var matches = matches
        set(value) {
            field = value
            rules = HighlightRanges.parse(value)
        }
    var rules = HighlightRanges.parse(matches)
        private set

    // Legacy themes supply one shared set; editing either slot snapshots the other
    // so changing day or night never silently overwrites its existing appearance.
    fun highlightsForPeriod(period: ReadingColorPeriod): List<HighlightStyle> =
        if (period == ReadingColorPeriod.NIGHT) nightHighlights ?: highlights else highlights

    fun setHighlights(period: ReadingColorPeriod, value: List<HighlightStyle>) {
        if (period == ReadingColorPeriod.NIGHT) nightHighlights = value.toList()
        else {
            if (nightHighlights == null) nightHighlights = highlights.toList()
            highlights = value.toList()
        }
    }

    fun duplicate(name: String) = ReadingPreset(UUID.randomUUID().toString(),
        config.copy(name = name), highlights.toList(), matches, protection, nightHighlights?.toList())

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

/** Selection state is independent of the reader's current day/night display. */
internal data class ReadingThemeChoice(val mode: Int, val single: String, val day: String, val night: String)

internal fun chooseReadingTheme(mode: Int, period: ReadingColorPeriod, id: String,
    single: String, day: String, night: String): ReadingThemeChoice =
    when {
        mode != 2 -> ReadingThemeChoice(0, id, day, night)
        period == ReadingColorPeriod.NIGHT -> ReadingThemeChoice(2, single, day, id)
        else -> ReadingThemeChoice(2, single, id, night)
    }

/** Preserve the visible theme when switching linkage modes; keep the inactive saved slot
 * when entering linked mode from an independent theme. Following the app is the only
 * mode switch which intentionally adopts the app's selected themes. */
internal fun switchReadingThemeMode(
    previous: ReadingThemeChoice,
    next: Int,
    period: ReadingColorPeriod,
    appDay: String,
    appNight: String
): ReadingThemeChoice {
    require(next in 0..2)
    if (next == previous.mode) return previous
    val adoptedDay = readingSelection(previous.mode, false, previous.single, previous.day, previous.night, appDay)
    val adoptedNight = readingSelection(previous.mode, true, previous.single, previous.day, previous.night, appNight)
    val isNight = period == ReadingColorPeriod.NIGHT
    return when (next) {
        0 -> previous.copy(mode = 0, single = if (isNight) adoptedNight else adoptedDay)
        1 -> previous.copy(mode = 1)
        else -> when {
            previous.mode == 1 -> previous.copy(mode = 2, day = adoptedDay, night = adoptedNight)
            isNight -> previous.copy(mode = 2, night = adoptedNight)
            else -> previous.copy(mode = 2, day = adoptedDay)
        }
    }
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

    private fun pack(portable: Boolean, backedFonts: Set<String>? = null) = JSONObject().apply {
        put("single", single)
        put("day", day)
        put("night", night)
        put("timed", timed)
        put("items", JSONArray().apply { items.forEach { put(it.json(portable, backedFonts)) } })
    }

    private fun load(root: JSONObject, portable: Boolean, restoredFonts: Map<String, String>? = null) {
        val array = root.getJSONArray("items")
        require(array.length() <= 18)
        val restored = List(array.length()) { i -> decodePreset(array.getJSONObject(i), portable, restoredFonts) }
        require(restored.distinctBy { it.id }.size == restored.size)
        defaults = Scene.entries.associate { it.name to ReadingPreset.builtIn(it) }
        items = restored
        single = root.optString("single")
        day = root.optString("day", Scene.JADE.name)
        night = root.optString("night", Scene.MOON.name)
        timed = root.optBoolean("timed")
    }

    fun backup(file: File, backedFonts: Set<String> = emptySet()) = file.writeText(pack(true, backedFonts).toString())
    fun restore(file: File, restoredFonts: Map<String, String>? = null) {
        require(file.length() <= 128_000_000)
        load(JSONObject(file.readText()), true, restoredFonts)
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
        if (next == mode) return
        val before = active
        val choice = switchReadingThemeMode(
            ReadingThemeChoice(mode, single, day, night), next, ReadingColorPeriod.current(),
            InkThemes.style(false).scene.name, InkThemes.style(true).scene.name
        )
        single = choice.single
        day = choice.day
        night = choice.night
        timed = choice.mode == 2
        InkThemes.follow = choice.mode == 1
        InkThemes.save()
        // Mode changes that retain the active preset do not need a new page layout.
        if (before === active) savePreset(null) else refresh()
    }

    fun choose(id: String) = choose(id, ReadingColorPeriod.current())

    fun choose(id: String, period: ReadingColorPeriod) {
        val currentMode = mode
        val previous = ReadingThemeChoice(currentMode, single, day, night)
        val next = chooseReadingTheme(currentMode, period, id, single, day, night)
        if (next == previous) return
        val before = active
        if (currentMode == 1) {
            InkThemes.follow = false
            InkThemes.save()
        }
        timed = next.mode == 2
        single = next.single
        day = next.day
        night = next.night
        // Persist inactive-slot edits and unchanged effective selections without reflowing the page.
        if (before === active) savePreset(null) else refresh()
    }

    fun snapshot(): ReadingPreset = snapshot(ReadingColorPeriod.current())

    fun snapshot(period: ReadingColorPeriod): ReadingPreset {
        forPeriod(period)?.let {
            return ReadingPreset(it.id, it.config.copy(), it.highlights.toList(), it.matches, it.protection, it.nightHighlights?.toList())
        }
        return ReadingPreset("", ReadBookConfig.getExportConfig(period),
            ReaderHighlight.stylesForPeriod(ReadingColorPeriod.DAY).toList(), ReaderHighlight.inputForPeriod(period),
            ReaderHighlight.protectionForPeriod(period), ReaderHighlight.stylesForPeriod(ReadingColorPeriod.NIGHT).toList())
    }

    val custom get() = items.filter { it.id !in defaults }
    fun add(preset: ReadingPreset) = add(preset, ReadingColorPeriod.current())

    fun add(preset: ReadingPreset, period: ReadingColorPeriod, apply: Boolean = true) {
        require(custom.size < 12)
        items = items + preset
        if (apply) choose(preset.id, period) else savePreset(null)
    }

    fun rename(id: String, name: String) {
        items = items.map {
            if (it.id == id) ReadingPreset(id, it.config.copy(name = name), it.highlights, it.matches, it.protection, it.nightHighlights)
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
        val before = active
        val remaining = items.filterNot { it.id == id }
        if (id in defaults) {
            items = remaining + ReadingPreset.builtIn(Scene.valueOf(id))
        } else {
            items = remaining
            if (single == id) single = ""
            if (day == id) day = Scene.JADE.name
            if (night == id) night = Scene.MOON.name
        }
        if (before !== active) refresh() else savePreset(null)
    }
}
