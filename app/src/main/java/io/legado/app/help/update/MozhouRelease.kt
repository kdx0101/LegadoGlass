package io.legado.app.help.update

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

internal data class MozhouRelease(
    val tag: String, val notes: String, val size: Long, val digest: String
) {
    val url get() = "$RELEASES/download/$tag/Mozhou-$tag.apk"

    companion object {
        const val REPO = "kdx0101/Mozhou-Reader"
        const val RELEASES = "https://github.com/$REPO/releases"
        const val AUTO = "mozhouAutoUpdate"
        private val pattern = Regex("V(0|[1-9][0-9]{0,8})[.](0|[1-9][0-9]{0,8})[.](0|[1-9][0-9]{0,8})")

        fun newer(tag: String, installed: String): Boolean {
            fun parts(value: String) = pattern.matchEntire(value)?.groupValues?.drop(1)?.map { it.toInt() }
            val next = parts(tag) ?: return false
            val old = parts(installed) ?: return false
            for (i in next.indices) if (next[i] != old[i]) return next[i] > old[i]
            return false
        }

        fun shouldPrompt(tag: String, ignored: String?, later: String?, until: Long, now: Long) =
            tag != ignored && (tag != later || now >= until)

        fun fromAsset(tag: String, notes: String, name: String, size: Long, digest: String): MozhouRelease {
            require(pattern.matches(tag) && name == "Mozhou-$tag.apk")
            require(size in 1L..256L * 1024 * 1024 && Regex("sha256:[0-9a-f]{64}").matches(digest))
            return MozhouRelease(tag, notes, size, digest.substringAfter(':'))
        }
    }

    fun copyVerified(input: InputStream, output: OutputStream, progress: (Int) -> Unit) {
        val sha = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        var percent = -1
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > size) throw IOException("安装包大小异常")
            output.write(buffer, 0, count)
            sha.update(buffer, 0, count)
            val value = (total * 100 / size).toInt()
            if (value != percent) {
                percent = value
                progress(value)
            }
        }
        val expected = digest.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        require(total == size && MessageDigest.isEqual(expected, sha.digest())) { "安装包校验失败，请重新下载" }
    }
}
