package io.legado.app.ui.book.cache

import android.content.Context
import io.legado.app.ui.main.InkPalette
import io.legado.app.ui.main.frost
import io.legado.app.ui.main.dp
import io.legado.app.utils.startActivityForBook
import io.legado.app.help.config.AppConfig
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import io.legado.app.R
import io.legado.app.base.adapter.DiffRecyclerAdapter
import io.legado.app.base.adapter.ItemViewHolder
import io.legado.app.data.entities.Book
import io.legado.app.databinding.ItemDownloadBinding
import io.legado.app.help.book.isLocal
import io.legado.app.model.CacheBook
import io.legado.app.utils.gone
import io.legado.app.utils.visible

class CacheAdapter(context: Context, private val callBack: CallBack) :
    DiffRecyclerAdapter<Book, ItemDownloadBinding>(context) {

    override val diffItemCallback: DiffUtil.ItemCallback<Book>
        get() = object : DiffUtil.ItemCallback<Book>() {
            override fun areItemsTheSame(oldItem: Book, newItem: Book): Boolean {
                return oldItem.bookUrl == newItem.bookUrl
            }

            override fun areContentsTheSame(oldItem: Book, newItem: Book): Boolean {
                return oldItem.name == newItem.name
                        && oldItem.author == newItem.author && oldItem.totalChapterNum == newItem.totalChapterNum &&
                        oldItem.getDisplayCover() == newItem.getDisplayCover()
            }

        }

    override fun getViewBinding(parent: ViewGroup): ItemDownloadBinding {
        return ItemDownloadBinding.inflate(inflater, parent, false)
    }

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
                if (item.isLocal) {
                    tvDownload.setText(R.string.local_book)
                } else {
                    val cs = callBack.cacheChapters[item.bookUrl]
                    if (cs == null) {
                        tvDownload.setText(R.string.loading)
                    } else {
                        tvDownload.text =
                            context.getString(
                                R.string.download_count,
                                cs.size,
                                item.totalChapterNum
                            )
                    }
                }
            } else {
                if (item.isLocal) {
                    tvDownload.setText(R.string.local_book)
                } else {
                    val cacheSize = callBack.cacheChapters[item.bookUrl]?.size ?: 0
                    tvDownload.text =
                        context.getString(R.string.download_count, cacheSize, item.totalChapterNum)
                }
            }
            cacheProgress.visibility = if (item.isLocal || item.totalChapterNum <= 0) android.view.View.GONE else android.view.View.VISIBLE
            cacheProgress.max = item.totalChapterNum.coerceAtLeast(1)
            cacheProgress.progress = callBack.cacheChapters[item.bookUrl]?.size ?: 0
            if (!item.isLocal && item.totalChapterNum > 0 && callBack.cacheChapters[item.bookUrl] != null) {
                val percent = (100L * cacheProgress.progress / item.totalChapterNum).coerceIn(0, 100)
                tvDownload.text = "已缓存 ${cacheProgress.progress} / ${item.totalChapterNum} 章  ·  $percent%"
            }
            upDownloadIv(ivDownload, item)
            upExportInfo(tvMsg, progressExport, item)
        }
    }

    override fun registerListener(holder: ItemViewHolder, binding: ItemDownloadBinding) {
        binding.run {
            val jade = android.content.res.ColorStateList.valueOf(InkPalette.accent)
            cacheProgress.progressTintList = jade
            tvDownload.setTextColor(InkPalette.accent)
            tvExport.setTextColor(InkPalette.accent)
            openReader.frost(22, AppConfig.isNightTheme)
            openReader.setTextColor(InkPalette.accent)
            ivDownload.imageTintList = jade
            cover.clipToOutline = true
            cover.outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: android.view.View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, v.width, v.height, v.context.dp(8).toFloat())
                }
            }
            val read = android.view.View.OnClickListener {
                getItem(holder.bindingAdapterPosition)?.let { context.startActivityForBook(it) }
            }
            openReader.setOnClickListener(read)
            cover.setOnClickListener(read)
            ivDownload.setOnClickListener {
                getItem(holder.layoutPosition)?.let { book ->
                    CacheBook.cacheBookMap[book.bookUrl]?.let {
                        if (!it.isStop()) {
                            CacheBook.remove(context, book.bookUrl)
                        } else {
                            CacheBook.start(context, book, 0, book.lastChapterIndex)
                        }
                    } ?: let {
                        CacheBook.start(context, book, 0, book.lastChapterIndex)
                    }
                }
            }
            tvExport.setOnClickListener {
                callBack.export(holder.layoutPosition)
            }
        }
    }

    private fun upDownloadIv(iv: ImageView, book: Book) {
        if (book.isLocal) {
            iv.gone()
        } else {
            iv.visible()
            iv.contentDescription = if (CacheBook.cacheBookMap[book.bookUrl]?.isStop() == false)
                "停止下载" else "下载章节"
            CacheBook.cacheBookMap[book.bookUrl]?.let {
                if (!it.isStop()) {
                    iv.setImageResource(R.drawable.ic_stop_black_24dp)
                } else {
                    iv.setImageResource(R.drawable.ic_download_line)
                }
            } ?: let {
                iv.setImageResource(R.drawable.ic_download_line)
            }
        }
    }

    private fun upExportInfo(msgView: TextView, progressView: ProgressBar, book: Book) {
        val msg = callBack.exportMsg(book.bookUrl)
        if (msg != null) {
            msgView.text = msg
            msgView.visible()
            progressView.gone()
            return
        }
        msgView.gone()
        val progress = callBack.exportProgress(book.bookUrl)
        if (progress != null) {
            progressView.max = book.totalChapterNum
            progressView.progress = progress
            progressView.visible()
            return
        }
        progressView.gone()
    }

    interface CallBack {
        val cacheChapters: HashMap<String, HashSet<String>>
        fun export(position: Int)
        fun exportProgress(bookUrl: String): Int?
        fun exportMsg(bookUrl: String): String?
    }
}
