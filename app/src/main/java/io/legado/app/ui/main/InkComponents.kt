package io.legado.app.ui.main

import io.legado.app.R
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.recyclerview.widget.RecyclerView
import io.legado.app.help.config.AppConfig
import io.legado.app.utils.activity

internal object InkGlass {
    val rowRadius get() = 18 * InkThemes.current.radius / 100
    const val rowGap = 8
    const val rowInset = 12
    const val settingHeight = 52
    fun opacity(base: Float, floor: Float) =
        (base + (10 - InkAppearance.transparency) / 100f).coerceIn(floor, 1f)

    const val dim = .26f
    // One hierarchy for both native and Compose surfaces.
    val shadow get() = (InkThemes.current.shadow + 10) / 20
    val cardShadow get() = (InkThemes.current.shadow + 50) / 100
    val panelRadius get() = 26 * InkThemes.current.radius / 100
    val cardRadius get() = 18 * InkThemes.current.radius / 100
    const val controlRadius = 16
    const val sheetGap = 12
    const val actionHeight = 48
    const val secondaryTextAlpha = .76f
    val modalDim get() = if (AppConfig.isEInkMode) 0f else dim
    const val darkLakeAlpha = .52f
    const val motion = 210
}

internal object InkPalette {
    val jade get() = InkThemes.lightColors.accent
    val mint get() = InkThemes.darkColors.accent
    val paper get() = InkThemes.lightColors.paper
    val deep get() = InkThemes.lightColors.ink
    val midnight get() = InkThemes.darkColors.paper
    val moonWhite get() = InkThemes.darkColors.ink
    val moonGlow get() = (mint and 0xffffff) or 0x38000000
    val text get() = if (AppConfig.isEInkMode) Color.BLACK else if (AppConfig.isNightTheme) moonWhite else deep
    val accent get() = if (AppConfig.isEInkMode) Color.BLACK else if (AppConfig.isNightTheme) mint else jade
}

internal fun Context.dp(px: Int) = (px * resources.displayMetrics.density + .5f).toInt()

internal fun View.frost(radius: Int, dark: Boolean = false) {
    if (AppConfig.isEInkMode) {
        background = GradientDrawable().apply {
            cornerRadius = context.dp(radius).toFloat()
            setColor(Color.WHITE)
            setStroke(context.dp(1), Color.BLACK)
        }
        elevation = 0f
        clipToOutline = true
        return
    }
    val style = InkThemes.style(dark)
    val clear = style.material == GlassMaterial.CLEAR
    background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
        if (dark) intArrayOf(InkThemes.darkColors.glass, InkPalette.midnight)
        else intArrayOf(Color.WHITE, InkPalette.paper, InkThemes.lightColors.glass)
    ).apply {
        alpha = (255 * glassTintAlpha(style.transparency, false, GlassSurface.FLOATING, style.material)).toInt()
        cornerRadius = context.dp(radius).toFloat()
        setStroke(context.dp(1), if (dark) (if (clear) 0x55bce0dc else 0x32bce0dc) else Color.WHITE)
    }
    elevation = context.dp(InkGlass.shadow).toFloat()
    clipToOutline = true
}


internal fun View.inkSurface(radius: Int = InkGlass.panelRadius, night: Boolean = AppConfig.isNightTheme) {
    frost(radius, night)
    if (AppConfig.isEInkMode) return
    (background as GradientDrawable).colors = if (night)
        intArrayOf(InkThemes.darkColors.glass, InkPalette.midnight)
    else intArrayOf(Color.WHITE, InkThemes.lightColors.glass, InkPalette.paper)
}

internal fun Window.inkBottom() {
    val gap = context.dp(InkGlass.sheetGap)
    setBackgroundDrawableResource(android.R.color.transparent)
    addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    setDimAmount(InkGlass.modalDim)
    if (!InkAppearance.motionEnabled) setWindowAnimations(0)
    if (android.os.Build.VERSION.SDK_INT >= 31 && !AppConfig.isEInkMode) {
        setBackgroundBlurRadius(context.dp(glassBlurDp(InkThemes.current.material, GlassSurface.FLOATING).toInt()) * InkAppearance.blur / 100)
    }
    setGravity(Gravity.BOTTOM)
    decorView.setPadding(gap, 0, gap, gap)
}

