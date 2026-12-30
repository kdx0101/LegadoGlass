package io.legado.app.ui.main

import io.legado.app.help.AppWebDav.BackupUpload
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PersonalHomeTest {
    @Test fun weekStartsOnMondayAndKeepsPreviousStreak() {
        val monday = LocalDate.of(2025, 12, 29)
        val stats = ReadingStats(mapOf(monday.minusDays(1) to 60_000L,
            monday to 80_000L, monday.plusDays(1) to 10_000L), emptyList())
        val week = stats.week(monday.plusDays(3))
        assertEquals(7, week.size)
        assertEquals(80_000L, week.first())
        assertEquals(90_000L, week.sum())
        assertEquals(3, stats.streak(monday.plusDays(2)))
        assertEquals(0, stats.streak(monday.plusDays(3)))
    }

    @Test fun readingTimeKeepsWholeHoursAndShortSessionsReadable() {
        assertEquals("0 分钟", readingDuration(0))
        assertEquals("不足 1 分钟", readingDuration(59_999))
        assertEquals("1 分钟", readingDuration(60_000))
        assertEquals("1 小时", readingDuration(3_600_000))
        assertEquals("1 小时 26 分钟", readingDuration(86 * 60_000L))
    }

    @Test fun localBackupDoesNotImplyCloudSuccess() {
        val local = BackupStatus(100L, null, true)
        assertNull(local.cloud)
        assertNull(local.copy(upload = BackupUpload.UNCONFIGURED).cloud)
        assertEquals("离线未上传", local.copy(upload = BackupUpload.OFFLINE).cloud)
        assertEquals("云端未连接", local.copy(upload = BackupUpload.UNAVAILABLE).cloud)
        assertEquals("上传失败", local.copy(upload = BackupUpload.FAILED).cloud)
        assertEquals("云端已备份", local.copy(upload = BackupUpload.SUCCESS).cloud)
    }
}
