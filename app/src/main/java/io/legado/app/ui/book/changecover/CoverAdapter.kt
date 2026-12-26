package io.legado.app.ui.book.changecover

import io.legado.app.ui.main.inkBookCover
import io.legado.app.ui.main.InkPalette
import android.content.Context
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import io.legado.app.base.adapter.DiffRecyclerAdapter
import io.legado.app.base.adapter.ItemViewHolder
import io.legado.app.data.entities.SearchBook
import io.legado.app.databinding.ItemCoverBinding


class CoverAdapter(context: Context, val callBack: CallBack) :
    DiffRecyclerAdapter<SearchBook, ItemCoverBinding>(context) {

    var selection: String? = null
        set(value) {
            val previous = field
            field = value
            for (i in 0 until itemCount) {
                val url = getItem(i)?.coverUrl ?: continue
                if (url == previous || url == value) notifyItemChanged(i)
            }
        }

    override val diffItemCallback: DiffUtil.ItemCallback<SearchBook>
        get() = object : DiffUtil.ItemCallback<SearchBook>() {
            override fun areItemsTheSame(oldItem: SearchBook, newItem: SearchBook): Boolean {
                return oldItem.bookUrl == newItem.bookUrl
            }

            override fun areContentsTheSame(oldItem: SearchBook, newItem: SearchBook): Boolean {
                return oldItem.originName == newItem.originName
                        && oldItem.coverUrl == newItem.coverUrl
            }

        }

    override fun getViewBinding(parent: ViewGroup): ItemCoverBinding {
        return ItemCoverBinding.inflate(inflater, parent, false).apply {
            ivCover.inkBookCover()
            tvSource.setTextColor(InkPalette.accent)
            tvSource.textSize = 13f
        }
    }

    override fun convert(
        holder: ItemViewHolder,
        binding: ItemCoverBinding,
        item: SearchBook,
        payloads: MutableList<Any>
    ) = binding.run {
        ivCover.load(item.coverUrl, item.name, item.author, false, item.origin)
        val selected = selection != null && item.coverUrl == selection
        tvSource.text = if (selected) "✓ ${item.originName}" else item.originName
        root.background = if (!selected) null else android.graphics.drawable.GradientDrawable().apply {
            val density = root.resources.displayMetrics.density
            cornerRadius = 16f * density
            setColor(0x18639990)
            setStroke((2 * density).toInt(), InkPalette.accent)
        }
    }

    override fun registerListener(holder: ItemViewHolder, binding: ItemCoverBinding) {
        holder.itemView.apply {
            setOnClickListener {
                getItem(holder.layoutPosition)?.let {
                    callBack.preview(it)
                }
            }
        }
    }

    interface CallBack {
        fun preview(book: SearchBook)
    }
}