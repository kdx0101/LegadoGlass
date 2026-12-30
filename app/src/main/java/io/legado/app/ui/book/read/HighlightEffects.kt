package io.legado.app.ui.book.read

internal data class HighlightEffects(
    val lineOn: Boolean = false,
    val line: UnderlineStyle = UnderlineStyle(opacity = 30),
    val fill: HighlightStyle = HighlightStyle(0, 0, HighlightGradient.CUSTOM, listOf(0, 1, 2)),
    val opacity: Int = 15,
    val radius: Int = 4
) {
    val hasLine get() = lineOn && line.opacity > 0
    val hasFill get() = fill.mode != 0 && opacity > 0

    companion object {
        fun defaults(rule: Int): HighlightEffects {
            val color = when (rule) { 1 -> 5; 2 -> 3; else -> 0 }
            return HighlightEffects(fill = HighlightStyle(0, color, HighlightGradient.CUSTOM,
                listOf(color, (color + 1) % 6, (color + 2) % 6)))
        }
    }
}

// The first field keeps the old text-only format. Nested swatches never encode effects.
internal fun HighlightStyle.encodeRule(): String {
    val e = effects ?: return encode()
    return listOf(encode(), e.lineOn, e.line.encode(), e.fill.encode(), e.opacity, e.radius).joinToString("~")
}

internal fun decodeRule(raw: String?, legacy: Int, palette: IntRange): HighlightStyle {
    val text = HighlightStyle.decode(raw?.substringBefore('~'), legacy, palette)
    if (raw == null || '~' !in raw || raw.length > 16_384) return text
    return runCatching {
        val f = raw.split('~')
        require(f.size == 6)
        val fill = HighlightStyle.decode(f[3], 0, palette)
        require(fill.encode() == f[3])
        val line = UnderlineStyle.read(f[2], false)
        require(line.encode() == f[2])
        text.copy(effects = HighlightEffects(f[1].toBooleanStrict(), line.copy(full = false),
            fill, f[4].toInt().coerceIn(0, 100), f[5].toInt().coerceIn(0, 16)))
    }.getOrDefault(text)
}

internal fun HighlightStyle.stops(palette: IntArray): IntArray =
    if (mode == 2) gradient.resolve(custom).map { palette.resolveInk(it) }.toIntArray()
    else intArrayOf(palette.resolveInk(solid))

internal fun sampleStops(colors: IntArray, fraction: Float): Int {
    if (colors.size == 1) return colors[0]
    val pos = fraction.coerceIn(0f, 1f) * colors.lastIndex
    val i = pos.toInt().coerceAtMost(colors.lastIndex - 1)
    return mixRgb(colors[i], colors[i + 1], pos - i)
}

internal fun mixRgb(a: Int, b: Int, weight: Float): Int {
    fun channel(n: Int): Int {
        val from = a ushr n and 255
        return (from + ((b ushr n and 255) - from) * weight + .5f).toInt() shl n
    }
    return -0x1000000 or channel(16) or channel(8) or channel(0)
}
