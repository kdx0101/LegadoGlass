package io.legado.app.ui.book.read

import com.jaredrummler.android.colorpicker.ColorPickerDialogListener
import io.legado.app.ui.book.read.config.BgTextConfigDialog.Companion.BG_COLOR
import io.legado.app.utils.hexString
import io.legado.app.constant.EventBus
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.font.FontSelectDialog
import io.legado.app.utils.postEvent

interface ReaderAppearanceHost : FontSelectDialog.CallBack, ColorPickerDialogListener {
    override val curFontPath get() = ReadBookConfig.textFont

    override fun selectFont(path: String) {
        ReadBookConfig.textFont = path
        ReadBookConfig.save()
        postEvent(EventBus.UP_CONFIG, arrayListOf(8, 2, 10, 5, 9, 11))
    }

    /**
     * colorSelectDialog
     */
    override fun onColorSelected(dialogId: Int, color: Int) = ReadBookConfig.durConfig.run {
        when (dialogId) {
            BG_COLOR -> {
                setCurBg(0, "#${color.hexString}")
                postEvent(EventBus.UP_CONFIG, arrayListOf(1))
                if (AppConfig.readBarStyleFollowPage) {
                    postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
                }
            }


        }
    }

    /**
     * colorSelectDialog
     */
    override fun onDialogDismissed(dialogId: Int) = Unit
}
