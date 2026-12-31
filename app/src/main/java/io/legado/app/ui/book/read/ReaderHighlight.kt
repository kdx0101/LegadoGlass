package io.legado.app.ui.book.read

import androidx.core.graphics.ColorUtils
import io.legado.app.constant.EventBus
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.ui.book.read.page.entities.TextLine
import io.legado.app.ui.book.read.page.entities.column.TextColumn
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.putPrefInt
import io.legado.app.utils.getPrefInt
import io.legado.app.utils.postEvent
import io.legado.app.utils.getPrefString
import io.legado.app.utils.putPrefString
import splitties.init.appCtx

internal object ReaderHighlight {
    data class Protection(
        val adaptive: Boolean = appCtx.getPrefBoolean("inkAdaptive", true),
        val level: Int = appCtx.getPrefInt("inkContrast", 2).coerceIn(0, 3),
        val shadow: Boolean = appCtx.getPrefBoolean("inkShadow", true)
    ) {
        val target get() = when (level) { 1 -> 3.5; 2 -> 4.5; 3 -> 6.0; else -> 1.0 }
    }

    @Volatile private var fallback = Protection()
    val protection get() = protectionForPeriod(ReadingColorPeriod.current())

    fun protectionForPeriod(period: ReadingColorPeriod) =
        ReadingThemes.forPeriod(period)?.protection ?: fallback

    fun setOptions(next: Protection, period: ReadingColorPeriod = ReadingColorPeriod.current()) {
        ReadingThemes.forPeriod(period)?.let {
            it.protection = next
            ReadingThemes.savePreset(it)
            if (it === ReadingThemes.active) postEvent(EventBus.UP_CONFIG, arrayListOf(9, 6, 11))
            return
        }
        fallback = next
        appCtx.putPrefBoolean("inkAdaptive", next.adaptive)
        appCtx.putPrefInt("inkContrast", next.level)
        appCtx.putPrefBoolean("inkShadow", next.shadow)
        if (ReadingThemes.active == null) postEvent(EventBus.UP_CONFIG, arrayListOf(9, 6, 11))
    }

    val names = listOf("松青", "湖蓝", "藤紫", "胭脂", "赭石", "琥珀")
    private val light = intArrayOf(0xff087368.toInt(), 0xff2363a5.toInt(), 0xff7847ab.toInt(),
        0xffad356d.toInt(), 0xffad4832.toInt(), 0xff896016.toInt())
    private val dark = intArrayOf(0xff73deca.toInt(), 0xff82c9ff.toInt(), 0xffc6a8ff.toInt(),
        0xffff99c7.toInt(), 0xffffae91.toInt(), 0xffefcc78.toInt())
    private val paletteCache = ThreadLocal<Pair<Int, IntArray>>()
    fun palette(textColor: Int): IntArray {
        val cached = paletteCache.get()
        if (cached != null && cached.first == textColor) return cached.second
        val colors = if (ColorUtils.calculateLuminance(textColor) > .45) dark else light
        paletteCache.set(textColor to colors)
        return colors
    }

    private fun read(rule: Int, night: Boolean): HighlightStyle {
        val legacy = appCtx.getPrefInt("inkHighlight$rule", if (rule == 0) 2 else 45)
        val saved = appCtx.getPrefString("inkHighlightStops${rule}_$night")
            ?: appCtx.getPrefString("inkHighlightStops$rule")
        return decodeRule(saved, legacy, light.indices)
    }

    @Volatile private var dayStyles = List(3) { read(it, false) }
    @Volatile private var nightStyles = List(3) { read(it, true) }
    val styles get() = stylesForPeriod(ReadingColorPeriod.current())

    private fun nightSlot(period: ReadingColorPeriod) =
        period == ReadingColorPeriod.NIGHT ||
            (period == ReadingColorPeriod.E_INK && io.legado.app.help.config.AppConfig.isNightTheme)

    fun stylesForPeriod(period: ReadingColorPeriod): List<HighlightStyle> =
        ReadingThemes.forPeriod(period)?.highlightsForPeriod(period)
            ?: if (nightSlot(period)) nightStyles else dayStyles