internal fun Context.inkHeader(label: String, close: () -> Unit) = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    setPadding(dp(18), dp(6), dp(10), 0)
    addView(TextView(context).apply {
        text = label
        textSize = 20f
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        setTextColor(InkPalette.text)
        typeface = Typeface.DEFAULT_BOLD
    }, LinearLayout.LayoutParams(0, -2, 1f))
    addView(TextView(context).apply {
        text = "完成"
        inkDoneAction()
        setOnClickListener { it.inkTick(); close() }
    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        marginStart = dp(8)
    })
}

internal fun View.inkCard(horizontal: Int = InkGlass.rowInset, vertical: Int = InkGlass.rowGap / 2) {
    if (AppConfig.isEInkMode) return
    // Lists use quiet, lightly outlined surfaces; save frosted gradients for the chrome.
    background = GradientDrawable().apply {
        cornerRadius = context.dp(InkGlass.cardRadius).toFloat()
        setColor(if (AppConfig.isNightTheme) 0xff192e31.toInt() else 0xfff9fcfb.toInt())
        setStroke(context.dp(1), if (AppConfig.isNightTheme) 0x334e7672 else 0x18639990)
    }
    elevation = context.dp(InkGlass.cardShadow).toFloat()
    clipToOutline = true
    (layoutParams as? ViewGroup.MarginLayoutParams)?.let {
        it.setMargins(context.dp(horizontal),context.dp(vertical),context.dp(horizontal),context.dp(vertical))
        layoutParams = it
    }
}

internal fun RecyclerView.inkPreferences() {
    if (AppConfig.isEInkMode || getTag(R.id.ink_preferences_styled) == true) return
    setTag(R.id.ink_preferences_styled, true)
    inkRows()
    fun style(row: View) {
        row.minimumHeight = context.dp(InkGlass.settingHeight)
        row.findViewById<TextView>(android.R.id.title)?.apply {
            setTextColor(InkPalette.text)
            textSize = 16f
        }
        row.findViewById<TextView>(android.R.id.summary)?.apply {
            setTextColor(androidx.core.graphics.ColorUtils.setAlphaComponent(InkPalette.text, 175))
            textSize = 13f
        }
        row.findViewById<ImageView>(android.R.id.icon)?.setColorFilter(InkPalette.accent)
        if (row is ViewGroup) row.descendants.filterIsInstance<androidx.appcompat.widget.SwitchCompat>().forEach { it.inkSwitch() }
    }
    children.forEach { style(it) }
    addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
        override fun onChildViewAttachedToWindow(view: View) = style(view)
        override fun onChildViewDetachedFromWindow(view: View) = Unit
    })
}

internal fun RecyclerView.inkRows() {
    if (AppConfig.isEInkMode || getTag(R.id.ink_rows_styled) == true) return
    setTag(R.id.ink_rows_styled, true)
    clipToPadding = false
    setPadding(paddingLeft, maxOf(paddingTop, context.dp(5)), paddingRight,
        maxOf(paddingBottom, context.dp(14)))
    children.forEach { it.inkCard() }
    addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
        override fun onChildViewAttachedToWindow(view: View) { view.inkCard() }
        override fun onChildViewDetachedFromWindow(view: View) = Unit
    })
}

// Reuse the original menu callbacks, visibility and enablement, including nested actions.
internal fun View.inkOptions(menu: Menu, title: String, fallback: () -> Unit) {
    val host = activity
    if (host == null || AppConfig.isEInkMode) return fallback()
    val visible = (0 until menu.size()).map { menu.getItem(it) }.filter { it.isVisible }
    if (visible.isEmpty()) return
    host.inkMenu(title, mapOf("" to visible)) { item ->
        val nested = item.subMenu
        if (nested != null) inkOptions(nested, item.title.toString(), fallback)
        else menu.inkPerform(item)
    }
}

