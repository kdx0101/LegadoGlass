package io.legado.app.ui.book.read

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import io.legado.app.help.config.ReadBookConfig

/** A single body face for pagination, drawing and Compose previews. */
internal fun readerBodyTypeface(base: Typeface?, config: ReadBookConfig.Config): Typeface {
    if (config.textWeight !in 100..900) {
        // Preserve the legacy rendering exactly until the user chooses an explicit weight.
        return when (config.textBold) {
            1 -> Typeface.create(base, Typeface.BOLD)
            2 -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                Typeface.create(base, 300, false) else Typeface.create(base, Typeface.NORMAL)
            else -> Typeface.create(base, Typeface.NORMAL)
        }
    }

    val weight = config.effectiveTextWeight
    // Paint resolves an existing variable face by axis, including imported TTF/OTF.
    // The returned Typeface contains the axis adjustment, so Compose and native
    // measurements/rendering use the same face; unsupported axes retain the platform fallback.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val variable = runCatching {
            val paint = Paint().apply { typeface = base ?: Typeface.DEFAULT }
            if (paint.setFontVariationSettings("'wght' $weight")) paint.typeface else null
        }.getOrNull()
        if (variable != null) return variable
    }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        Typeface.create(base, weight, false)
    } else {
        Typeface.create(base, if (weight >= 550) Typeface.BOLD else Typeface.NORMAL)
    }
}
