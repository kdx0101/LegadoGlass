package io.legado.app.ui.main

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.descendants
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.RecyclerView
import io.legado.app.R
import io.legado.app.help.config.AppConfig

internal fun View.inkInset(radius: Int = 16) {
    background = GradientDrawable().apply {
        cornerRadius = context.dp(radius).toFloat()
        setColor(if (AppConfig.isNightTheme) 0x208fbfb7 else 0x15639990)
        setStroke(context.dp(1), if (AppConfig.isNightTheme) 0x229fcfc9 else 0x18639990)
    }
}

internal fun SeekBar.inkProgress() {
    progressTintList = ColorStateList.valueOf(InkPalette.accent)
    thumbTintList = progressTintList
    progressBackgroundTintList = ColorStateList.valueOf(0x44649990)
}

internal fun View.inkEditor() {
    if (AppConfig.isEInkMode) return
    (this as? android.view.ViewGroup)?.descendants?.filterIsInstance<EditText>()?.forEach {
        it.setTextColor(InkPalette.text)
        it.setHintTextColor(androidx.core.graphics.ColorUtils.setAlphaComponent(InkPalette.text, 155))
        it.backgroundTintList = ColorStateList.valueOf(InkPalette.accent)
        it.highlightColor = 0x5071bcae
    }
}

internal fun View.inkForm() {
    if (AppConfig.isEInkMode) return
    inkSurface(24)
    findViewById<Toolbar>(R.id.tool_bar)?.inkBar(AppConfig.isNightTheme)
    inkEditor()
    findViewById<TextView>(R.id.tv_ok)?.inkAction(true)
    findViewById<TextView>(R.id.tv_cancel)?.inkAction()
    findViewById<TextView>(R.id.tv_title)?.setTextColor(InkPalette.text)
}

// Only opt in specific dialogs. Keep their keyboard, window size and dismissal behavior.
internal fun DialogFragment.inkTool(sheet: Boolean = false, rows: Boolean = false) {
    if (AppConfig.isEInkMode) return
    val root = requireView()
    val card = root.findViewById<View>(R.id.vw_bg) ?: root
    if (sheet) inkSheet() else dialog?.window?.setBackgroundDrawableResource(android.R.color.transparent)
    card.inkForm()
    if (rows) card.findViewById<RecyclerView>(R.id.recycler_view)?.apply {
        if (getTag(R.id.recycler_view) != true) {
            inkRows()
            setTag(R.id.recycler_view, true)
        }
    }
}

internal fun View.inkBookCover() {
    if (AppConfig.isEInkMode) return
    background = GradientDrawable().apply {
        cornerRadius = context.dp(12).toFloat()
        setColor(InkPalette.deep)
    }
    clipToOutline = true
    elevation = context.dp(5).toFloat()
}
