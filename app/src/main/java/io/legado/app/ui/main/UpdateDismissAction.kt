package io.legado.app.ui.main

internal enum class UpdateDismissAction { HIDE, LATER, IGNORE }

// Dismissing the UI cannot cancel an active download or discard a verified APK.
internal fun updateDismissAction(
    checking: Boolean,
    progress: Int,
    ready: Boolean,
    ignore: Boolean
): UpdateDismissAction = when {
    checking || progress >= 0 || ready -> UpdateDismissAction.HIDE
    ignore -> UpdateDismissAction.IGNORE
    else -> UpdateDismissAction.LATER
}
