package io.legado.app.ui.main

import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.widget.CheckBox
import android.widget.RadioButton
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.view.menu.ActionMenuItemView
import androidx.appcompat.view.menu.MenuBuilder
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.SwitchCompat
import androidx.appcompat.widget.Toolbar
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.core.widget.CompoundButtonCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.legado.app.R
import io.legado.app.help.config.AppConfig
import io.legado.app.lib.theme.view.ThemeCheckBox
import io.legado.app.lib.theme.view.ThemeRadioButton
import io.legado.app.ui.widget.TitleBar
import io.legado.app.ui.widget.anima.RotateLoading
import io.legado.app.ui.widget.anima.RefreshProgressBar
import io.legado.app.utils.activity

/**
 * Shared compatibility layer for native pages that still use Android views.
 * Only app chrome is restyled: adapters, editable values, menu callbacks and
 * reader page rendering remain owned by their existing implementations.
 */
internal fun View.inkNativeControls() {
    if (AppConfig.isEInkMode) return
    inkEditor()
    val nodes = if (this is ViewGroup) sequenceOf(this as View).plus(descendants) else sequenceOf(this)
    val accent = InkPalette.accent
    val muted = ColorUtils.setAlphaComponent(InkPalette.text, 110)
    val controlTint = ColorStateList(
        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(muted, accent, muted)
    )
    for (node in nodes) {
        when (node) {
            is SearchView -> {
                if (node.getTag(R.id.ink_search_styled) != true) {
                    node.inkInset(InkGlass.panelRadius)
                    node.setTag(R.id.ink_search_styled, true)
                    node.findViewById<View>(androidx.appcompat.R.id.search_plate)
                        ?.setBackgroundColor(Color.TRANSPARENT)
                    node.findViewById<View>(androidx.appcompat.R.id.submit_area)
                        ?.setBackgroundColor(Color.TRANSPARENT)
                }
                node.findViewById<TextView>(androidx.appcompat.R.id.search_src_text)?.apply {
                    setTextColor(InkPalette.text)
                    setHintTextColor(ColorUtils.setAlphaComponent(InkPalette.text, 180))
                }
            }
            is SwitchCompat -> node.inkSwitch()
            is ThemeCheckBox, is ThemeRadioButton -> Unit // Already uses ink state drawables.
            is RadioButton, is CheckBox -> {
                CompoundButtonCompat.setButtonTintList(node as android.widget.CompoundButton, controlTint)
            }
            is SeekBar -> node.inkProgress()
            is RotateLoading -> node.loadingColor = accent
            is RefreshProgressBar -> {
                node.fontColor = accent
                node.secondColor = ColorUtils.setAlphaComponent(accent, 120)
            }
            is ProgressBar -> {
                node.progressTintList = ColorStateList.valueOf(accent)
                node.indeterminateTintList = ColorStateList.valueOf(accent)
                node.progressBackgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 45))
            }
        }
    }
}

internal fun View.inkLegacyPage(host: Activity) {
    if (AppConfig.isEInkMode) return
    // A TitleBar is a reliable boundary for native app pages. Transparent
    // intent hosts, Compose pages and camera/media canvases without one are left alone.
    val title = findViewById<View>(R.id.title_bar) as? TitleBar
        ?: findViewById<View>(R.id.titleBar) as? TitleBar ?: return
    // Explicit pages may have their own toolbar layout (e.g. the detail header).
    if (getTag(R.id.ink_page_styled) != true) inkPage(host, this)
    title.toolbar.inkToolbarMenus()
    inkNativeControls()
    // Do not force card spacing on grids, pagers, or horizontal book carousels.
    (findViewById<View>(R.id.recycler_view) as? RecyclerView)?.let { list ->
        val manager = list.layoutManager as? LinearLayoutManager
        if (manager != null && manager !is GridLayoutManager &&
            manager.orientation == RecyclerView.VERTICAL) list.inkRows()
    }
}

/** Style the common dialog chrome without changing its size, gravity or dismissal. */
internal fun View.inkLegacyDialog(adaptsKeyboard: Boolean) {
    if (AppConfig.isEInkMode) return
    val card = findViewById<View>(R.id.vw_bg) ?: this
    val bar = card.findViewById<View>(R.id.tool_bar) as? Toolbar
    // Purpose-built Compose reader panels/preview canvases have no native
    // toolbar; their own appearance must not be overwritten.
    if (bar == null && card === this) return
    if (card !== this && adaptsKeyboard) card.inkSurface(InkGlass.panelRadius)
    bar?.let {
        if (it.getTag(R.id.ink_bar_styled) != true) it.inkBar(AppConfig.isNightTheme)
        else it.inkToolbarMenus()
    }
    card.inkNativeControls()
    (card.findViewById<View>(R.id.tv_ok) as? TextView)?.inkAction(true)
    (card.findViewById<View>(R.id.tv_cancel) as? TextView)?.inkAction()
    (card.findViewById<View>(R.id.tv_footer_left) as? TextView)?.setTextColor(InkPalette.accent)
    (card.findViewById<View>(R.id.tv_title) as? TextView)?.setTextColor(InkPalette.text)
    (card.findViewById<View>(R.id.recycler_view) as? RecyclerView)?.let { list ->
        val manager = list.layoutManager as? LinearLayoutManager
        if (manager != null && manager !is GridLayoutManager &&
            manager.orientation == RecyclerView.VERTICAL) list.inkRows()
    }
}

