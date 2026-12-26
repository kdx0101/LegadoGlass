package io.legado.app.ui.book.read

import kotlin.math.pow

internal object HighlightContrast {
    private val linear = DoubleArray(256) {
        val c = it / 255.0
        if (c <= .04045) c / 12.92 else ((c + .055) / 1.055).pow(2.4)
    }

    fun luminance(rgb: Int) = .2126 * linear[rgb ushr 16 and 255] +
        .7152 * linear[rgb ushr 8 and 255] + .0722 * linear[rgb and 255]

    fun ratio(a: Double, b: Double) = (maxOf(a, b) + .05) / (minOf(a, b) + .05)

    // Find the smallest tint or shade that meets the target, keeping the original hue.
    fun protect(rgb: Int, background: Double, target: Double): Int {
        if (ratio(luminance(rgb), background) >= target) return rgb
        val end = if (background < .1791287847) 255 else 0
        fun channel(shift: Int, step: Int): Int {
            val c = rgb ushr shift and 255
            return (c * (256 - step) + end * step + 128) shr 8
        }
        fun mix(step: Int) = (255 shl 24) or (channel(16, step) shl 16) or
            (channel(8, step) shl 8) or channel(0, step)
        var low = 0
        var high = 256
        while (high - low > 1) {
            val mid = (low + high) / 2
            if (ratio(luminance(mix(mid)), background) >= target) high = mid else low = mid
        }
        return mix(high)
    }
}
