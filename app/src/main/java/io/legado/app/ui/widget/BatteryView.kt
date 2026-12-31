package io.legado.app.ui.widget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import android.graphics.Typeface
import android.os.Build
import android.util.AttributeSet
import androidx.annotation.ColorInt
import androidx.appcompat.widget.AppCompatTextView
import io.legado.app.help.config.AppConfig
import io.legado.app.utils.canvasrecorder.CanvasRecorderFactory
import io.legado.app.utils.canvasrecorder.recordIfNeededThenDraw
import io.legado.app.utils.dpToPx

class BatteryView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatTextView(context, attrs) {
    private val batteryTypeface by lazy {
        Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val batteryPaint = Paint()
    private val canvasRecorder = CanvasRecorderFactory.create()
    var isBattery = false
        set(value) {
            field = value
            if (value && !isInEditMode) {
                super.setTypeface(batteryTypeface)
                postInvalidate()
            }
        }
    private var battery: Int = 0

    init {
        setPadding(4.dpToPx(), 3.dpToPx(), 6.dpToPx(), 3.dpToPx())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isFallbackLineSpacing = false
        }
        batteryPaint.strokeWidth = 0.8f.dpToPx()
        batteryPaint.isAntiAlias = true
        batteryPaint.color = paint.color
    }

    override fun setTypeface(tf: Typeface?) {
        if (!isBattery) {
            super.setTypeface(tf)
        }
    }

    /** Tip styling may explicitly override the battery label family without losing its indicator. */
    fun setTipTypeface(tf: Typeface?, preserveBatteryDefault: Boolean) {
        super.setTypeface(if (isBattery && preserveBatteryDefault) batteryTypeface else tf)
        invalidate()
    }

    fun setColor(@ColorInt color: Int) {
        setTextColor(color)
        batteryPaint.color = color
        invalidate()
    }

    @SuppressLint("SetTextI18n")
    fun setBattery(battery: Int, text: String? = null) {
        this.battery = battery.coerceIn(0, 100)
        val digits = this.battery.toString().padStart(2, '\u2007')
        if (text.isNullOrEmpty()) {
            setText(digits)
        } else {
            setText("$text    $digits")
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        canvasRecorder.invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (AppConfig.optimizeRender) {
            canvasRecorder.recordIfNeededThenDraw(canvas, width, height) {
                drawBattery(this)
                super.onDraw(this)
            }
        } else {
            drawBattery(canvas)
            super.onDraw(canvas)
        }
    }

    private fun drawBattery(canvas: Canvas) {
        if (!isBattery || text.isEmpty()) return
        val digits = battery.toString()
        val start = text.length - digits.length.coerceAtLeast(2)
        if (start < 0) return
        val left = compoundPaddingLeft + layout.getPrimaryHorizontal(start) - 3f.dpToPx()
        val right = compoundPaddingLeft + layout.getPrimaryHorizontal(text.length) + 3f.dpToPx()
        val cy = baseline + (paint.ascent() + paint.descent()) / 2f
        val half = minOf(textSize / 2f + 1.5f.dpToPx(), cy - 1f.dpToPx(), height - cy - 1f.dpToPx())
        if (half <= 0 || right <= left) return
        val radius = half * 0.62f
        val ink = currentTextColor
        val jade = if (ColorUtils.calculateLuminance(ink) > 0.45) 0xFF91DFCE else 0xFF387F7C
        val tint = ColorUtils.blendARGB(ink, jade.toInt(), 0.6f)
        val alpha = Color.alpha(ink)
        batteryPaint.style = Paint.Style.FILL
        batteryPaint.color = ColorUtils.setAlphaComponent(tint, alpha / 14)
        canvas.drawRoundRect(left, cy - half, right, cy + half, radius, radius, batteryPaint)
        if (battery > 0) {
            canvas.save()
            canvas.clipRect(left, cy - half, left + (right - left) * battery / 100f, cy + half)
            batteryPaint.alpha = alpha / 7
            canvas.drawRoundRect(left, cy - half, right, cy + half, radius, radius, batteryPaint)
            canvas.restore()
        }
        batteryPaint.style = Paint.Style.STROKE
        batteryPaint.alpha = alpha * 3 / 4
        canvas.drawRoundRect(left, cy - half, right, cy + half, radius, radius, batteryPaint)
        batteryPaint.style = Paint.Style.FILL
        val nub = 0.75f.dpToPx()
        canvas.drawRoundRect(right + nub, cy - half * 0.36f, right + 3 * nub,
            cy + half * 0.36f, nub, nub, batteryPaint)
    }

    @Suppress("UNNECESSARY_SAFE_CALL")
    override fun invalidate() {
        super.invalidate()
        canvasRecorder?.invalidate()
    }

}
