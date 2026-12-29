package io.legado.app.ui.main

import android.app.Activity
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.Toolbar
import androidx.core.view.WindowCompat
import androidx.core.view.children
import io.legado.app.R
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.widget.TitleBar

/** Paint behind existing Android views, retaining native menus and window insets. */
private class InkPaper(view: View, private val dark: Boolean) : Drawable() {
    private val lake = view.context.getDrawable(R.drawable.glass_lake)?.mutate()
    private val height = (view.resources.displayMetrics.density * 232).toInt()
    private val paper = if (dark) InkPalette.midnight else 0xfffcfcfa.toInt()
    private val fade = Paint().apply {
        shader = LinearGradient(0f,0f,0f,height.toFloat(),
            intArrayOf(if (dark) 0xdd0c2026.toInt() else paper and 0x00ffffff, paper and 0x00ffffff, paper),
            floatArrayOf(0f,if (dark) .46f else .16f,1f),Shader.TileMode.CLAMP)
    }
    private val moon = if (dark) Paint() else null
    override fun onBoundsChange(bounds: Rect) {
        if (dark && bounds.width() > 0) {
            moon?.shader = RadialGradient(bounds.width() * .61f, height * .34f,
                minOf(bounds.width() * .34f, height * .52f), InkPalette.moonGlow,
                Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        lake?.setBounds(0,0,bounds.width(),height)
        lake?.alpha = (InkAppearance.wash * (if (dark) 255 * InkGlass.darkLakeAlpha else 160f)).toInt()
    }
    override fun draw(canvas: Canvas) {
        canvas.drawColor(paper)
        lake?.draw(canvas)
        canvas.drawRect(0f,0f,bounds.width().toFloat(),height.toFloat(),fade)
        moon?.let { canvas.drawRect(0f,0f,bounds.width().toFloat(),height.toFloat(),it) }
    }
    override fun setAlpha(alpha: Int) { lake?.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { lake?.colorFilter = filter }
    @Deprecated("Deprecated in Android")
    override fun getOpacity() = PixelFormat.OPAQUE
}

internal fun Toolbar.inkBar(dark: Boolean) {
    setTag(R.id.ink_bar_styled, true)
    val ink = if (dark) InkPalette.moonWhite else 0xff142629.toInt()
    frost(InkGlass.panelRadius,dark)
    (layoutParams as? ViewGroup.MarginLayoutParams)?.let {
        val gap = (resources.displayMetrics.density * 12).toInt()
        it.setMargins(gap,gap/2,gap,gap)
        layoutParams = it
    }
    setTitleTextColor(ink)
    setSubtitleTextColor(androidx.core.graphics.ColorUtils.setAlphaComponent(ink, 194))
    inkToolbarMenus()
    post {
        navigationIcon?.mutate()?.setTint(ink)
        overflowIcon?.mutate()?.setTint(ink)
        menu.children.forEach { it.icon?.mutate()?.setTint(ink) }
    }
}

internal fun inkPage(activity: Activity, root: View) {
    if (AppConfig.isEInkMode) return
    val dark = AppConfig.isNightTheme
    root.setTag(R.id.ink_page_styled, true)
    root.background = InkPaper(root,dark)
    val bar = root.findViewById<View>(R.id.title_bar) as? TitleBar
        ?: root.findViewById<View>(R.id.titleBar) as? TitleBar ?: return
    bar.setBackgroundColor(Color.TRANSPARENT)
    bar.elevation = 0f
    bar.toolbar.inkBar(dark)
    WindowCompat.getInsetsController(activity.window,activity.window.decorView).isAppearanceLightStatusBars = !dark
}

internal fun inkDialog(view: View, toolbar: Toolbar, footer: View? = null) {
    if (AppConfig.isEInkMode) return
    val dark = AppConfig.isNightTheme
    view.background = InkPaper(view,dark)
    toolbar.inkBar(dark)
    footer?.frost(InkGlass.cardRadius,dark)
}

/** Keep native dialog controls and their listeners, with a common inset sheet. */
internal fun androidx.fragment.app.DialogFragment.inkSheet() {
    if (!InkAppearance.motionEnabled) dialog?.window?.setWindowAnimations(0)
    if (AppConfig.isEInkMode) return
    dialog?.window?.inkBottom()
    requireView().apply {
        outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, v.context.dp(InkGlass.panelRadius).toFloat())
            }
        }
        clipToOutline = true
    }
}

internal fun android.widget.TextView.inkAction(primary: Boolean = false) {
    if (AppConfig.isEInkMode) return
    fun zoom(target: Float) = android.animation.ObjectAnimator.ofPropertyValuesHolder(
        this,
        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, target),
        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, target)
    ).apply {
        duration = if (target < 1f) 85L else 210L
        if (target == 1f) interpolator = android.view.animation.OvershootInterpolator(1.2f)
    }
    stateListAnimator = if (!InkAppearance.motionEnabled) null else android.animation.StateListAnimator().apply {
        addState(intArrayOf(android.R.attr.state_pressed), zoom(.955f))
        addState(intArrayOf(), zoom(1f))
    }
    val fill = if (primary) InkPalette.accent else 0x2264978b
    fun surface(color: Int) = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = context.dp(InkGlass.panelRadius).toFloat()
        setColor(color)
    }
    background = if (InkAppearance.motionEnabled) android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(0x3364978b), surface(fill), null)
    else android.graphics.drawable.StateListDrawable().apply {
        val pressed = androidx.core.graphics.ColorUtils.blendARGB(fill, InkPalette.text, .12f)
        addState(intArrayOf(android.R.attr.state_pressed), surface(pressed))
        addState(intArrayOf(), surface(fill))
    }
    gravity = android.view.Gravity.CENTER
    setTextColor(if (primary) {
        if (AppConfig.isNightTheme) InkPalette.deep else Color.WHITE
    } else InkPalette.accent)
    minimumHeight = context.dp(InkGlass.actionHeight)
    setPadding(context.dp(15), context.dp(6), context.dp(15), context.dp(6))
}
