package io.legado.app.ui.book.changesource

import io.legado.app.utils.activity
import io.legado.app.help.config.AppConfig
import androidx.fragment.app.DialogFragment
import io.legado.app.utils.setLayout
import android.content.res.ColorStateList
import android.view.MenuItem
import android.view.View
import androidx.appcompat.widget.PopupMenu
import io.legado.app.R
import io.legado.app.lib.dialogs.alert
import io.legado.app.ui.main.inkMenu
import androidx.core.view.isVisible
import io.legado.app.databinding.ItemChangeSourceBinding
import io.legado.app.ui.main.InkPalette

internal fun ItemChangeSourceBinding.bindSourceStatus(current: Boolean, score: Int) {
    tvOrigin.setTextColor(if (current) InkPalette.accent else InkPalette.text)
    ivChecked.imageTintList = ColorStateList.valueOf(InkPalette.accent)
    ivChecked.contentDescription = "当前书源"
    tvLast.isVisible = tvLast.text.any(Char::isLetterOrDigit)
    tvRespondTime.setTextColor(InkPalette.accent)
    showVote(score)
}

private fun ItemChangeSourceBinding.showVote(score: Int) {
    ivGood.isVisible = score >= 0
    ivBad.isVisible = score <= 0
    val neutral = (InkPalette.text and 0xffffff) or 0x66000000
    ivGood.imageTintList = ColorStateList.valueOf(if (score > 0) InkPalette.accent else neutral)
    ivBad.imageTintList = ColorStateList.valueOf(if (score < 0) 0xffbd6556.toInt() else neutral)
}

internal fun ItemChangeSourceBinding.onSourceVote(save: (Int) -> Unit) {
    fun update(score: Int) {
        showVote(score)
        save(score)
    }
    ivGood.setOnClickListener { update(if (ivBad.isVisible) 1 else 0) }
    ivBad.setOnClickListener { update(if (ivGood.isVisible) -1 else 0) }
}

internal fun View.sourceActions(name: String, select: (MenuItem) -> Unit) {
    val popup = PopupMenu(context, this)
    popup.inflate(R.menu.change_source_item)
    fun handle(item: MenuItem) {
        if (item.itemId == R.id.menu_delete_source) {
            context.alert("删除书源", "确定删除「$name」吗？") {
                noButton()
                yesButton { select(item) }
            }
        } else {
            select(item)
        }
    }
    val host = activity
    if (host == null || AppConfig.isEInkMode) {
        popup.setOnMenuItemClickListener { handle(it); true }
        popup.show()
        return
    }
    val items = (0 until popup.menu.size()).map(popup.menu::getItem).filter { it.isVisible }
    host.inkMenu(name, mapOf("书源操作" to items), ::handle)
}

internal fun DialogFragment.sizeSourceSheet(count: Int, expanded: Boolean = false) {
    if (!isAdded || dialog?.isShowing != true) return
    val height = resources.configuration.screenHeightDp.coerceAtLeast(1)
    val desired = 164 + count.coerceIn(1, 8) * 112
    setLayout(1f, if (expanded) .86f else (desired.toFloat() / height).coerceIn(.32f, .86f))
}
