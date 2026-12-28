package io.legado.app.ui.book.read

/** Slot 0 is body text. A following slot inherits the preceding slot when its mode is zero. */
internal data class LetteringScheme(val slots: List<HighlightStyle>, val protect: Boolean) {
    fun encode() = (if (protect) "1" else "0") + "|" + slots.joinToString("|") { it.encode() }

    fun colors(slot: Int, palette: IntArray): IntArray {
        val style = slots[slot]
        return when (style.mode) {
            0 -> colors(slot - 1, palette)
            1 -> intArrayOf(palette.resolveInk(style.solid))
            else -> style.gradient.resolve(style.custom).map { palette.resolveInk(it) }.toIntArray()
        }
    }

    companion object {
        fun decode(raw: String?, base: Int, palette: IntArray): LetteringScheme {
            val parts = raw.orEmpty().split('|')
            val slots = List(3) { i ->
                val saved = parts.getOrNull(i + 1)
                val style = HighlightStyle.decode(saved, 2, palette.indices)
                if (style.encode() == saved && (i != 0 || style.mode != 0)) style
                else HighlightStyle(if (i == 0) 1 else 0, base, HighlightGradient.CUSTOM, listOf(base, 0, 2))
            }
            return LetteringScheme(slots, parts.first() != "0")
        }
    }
}
