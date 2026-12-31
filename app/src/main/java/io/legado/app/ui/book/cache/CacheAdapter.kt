package io.legado.app.ui.book.cache

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Outline
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.DiffUtil
import io.legado.app.R
import io.legado.app.base.adapter.DiffRecyclerAdapter
import io.legado.app.base.adapter.ItemViewHolder
import io.legado.app.data.entities.Book
import io.legado.app.databinding.ItemDownloadBinding
import io.legado.app.help.book.isLocal
import io.legado.app.help.config.AppConfig
import io.legado.app.model.CacheBook
import io.legado.app.ui.main.InkPalette
import io.legado.app.ui.main.dp
import io.legado.app.ui.main.inkAction
import io.legado.app.utils.gone
import io.legado.app.utils.startActivityForBook
import io.legado.app.utils.visible

class CacheAdapter(context: Context, private val callBack: CallBack) :
    DiffRecyclerAdapter<Book, ItemDownloadBinding>(context) {

    override val diffItemCallback: DiffUtil.ItemCallback<Book>
        get() = object : DiffUtil.ItemCallback<Book>() {
            override fun areItemsTheSame(oldItem: Book, newItem: Book): Boolean =
                oldItem.bookUrl == newItem.bookUrl

            override fun areContentsTheSame(oldItem: Book, newItem: Book): Boolean =
                oldItem.name == newItem.name &&
                    oldItem.author == newItem.author &&
                    oldItem.totalChapterNum == newItem.totalChapterNum &&
                    oldItem.isLocal == newItem.isLocal &&
                    oldItem.getDisplayCover() == newItem.getDisplayCover()
        }

    override fun getViewBinding(parent: ViewGroup): ItemDownloadBinding =
        ItemDownloadBinding.inflate(inflater, parent, false).apply {
            if (!AppConfig.isEInkMode) {
                val accent = ColorStateList.valueOf(InkPalette.accent)
                val track = ColorStateList.valueOf(ColorUtils.setAlphaComponent(InkPalette.accent, 42))
                listOf(cacheProgress, progressExport).forEach {
                    it.progressTintList = accent
                    it.indeterminateTintList = accent
                    it.progressBackgroundTintList = track
                }
                tvName.setTextColor(InkPalette.text)
                tvAuthor.setTextColor(ColorUtils.setAlphaComponent(InkPalette.text, 180))
                tvDownload.setTextColor(InkPalette.accent)
                openReader.inkAction(primary = true)
                ivDownload.inkAction()
                tvExport.inkAction()
                // Three actions remain readable on a narrow screen or with large text.
                listOf(openReader, ivDownload, tvExport).forEach {
                    it.setPadding(context.dp(6), context.dp(6), context.dp(6), context.dp(6))
                }
                cover.clipToOutline = true
                cover.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(v: View, outline: Outline) {
                        outline.setRoundRect(0, 0, v.width, v.height, v.context.dp(8).toFloat())
                    }
                }
            }
        }

    @SuppressLint("SetTextI18n")
    override fun convert(
        holder: ItemViewHolder,
        binding: ItemDownloadBinding,
        item: Book,
        payloads: MutableList<Any>
    ) {
        binding.run {
            if (payloads.isEmpty()) {
                cover.load(item.getDisplayCover(), item.name, item.author, AppConfig.loadCoverOnlyWifi, item.origin)
                tvName.text = item.name
                tvAuthor.text = context.getString(R.string.author_show, item.getRealAuthor())
            }
            val cached = callBack.cacheChapters[item.bookUrl]?.size
            val total = item.totalChapterNum
            val running = CacheBook.cacheBookMap[item.bookUrl]?.isStop() == false
            val hasStatus = cached != null && total > 0
            val count = cached ?: 0
            val percent = if (hasStatus) (100L * count / total).coerceIn(0, 100) else 0L
            tvDownload.text = when {
                item.isLocal -> "本地书籍 · 无需缓存"
                running && !hasStatus -> "正在缓存 · 等待章节统计"
                !hasStatus && cached == null -> "正在统计缓存…"
                total <= 0 -> "暂无章节统计"
                running -> "正在缓存 $count / $total 章 · $percent%"
                count >= total -> "已缓存 $count / $total 章 · 100%"
                count == 0 -> "未缓存 · 共 $total 章"
                else -> "已缓存 $count / $total 章 · $percent%"
            }
            cacheProgress.visibility =
                if (!item.isLocal && (hasStatus || running)) View.VISIBLE else View.GONE
            cacheProgress.isIndeterminate = running && !hasStatus
            cacheProgress.max = total.coerceAtLeast(1)
            cacheProgress.progress = count.coerceIn(0, cacheProgress.max)
            if (item.isLocal) ivDownload.gone() else {
                ivDownload.visible()
                ivDownload.text = when {
                    running -> "停止缓存"
                    count > 0 && total > 0 && count >= total -> "检查缓存"
                    count > 0 -> "继续缓存"
                    else -> "缓存全部"
                }
            }
            upExportInfo(tvMsg, progressExport, tvExport, item)
        }
    }

    override fun registerListener(holder: ItemViewHolder, binding: ItemDownloadBinding) {
        binding.run {
            val read = View.OnClickListener {
                getItem(holder.bindingAdapterPosition)?.let { context.startActivityForBook(it) }
            }
            openReader.setOnClickListener(read)
            cover.setOnClickListener(read)
            ivDownload.setOnClickListener {
                getItem(holder.bindingAdapterPosition)?.let { book ->
                    if (CacheBook.cacheBookMap[book.bookUrl]?.isStop() == false) {
                        CacheBook.remove(context, book.bookUrl)
                    } else {
                        // The existing engine skips cached chapters and downloads missing content/images.
                        CacheBook.start(context, book, 0, book.lastChapterIndex)
                    }
                }
            }
            tvExport.setOnClickListener {
                val position = holder.bindingAdapterPosition
                if (getItem(position) != null) callBack.export(position)
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun upExportInfo(msgView: TextView, progressView: ProgressBar, action: TextView, book: Book) {
        val msg = callBack.exportMsg(book.bookUrl)
        val progress = callBack.exportProgress(book.bookUrl)
        val waiting = msg == context.getString(R.string.export_wait)
        val succeeded = msg == context.getString(R.string.export_success)
        val failed = msg != null && !waiting && !succeeded && progress == null
        val busy = waiting || progress != null
        action.isEnabled = !busy
        action.alpha = if (busy) .55f else 1f
        action.text = when {
            busy -> "导出中"
            failed -> "重试导出"
            else -> context.getString(R.string.export)
        }
        if (!AppConfig.isEInkMode) {
            msgView.setTextColor(if (failed) {
                if (AppConfig.isNightTheme) 0xffffaca4.toInt() else 0xffa53e38.toInt()
            } else ColorUtils.setAlphaComponent(InkPalette.text, 180))
        }
        if (msg != null || progress != null) {
            msgView.text = when {
                failed -> "导出失败：$msg"
                msg != null -> msg
                else -> "正在导出…"
            }
            msgView.visible()
        } else msgView.gone()
        if (progress != null) {
            progressView.isIndeterminate = book.totalChapterNum <= 0
            progressView.max = book.totalChapterNum.coerceAtLeast(1)
            progressView.progress = progress.coerceIn(0, progressView.max)
            progressView.visible()
        } else progressView.gone()
    }

    override fun onCurrentListChanged() {
        callBack.onCacheListChanged()
    }

    interface CallBack {
        val cacheChapters: HashMap<String, HashSet<String>>
        fun onCacheListChanged()
        fun export(position: Int)
        fun exportProgress(bookUrl: String): Int?
        fun exportMsg(bookUrl: String): String?
    }
}
