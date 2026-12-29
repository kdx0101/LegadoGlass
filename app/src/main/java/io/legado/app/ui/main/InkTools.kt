package io.legado.app.ui.main

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import androidx.appcompat.widget.SearchView
import android.widget.NumberPicker
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioGroup
import com.google.android.material.textfield.TextInputLayout
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.descendants
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.RecyclerView
import io.legado.app.R
import io.legado.app.help.config.AppConfig

internal fun View.inkInset(radius: Int = InkGlass.controlRadius) {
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
    val fields = (this as? ViewGroup)?.descendants ?: return
    sequenceOf(this).plus(fields).filterIsInstance<TextInputLayout>().forEach { field ->
        val accent = InkPalette.accent
        field.defaultHintTextColor = ColorStateList.valueOf(
            androidx.core.graphics.ColorUtils.setAlphaComponent(InkPalette.text, 166))
        field.hintTextColor = ColorStateList.valueOf(accent)
        if (field.boxBackgroundMode != TextInputLayout.BOX_BACKGROUND_NONE) {
            val corner = context.dp(InkGlass.controlRadius).toFloat()
            field.setBoxCornerRadii(corner, corner, corner, corner)
            field.boxStrokeColor = accent
            field.boxStrokeWidth = context.dp(1)
            field.boxStrokeWidthFocused = context.dp(2)
            field.boxBackgroundColor = if (AppConfig.isNightTheme) 0x167ed2c2 else 0x0a286e66
        }
        field.setEndIconTintList(ColorStateList.valueOf(accent))
    }
    fields.filterIsInstance<EditText>().forEach {
        it.setTextColor(InkPalette.text)
        it.setHintTextColor(androidx.core.graphics.ColorUtils.setAlphaComponent(InkPalette.text, 180))
        if (it.parent?.parent !is TextInputLayout && it.parent !is TextInputLayout &&
            it !is SearchView.SearchAutoComplete && it.parent !is NumberPicker) {
            fun field(focused: Boolean, enabled: Boolean = true) = GradientDrawable().apply {
                cornerRadius = context.dp(InkGlass.controlRadius).toFloat()
                setColor(if (AppConfig.isNightTheme) 0x168fbfb7 else 0x12639990)
                setStroke(context.dp(if (focused) 2 else 1),
                    if (focused && enabled) InkPalette.accent
                    else androidx.core.graphics.ColorUtils.setAlphaComponent(InkPalette.accent, if (enabled) 62 else 28))
            }
            val left = it.paddingLeft
            val top = it.paddingTop
            val right = it.paddingRight
            val bottom = it.paddingBottom
            it.backgroundTintList = null
            it.background = StateListDrawable().apply {
                addState(intArrayOf(-android.R.attr.state_enabled), field(false, false))
                addState(intArrayOf(android.R.attr.state_focused), field(true))
                addState(intArrayOf(), field(false))
            }
            it.setPadding(maxOf(left, context.dp(12)), maxOf(top, context.dp(8)),
                maxOf(right, context.dp(12)), maxOf(bottom, context.dp(8)))
        }
        if (it !is SearchView.SearchAutoComplete && it.parent !is NumberPicker)
            it.minimumHeight = maxOf(it.minimumHeight, context.dp(InkGlass.actionHeight))
        it.highlightColor = 0x5071bcae
    }
}

internal fun View.inkForm() {
    if (AppConfig.isEInkMode) return
    inkSurface(InkGlass.panelRadius)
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
            inkListInsets()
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


internal fun RecyclerView.inkListInsets() {
    if (AppConfig.isEInkMode || getTag(R.id.ink_list_insets_styled) == true) return
    setTag(R.id.ink_list_insets_styled, true)
    clipToPadding = false
    setPadding(paddingLeft, context.dp(6), paddingRight, paddingBottom + context.dp(18))
    setEdgeEffectColorCompat()
}

private fun RecyclerView.setEdgeEffectColorCompat() {
    edgeEffectFactory = object : RecyclerView.EdgeEffectFactory() {
        override fun createEdgeEffect(view: RecyclerView, direction: Int) =
            android.widget.EdgeEffect(view.context).apply { color = InkPalette.accent }
    }
}
