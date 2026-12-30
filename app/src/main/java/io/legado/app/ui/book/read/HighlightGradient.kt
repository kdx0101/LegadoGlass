package io.legado.app.ui.book.read

// Non-negative values reference adaptive swatches. Opaque ARGB values are literal colors.
internal fun IntArray.resolveInk(value: Int): Int = if (value < 0) value else this[value]

internal fun Int.hexRgb() = (this and 0xffffff).toString(16).padStart(6, '0').uppercase()

internal fun parseInkHex(text: String): Int? {
    val digits = text.trim().removePrefix("#")
    if (digits.length != 6 || digits.any { it.digitToIntOrNull(16) == null }) return null
    return digits.toIntOrNull(16)?.or(0xff000000.toInt())
}

/** Stable IDs keep saved presets independent of display order. */
internal enum class HighlightGradient(val id: Int, val label: String, vararg colors: Int) {
    CUSTOM(0, "自定义"),
    CANDY(1, "糖果", 3, 2, 1, 0),
    NEON(2, "霓虹", 2, 1, 0, 5, 4),
    AURORA(3, "极光", 0, 1, 2),
    DUSK(4, "暮色", 4, 3, 2),
    INK(5, "水墨", 0xff38766d.toInt(), 0xff456580.toInt(), 0xff675d7a.toInt());

    val stops = colors.toList()
    fun resolve(custom: List<Int>) = if (this == CUSTOM) custom else stops

    fun sample(palette: IntArray, fraction: Float, custom: List<Int>): Int {
        val sequence = resolve(custom)
        val last = sequence.lastIndex
        val pos = fraction.coerceIn(0f, 1f) * last
        val index = pos.toInt().coerceAtMost(last - 1)
        val a = palette.resolveInk(sequence[index])
        val b = palette.resolveInk(sequence[index + 1])
        val t = pos - index
        fun channel(shift: Int): Int {
            val from = (a ushr shift) and 255
            val to = (b ushr shift) and 255
            return (from + (to - from) * t + .5f).toInt() shl shift
        }
        return 0xff000000.toInt() or channel(16) or channel(8) or channel(0)
    }
}

internal data class HighlightStyle(
    val mode: Int, val solid: Int, val gradient: HighlightGradient, val custom: List<Int>,
    val effects: HighlightEffects? = null
) {
    init { require(custom.size >= 2) }
    val enabled get() = mode != 0 || effects?.hasLine == true || effects?.hasFill == true

    fun encode() = "$mode,$solid,${gradient.id}," + custom.joinToString(",")

    companion object {
        fun decode(saved: String?, legacy: Int, palette: IntRange): HighlightStyle {
            fun valid(value: Int) = value in palette || value ushr 24 == 255
            val values = saved?.split(',')?.map { it.toIntOrNull() ?: Int.MAX_VALUE }.orEmpty()
            if (values.size >= 5 && values[0] in 0..2 && valid(values[1]) &&
                values.drop(3).all(::valid)) {
                val preset = HighlightGradient.entries.firstOrNull { it.id == values[2] }
                if (preset != null) return HighlightStyle(values[0], values[1], preset, values.drop(3))
            }
            val first = (legacy / 10 % 10).coerceIn(palette)
            return HighlightStyle((legacy / 100 % 10).coerceIn(0, 2), first,
                HighlightGradient.entries.firstOrNull { it.id == legacy / 1000 } ?: HighlightGradient.CUSTOM,
                listOf(first, (legacy % 10).coerceIn(palette)))
        }
    }
}

/** Most recently confirmed color first, opaque and unique; bounded for the picker. */
internal fun mergeRecentInkColors(previous: List<Int>, color: Int): List<Int> =
    (listOf(color or 0xff000000.toInt()) + previous.map { it or 0xff000000.toInt() }).distinct().take(8)
