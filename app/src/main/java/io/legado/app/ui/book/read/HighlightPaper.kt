package io.legado.app.ui.book.read

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.text.TextPaint
import io.legado.app.help.config.ReadBookConfig
import java.lang.ref.WeakReference

internal object HighlightPaper {
    private const val W = 24
    private const val H = 48
    private var source = WeakReference<Bitmap>(null)
    private var opacity = -1
    private var base = 0
    @Volatile private var rgb: IntArray? = null
    @Volatile private var samples = doubleArrayOf(0.0)
    val identity: Any get() = samples

    // Capture once on background changes. Rendering threads never access the live bitmap.
    fun refresh() {
        val image = (ReadBookConfig.bg as? BitmapDrawable)?.bitmap
        val alpha = ReadBookConfig.bgAlpha
        val mean = ReadBookConfig.bgMeanColor
        if (source.get() === image && opacity == alpha && base == mean) return
        source = WeakReference(image)
        opacity = alpha
        base = mean
        rgb = null
        if (image == null || image.isRecycled) {
            samples = doubleArrayOf(HighlightContrast.luminance(mean))
            return
        }
        val mini = Bitmap.createBitmap(W * 4, H * 4, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(mini)
            canvas.drawColor(mean)
            canvas.drawBitmap(image, null, Rect(0, 0, mini.width, mini.height),
                Paint(Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha * 255 / 100 })
            val pixels = IntArray(mini.width * mini.height)
            mini.getPixels(pixels, 0, mini.width, 0, 0, mini.width, mini.height)
            val grid = DoubleArray(W * H)
            pixels.forEachIndexed { i, color ->
                grid[i / (W * 16) * W + i % (W * 4) / 4] += HighlightContrast.luminance(color) / 16
            }
            rgb = pixels
            samples = grid
        } catch (_: IllegalArgumentException) {
            samples = doubleArrayOf(HighlightContrast.luminance(mean))
        } finally {
            mini.recycle()
        }
    }

    fun rgbAt(x: Float, y: Float): Int {
        val pixels = rgb ?: return base
        return pixels[(y * H * 4).toInt().coerceIn(0, H * 4 - 1) * W * 4 +
            (x * W * 4).toInt().coerceIn(0, W * 4 - 1)]
    }

    fun at(x: Float, y: Float): Double {
        val grid = samples
        if (grid.size == 1) return grid[0]
        val col = (x * W - .5f).coerceIn(0f, W - 1f)
        val row = (y * H - .5f).coerceIn(0f, H - 1f)
        val left = col.toInt()
        val top = row.toInt()
        fun line(r: Int): Double {
            val a = grid[r * W + left]
            val b = grid[r * W + minOf(left + 1, W - 1)]
            return a + (b - a) * (col - left)
        }
        val a = line(top)
        return a + (line(minOf(top + 1, H - 1)) - a) * (row - top)
    }

    private val brushes = ThreadLocal<TextPaint>()
    fun paint(original: TextPaint, rule: Int, fraction: Float, background: Double, fallback: Int? = null): TextPaint {
        val brush = brushes.get() ?: TextPaint().also { brushes.set(it) }
        brush.set(original)
        val prefs = ReaderHighlight.protection
        val normal = if (!prefs.adaptive) ReadBookConfig.textColor
            else if (background < .1791287847) -1 else 0xff000000.toInt()
        val raw = fallback ?: ReaderHighlight.color(rule, fraction, normal)
        brush.color = HighlightContrast.protect(raw, background, prefs.target)
        if (prefs.shadow) {
            val shadow = if (HighlightContrast.luminance(brush.color) > background)
                0x66000000 else 0x55ffffff
            brush.setShadowLayer(brush.textSize * .045f, 0f, brush.textSize * .018f, shadow)
        }
        return brush
    }
}
