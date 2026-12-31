package io.legado.app.service

import io.legado.app.ui.book.read.page.entities.TextChapter

/** Absolute UTF-16 positions in the same rendered text used by reader pages. */
internal data class SpeechCue(val start: Int, val text: String) {
    val end: Int get() = start + text.length
}

internal object SpeechCues {
    private const val endings = "。！？!?；;"
    private const val closers = "”’\"'」』）】》〕〉"

    // Preserve the original text (including opening/closing quotes) for dual-voice
    // context. Newlines and page breaks stay boundaries, never synthetic characters.
    fun split(text: String, base: Int = 0): List<SpeechCue> = buildList {
        var start = 0
        var index = 0
        fun emit(end: Int) {
            if (end > start) {
                val value = text.substring(start, end)
                if (value.isNotBlank()) add(SpeechCue(base + start, value))
            }
            start = end
        }
        while (index < text.length) {
            val c = text[index++]
            if (c == '\n' || c == '\r') {
                emit(index - 1)
                start = index
            } else if (c in endings || c == '.' &&
                !(index >= 2 && text[index - 2].isDigit() &&
                    text.getOrNull(index)?.isDigit() == true)) {
                while (index < text.length &&
                    (text[index] in endings || text[index] in closers || text[index] == '.')) index++
                emit(index)
            } else if (index - start >= 800 && !c.isHighSurrogate()) {
                // Bound utterance length even for unpunctuated source text.
                emit(index)
            }
        }
        emit(text.length)
    }

    fun chapter(chapter: TextChapter, splitByPage: Boolean): List<SpeechCue> =
        if (splitByPage) chapter.pages.flatMap { split(it.text, it.chapterPosition) }
        else split(chapter.getContent())

    /** Choose the cue containing a position, or the following cue across whitespace. */
    fun at(cues: List<SpeechCue>, position: Int): Int {
        if (cues.isEmpty()) return -1
        return cues.indexOfFirst { position < it.end }.let { if (it < 0) cues.lastIndex else it }
    }
}
