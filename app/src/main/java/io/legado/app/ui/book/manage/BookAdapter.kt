package io.legado.app.ui.book.manage

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.recyclerview.widget.RecyclerView
import io.legado.app.base.adapter.ItemViewHolder
import io.legado.app.base.adapter.RecyclerAdapter
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookGroup
import io.legado.app.databinding.ItemArrangeBookBinding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import io.legado.app.ui.widget.recycler.DragSelectTouchHelper
import java.util.Collections

class BookAdapter(context: Context, val callBack: CallBack) :
    RecyclerAdapter<Book, ItemArrangeBookBinding>(context) {
    internal var mode by mutableStateOf(ManageMode.Browse)
    internal var revealed by mutableStateOf<String?>(null)
    internal var sliding = false
        private set
    val groupRequestCode = 12
    private val selectedBooks: HashSet<Book> = hashSetOf()
    var actionItem: Book? = null

    val selectionCount get() = selectedBooks.size

    val selection: List<Book>
        get() {
            return getItems().filter {
                selectedBooks.contains(it)
            }
        }

    override fun getViewBinding(parent: ViewGroup): ItemArrangeBookBinding {
        return ItemArrangeBookBinding.inflate(inflater, parent, false)
    }

    override fun onCurrentListChanged() {
        // A hidden selection must never come back after clearing a search.
        if (selectedBooks.isNotEmpty()) selectedBooks.retainAll(getItems().toHashSet())
        callBack.upSelectCount()
    }

    override fun convert(
        holder: ItemViewHolder,
        binding: ItemArrangeBookBinding,
        item: Book,
        payloads: MutableList<Any>
    ) {
        val selected = selectedBooks.contains(item)
        val groups = getGroupName(item.group)
        binding.root.setContent {
            key(item.bookUrl) {
                ManageBookRow(item, groups, selected, mode, revealed == item.bookUrl,
                    reveal = { revealed = if (it) item.bookUrl else null },
                    toggle = {
                        val position = holder.bindingAdapterPosition
                        if (position != RecyclerView.NO_POSITION && getItem(position) == item) {
                            if (mode == ManageMode.Browse) callBack.startSelection()
                            if (!selectedBooks.add(item)) selectedBooks.remove(item)
                            notifyItemChanged(position, "selection")
                            callBack.upSelectCount()
                        }
                    },
                    open = { callBack.openBook(item) },
                    group = {
                        actionItem = item
                        callBack.selectGroup(groupRequestCode, item.group)
                    },
                    delete = { callBack.deleteBook(item) }
                )
            }
        }
    }

    override fun registerListener(holder: ItemViewHolder, binding: ItemArrangeBookBinding) = Unit

    @SuppressLint("NotifyDataSetChanged")
    fun selectAll(selectAll: Boolean) {
        if (selectAll) {
            getItems().forEach {
                selectedBooks.add(it)
            }
        } else {
            selectedBooks.clear()
        }
        notifyDataSetChanged()
        callBack.upSelectCount()
    }

    @SuppressLint("NotifyDataSetChanged")
    fun revertSelection() {
        getItems().forEach {
            if (selectedBooks.contains(it)) {
                selectedBooks.remove(it)
            } else {
                selectedBooks.add(it)
            }
        }
        notifyDataSetChanged()
        callBack.upSelectCount()
    }

    fun checkSelectedInterval() {
        val selectedPosition = linkedSetOf<Int>()
        getItems().forEachIndexed { index, it ->
            if (selectedBooks.contains(it)) {
                selectedPosition.add(index)
            }
        }
        if (selectedPosition.isEmpty()) return
        val minPosition = Collections.min(selectedPosition)
        val maxPosition = Collections.max(selectedPosition)
        val itemCount = maxPosition - minPosition + 1
        for (i in minPosition..maxPosition) {
            getItem(i)?.let {
                selectedBooks.add(it)
            }
        }
        notifyItemRangeChanged(minPosition, itemCount, bundleOf(Pair("selected", null)))
        callBack.upSelectCount()
    }

    private fun getGroupList(groupId: Long): List<String> {
        val groupNames = arrayListOf<String>()
        callBack.groupList.forEach {
            if (it.groupId > 0 && it.groupId and groupId > 0) {
                groupNames.add(it.groupName)
            }
        }
        return groupNames
    }

    private fun getGroupName(groupId: Long): String {
        val groupNames = getGroupList(groupId)
        if (groupNames.isEmpty()) {
            return ""
        }
        return groupNames.joinToString(",")
    }

    fun move(from: Int, to: Int): Boolean {
        if (mode != ManageMode.Sort || from !in 0 until itemCount || to !in 0 until itemCount) return false
        val step = if (from < to) 1 else -1
        var index = from
        while (index != to) {
            swapItem(index, index + step)
            index += step
        }
        return true
    }

    val dragSelectCallback: DragSelectTouchHelper.Callback =
        object : DragSelectTouchHelper.AdvanceCallback<Book>(Mode.ToggleAndReverse) {
            override fun onSelectStart(start: Int) {
                sliding = true
                super.onSelectStart(start)
            }

            override fun onSelectEnd(end: Int) {
                super.onSelectEnd(end)
                sliding = false
                callBack.upSelectCount()
            }

            override fun currentSelectedId(): MutableSet<Book> {
                return selectedBooks
            }

            override fun getItemId(position: Int): Book {
                return getItem(position)!!
            }

            override fun updateSelectState(position: Int, isSelected: Boolean): Boolean {
                getItem(position)?.let {
                    if (isSelected) {
                        selectedBooks.add(it)
                    } else {
                        selectedBooks.remove(it)
                    }
                    notifyItemChanged(position, bundleOf(Pair("selected", null)))
                    callBack.upSelectCount()
                    return true
                }
                return false
            }
        }

    interface CallBack {
        val groupList: List<BookGroup>

        fun upSelectCount()

        fun startSelection()

        fun deleteBook(book: Book)

        fun selectGroup(requestCode: Int, groupId: Long)

        fun openBook(book: Book)
    }
}
