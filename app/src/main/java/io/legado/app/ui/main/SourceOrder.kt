package io.legado.app.ui.main

/** A filtered sort owns only the positions of surviving visible sources. */
internal fun mergeSourceOrder(current: List<String>, draft: List<String>): List<String> {
    val present = current.toHashSet()
    val ordered = draft.distinct().filter { it in present }
    val changed = ordered.toHashSet()
    val next = ordered.iterator()
    return current.map { if (it in changed) next.next() else it }
}