internal fun View.inkPopup() {
    if (AppConfig.isEInkMode) return
    inkSurface(InkGlass.panelRadius)
    elevation = context.dp(4).toFloat()
}

internal fun Activity.inkMenu(title: String, groups: Map<String, List<MenuItem>>, select: (MenuItem) -> Unit) {
    val sheet = Dialog(this)
    sheet.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        inkSurface(InkGlass.panelRadius)
        addView(inkHeader(title, sheet::dismiss))
    }
    val list = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), 0, dp(14), dp(16))
    }
    for ((name, items) in groups) {
        if (items.isEmpty()) continue
        if (name.isNotBlank()) list.addView(TextView(this).apply {
            text = name
            textSize = 13f
            setTextColor(InkPalette.accent)
            setPadding(dp(8), dp(10), 0, dp(6))
        })
        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            inkCard(horizontal = 0, vertical = 0)
        }
        list.addView(block)
        items.forEach { item ->
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(5), dp(14), dp(5))
                minimumHeight = dp(48)
                val symbol = when (item.itemId) {
                    R.id.menu_top, R.id.menu_bottom -> R.drawable.ic_arrow_down
                    R.id.menu_edit -> R.drawable.ic_edit
                    R.id.menu_log -> R.drawable.ic_history
                    R.id.menu_refresh -> R.drawable.ic_refresh_black_24dp
                    R.id.menu_set_source_variable -> R.drawable.ic_cfg_source
                    R.id.menu_set_book_variable -> R.drawable.ic_lake_open_book
                    R.id.menu_copy_book_url, R.id.menu_copy_toc_url -> R.drawable.ic_web_outline
                    R.id.menu_export, R.id.menu_export_md -> R.drawable.ic_download_line
                    R.id.menu_search -> R.drawable.ic_search
                    R.id.menu_del -> R.drawable.ic_outline_delete
                    R.id.menu_login -> R.drawable.ic_bottom_person
                    R.id.menu_enable_explore -> R.drawable.ic_bottom_explore
                    else -> null
                }
                val tone = if (item.itemId == R.id.menu_del)
                    (if (AppConfig.isNightTheme) 0xffffaca4 else 0xffa53e38).toInt() else InkPalette.text
                if (symbol != null || item.icon != null) addView(ImageView(context).apply {
                    if (symbol != null) setImageResource(symbol)
                    else setImageDrawable(item.icon?.constantState?.newDrawable()?.mutate())
                    setColorFilter(if (item.itemId == R.id.menu_del) tone else InkPalette.accent)
                    if (item.itemId == R.id.menu_top) rotation = 180f
                }, LinearLayout.LayoutParams(dp(21), dp(21)).apply { marginEnd = dp(12) })
                addView(TextView(context).apply {
                    text = item.title
                    textSize = 16f
                    setTextColor(tone)
                }, LinearLayout.LayoutParams(0, -2, 1f))
                if (item.isCheckable) addView(androidx.appcompat.widget.SwitchCompat(context).apply {
                    inkSwitch()
                    isChecked = item.isChecked
                    isClickable = false
                    isFocusable = false
                }) else addView(TextView(context).apply {
                    text = "›"
                    textSize = 21f
                    setTextColor(InkPalette.accent)
                })
                setOnClickListener { inkTick(); sheet.dismiss(); select(item) }
                isEnabled = item.isEnabled
                alpha = if (item.isEnabled) 1f else .45f
            }
            block.addView(row)
        }
    }
    val scroll = ScrollView(this).apply { addView(list) }
    body.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    sheet.setContentView(body)
    if (!InkAppearance.motionEnabled) sheet.window?.setWindowAnimations(0)
    sheet.show()
    if (InkAppearance.motionEnabled && !AppConfig.isEInkMode) {
        body.translationY = dp(22).toFloat()
        body.alpha = 0f
        body.animate().translationY(0f).alpha(1f).setDuration(InkGlass.motion.toLong()).start()
    }
    sheet.window?.apply {
        inkBottom()
        setLayout(minOf(resources.displayMetrics.widthPixels, dp(540)),
            minOf((resources.displayMetrics.heightPixels * .77f).toInt(),
                dp(86 + groups.values.sumOf { it.size } * 50 + groups.size * 36)))
    }
}

