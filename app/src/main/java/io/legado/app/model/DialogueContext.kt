package io.legado.app.model

/** Stack of closing quotes at each paragraph boundary, including page breaks. */
internal object DialogueContext {
    private const val opens = "“「『‘＂"
    private const val closes = "”」』’＂"

    fun scan(text: String, initial: String = "", boundary: (Int, Boolean) -> Unit = { _, _ -> }): String {
        val stack = StringBuilder(initial)
        for ((i, c) in text.withIndex()) {
            if (stack.lastOrNull() == c) {
                stack.deleteCharAt(stack.lastIndex)
                if (stack.isEmpty()) boundary(i + 1, true)
                continue
            }
            val index = opens.indexOf(c)
            if (index < 0 && c != '"') continue
            val close = if (index < 0) c else closes[index]
            // A repeated opening quote on the next paragraph continues the same speaker.
            if (stack.lastOrNull() == close || stack.length >= 8) continue
            if (stack.isEmpty()) boundary(i, false)
            stack.append(close)
        }
        return stack.toString()
    }

    fun starts(lines: List<String>): List<String> {
        var context = ""
        return lines.map { line -> context.also { context = scan(line, context) } }
    }
}
