package io.legado.app.ui.book.read

internal enum class LinePattern(val label: String) {
    NONE("无"), SOLID("细实线"), SHORT("短虚线"), LONG("长虚线"), DOT("点状线"),
    WAVE("波浪线"), DOUBLE("双实线"), FADE("水墨渐隐"), BRUSH("手绘墨线")
}

internal enum class LineColor(val label: String) {
    TEXT("正文"), THEME("主题"), SOLID("单色"), GRADIENT("渐变")
}

// Width and inset are in half-dp units. The legacy Boolean remains the on/off flag.
internal data class UnderlineStyle(
    val pattern: LinePattern = LinePattern.FADE,
    val color: LineColor = LineColor.SOLID,
    val width: Int = 1,
    val opacity: Int = 25,
    val inset: Int = 1,
    val full: Boolean = false,
    val tint: HighlightStyle = HighlightStyle(1, 0xff579f99.toInt(), HighlightGradient.CUSTOM,
        listOf(0xff599f93.toInt(), 0xff6681ac.toInt(), 0xff956da3.toInt()))
) {
    fun encode() = listOf(pattern.name, color.name, width, opacity, inset, full, tint.encode()).joinToString("|")

    companion object {
        fun read(raw: String?, enabled: Boolean): UnderlineStyle {
            val legacy = if (enabled) UnderlineStyle(LinePattern.SOLID, LineColor.TEXT, opacity = 100)
                else UnderlineStyle()
            if (raw.isNullOrEmpty() || raw.length > 4096) return legacy
            return runCatching {
                val parts = raw.split('|')
                require(parts.size == 7)
                val pattern = LinePattern.valueOf(parts[0])
                require(pattern != LinePattern.NONE)
                UnderlineStyle(pattern, LineColor.valueOf(parts[1]),
                    parts[2].toInt().coerceIn(1, 6), parts[3].toInt().coerceIn(0, 100),
                    parts[4].toInt().coerceIn(0, 8), parts[5].toBooleanStrict(),
                    HighlightStyle.decode(parts[6], 2, 0..5))
            }.getOrDefault(legacy)
        }
    }
}

internal fun columnStart(leftPage: Boolean, viewWidth: Int, padding: Int): Float =
    (padding + if (leftPage) 0 else viewWidth / 2).toFloat()
