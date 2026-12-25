package io.legado.app.ui.widget.dialog

import android.app.Dialog
import io.legado.app.ui.main.*
import android.content.Context
import io.legado.app.databinding.DialogWaitBinding


@Suppress("unused")
class WaitDialog(context: Context) : Dialog(context) {

    val binding = DialogWaitBinding.inflate(layoutInflater)

    init {
        setCanceledOnTouchOutside(false)
        setContentView(binding.root)
        if (!io.legado.app.help.config.AppConfig.isEInkMode) {
            window?.setBackgroundDrawableResource(android.R.color.transparent)
            window?.setDimAmount(InkGlass.dim)
            binding.root.inkSurface()
            binding.tvMsg.setTextColor(InkPalette.text)
            binding.pb.indeterminateTintList = android.content.res.ColorStateList.valueOf(InkPalette.accent)
        }
    }

    fun setText(text: String): WaitDialog {
        binding.tvMsg.text = text
        return this
    }

    fun setText(res: Int): WaitDialog {
        binding.tvMsg.setText(res)
        return this
    }

}