internal fun com.google.android.material.tabs.TabLayout.inkSegments() {
    if (AppConfig.isEInkMode) return
    setSelectedTabIndicatorColor(Color.TRANSPARENT)
    setTabTextColors(InkPalette.text, if (AppConfig.isNightTheme) InkPalette.deep else Color.WHITE)
    tabRippleColor = null
    fun paint() {
        for (i in 0 until tabCount) {
            val tab = getTabAt(i)?.view ?: continue
            tab.background = GradientDrawable().apply {
                cornerRadius = context.dp(22).toFloat()
                setColor(if (i == selectedTabPosition) InkPalette.accent else Color.TRANSPARENT)
            }.let { android.graphics.drawable.InsetDrawable(it, 0, context.dp(4), 0, context.dp(4)) }
        }
    }
    addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
        override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab) = paint()
        override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab) = Unit
        override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab) = Unit
    })
    post { paint() }
}

internal fun ViewGroup.inkChoices() {
    if (AppConfig.isEInkMode) return
    children.forEach { child ->
        if (child is ViewGroup) child.inkChoices()
        if (child is io.legado.app.ui.widget.text.StrokeTextView || child is RadioButton) {
            val checked = intArrayOf(android.R.attr.state_checked)
            val selected = intArrayOf(android.R.attr.state_selected)
            val normal = intArrayOf()
            fun pill(tint: Int) = GradientDrawable().apply {
                cornerRadius = context.dp(20).toFloat()
                setColor(tint)
            }
            child.background = android.graphics.drawable.StateListDrawable().apply {
                addState(checked,pill(InkPalette.accent))
                addState(selected,pill(InkPalette.accent))
                addState(intArrayOf(android.R.attr.state_pressed),pill(0x44469082))
                addState(normal,pill(0x2264978b))
            }
            child.setTextColor(android.content.res.ColorStateList(
                arrayOf(checked,selected,normal), intArrayOf(
                    if (AppConfig.isNightTheme) InkPalette.deep else Color.WHITE,
                    if (AppConfig.isNightTheme) InkPalette.deep else Color.WHITE, InkPalette.text)))
            child.minimumHeight = context.dp(InkGlass.actionHeight)
        }
    }
}

internal fun androidx.appcompat.widget.SwitchCompat.inkSwitch() {
    if (AppConfig.isEInkMode) return
    showText = false
    switchMinWidth = context.dp(48)
    thumbTintList = null
    trackTintList = null
    splitTrack = false
    fun thumb(checked: Boolean) = android.graphics.drawable.InsetDrawable(GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        colors = if (checked && AppConfig.isNightTheme) intArrayOf(InkPalette.deep, 0xff284244.toInt())
            else intArrayOf(Color.WHITE, 0xffdeeeec.toInt())
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
        setSize(context.dp(26), context.dp(26))
    },context.dp(3))
    thumbDrawable = android.graphics.drawable.StateListDrawable().apply {
        addState(intArrayOf(-android.R.attr.state_enabled), thumb(false))
        addState(intArrayOf(android.R.attr.state_checked), thumb(true))
        addState(intArrayOf(), thumb(false))
    }
    fun track(tint: Int) = GradientDrawable().apply {
        cornerRadius = context.dp(InkGlass.controlRadius).toFloat()
        setSize(context.dp(48), context.dp(32))
        setColor(tint)
    }
    trackDrawable = android.graphics.drawable.StateListDrawable().apply {
        addState(intArrayOf(-android.R.attr.state_enabled), track(if (AppConfig.isNightTheme) 0xff344746.toInt() else 0xffdbe4e1.toInt()))
        addState(intArrayOf(android.R.attr.state_checked), track(InkPalette.accent))
        addState(intArrayOf(), track(if (AppConfig.isNightTheme) 0xff607571.toInt() else 0xff7c9590.toInt()))
    }
}
