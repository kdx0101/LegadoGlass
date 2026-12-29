package io.legado.app.ui.browser

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import io.legado.app.R
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.main.InkAppearance
import io.legado.app.ui.main.InkGlass
import io.legado.app.ui.main.InkPalette
import io.legado.app.ui.main.dp
import io.legado.app.ui.main.inkSurface
import io.legado.app.ui.main.inkTick
import kotlin.math.abs

/**
 * A separate floating window lets the same browser keep its cookies, headers,
 * history and download handling without replacing or re-creating the reader.
 */
class ReaderCommentActivity : WebViewActivity() {
    override val readerComment = true
    override val useSharedInkChrome = false
    override val useSharedInkActivityMotion = false

    private var expanded = false
    private var handle: View? = null
    private var sheetAnimator: ValueAnimator? = null

    override fun initTheme() {
        setTheme(R.style.AppTheme_ReaderCommentSheet)
    }

    override fun setupSystemBar() {
        // The reader owns its immersive mode and system bar appearance.
    }

    override fun upBackgroundImage() {
        // Never cover the reader behind this floating window with the app wallpaper.
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)
        expanded = savedInstanceState?.getBoolean(KEY_EXPANDED) ?: false
        setFinishOnTouchOutside(true)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(if (AppConfig.isEInkMode) 0f else InkGlass.dim)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.setWindowAnimations(
            if (InkAppearance.motionEnabled && !AppConfig.isEInkMode) R.style.ReaderCommentSheetAnimation else 0
        )
        window.decorView.setPadding(dp(10), 0, dp(10), dp(8))
        // This is not the top of the physical screen: don't reserve a second status bar.
        ViewCompat.setOnApplyWindowInsetsListener(binding.titleBar) { _, insets -> insets }
        binding.titleBar.setPadding(binding.titleBar.paddingLeft, 0,
            binding.titleBar.paddingRight, binding.titleBar.paddingBottom)
        if (AppConfig.isEInkMode) {
            binding.root.background = GradientDrawable().apply {
                setColor(Color.WHITE)
                setStroke(dp(1), Color.BLACK)
            }
        } else {
            binding.root.inkSurface(28)
        }
        binding.webView.setBackgroundColor(
            if (AppConfig.isEInkMode) Color.WHITE
            else if (AppConfig.isNightTheme) InkPalette.midnight else InkPalette.paper
        )
        installDragHandle()
        resizeSheet()
    }

    override fun onStart() {
        super.onStart()
        resizeSheet()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        resizeSheet()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KEY_EXPANDED, expanded)
        super.onSaveInstanceState(outState)
    }

    override fun finish() {
        sheetAnimator?.cancel()
        sheetAnimator = null
        super.finish()
    }

    override fun onDestroy() {
        sheetAnimator?.cancel()
        sheetAnimator = null
        handle = null
        super.onDestroy()
    }

    private fun resizeSheet(animate: Boolean = false) {
        val config = resources.configuration
        val height = dp(ReaderCommentSheetSize.heightDp(
            config.screenHeightDp, config.orientation == Configuration.ORIENTATION_LANDSCAPE, expanded
        ))
        val width = config.screenWidthDp.takeIf { it > 0 }?.coerceAtMost(640)
            ?.let { dp(it) } ?: WindowManager.LayoutParams.MATCH_PARENT
        sheetAnimator?.cancel()
        sheetAnimator = null
        val current = window.attributes.height
        if (animate && InkAppearance.motionEnabled && !AppConfig.isEInkMode && current > 0 && current != height) {
            // Keep one WebView instance and animate only its window's height.
            sheetAnimator = ValueAnimator.ofInt(current, height).apply {
                duration = 180L
                interpolator = DecelerateInterpolator()
                addUpdateListener { window.setLayout(width, it.animatedValue as Int) }
                start()
            }
        } else {
            window.setLayout(width, height)
        }
        handle?.contentDescription = if (expanded) "评论已展开，点击或下滑缩小"
            else "评论已缩小，点击或上拉展开，下滑关闭"
    }

    private fun changeDetent(value: Boolean) {
        if (expanded == value) return
        expanded = value
        handle?.inkTick()
        resizeSheet(animate = true)
    }

    private fun applyDrag(deltaY: Float) {
        when (ReaderCommentSheetSize.dragAction(expanded, deltaY / resources.displayMetrics.density)) {
            ReaderCommentSheetSize.DragAction.EXPAND -> changeDetent(true)
            ReaderCommentSheetSize.DragAction.COLLAPSE -> changeDetent(false)
            ReaderCommentSheetSize.DragAction.CLOSE -> { handle?.inkTick(); finish() }
            ReaderCommentSheetSize.DragAction.NONE -> Unit
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun installDragHandle() {
        val handleHeight = dp(30)
        binding.llView.layoutParams = (binding.llView.layoutParams as FrameLayout.LayoutParams).apply {
            topMargin = handleHeight
        }
        binding.customWebView.layoutParams = (binding.customWebView.layoutParams as FrameLayout.LayoutParams).apply {
            topMargin = handleHeight
        }
        val grip = FrameLayout(this).apply {
            isClickable = true
            isFocusable = true
            addView(View(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(4).toFloat()
                    setColor(if (AppConfig.isEInkMode) Color.BLACK else
                        ColorUtils.setAlphaComponent(InkPalette.accent, 100))
                }
            }, FrameLayout.LayoutParams(dp(38), dp(4), Gravity.CENTER))
            // Accessibly toggle the same two detents by tapping the grip.
            setOnClickListener { changeDetent(!expanded) }
            var downX = 0f
            var downY = 0f
            var dragged = false
            val slop = ViewConfiguration.get(context).scaledTouchSlop
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        dragged = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop)
                            dragged = true
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (!dragged && abs(dx) < slop && abs(dy) < slop) v.performClick()
                        else if (abs(dy) > abs(dx)) applyDrag(dy)
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> true
                    else -> false
                }
            }
        }
        handle = grip
        binding.root.addView(grip, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, handleHeight, Gravity.TOP
        ))
    }

    private companion object {
        const val KEY_EXPANDED = "readerCommentExpanded"
    }
}