/** Keep the same AlertDialog list adapter and checked-item semantics. */
internal fun ListView.inkDialogList() {
    if (AppConfig.isEInkMode) return
    val color = ColorUtils.setAlphaComponent(InkPalette.accent, 35)
    fun highlight(tint: Int) = GradientDrawable().apply {
        cornerRadius = context.dp(InkGlass.controlRadius).toFloat()
        setColor(tint)
    }
    selector = if (InkAppearance.motionEnabled)
        RippleDrawable(ColorStateList.valueOf(color), null, highlight(Color.WHITE))
    else android.graphics.drawable.StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), highlight(color))
        addState(intArrayOf(), highlight(Color.TRANSPARENT))
    }
    divider = android.graphics.drawable.ColorDrawable(ColorUtils.setAlphaComponent(InkPalette.accent, 23))
    dividerHeight = context.dp(1)
    clipToPadding = false
    setPadding(maxOf(paddingLeft, context.dp(8)), paddingTop,
        maxOf(paddingRight, context.dp(8)), paddingBottom)
}

internal fun Window.inkFloatingDialog() {
    if (!InkAppearance.motionEnabled) setWindowAnimations(0)
    if (AppConfig.isEInkMode) return
    setBackgroundDrawableResource(R.drawable.bg_popup_menu)
    setDimAmount(InkGlass.modalDim)
    if (android.os.Build.VERSION.SDK_INT >= 31) {
        setBackgroundBlurRadius(context.dp(glassBlurDp(InkThemes.current.material, GlassSurface.FLOATING).toInt()) * InkAppearance.blur / 100)
    }
}

/**
 * Use the actual menu item object rather than its resource ID. Dynamic group
 * entries can all have Menu.NONE, so dispatching by ID can select the wrong row.
 */
@SuppressLint("RestrictedApi")
internal fun Menu.inkPerform(item: MenuItem): Boolean =
    if (this is MenuBuilder) performItemAction(item, 0)
    else performIdentifierAction(item.itemId, 0)

private fun Activity.inkMenuItems(title: String, menu: Menu, items: List<MenuItem>) {
    if (items.none { it.isVisible }) return
    inkMenu(title, mapOf("" to items.filter { it.isVisible })) { item ->
        val nested = item.subMenu
        if (nested != null) inkMenuItems(item.title.toString(), nested,
            (0 until nested.size()).map(nested::getItem))
        else menu.inkPerform(item)
    }
}

/**
 * Convert AppCompat toolbar overflow and submenu buttons into ink sheets.
 * Action items (search, save, refresh, etc.) and custom action views stay as-is.
 * MenuBuilder remains the one owner of enabled/checked/group state.
 */
@SuppressLint("RestrictedApi")
internal fun Toolbar.inkToolbarMenus() {
    if (AppConfig.isEInkMode || getTag(R.id.ink_toolbar_bound) == true) return
    setTag(R.id.ink_toolbar_bound, true)
    fun prepare(host: Activity, current: MenuBuilder): Boolean {
        if ((parent as? TitleBar)?.isActivityMenu == true) {
            if (!host.onPrepareOptionsMenu(current)) return false
            host.onMenuOpened(Window.FEATURE_ACTION_BAR, current)
        }
        return true
    }
    fun bind() {
        children.filterIsInstance<ActionMenuView>().forEach { actions ->
            actions.children.forEach { button ->
                val params = button.layoutParams as? ActionMenuView.LayoutParams
                if (params?.isOverflowButton == true) {
                    if (button.getTag(R.id.ink_menu_button_bound) != true) {
                        button.setTag(R.id.ink_menu_button_bound, true)
                        button.setOnClickListener {
                            val host = activity
                            val current = menu as? MenuBuilder
                            if (AppConfig.isEInkMode || host == null || current == null ||
                                !prepare(host, current)) {
                                showOverflowMenu()
                            } else {
                                val items = current.nonActionItems.filter { it.isVisible }
                                if (items.isNotEmpty()) host.inkMenuItems(
                                    title?.toString()?.takeIf { it.isNotBlank() } ?: "更多操作", current, items)
                                else showOverflowMenu()
                            }
                        }
                    }
                } else if (button is ActionMenuItemView && button.itemData?.hasSubMenu() == true &&
                    button.getTag(R.id.ink_menu_button_bound) != true) {
                    button.setTag(R.id.ink_menu_button_bound, true)
                    button.setOnClickListener {
                        val current = menu as? MenuBuilder ?: return@setOnClickListener
                        val item = button.itemData ?: return@setOnClickListener
                        val host = activity
                        if (AppConfig.isEInkMode || host == null || !prepare(host, current)) {
                            current.inkPerform(item)
                        } else {
                            val submenu = item.subMenu
                            if (submenu == null) current.inkPerform(item)
                            else host.inkMenuItems(item.title.toString(), submenu,
                                (0 until submenu.size()).map(submenu::getItem))
                        }
                    }
                }
            }
        }
    }
    val observer = ViewTreeObserver.OnGlobalLayoutListener { bind() }
    fun attachObserver() {
        if (viewTreeObserver.isAlive) viewTreeObserver.addOnGlobalLayoutListener(observer)
        post { bind() }
    }
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = attachObserver()
        override fun onViewDetachedFromWindow(v: View) {
            if (viewTreeObserver.isAlive) viewTreeObserver.removeOnGlobalLayoutListener(observer)
        }
    })
    if (isAttachedToWindow) attachObserver()
}
