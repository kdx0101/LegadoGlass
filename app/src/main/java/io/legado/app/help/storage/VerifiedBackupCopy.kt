package io.legado.app.help.storage

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Keep the previous complete backup until a new copy has been written and read back. */
internal object VerifiedBackupCopy {
    fun digest(input: InputStream): ByteArray {
        val sha = MessageDigest.getInstance("SHA-256")
        input.use { source ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val size = source.read(buffer)
                if (size < 0) break
                if (size > 0) sha.update(buffer, 0, size)
            }
        }
        return sha.digest()
    }

    fun replace(
        source: File,
        target: File,
        commit: (File, File) -> Boolean = { staged, destination -> staged.renameTo(destination) }
    ) {
        require(source.isFile && source.length() > 0) { "备份文件无效" }
        require(source.canonicalFile != target.canonicalFile) { "备份路径冲突" }
        val parent = target.parentFile ?: throw IOException("备份目录无效")
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("无法创建备份目录")
        val expected = digest(source.inputStream())
        val staged = File.createTempFile(".mozhou-backup-", ".zip", parent)
        try {
            FileOutputStream(staged).use { output ->
                source.inputStream().use { it.copyTo(output) }
                output.fd.sync()
            }
            if (!digest(staged.inputStream()).contentEquals(expected)) {
                throw IOException("备份完整性校验失败")
            }
            // Android's local filesystem rename replaces atomically within the same directory.
            // Never delete the destination first, even if rename fails.
            if (!commit(staged, target)) throw IOException("无法安全替换备份，已保留旧备份")
        } finally {
            staged.delete()
        }
    }
}

internal object BackupRetryPolicy {
    private val day = TimeUnit.DAYS.toMillis(1)
    private val retryDelay = TimeUnit.MINUTES.toMillis(10)

    fun shouldAttempt(now: Long, lastSuccess: Long, lastAttempt: Long): Boolean =
        elapsed(now, lastSuccess, day) && elapsed(now, lastAttempt, retryDelay)

    private fun elapsed(now: Long, previous: Long, interval: Long): Boolean =
        previous <= 0 || now < previous || now - previous >= interval
}
