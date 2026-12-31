package io.legado.app.ui.config

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import androidx.preference.TwoStatePreference
import androidx.recyclerview.widget.RecyclerView
import io.legado.app.R
import io.legado.app.help.config.AppConfig
import io.legado.app.lib.prefs.fragment.PreferenceFragment
import io.legado.app.ui.main.InkAppearance
import io.legado.app.ui.main.InkGlass
import io.legado.app.ui.main.InkPalette
import io.legado.app.ui.main.dp
import io.legado.app.ui.main.inkSwitch

/**
 * The cover, startup and advanced backup screens use the existing Preference models
 * and listeners, but arrange related rows into one continuous card per category.
 * The native preference hierarchy still owns dependency state, clicks, persistence,
 * edit dialogs and accessibility. E-ink retains the original native presentation.
 */
@SuppressLint("RestrictedApi")
abstract class InkGroupedConfigFragment : PreferenceFragment() {

    override fun stylePreferenceList() {
        if (AppConfig.isEInkMode) return
        with(listView) {
            // Prevent the activity compatibility layer from adding per-row cards.
            setTag(R.id.ink_rows_styled, true)
            setTag(R.id.ink_preferences_styled, true)
            clipToPadding = false
            setPadding(paddingLeft, maxOf(paddingTop, context.dp(6)), paddingRight,
                maxOf(paddingBottom, context.dp(14)))
            addItemDecoration(object : RecyclerView.ItemDecoration() {
                private val line = Paint(Paint.ANTI_ALIAS_FLAG)

                override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
                    val adapter = parent.adapter as? GroupedAdapter ?: return
                    line.color = ColorUtils.setAlphaComponent(InkPalette.accent, 30)
                    line.strokeWidth = parent.context.dp(1).toFloat()
                    for (i in 0 until parent.childCount) {
                        val child = parent.getChildAt(i)
                        val position = parent.getChildAdapterPosition(child)
                        if (position == RecyclerView.NO_POSITION || !adapter.hasNextInCard(position)) continue
                        val y = child.bottom + child.translationY - line.strokeWidth / 2
                        val left = child.left + parent.context.dp(16).toFloat()
                        val right = child.right - parent.context.dp(16).toFloat()
                        if (left < right) canvas.drawLine(left, y, right, y, line)
                    }
                }
            })
        }
    }

    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> =
        if (AppConfig.isEInkMode) super.onCreateAdapter(preferenceScreen)
        else GroupedAdapter(preferenceScreen)

    private class GroupedAdapter(screen: PreferenceScreen) : PreferenceGroupAdapter(screen) {
        private fun sameCard(a: Preference?, b: Preference?): Boolean =
            a != null && b != null && a !is PreferenceCategory && b !is PreferenceCategory &&
                a.parent === b.parent && a.isSelectable && b.isSelectable

        fun hasNextInCard(position: Int): Boolean =
            position in 0 until (itemCount - 1) && sameCard(getItem(position), getItem(position + 1))

        override fun onBindViewHolder(holder: PreferenceViewHolder, position: Int) {
            super.onBindViewHolder(holder, position)
            val preference = getItem(position) ?: return
            val row = holder.itemView
            val context = row.context
            val title = holder.findViewById(R.id.preference_title) as? TextView

            fun margins(top: Int, bottom: Int) {
                val params = row.layoutParams as? ViewGroup.MarginLayoutParams ?: return
                val inset = context.dp(InkGlass.rowInset)
                params.setMargins(inset, context.dp(top), inset, context.dp(bottom))
                row.layoutParams = params
            }

            row.clipToOutline = false
            row.elevation = 0f
            if (preference is PreferenceCategory) {
                row.setBackgroundColor(Color.TRANSPARENT)
                row.minimumHeight = 0
                margins(10, 0)
                holder.findViewById(R.id.preference_divider_above)?.isVisible = false
                holder.findViewById(R.id.preference_divider_below)?.isVisible = false
                title?.apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    setPaddingRelative(context.dp(8), context.dp(8), context.dp(8), context.dp(7))
                    setTextColor(InkPalette.accent)
                    setTypeface(typeface, Typeface.BOLD)
                    textSize = 13f
                }
                return
            }

            val first = position == 0 || !sameCard(getItem(position - 1), preference)
            val last = !hasNextInCard(position)
            margins(if (first) 4 else 0, if (last) 5 else 0)
            val radius = context.dp(InkGlass.cardRadius).toFloat()
            val top = if (first) radius else 0f
            val bottom = if (last) radius else 0f
            val surface = if (AppConfig.isNightTheme) 0xff192e31.toInt() else 0xfff9fcfb.toInt()
            fun shape(color: Int) = GradientDrawable().apply {
                setColor(color)
                cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
            }

            val inkPress = ColorUtils.setAlphaComponent(InkPalette.accent, 28)
            row.background = when {
                !preference.isSelectable -> shape(surface)
                InkAppearance.motionEnabled -> RippleDrawable(ColorStateList.valueOf(inkPress), shape(surface), null)
                else -> StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_pressed), shape(ColorUtils.compositeColors(inkPress, surface)))
                    addState(intArrayOf(android.R.attr.state_focused), shape(ColorUtils.compositeColors(inkPress, surface)))
                    addState(intArrayOf(), shape(surface))
                }
            }
            // Do not replace or restyle the dedicated cover preview's custom content.
            if (title == null) return
            row.minimumHeight = context.dp(56)
            row.setPaddingRelative(context.dp(16), context.dp(10), context.dp(16), context.dp(10))

            fun enabledText(alpha: Int) = ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(ColorUtils.setAlphaComponent(InkPalette.text, 90),
                    ColorUtils.setAlphaComponent(InkPalette.text, alpha))
            )
            title.apply {
                setTextColor(enabledText(255))
                setSingleLine(false)
                maxLines = 3
                textSize = 16f
            }
            (holder.findViewById(R.id.preference_desc) as? TextView)?.apply {
                setTextColor(enabledText(175))
                textSize = 13f
                (layoutParams as? ViewGroup.MarginLayoutParams)?.let {
                    it.topMargin = context.dp(5)
                    layoutParams = it
                }
            }
            if (row is ViewGroup) row.descendants.filterIsInstance<SwitchCompat>().forEach { it.inkSwitch() }

            // Native preference rows without a control get the same disclosure affordance
            // as Ink SettingsLink. Never replace the actual SwitchPreference widget.
            if (preference !is TwoStatePreference && preference.isSelectable) {
                (holder.findViewById(R.id.preference_widget) as? FrameLayout)?.let { widget ->
                    val arrow = widget.getChildAt(0) as? TextView ?: TextView(context).apply {
                        text = "›"
                        textSize = 24f
                        gravity = Gravity.CENTER
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        widget.addView(this, FrameLayout.LayoutParams(context.dp(22), context.dp(32), Gravity.CENTER))
                    }
                    arrow.setTextColor(ColorUtils.setAlphaComponent(InkPalette.accent, if (preference.isEnabled) 190 else 75))
                    widget.isVisible = true
                }
            }
        }
    }
}
