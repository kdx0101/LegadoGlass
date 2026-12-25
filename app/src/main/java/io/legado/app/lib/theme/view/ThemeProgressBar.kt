package io.legado.app.lib.theme.view

import android.content.Context
import android.util.AttributeSet
import android.widget.ProgressBar
import io.legado.app.lib.theme.accentColor
import io.legado.app.utils.applyTint

class ThemeProgressBar(context: Context, attrs: AttributeSet) : ProgressBar(context, attrs) {

    init {
        if (!isInEditMode) {
            applyTint(if (io.legado.app.help.config.AppConfig.isEInkMode) context.accentColor else io.legado.app.ui.main.InkPalette.accent)
        }
    }
}
