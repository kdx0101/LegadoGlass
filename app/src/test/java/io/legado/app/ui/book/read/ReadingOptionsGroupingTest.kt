package io.legado.app.ui.book.read

import io.legado.app.R
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingOptionsGroupingTest {
    @Test fun frequentActionsStayDirect() {
        assertSection(ReadingOptionSection.QUICK,
            R.id.menu_book_change_source, R.id.menu_refresh_dur, R.id.menu_download,
            R.id.menu_update_toc, R.id.menu_toc_regex, R.id.menu_enable_replace)
    }

    @Test fun remainingSourceScopesAndOperationsAreGroupedTogether() {
        assertSection(ReadingOptionSection.SOURCE, R.id.tv_chapter_name,
            R.id.menu_chapter_change_source, R.id.menu_refresh_after, R.id.menu_refresh_all,
            R.id.menu_login, R.id.menu_chapter_pay, R.id.menu_edit_source, R.id.menu_disable_source)
    }

    @Test fun contentProcessingAndSyncHaveSeparateGroups() {
        assertSection(ReadingOptionSection.EDITING, R.id.menu_edit_content, R.id.menu_same_title_removed,
            R.id.menu_re_segment, R.id.menu_set_charset, R.id.menu_del_ruby_tag, R.id.menu_del_h_tag,
            R.id.menu_reverse_content, R.id.menu_image_style, R.id.menu_effective_replaces)
        assertSection(ReadingOptionSection.SYNC, R.id.menu_get_progress, R.id.menu_cover_progress)
        assertSection(ReadingOptionSection.OTHER, R.id.menu_simulated_reading, R.id.menu_log, -1)
    }

    private fun assertSection(section: ReadingOptionSection, vararg itemIds: Int) {
        itemIds.forEach { assertEquals(section, readingOptionSection(it)) }
    }
}
