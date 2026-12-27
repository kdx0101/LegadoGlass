package io.legado.app.ui.book.toc

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import io.legado.app.base.VMBaseActivity
import io.legado.app.data.entities.Book
import io.legado.app.databinding.ActivityChapterListBinding
import io.legado.app.model.ReadBook
import io.legado.app.ui.about.AppLogDialog
import io.legado.app.ui.book.toc.rule.TxtTocRuleDialog
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.ui.widget.dialog.WaitDialog
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.viewbindingdelegate.viewBinding

/**
 * 目录
 */
class TocActivity : VMBaseActivity<ActivityChapterListBinding, TocViewModel>(),
    TxtTocRuleDialog.CallBack {

    override val binding by viewBinding(ActivityChapterListBinding::inflate)
    override val viewModel by viewModels<TocViewModel>()

    private val waitDialog by lazy { WaitDialog(this) }
    private val exportDir = registerForActivityResult(HandleFileContract()) {
        it.uri?.let { uri ->
            when (it.requestCode) {
                1 -> viewModel.saveBookmark(uri)
                2 -> viewModel.saveBookmarkMd(uri)
            }
        }
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        val destination = intent.getStringExtra("tocDestination")
        viewModel.bookData.observe(this) { book ->
            if (book == null) {
                finish()
                return@observe
            }
            val reading = destination == TocActivityResult.Destination.READER.name &&
                ReadBook.book?.bookUrl == book.bookUrl
            val current = if (reading) ReadBook.durChapterIndex else book.durChapterIndex
            binding.browser.setContent {
                val night = androidx.compose.foundation.isSystemInDarkTheme()
                val ink = androidx.compose.ui.graphics.Color(if (night) 0xffebf6f4 else 0xff16292a)
                val jade = androidx.compose.ui.graphics.Color(if (night) 0xff80daca else 0xff286e66)
                val colors = if (night) androidx.compose.material3.darkColorScheme(primary = jade,
                    surface = androidx.compose.ui.graphics.Color(0xff304b4b))
                else androidx.compose.material3.lightColorScheme(primary = jade, surface = androidx.compose.ui.graphics.Color.White)
                androidx.compose.material3.MaterialTheme(colorScheme = colors) {
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides ink) {
                        io.legado.app.ui.book.read.ChapterBrowser(
                            io.legado.app.ui.book.read.Position(book.bookUrl, current, book.totalChapterNum, night = night),
                            dismiss = { finish() },
                            edit = { showDialogFragment(io.legado.app.ui.book.bookmark.BookmarkDialog(it)) },
                            export = { format -> exportDir.launch { requestCode = format } },
                            tocRule = { showDialogFragment(TxtTocRuleDialog(book.tocUrl)) },
                            split = {
                                book.setSplitLongChapter(!book.getSplitLongChapter())
                                upBookAndToc(book)
                            },
                            log = { showDialogFragment<AppLogDialog>() },
                            targetBook = book,
                            bookmarks = destination == TocActivityResult.Destination.BOOKMARKS.name,
                            latest = destination == TocActivityResult.Destination.LATEST.name
                        ) { index, pos ->
                            if (reading && pos == null && index == current) {
                                finish()
                            } else {
                                setResult(RESULT_OK, Intent().apply {
                                    putExtra("index", index)
                                    putExtra("chapterChanged", pos == null && index != current)
                                    putExtra("chapterPos", pos ?: if (index == current) book.durChapterPos else 0)
                                })
                                finish()
                            }
                        }
                    }
                }
            }
        }
        intent.getStringExtra("bookUrl")?.let {
            viewModel.initBook(it)
        }
    }

    override fun onTocRegexDialogResult(tocRegex: String) {
        viewModel.bookData.value?.let { book ->
            book.tocUrl = tocRegex
            upBookAndToc(book)
        }
    }

    private fun upBookAndToc(book: Book) {
        waitDialog.show()
        viewModel.upBookTocRule(book) {
            waitDialog.dismiss()
            if (ReadBook.book == book) {
                if (it == null) {
                    ReadBook.upMsg(null)
                } else {
                    ReadBook.upMsg("LoadTocError:${it.localizedMessage}")
                }
            }
        }
    }
}
