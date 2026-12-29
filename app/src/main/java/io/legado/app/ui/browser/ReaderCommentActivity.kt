package io.legado.app.ui.browser

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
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

/**
 * A separate floating window lets the same browser keep its cookies, headers,
 * history and download handling without replacing or re-creating the reader.
 */
class ReaderCommentActivity : WebViewActivity() {
    override val readerComment = true
    override val useSharedInkChrome = false
    override val useSharedInkActivityMotion = false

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

    private fun resizeSheet() {
        val config = resources.configuration
        val height = ReaderCommentSheetSize.heightDp(
            config.screenHeightDp, config.orientation == Configuration.ORIENTATION_LANDSCAPE
        )
        val width = config.screenWidthDp.takeIf { it > 0 }?.coerceAtMost(640)
        window.setLayout(width?.let { dp(it) } ?: WindowManager.LayoutParams.MATCH_PARENT,
            dp(height))
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun installDragHandle() {
        val handleHeight = dp(24)
        binding.llView.layoutParams = (binding.llView.layoutParams as FrameLayout.LayoutParams).apply {
            topMargin = handleHeight
        }
        binding.customWebView.layoutParams = (binding.customWebView.layoutParams as FrameLayout.LayoutParams).apply {
            topMargin = handleHeight
        }
        val handle = FrameLayout(this).apply {
            contentDescription = "下滑或点击关闭评论"
            isClickable = true
            isFocusable = true
            addView(View(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(4).toFloat()
                    setColor(if (AppConfig.isEInkMode) Color.BLACK else
                        ColorUtils.setAlphaComponent(InkPalette.accent, 100))
                }
            }, FrameLayout.LayoutParams(dp(38), dp(4), Gravity.CENTER))
            setOnClickListener { finish() }
            var downY = 0f
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { downY = event.rawY; true }
                    MotionEvent.ACTION_MOVE -> true
                    MotionEvent.ACTION_UP -> {
                        val delta = event.rawY - downY
                        if (delta > dp(56)) finish()
                        else if (kotlin.math.abs(delta) < dp(12)) v.performClick()
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> true
                    else -> false
                }
            }
        }
        binding.root.addView(handle, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, handleHeight, Gravity.TOP
        ))
    }
}
