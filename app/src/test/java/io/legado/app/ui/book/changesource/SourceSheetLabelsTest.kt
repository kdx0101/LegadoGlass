package io.legado.app.ui.book.changesource

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceSheetLabelsTest {
    @Test
    fun unknownMeasurementsAndFailedChapterRequestsAreNotPresentedAsFastSources() {
        assertEquals("响应 · 未测速", sourceResponseLabel(-1, false))
        assertEquals("匹配 · 120 ms", sourceResponseLabel(120, false))
        assertEquals("正文 · 850 ms", sourceResponseLabel(850, true))
        assertEquals("正文失败 · 20 ms", sourceResponseLabel(20, true, true))
    }

    @Test
    fun latestOnlyDisplaysReportedChapter() {
        assertEquals("暂无最新章节", sourceLatestLabel(null))
        assertEquals("暂无最新章节", sourceLatestLabel("无最新章节"))
        assertEquals("最新 · 第三章", sourceLatestLabel(" 第三章 "))
    }

    @Test
    fun progressAndSelectedGroupStayDistinct() {
        assertEquals("3 个候选 · 推荐", sourceSheetStatus(false, 3, 0, 0, "", "推荐"))
        assertEquals("0 个候选 · 全部书源", sourceSheetStatus(false, 0, 0, 0, "", ""))
        assertEquals("已找到 2 个 · 4/8\n书源A", sourceSheetStatus(true, 2, 4, 8, "书源A", ""))
        assertEquals("已找到 2 个 · 匹配中", sourceSheetStatus(true, 2, 0, 0, "", ""))
    }
}
