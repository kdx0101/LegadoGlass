package io.legado.app.ui.widget.anima

import io.legado.app.ui.main.InkPalette
import io.legado.app.ui.main.InkAppearance
import io.legado.app.help.config.AppConfig
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import io.legado.app.R
import io.legado.app.lib.theme.accentColor
import io.legado.app.utils.dpToPx

/**
 * RotateLoading
 * Created by Victor on 2015/4/28.
 */
@Suppress("MemberVisibilityCanBePrivate")
class RotateLoading @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var mPaint: Paint

    private var thisWidth: Int = 0

    private var shadowPosition: Int = 0

    private var hideMode = GONE

    var isStarted = false
        private set

    var loadingColor: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    private var speedOfDegree: Int = 0

    private val shown = Runnable { this.startInternal() }

    private val hidden = Runnable { this.stopInternal() }

    init {
        loadingColor = if (AppConfig.isEInkMode) context.accentColor else InkPalette.accent
        thisWidth = DEFAULT_WIDTH.dpToPx()
        shadowPosition = DEFAULT_SHADOW_POSITION.dpToPx()
        speedOfDegree = DEFAULT_SPEED_OF_DEGREE

        if (null != attrs) {
            val typedArray = context.obtainStyledAttributes(attrs, R.styleable.RotateLoading)
            loadingColor =
                typedArray.getColor(R.styleable.RotateLoading_loading_color, loadingColor)
            thisWidth = typedArray.getDimensionPixelSize(
                R.styleable.RotateLoading_loading_width,
                DEFAULT_WIDTH.dpToPx()
            )
            shadowPosition = typedArray.getInt(
                R.styleable.RotateLoading_shadow_position,
                DEFAULT_SHADOW_POSITION
            )
            speedOfDegree =
                typedArray.getInt(R.styleable.RotateLoading_loading_speed, DEFAULT_SPEED_OF_DEGREE)
            typedArray.recycle()
        }
        mPaint = Paint()
        mPaint.color = loadingColor
        mPaint.isAntiAlias = true
        mPaint.style = Paint.Style.STROKE
        mPaint.strokeWidth = thisWidth.toFloat()
        mPaint.strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isStarted) return

        val radius = (minOf(width, height) * .46f - shadowPosition).coerceAtLeast(1f)
        val x = width / 2f
        val y = height / 2f
        val animated = InkAppearance.motionEnabled && isShown
        val duration = (1450L * DEFAULT_SPEED_OF_DEGREE / speedOfDegree.coerceAtLeast(1)).coerceAtLeast(300L)
        val phase = if (animated) (SystemClock.uptimeMillis() % duration).toFloat() / duration else .65f
        mPaint.color = if (AppConfig.isEInkMode) Color.BLACK else loadingColor
        mPaint.alpha = 255
        mPaint.style = Paint.Style.FILL
        canvas.drawCircle(x, y, radius * .23f, mPaint)
        mPaint.style = Paint.Style.STROKE
        mPaint.strokeWidth = minOf(thisWidth.toFloat(), radius * .13f).coerceAtLeast(1f)
        repeat(2) { i ->
            val t = (phase + i * .5f) % 1f
            mPaint.alpha = if (AppConfig.isEInkMode) 255 else ((1f - t) * 255f).toInt()
            canvas.drawCircle(x, y, radius * (.24f + .76f * t), mPaint)
        }
        mPaint.alpha = 255
        if (animated) postInvalidateOnAnimation()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE && isStarted) invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (visibility == VISIBLE) {
            startInternal()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        isStarted = false
        animate().cancel()
        removeCallbacks(shown)
        removeCallbacks(hidden)
    }

    fun visible() {
        removeCallbacks(shown)
        removeCallbacks(hidden)
        post(shown)
    }

    fun inVisible() {
        hideMode = INVISIBLE
        removeCallbacks(shown)
        removeCallbacks(hidden)
        stopInternal()
    }

    fun gone() {
        hideMode = GONE
        removeCallbacks(shown)
        removeCallbacks(hidden)
        stopInternal()
    }

    private fun startInternal() {
        startAnimator()
        isStarted = true
        invalidate()
    }

    private fun stopInternal() {
        stopAnimator()
        invalidate()
    }

    private fun startAnimator() {
        animate().cancel()
        if (!InkAppearance.motionEnabled) {
            scaleX = 1f
            scaleY = 1f
            visibility = VISIBLE
            return
        }
        animate().scaleX(1.0f)
            .scaleY(1.0f)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationStart(animation: Animator) {
                    visibility = VISIBLE
                }
            })
            .start()
    }

    private fun stopAnimator() {
        animate().cancel()
        isStarted = false
        this.visibility = hideMode
    }

    companion object {
        private const val DEFAULT_WIDTH = 6
        private const val DEFAULT_SHADOW_POSITION = 2
        private const val DEFAULT_SPEED_OF_DEGREE = 10
    }

}
