package io.legado.app.ui.book.bookmark

import io.legado.app.ui.main.inkListInsets

import io.legado.app.ui.main.inkMenu

import io.legado.app.ui.main.inkRows
import android.os.Bundle
import android.view.ViewGroup
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import io.legado.app.ui.main.InkConfirm
import io.legado.app.ui.main.frost
import io.legado.app.ui.main.InkPalette
import io.legado.app.help.config.AppConfig
import androidx.core.widget.doAfterTextChanged
import androidx.core.view.isVisible
import android.view.Menu
import android.view.MenuItem
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.base.VMBaseActivity
import io.legado.app.constant.AppLog
import io.legado.app.data.appDb
import io.legado.app.data.entities.Bookmark
import io.legado.app.databinding.ActivityAllBookmarkBinding
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.utils.applyNavigationBarPadding
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * 所有书签
 */
class AllBookmarkActivity : VMBaseActivity<ActivityAllBookmarkBinding, AllBookmarkViewModel>(),
    BookmarkAdapter.Callback {

    override val viewModel by viewModels<AllBookmarkViewModel>()
    override val binding by viewBinding(ActivityAllBookmarkBinding::inflate)
    private val adapter by lazy {
        BookmarkAdapter(this, this)
    }
    private val exportDir = registerForActivityResult(HandleFileContract()) {
        it.uri?.let { uri ->
            when (it.requestCode) {
                1 -> viewModel.exportBookmark(uri)
                2 -> viewModel.exportBookmarkMd(uri)
            }
        }
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        io.legado.app.ui.main.inkPage(this, binding.root)
        initView()
        var all = emptyList<Bookmark>()
        fun showMatches() {
            val key = binding.markSearch.text.toString().trim()
            val result = if (key.isEmpty()) all else all.filter {
                it.bookName.contains(key, true) || it.bookAuthor.contains(key, true) ||
                    it.chapterName.contains(key, true) || it.content.contains(key, true) || it.bookText.contains(key, true)
            }
            binding.titleBar.title = "我的书签"
            binding.titleBar.subtitle = "${result.distinctBy { it.bookName to it.bookAuthor }.size} 本书 · ${result.size} 条书签"
            binding.emptyMarks.isVisible = result.isEmpty()
            binding.emptyMarks.text = if (all.isEmpty()) "还没有书签\n阅读时添加书签，就能在这里重温摘录" else "没有匹配的书签"
            adapter.setItems(result)
        }
        binding.markSearch.doAfterTextChanged { showMatches() }
        lifecycleScope.launch {
            appDb.bookmarkDao.flowAll().catch {
                AppLog.put("所有书签界面获取数据失败\n${it.localizedMessage}", it)
            }.flowOn(IO).collect {
                all = it
                showMatches()
            }
        }
    }

    private fun initView() {
        listOf(binding.markSearch, binding.emptyMarks).forEach {
            it.frost(24, AppConfig.isNightTheme)
            it.setTextColor(InkPalette.text)
            it.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(InkPalette.accent)
        }
        binding.recyclerView.addItemDecoration(BookmarkDecoration(adapter))
        binding.recyclerView.inkRows()
        binding.recyclerView.inkListInsets()
        binding.recyclerView.adapter = adapter
        binding.recyclerView.applyNavigationBarPadding()
        val pending = mutableStateOf<Bookmark?>(null)
        val dialogHost = ComposeView(this).apply {
            setContent {
                pending.value?.let { mark ->
                    InkConfirm("删除书签？", "《${mark.bookName}》 · ${mark.chapterName}", "删除", { pending.value = null }) {
                        pending.value = null
                        lifecycleScope.launch(IO) { appDb.bookmarkDao.delete(mark) }
                    }
                }
            }
        }
        addContentView(dialogHost, ViewGroup.LayoutParams(1, 1))
        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            override fun onMove(list: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder) = false

            override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) {
                val position = holder.bindingAdapterPosition
                if (position == RecyclerView.NO_POSITION) return
                pending.value = adapter.getItem(position)
                adapter.notifyItemChanged(position)
            }
        }).attachToRecyclerView(binding.recyclerView)
    }

    override fun onCompatCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, R.id.menu_ink_tools, 1, "导出书签").setIcon(R.drawable.ic_more)
            .setOnMenuItemClickListener {
                val options = androidx.appcompat.widget.PopupMenu(this, binding.recyclerView).menu
                menuInflater.inflate(R.menu.bookmark, options)
                inkMenu("导出全部书签", mapOf("选择格式" to (0 until options.size()).map(options::getItem))) {
                    onCompatOptionsItemSelected(it)
                }
                true
            }.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        return super.onCompatCreateOptionsMenu(menu)
    }

    override fun onCompatOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_export -> exportDir.launch {
                requestCode = 1
            }

            R.id.menu_export_md -> exportDir.launch {
                requestCode = 2
            }
        }
        return super.onCompatOptionsItemSelected(item)
    }

    override fun onItemClick(bookmark: Bookmark, position: Int) {
        showDialogFragment(BookmarkDialog(bookmark, position))
    }

}
