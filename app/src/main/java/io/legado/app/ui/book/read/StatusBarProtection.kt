package io.legado.app.ui.book.read

import android.content.Context
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import io.legado.app.constant.PreferKey
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.utils.getPrefString
import kotlin.math.roundToInt

/** A fixed overlay above all three page buffers. Never resample during page animation. */
class StatusBarProtection(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val paint = Paint(Paint.DITHER_FLAG)
    var inset = 0
    private var current: Style? = null
    private data class Style(val height: Int, val light: Boolean, val opacity: Int)

    fun refresh(enabled: Boolean, pageHeight: Int): Boolean? {
        val mode = context.getPrefString(PreferKey.statusBarProtection, "auto")
        if (!enabled || inset <= 0 || mode == "off") {
            visibility = INVISIBLE
            return null
        }
        val base = ReadBookConfig.bgMeanColor
        val image = (ReadBookConfig.bg as? BitmapDrawable)?.bitmap
        var mean = ColorUtils.calculateLuminance(base)
        var spread = 0.0
        if (pageHeight > 0 && image != null && !image.isRecycled &&
            (android.os.Build.VERSION.SDK_INT < 26 || image.config != Bitmap.Config.HARDWARE)) {
            val rows = (image.height.toLong() * inset / pageHeight).toInt().coerceIn(1, image.height)
            val alpha = ReadBookConfig.bgAlpha / 100f
            var sum = 0.0
            var low = 1.0
            var high = 0.0
            // Sample the clock and signal/battery zones, excluding the camera area.
            for (y in 0 until 6) for (x in 0 until 40) {
                if (x in 14..25) continue
                val pixel = image.getPixel((2 * x + 1) * image.width / 80, (2 * y + 1) * rows / 12)
                val color = ColorUtils.blendARGB(base, pixel, alpha * Color.alpha(pixel) / 255f)
                val luma = ColorUtils.calculateLuminance(color)
                sum += luma
                low = minOf(low, luma)
                high = maxOf(high, luma)
            }
            mean = sum / (6 * 28)
            spread = high - low
        }
        val light = mean >= .18
        val opacity = when (mode) {
            "soft" -> 135
            "strong" -> 242
            else -> (191 + 39 * spread).roundToInt()
        }
        val height = inset + (16 * resources.displayMetrics.density).roundToInt()
        val style = Style(height, light, opacity)
        if (current != style) {
            current = style
            val tint = if (light) 0xfff7faf9.toInt() else 0xff0d1c20.toInt()
            paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(),
                intArrayOf(opacity, opacity * 96 / 100, opacity * 65 / 100, 0).map {
                    ColorUtils.setAlphaComponent(tint, it)
                }.toIntArray(),
                floatArrayOf(0f, inset * .74f / height, inset.toFloat() / height, 1f),
                Shader.TileMode.CLAMP)
            if (layoutParams.height != height) layoutParams = layoutParams.apply { this.height = height }
            invalidate()
        }
        visibility = VISIBLE
        return light
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}
