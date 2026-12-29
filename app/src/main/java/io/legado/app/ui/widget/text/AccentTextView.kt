package io.legado.app.ui.widget.text

import io.legado.app.ui.main.InkPalette
import io.legado.app.help.config.AppConfig
import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import io.legado.app.R
import io.legado.app.lib.theme.accentColor
import io.legado.app.utils.getCompatColor

class AccentTextView(context: Context, attrs: AttributeSet?) :
    AppCompatTextView(context, attrs) {

    init {
        if (!isInEditMode) {
            setTextColor(if (AppConfig.isEInkMode) context.accentColor else InkPalette.accent)
        } else {
            setTextColor(context.getCompatColor(R.color.accent))
        }
    }

}
