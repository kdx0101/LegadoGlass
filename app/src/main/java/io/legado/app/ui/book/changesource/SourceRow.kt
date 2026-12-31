package io.legado.app.ui.book.changesource

import io.legado.app.utils.activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.SearchBook
import io.legado.app.ui.main.inkInset
import io.legado.app.ui.main.inkAction
import io.legado.app.ui.main.inkSurface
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

internal fun sourceLatestLabel(latest: String?): String =
    latest?.trim()?.takeIf { it.isNotEmpty() && it != "无最新章节" && it != "暂无最新章节" }
        ?.let { "最新 · $it" } ?: "暂无最新章节"

// Source search time and measured chapter-fetch time are distinct; old search
// records without a measurement must not be presented as the fastest source.
internal fun sourceResponseLabel(milliseconds: Int, measuredChapter: Boolean, chapterFailed: Boolean = false): String = when {
    milliseconds < 0 -> "响应 · 未测速"
    measuredChapter && chapterFailed -> "正文失败 · ${milliseconds} ms"
    measuredChapter -> "正文 · ${milliseconds} ms"
    else -> "匹配 · ${milliseconds} ms"
}

internal fun ItemChangeSourceBinding.bindSourceResult(item: SearchBook, current: Boolean, score: Int) {
    val ink = InkPalette.text
    val jade = InkPalette.accent
    tvOrigin.text = item.originName
    tvOrigin.setTextColor(if (current) jade else ink)
    currentBadge.isVisible = current
    currentBadge.setTextColor(jade)
    ivChecked.isVisible = current
    ivChecked.imageTintList = ColorStateList.valueOf(jade)
    tvAuthor.text = item.author
    tvAuthor.isVisible = item.author.isNotBlank()
    tvAuthor.setTextColor(ColorUtils.setAlphaComponent(ink, if (AppConfig.isEInkMode) 255 else 175))
    tvLast.text = sourceLatestLabel(item.latestChapterTitle)
    tvLast.setTextColor(ink)
    tvCurrentChapterWordCount.text = item.chapterWordCountText
    tvCurrentChapterWordCount.isVisible =
        AppConfig.changeSourceLoadWordCount && !item.chapterWordCountText.isNullOrBlank()
    tvCurrentChapterWordCount.setTextColor(ColorUtils.setAlphaComponent(ink, if (AppConfig.isEInkMode) 255 else 194))
    val chapterMeasured = !item.chapterWordCountText.isNullOrBlank()
    tvRespondTime.text = sourceResponseLabel(item.respondTime, chapterMeasured, chapterMeasured && item.chapterWordCount < 0)
    tvRespondTime.setTextColor(if (item.respondTime >= 0) jade else ink)
    sourceActions.imageTintList = ColorStateList.valueOf(jade)
    if (!AppConfig.isEInkMode) {
        tvRespondTime.inkInset(12)
        currentBadge.inkInset(9)
    }
    showVote(score)
}

// A pinned summary above the candidate list remains visible while searching or
// when the active source is filtered out. Tapping it scrolls to the active row.
internal fun bindSourceOverview(
    handle: View, overview: View, current: TextView, manage: TextView, book: Book?,
    locate: () -> Unit, openManager: () -> Unit
) {
    handle.background = GradientDrawable().apply {
        cornerRadius = 8f * handle.resources.displayMetrics.density
        setColor(ColorUtils.setAlphaComponent(InkPalette.accent, if (AppConfig.isEInkMode) 255 else 100))
    }
    if (!AppConfig.isEInkMode) overview.inkSurface(22)
    current.text = "当前书源 · " + (book?.originName?.takeIf { it.isNotBlank() } ?: "未记录")
    book?.latestChapterTitle?.takeIf { it.isNotBlank() }?.let { current.append("\n" + sourceLatestLabel(it)) }
    current.setTextColor(InkPalette.accent)
    current.setOnClickListener { locate() }
    current.contentDescription = current.text.toString() + "，定位当前书源"
    manage.inkAction()
    manage.setOnClickListener { openManager() }
}

internal fun sourceSheetStatus(running: Boolean, count: Int, completed: Int, total: Int,
    source: String, group: String): String {
    val range = group.takeIf { it.isNotBlank() } ?: "全部书源"
    if (!running) return "$count 个候选 · $range"
    if (completed > 0 && total >= completed)
        return "已找到 $count 个 · $completed/$total" + if (source.isBlank()) "" else "\n$source"
    return "已找到 $count 个 · 匹配中"
}

private fun ItemChangeSourceBinding.showVote(score: Int) {
    ivGood.isVisible = score >= 0
    ivBad.isVisible = score <= 0
    val neutral = if (AppConfig.isEInkMode) Color.BLACK else (InkPalette.text and 0xffffff) or 0x99000000.toInt()
    ivGood.imageTintList = ColorStateList.valueOf(if (score > 0) InkPalette.accent else neutral)
    ivBad.imageTintList = ColorStateList.valueOf(if (score < 0 && !AppConfig.isEInkMode) 0xffbd6556.toInt() else neutral)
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

internal fun DialogFragment.sizeSourceSheet(expanded: Boolean = false) {
    if (!isAdded || dialog?.isShowing != true) return
    // Fixed height avoids the sheet jumping under a finger as asynchronous
    // candidates appear. Keep the reading view visible; only enlarge for TOC.
    dialog?.window?.apply {
        setGravity(Gravity.BOTTOM)
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
    val compact = resources.configuration.screenHeightDp < 490
    val width = (640f / resources.configuration.screenWidthDp.coerceAtLeast(1)).coerceAtMost(1f)
    setLayout(width, if (expanded || compact) .86f else .78f)
}
