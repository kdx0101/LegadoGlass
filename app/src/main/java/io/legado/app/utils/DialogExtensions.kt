package io.legado.app.utils

import android.app.Dialog
import io.legado.app.ui.main.InkPalette
import io.legado.app.ui.main.inkAction
import io.legado.app.ui.main.inkNativeControls
import io.legado.app.ui.main.inkDialogList
import io.legado.app.ui.main.inkFloatingDialog
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import androidx.core.view.forEach
import androidx.fragment.app.DialogFragment
import io.legado.app.lib.theme.Selector
import io.legado.app.lib.theme.ThemeStore
import io.legado.app.lib.theme.accentColor
import io.legado.app.lib.theme.filletBackground
import splitties.systemservices.windowManager

fun AlertDialog.applyTint(): AlertDialog {
    if (io.legado.app.help.config.AppConfig.isEInkMode) {
        window?.setBackgroundDrawable(context.filletBackground)
    } else {
        window?.inkFloatingDialog()
    }
    val colorStateList = Selector.colorBuild()
        .setDefaultColor(ThemeStore.accentColor(context))
        .setPressedColor(ColorUtils.darkenColor(ThemeStore.accentColor(context)))
        .create()
    if (getButton(AlertDialog.BUTTON_NEGATIVE) != null) {
        getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(colorStateList)
    }
    if (getButton(AlertDialog.BUTTON_POSITIVE) != null) {
        getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(colorStateList)
    }
    if (getButton(AlertDialog.BUTTON_NEUTRAL) != null) {
        getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(colorStateList)
    }
    if (!io.legado.app.help.config.AppConfig.isEInkMode) {
        window?.decorView?.inkNativeControls()
        listView?.inkDialogList()
        getButton(AlertDialog.BUTTON_POSITIVE)?.inkAction(primary = true)
        getButton(AlertDialog.BUTTON_NEGATIVE)?.inkAction(false)
        findViewById<android.widget.TextView>(androidx.appcompat.R.id.alertTitle)?.apply {
            setTextColor(InkPalette.text)
            textSize = 19f
        }
        getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(InkPalette.accent)
        findViewById<android.widget.TextView>(android.R.id.message)?.apply {
            setTextColor(InkPalette.text)
            setLineSpacing(0f, 1.18f)
        }
    }
    window?.decorView?.post {
        listView?.forEach { row ->
            if (io.legado.app.help.config.AppConfig.isEInkMode) row.applyTint(context.accentColor)
            else {
                val label = (row as? android.widget.TextView)
                    ?: row.findViewById<android.widget.TextView>(android.R.id.text1)
                label?.setTextColor(InkPalette.text)
                (label as? android.widget.CheckedTextView)?.checkMarkTintList =
                    android.content.res.ColorStateList.valueOf(InkPalette.accent)
            }
        }
    }
    return this
}

fun AlertDialog.requestInputMethod() {
    window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
}

fun DialogFragment.setLayout(widthMix: Float, heightMix: Float) {
    dialog?.setLayout(widthMix, heightMix)
}

fun Dialog.setLayout(widthMix: Float, heightMix: Float) {
    val dm = context.windowManager.windowSize
    window?.setLayout(
        (dm.widthPixels * widthMix).toInt(),
        (dm.heightPixels * heightMix).toInt()
    )
}

fun DialogFragment.setLayout(width: Int, heightMix: Float) {
    dialog?.setLayout(width, heightMix)
}

fun Dialog.setLayout(width: Int, heightMix: Float) {
    val dm = context.windowManager.windowSize
    window?.setLayout(
        width,
        (dm.heightPixels * heightMix).toInt()
    )
}

fun DialogFragment.setLayout(widthMix: Float, height: Int) {
    dialog?.setLayout(widthMix, height)
}

fun Dialog.setLayout(widthMix: Float, height: Int) {
    val dm = context.windowManager.windowSize
    window?.setLayout(
        (dm.widthPixels * widthMix).toInt(),
        height
    )
}

fun DialogFragment.setLayout(width: Int, height: Int) {
    dialog?.setLayout(width, height)
}

fun Dialog.setLayout(width: Int, height: Int) {
    window?.setLayout(width, height)
}
