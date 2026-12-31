package io.legado.app.help.book

import java.io.File

/** Counts come from source metadata or literal SVG text; never guess a count. */
internal object ParagraphCountLabel {
    private val label = Regex("""[0-9]{1,6}(?:\.[0-9]{1,2})?(?:[万亿kKwW])?\+?""")
    private val svgText = Regex("""<(?:[\w-]+:)?(?:text|tspan)\b[^>]{0,2048}>\s*([^<>]{1,24})\s*</(?:[\w-]+:)?(?:text|tspan)\s*>""", RegexOption.IGNORE_CASE)
    private val svgRoot = Regex("""<(?:[\w-]+:)?svg(?:\s|>)""", RegexOption.IGNORE_CASE)

    fun fromValue(value: Any?): String? {
        val raw = when (value) {
            is String -> value.trim()
            is Number -> {
                val number = value.toDouble()
                if (!number.isFinite() || number < 0 || number > 999999 || number % 1.0 != 0.0) return null
                number.toLong().toString()
            }
            else -> return null
        }
        return raw.takeIf(label::matches)
    }

    fun fromSvg(text: String): String? {
        if (text.length > 64 * 1024 || !svgRoot.containsMatchIn(text)) return null
        val counts = svgText.findAll(text).mapNotNull { fromValue(it.groupValues[1]) }.distinct().take(2).toList()
        return counts.singleOrNull()
    }

    fun fromFile(file: File): String? = runCatching {
        if (!file.isFile || file.length() !in 1L..65536L) return null
        file.inputStream().use { input ->
            val buf = ByteArray((file.length() + 1).coerceAtMost(65537L).toInt())
            var n = 0
            while (n < buf.size) {
                val read = input.read(buf, n, buf.size - n)
                if (read <= 0) break
                n += read
            }
            if (n > 65536 || n == buf.size) null else fromSvg(String(buf, 0, n, Charsets.UTF_8))
        }
    }.getOrNull()
}
