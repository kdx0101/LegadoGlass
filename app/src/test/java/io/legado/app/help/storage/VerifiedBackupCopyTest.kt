package io.legado.app.help.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class VerifiedBackupCopyTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun replacesOnlyAfterVerifiedCopy() {
        val destination = folder.newFile("backup.zip").apply { writeText("old backup") }
        val source = folder.newFile("new.zip").apply { writeText("new backup") }
        VerifiedBackupCopy.replace(source, destination) { staged, target ->
            assertEquals("old backup", target.readText())
            assertArrayEquals(source.readBytes(), staged.readBytes())
            // Model the Android atomic commit on any JVM host.
            staged.copyTo(target, overwrite = true)
            true
        }
        assertEquals("new backup", destination.readText())
        assertTrue(folder.root.listFiles().orEmpty().none { it.name.startsWith(".mozhou-backup-") })
    }

    @Test fun failedCommitPreservesPreviousBackup() {
        val destination = folder.newFile("backup.zip").apply { writeText("old backup") }
        val source = folder.newFile("new.zip").apply { writeText("new backup") }
        try {
            VerifiedBackupCopy.replace(source, destination) { _, _ -> false }
            throw AssertionError("expected IOException")
        } catch (_: IOException) {
            assertEquals("old backup", destination.readText())
            assertTrue(folder.root.listFiles().orEmpty().none { it.name.startsWith(".mozhou-backup-") })
        }
    }

    @Test fun failedAttemptRetriesWithoutDayLongDelay() {
        val now = TimeUnit.DAYS.toMillis(10)
        assertFalse(BackupRetryPolicy.shouldAttempt(now, now - TimeUnit.DAYS.toMillis(2), now - 1))
        assertTrue(BackupRetryPolicy.shouldAttempt(now, now - TimeUnit.DAYS.toMillis(2), now - TimeUnit.MINUTES.toMillis(10)))
        assertFalse(BackupRetryPolicy.shouldAttempt(now, now - TimeUnit.HOURS.toMillis(1), 0))
        assertTrue(BackupRetryPolicy.shouldAttempt(now, 0, 0))
        assertTrue(BackupRetryPolicy.shouldAttempt(now, now + 1, now + 1))
    }
}
