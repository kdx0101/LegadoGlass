package io.legado.app.help.config

import androidx.annotation.Keep

/** Immutable so copying or switching a reading preset cannot alias mutable styles. */
@Keep
data class TipAppearance(
    val size: Int = 12,
    val opacity: Int = 100,
    val radius: Int = 0,
    val face: Int = 0, // follow body, sans, serif, monospace
    val weight: Int = 0, // regular, light, bold
    val colorDay: Int = 0, // 0 follows body
    val colorNight: Int? = null,
    val colorEInk: Int? = null,
    val dividerDay: Int = -1, // -1 default, 0 follows body
    val dividerNight: Int? = null,
    val dividerEInk: Int? = null,
    val customFont: String = "" // app-owned imported font name; empty uses face
) {
    fun textColor(period: ReadingColorPeriod): Int = when (period) {
        ReadingColorPeriod.DAY -> colorDay
        ReadingColorPeriod.NIGHT -> colorNight ?: colorDay
        ReadingColorPeriod.E_INK -> colorEInk ?: colorDay
    }

    fun dividerColor(period: ReadingColorPeriod): Int = when (period) {
        ReadingColorPeriod.DAY -> dividerDay
        ReadingColorPeriod.NIGHT -> dividerNight ?: dividerDay
        ReadingColorPeriod.E_INK -> dividerEInk ?: dividerDay
    }

    // Materialize inherited colors before editing one period, preserving the other two.
    fun withTextColor(period: ReadingColorPeriod, value: Int): TipAppearance {
        val base = copy(colorNight = colorNight ?: colorDay, colorEInk = colorEInk ?: colorDay)
        return when (period) {
            ReadingColorPeriod.DAY -> base.copy(colorDay = value)
            ReadingColorPeriod.NIGHT -> base.copy(colorNight = value)
            ReadingColorPeriod.E_INK -> base.copy(colorEInk = value)
        }
    }

    fun withDividerColor(period: ReadingColorPeriod, value: Int): TipAppearance {
        val base = copy(dividerNight = dividerNight ?: dividerDay, dividerEInk = dividerEInk ?: dividerDay)
        return when (period) {
            ReadingColorPeriod.DAY -> base.copy(dividerDay = value)
            ReadingColorPeriod.NIGHT -> base.copy(dividerNight = value)
            ReadingColorPeriod.E_INK -> base.copy(dividerEInk = value)
        }
    }

    fun normalized(): TipAppearance = if (isValid()) this else copy(
        size = size.coerceIn(9, 18), opacity = opacity.coerceIn(0, 100), radius = radius.coerceIn(0, 24),
        face = face.coerceIn(0, 3), weight = weight.coerceIn(0, 2))

    fun isValid(): Boolean = size in 9..18 && opacity in 0..100 && radius in 0..24 &&
        face in 0..3 && weight in 0..2
}
