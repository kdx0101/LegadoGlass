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

internal enum class GlassMaterial(val label: String) {
    SOFT("水墨柔雾"), CLEAR("通透琉璃");

    companion object {
        fun fromName(name: String): GlassMaterial = entries.firstOrNull { it.name == name } ?: SOFT
    }
}

internal enum class GlassSurface { CARD, CONTROL, FLOATING, DOCK }

internal data class InkStyle(
    val scene: Scene, val color: Int? = null, val photo: String = "",
    val strength: Int = 100, val transparency: Int = 10, val blur: Int = 100,
    val radius: Int = 100, val shadow: Int = 100,
    val material: GlassMaterial = GlassMaterial.SOFT
) {
    /** Restore only the liquid-glass controls, retaining the user's scene, color and photo. */
    fun resetGlass(): InkStyle {
        val defaults = InkStyle(scene)
        return copy(transparency = defaults.transparency, blur = defaults.blur,
            radius = defaults.radius, shadow = defaults.shadow, material = defaults.material)
    }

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

/** Cards remain paper-like. Only functional surfaces become translucent. */
internal fun glassTintAlpha(transparency: Int, live: Boolean, surface: GlassSurface,
                           material: GlassMaterial): Float {
    val clear = material == GlassMaterial.CLEAR
    val base = when {
        surface == GlassSurface.CARD -> .96f
        !live -> if (clear) .93f else .96f
        surface == GlassSurface.DOCK -> if (clear) .78f else .86f
        surface == GlassSurface.FLOATING -> if (clear) .84f else .90f
        else -> if (clear) .81f else .88f
    }
    val floor = when {
        surface == GlassSurface.CARD -> .90f
        !live -> if (clear) .89f else .92f
        surface == GlassSurface.DOCK -> if (clear) .72f else .78f
        surface == GlassSurface.FLOATING -> if (clear) .79f else .84f
        else -> if (clear) .76f else .82f
    }
    val level = transparency.coerceIn(0, 40)
    return if (level <= 10) base + (1f - base) * (10 - level) / 10f
    else base - (base - floor) * (level - 10) / 30f
}

internal fun glassBlurDp(material: GlassMaterial, surface: GlassSurface): Float = when (surface) {
    GlassSurface.CARD -> 0f
    GlassSurface.CONTROL -> if (material == GlassMaterial.CLEAR) 6f else 12f
    GlassSurface.FLOATING -> if (material == GlassMaterial.CLEAR) 12f else 21f
    GlassSurface.DOCK -> if (material == GlassMaterial.CLEAR) 9f else 18f
}

internal fun glassSurfaceTint(scheme: InkScheme, dark: Boolean, surface: GlassSurface): Int =
    if (surface == GlassSurface.DOCK) {
        if (dark) mixInk(scheme.paper, scheme.glass, .35f) else -1
    } else scheme.glass

/** Guarantee the accent remains readable even if a black or white cover scrolls under the dock. */
internal fun glassAccent(style: InkStyle, dark: Boolean, live: Boolean, surface: GlassSurface): Int {
    val scheme = style.scheme(dark)
    val tint = glassSurfaceTint(scheme, dark, surface)
    val alpha = (glassTintAlpha(style.transparency, live, surface, style.material) - .025f).coerceIn(0f, 1f)
    val darkSurface = mixInk(-0x1000000, tint, alpha)
    val lightSurface = mixInk(-1, tint, alpha)
    val target = if (dark) -1 else -0x1000000
    return (0..50).asSequence().map { mixInk(scheme.accent, target, it / 50f) }
        .firstOrNull { contrast(it, darkSurface) >= 4.5 && contrast(it, lightSurface) >= 4.5 }
        ?: scheme.ink
}

internal fun scheduledNight(now: Int, dawn: Int, dusk: Int) =
    if (dawn < dusk) now < dawn || now >= dusk else now in dusk until dawn

// Both fixed and automatic modes can edit either period without switching the app.
// Ink-screen mode retains its own special high-contrast appearance.
internal fun appearanceAllowsPeriodSelection(mode: String?): Boolean = mode != "3"

internal fun appearanceEditingNight(mode: String?, actualNight: Boolean, selectedNight: Boolean): Boolean =
    if (appearanceAllowsPeriodSelection(mode)) selectedNight else actualNight

internal data class AppearanceThemePair(val day: InkStyle, val night: InkStyle) {
    fun style(dark: Boolean): InkStyle = if (dark) night else day
    val photos: List<String> get() = listOf(day.photo, night.photo)
}

internal enum class AppearanceResetScope(val label: String, val resetDay: Boolean, val resetNight: Boolean) {
    DAY("仅重置日间外观", true, false),
    NIGHT("仅重置夜间外观", false, true),
    BOTH("重置全部日夜外观", true, true)
}

internal fun resetAppearanceStyles(scope: AppearanceResetScope, day: InkStyle, night: InkStyle): Pair<InkStyle, InkStyle> =
    (if (scope.resetDay) InkStyle(Scene.JADE) else day) to
        (if (scope.resetNight) InkStyle(Scene.MOON) else night)
