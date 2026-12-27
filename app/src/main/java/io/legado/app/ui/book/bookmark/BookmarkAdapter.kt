package io.legado.app.ui.book.bookmark

import android.content.Context
import io.legado.app.ui.main.InkPalette
import android.view.ViewGroup
import io.legado.app.base.adapter.ItemViewHolder
import io.legado.app.base.adapter.RecyclerAdapter
import io.legado.app.data.entities.Bookmark
import io.legado.app.databinding.ItemBookmarkBinding
import io.legado.app.utils.gone
import splitties.views.onClick

class BookmarkAdapter(context: Context, val callback: Callback) :
    RecyclerAdapter<Bookmark, ItemBookmarkBinding>(context) {

    override fun getViewBinding(parent: ViewGroup): ItemBookmarkBinding {
        return ItemBookmarkBinding.inflate(inflater, parent, false)
    }

    override fun convert(
        holder: ItemViewHolder,
        binding: ItemBookmarkBinding,
        item: Bookmark,
        payloads: MutableList<Any>
    ) {
        binding.tvChapterName.text = item.chapterName
        binding.tvChapterName.setTypeface(null, android.graphics.Typeface.BOLD)
        binding.tvBookText.setLineSpacing(0f, 1.22f)
        binding.tvContent.setLineSpacing(0f, 1.22f)
        binding.tvContent.setTextColor(InkPalette.text)
        binding.bookmarkDate.apply {
            text = java.text.SimpleDateFormat("yyyy.MM.dd  HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(item.time))
            setTextColor(androidx.core.graphics.ColorUtils.setAlphaComponent(InkPalette.text, 170))
        }
        binding.tvBookText.gone(item.bookText.isEmpty())
        binding.tvBookText.text = item.bookText
        binding.tvContent.gone(item.content.isEmpty())
        binding.tvContent.text = item.content
    }

    override fun registerListener(holder: ItemViewHolder, binding: ItemBookmarkBinding) {
        binding.tvChapterName.setTextColor(InkPalette.accent)
        binding.tvBookText.setTextColor(InkPalette.text)
        binding.root.onClick {
            getItemByLayoutPosition(holder.layoutPosition)?.let {
                callback.onItemClick(it, holder.layoutPosition)
            }
        }
    }

    fun getHeaderText(position: Int): String {
        return with(getItem(position)) {
            "${this?.bookName ?: ""}(${this?.bookAuthor ?: ""})"
        }
    }

    fun isItemHeader(position: Int): Boolean {
        if (position == 0) return true
        val lastItem = getItem(position - 1)
        val curItem = getItem(position)
        return !(lastItem?.bookName == curItem?.bookName
                && lastItem?.bookAuthor == curItem?.bookAuthor)
    }

    interface Callback {

        fun onItemClick(bookmark: Bookmark, position: Int)

    }

}
