package io.legado.app.ui.main

import kotlin.math.pow

internal enum class Scene(val title: String, val accent: Int, val light: Int, val dark: Int) {
    JADE("青山如黛", 0x398681, 0xf4f9f8, 0x0c2026),
    PAPER("宣纸墨韵", 0x505955, 0xf8f6ef, 0x20211f),
    BAMBOO("竹影清风", 0x557d59, 0xf4f8ef, 0x12231c),
    SUNSET("落霞听雨", 0xb77952, 0xfff6ed, 0x291e1c),
    RAIN("烟雨江南", 0x587d9a, 0xf1f6fb, 0x13202e),
    MOON("月下孤舟", 0x83a6bc, 0xf1f4fb, 0x101a30)
}

internal fun mixInk(a: Int, b: Int, t: Float): Int {
    fun channel(n: Int) = (((a shr n and 255) * (1 - t) + (b shr n and 255) * t).toInt() shl n)
    return -0x1000000 or channel(16) or channel(8) or channel(0)
}

internal fun contrast(a: Int, b: Int): Double {
    fun light(c: Int): Double {
        fun channel(n: Int): Double {
            val s = (c shr n and 255) / 255.0
            return if (s <= .04045) s / 12.92 else ((s + .055) / 1.055).pow(2.4)
        }
        return .2126 * channel(16) + .7152 * channel(8) + .0722 * channel(0) + .05
    }
    val ratio = light(a) / light(b)
    return maxOf(ratio, 1 / ratio)
}

internal data class InkStyle(
    val scene: Scene, val color: Int? = null, val photo: String = "",
    val strength: Int = 100, val transparency: Int = 10, val blur: Int = 100,
    val radius: Int = 100, val shadow: Int = 100
) {
    fun scheme(night: Boolean): InkScheme {
        val base = (if (night) scene.dark else scene.light) or -0x1000000
        val source = (color ?: scene.accent) or -0x1000000
        val target = if (night) -1 else -0x1000000
        val ink = mixInk(target, source, if (night) .13f else .22f)
        val glass = mixInk(base, if (night) source else -1, if (night) .14f else .6f)
        val accent = (0..50).asSequence().map { mixInk(source, target, it / 50f) }
            .first { contrast(it, base) >= 4.5 && contrast(it, glass) >= 4.5 }
        return InkScheme(base, ink, accent, glass)
    }
}

internal data class InkScheme(val paper: Int, val ink: Int, val accent: Int, val glass: Int)

// Keep the original tint at 10%, reaching the readability limit only at 40%.
internal fun glassTintAlpha(transparency: Int, live: Boolean, navigation: Boolean): Float {
    val base = if (live && !navigation) .76f else .94f
    val floor = if (navigation) .93f else .66f
    val level = transparency.coerceIn(0, 40)
    return if (level <= 10) base + (1f - base) * (10 - level) / 10f
    else base - (base - floor) * (level - 10) / 30f
}

internal fun scheduledNight(now: Int, dawn: Int, dusk: Int) =
    if (dawn < dusk) now < dawn || now >= dusk else now in dusk until dawn