    fun persist(rule: Int, period: ReadingColorPeriod = ReadingColorPeriod.current()) {
        val theme = ReadingThemes.forPeriod(period)
        if (theme != null) ReadingThemes.savePreset(theme)
        else appCtx.putPrefString("inkHighlightStops${rule}_${nightSlot(period)}",
            stylesForPeriod(period)[rule].encodeRule())
    }

    fun update(rule: Int, style: HighlightStyle, commit: Boolean = true,
               period: ReadingColorPeriod = ReadingColorPeriod.current()) {
        val old = stylesForPeriod(period)
        if (old[rule] == style) {
            if (commit) persist(rule, period)
            return
        }
        val reparse = rule == 2 && old[rule].enabled != style.enabled
        val updated = old.toMutableList().apply { set(rule, style) }
        val theme = ReadingThemes.forPeriod(period)
        if (theme != null) theme.setHighlights(period, updated)
        else if (nightSlot(period)) nightStyles = updated else dayStyles = updated
        if (commit) persist(rule, period)
        // Inactive-period edits are previewed in settings only.
        if (period != ReadingColorPeriod.current()) return
        postEvent(EventBus.UP_CONFIG, if (reparse) arrayListOf(5) else arrayListOf(9, 6, 11))
    }

    @Volatile private var originalInput = appCtx.getPrefString("inkCustomMatches").orEmpty()
    @Volatile private var originalRules = HighlightRanges.parse(originalInput)
    val input get() = inputForPeriod(ReadingColorPeriod.current())

    fun inputForPeriod(period: ReadingColorPeriod) =
        ReadingThemes.forPeriod(period)?.matches ?: originalInput
    private val rules get() = ReadingThemes.active?.rules ?: originalRules
    private val matchesCache = HighlightCache()
    fun matches(text: String) = matchesCache.find(text, if (!styles[2].enabled) emptyList() else rules)

    fun saveMatches(value: String, period: ReadingColorPeriod = ReadingColorPeriod.current()) {
        if (value == inputForPeriod(period)) return
        val theme = ReadingThemes.forPeriod(period)
        if (theme != null) {
            theme.matches = value
            ReadingThemes.savePreset(theme)
        } else {
            originalInput = value
            originalRules = HighlightRanges.parse(value)
            appCtx.putPrefString("inkCustomMatches", value)
        }
        if (theme === ReadingThemes.active && styles[2].enabled) postEvent(EventBus.UP_CONFIG, arrayListOf(5))
    }

    fun enabled(mask: Int): Boolean {
        val config = styles
        return config.indices.any { i ->
            mask and (1 shl i) != 0 && config[i].enabled && (i != 2 || rules.isNotEmpty())
        }
    }

    fun color(rule: Int, fraction: Float, normal: Int): Int {
        return highlightStyleColor(styles[rule], fraction, normal, palette(normal))
    }
}

internal fun TextLine.markHighlights(ranges: List<HighlightRange>, lineStart: Int, lineEnd: Int) {
    if (ranges.isEmpty()) return
    var index = ranges.binarySearch { it.last.compareTo(lineStart) }.let { if (it < 0) -it - 1 else it }
    if (index >= ranges.size || ranges[index].first >= lineEnd) return
    var offset = lineStart
    for (column in columns) {
        while (index < ranges.size && ranges[index].last < offset) index++
        if (index == ranges.size || ranges[index].first >= lineEnd) break
        val span = ranges[index]
        if (column is TextColumn && offset >= span.first) {
            column.highlightRule = span.rule
            column.highlightGroup = index
            column.highlightFraction = span.fraction(offset)
            highlightMask = highlightMask or (1 shl span.rule)
        }
        offset += if (column is TextColumn) column.charData.length else 1
    }
}

/** Used by both live rendering and inactive-period previews. */
internal fun highlightStyleColor(style: HighlightStyle, fraction: Float, normal: Int, colors: IntArray): Int {
    if (style.mode == 0) return normal
    return if (style.mode == 1) colors.resolveInk(style.solid)
    else style.gradient.sample(colors, fraction, style.custom)
}
