package io.legado.app.ui.book.changesource

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import io.legado.app.R
import io.legado.app.base.adapter.DiffRecyclerAdapter
import io.legado.app.base.adapter.ItemViewHolder
import io.legado.app.data.entities.SearchBook
import io.legado.app.databinding.ItemChangeSourceBinding
import splitties.views.onLongClick


class ChangeBookSourceAdapter(
    context: Context,
    val viewModel: ChangeBookSourceViewModel,
    val callBack: CallBack
) : DiffRecyclerAdapter<SearchBook, ItemChangeSourceBinding>(context) {

    override val diffItemCallback = object : DiffUtil.ItemCallback<SearchBook>() {
        override fun areItemsTheSame(oldItem: SearchBook, newItem: SearchBook): Boolean {
            return oldItem.bookUrl == newItem.bookUrl
        }

        override fun areContentsTheSame(oldItem: SearchBook, newItem: SearchBook): Boolean {
            return oldItem.originName == newItem.originName
                    && oldItem.author == newItem.author
                    && oldItem.getDisplayLastChapterTitle() == newItem.getDisplayLastChapterTitle()
                    && oldItem.chapterWordCountText == newItem.chapterWordCountText
                    && oldItem.respondTime == newItem.respondTime
        }

    }

    override fun getViewBinding(parent: ViewGroup): ItemChangeSourceBinding {
        return ItemChangeSourceBinding.inflate(inflater, parent, false)
    }

    override fun convert(
        holder: ItemViewHolder,
        binding: ItemChangeSourceBinding,
        item: SearchBook,
        payloads: MutableList<Any>
    ) {
        binding.bindSourceResult(item, callBack.oldBookUrl == item.bookUrl, callBack.getBookScore(item))
    }

    override fun registerListener(holder: ItemViewHolder, binding: ItemChangeSourceBinding) {
        binding.onSourceVote { score ->
            getItem(holder.bindingAdapterPosition)?.let { callBack.setBookScore(it, score) }
        }
        holder.itemView.setOnClickListener {
            getItem(holder.bindingAdapterPosition)?.let {
                if (it.bookUrl != callBack.oldBookUrl) {
                    callBack.changeTo(it)
                }
            }
        }
        binding.sourceActions.setOnClickListener {
            showMenu(holder.itemView, getItem(holder.bindingAdapterPosition))
        }
        holder.itemView.onLongClick {
            showMenu(holder.itemView, getItem(holder.bindingAdapterPosition))
        }
    }

    private fun showMenu(view: View, searchBook: SearchBook?) {
        searchBook ?: return
        view.sourceActions(searchBook.originName) {
            when (it.itemId) {
                R.id.menu_top_source -> callBack.topSource(searchBook)
                R.id.menu_bottom_source -> callBack.bottomSource(searchBook)
                R.id.menu_edit_source -> callBack.editSource(searchBook)
                R.id.menu_disable_source -> callBack.disableSource(searchBook)
                R.id.menu_delete_source -> {
                    callBack.deleteSource(searchBook)
                    if (itemCount > 0) notifyItemRangeChanged(0, itemCount)
                }
            }
        }
    }

    interface CallBack {
        val oldBookUrl: String?
        fun changeTo(searchBook: SearchBook)
        fun topSource(searchBook: SearchBook)
        fun bottomSource(searchBook: SearchBook)
        fun editSource(searchBook: SearchBook)
        fun disableSource(searchBook: SearchBook)
        fun deleteSource(searchBook: SearchBook)
        fun setBookScore(searchBook: SearchBook, score: Int)
        fun getBookScore(searchBook: SearchBook): Int
    }
}
