package io.legado.app.ui.welcome

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import io.legado.app.R
import io.legado.app.ui.main.InkPalette

internal class WelcomeLake(context: Context, private val night: Boolean) : Drawable() {
    private val lake = io.legado.app.ui.main.InkThemes.drawable(context, night)
    private val paper = if (night) InkPalette.midnight else InkPalette.paper
    private val haze = Paint()
    private val light = Paint()

    override fun onBoundsChange(bounds: Rect) {
        if (bounds.isEmpty) return
        val w = bounds.width()
        val h = bounds.height()
        val depth = minOf(h * .49f, w * .91f)
        val top = h * .66f - depth * .53f
        val span = maxOf(w, (depth * 1.45f).toInt())
        lake?.setBounds((w - span) / 2, top.toInt(), (w + span) / 2, (top + depth).toInt())
        lake?.alpha = ((if (night) 130 else 238) * io.legado.app.ui.main.InkThemes.style(night).strength / 100)
        val clear = paper and 0x00ffffff
        haze.shader = LinearGradient(0f, top, 0f, top + depth,
            intArrayOf(paper, (paper and 0xffffff) or 0x60000000, clear, clear, paper),
            floatArrayOf(0f, .33f, .55f, .76f, 1f), Shader.TileMode.CLAMP)
        light.shader = RadialGradient(w * .61f, top + depth * .39f, depth * .39f,
            if (night) InkPalette.moonGlow else 0x60ffffff, Color.TRANSPARENT, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        canvas.drawColor(paper)
        lake?.draw(canvas)
        canvas.drawRect(bounds, haze)
        canvas.drawRect(bounds, light)
    }

    override fun setAlpha(alpha: Int) { lake?.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { lake?.colorFilter = filter }
    @Deprecated("Deprecated in Android")
    override fun getOpacity() = PixelFormat.OPAQUE
}
