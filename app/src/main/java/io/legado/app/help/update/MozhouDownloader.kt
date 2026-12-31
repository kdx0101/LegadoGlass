package io.legado.app.help.update

import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.io.SequenceInputStream
import java.util.Enumeration
import kotlin.math.ceil

internal data class DownloadProgress(
    val downloaded: Long,
    val total: Long,
    val bytesPerSecond: Long = 0,
    val verifying: Boolean = false,
    val retrying: Boolean = false,
    val resumed: Boolean = false
) {
    val percent: Int get() = if (verifying) 100 else (downloaded * 100 / total).toInt().coerceIn(0, 99)
    val secondsRemaining: Long? get() = if (bytesPerSecond > 0 && !verifying)
        ceil((total - downloaded).coerceAtLeast(0) / bytesPerSecond.toDouble()).toLong() else null
}

/** Downloads only the pinned release asset. Incomplete data is never exposed as an APK. */
internal class MozhouDownloader(private val http: OkHttpClient) {
    private data class Part(val first: Long, val last: Long, val file: File) {
        val size get() = last - first + 1
        fun length(): Long {
            val length = file.length()
            if (length <= size) return length
            check(file.delete()) { "无法清理异常下载缓存" }
            return 0
        }
    }

    private class RangeUnsupported : IOException("服务器不支持有效的分段下载")
    private class HttpFailure(code: Int, val retryable: Boolean, val waitMillis: Long) :
        IOException("下载请求失败（$code）")

    suspend fun download(
        release: MozhouRelease, dir: File, onProgress: (DownloadProgress) -> Unit
    ): File = withContext(Dispatchers.IO) {
        check(dir.isDirectory || dir.mkdirs()) { "无法创建下载目录" }
        // Both metadata fields have been validated by fromAsset(). A different digest
        // never reuses a previous asset's partial files, even if its tag is identical.
        val cache = File(dir, "parts-${release.tag}-${release.digest}")
        dir.listFiles()?.filter { it.isDirectory && it.name.startsWith("parts-") && it != cache }
            ?.forEach { it.deleteRecursively() }
        check(cache.isDirectory || cache.mkdirs()) { "无法创建下载缓存" }
        val single = Part(0, release.size - 1, File(cache, "single.part"))
        val count = when {
            release.size >= 16L * 1024 * 1024 -> 4
            release.size >= 8L * 1024 * 1024 -> 2
            else -> 1
        }
        val ranges = List(count) { i ->
            val first = release.size * i / count
            val last = release.size * (i + 1) / count - 1
            Part(first, last, File(cache, "range-$first-$last.part"))
        }
        try {
            val parts = when {
                single.length() == single.size -> listOf(single)
                ranges.all { it.length() == it.size } -> ranges
                else -> {
                    val supportsRanges = try {
                        retry(onRetry = { waiting ->
                            onProgress(DownloadProgress(0, release.size, retrying = waiting))
                        }) { probe(release) }
                        true
                    } catch (_: RangeUnsupported) { false }
                    if (supportsRanges) {
                        // If a previous single-stream response was interrupted, reuse it
                        // rather than throwing away those bytes when Range becomes available.
                        val plan = if (single.length() > 0) listOf(single) else ranges
                        val reporter = Reporter(release.size, plan, onProgress)
                        try {
                            withReporter(reporter) {
                                coroutineScope {
                                    plan.mapIndexed { i, part ->
                                        async(Dispatchers.IO) {
                                        retry(onRetry = { waiting -> reporter.retry(i, waiting) }) {
                                            fetchRange(release, part, i, reporter)
                                        }
                                    }
                                    }.awaitAll()
                                }
                            }
                            plan
                        } catch (_: RangeUnsupported) {
                            fetchSingleWithRetry(release, single, onProgress)
                            listOf(single)
                        }
                    } else {
                        fetchSingleWithRetry(release, single, onProgress)
                        listOf(single)
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            check(parts.all { it.length() == it.size }) { "安装包分段大小异常" }
            onProgress(DownloadProgress(release.size, release.size, verifying = true))
            val file = File.createTempFile("update-", ".apk", dir)
            try {
                // Concatenate in order and verify against the original GitHub digest.
                // No cached segment or network response alone can authorize installation.
                val streams = object : Enumeration<InputStream> {
                    private var i = 0
                    override fun hasMoreElements() = i < parts.size
                    override fun nextElement(): InputStream = parts[i++].file.inputStream()
                }
                SequenceInputStream(streams).use { input ->
                    file.outputStream().buffered().use { output ->
                        val job = currentCoroutineContext().job
                        release.copyVerified(input, output) { job.ensureActive() }
                    }
                }
                currentCoroutineContext().ensureActive()
                cache.deleteRecursively()
                file
            } catch (e: Throwable) {
                file.delete()
                // A digest/size mismatch must never cause an endless retry of bad cache.
                if (e is IllegalArgumentException) cache.deleteRecursively()
                throw e
            }
        } finally {
            if (cache.isDirectory) cache.setLastModified(System.currentTimeMillis())
        }
    }

    private fun request(release: MozhouRelease, range: String? = null): Request =
        Request.Builder().url(release.url).header("Accept-Encoding", "identity")
            .apply { if (range != null) header("Range", range) }.build()

    /**
     * Cancel the OkHttp call immediately when the parent job is cancelled. The synchronous
     * consumer still unwinds/closes its file before the coroutine (and caller's lock) ends.
     */
    private suspend fun <T> execute(request: Request, read: (Response, Job) -> T): T = coroutineScope {
        val call = http.newCall(request)
        val owner = coroutineContext.job
        val cancel = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            owner.ensureActive()
            call.execute().use { response ->
                owner.ensureActive()
                if (!response.request.url.isHttps) throw IOException("下载线路不是 HTTPS")
                read(response, owner)
            }
        } finally { cancel.cancel() }
    }

    private fun requireStatus(response: Response, expected: Int, ranged: Boolean) {
        if (ranged && response.code in listOf(200, 400, 403, 405, 416, 501)) throw RangeUnsupported()
        if (response.code != expected) {
            val retryable = response.code == 408 || response.code == 429 || response.code in 500..599
            val delay = response.header("Retry-After")?.toLongOrNull()?.coerceIn(0, 30)?.times(1000) ?: 0
            throw HttpFailure(response.code, retryable, delay)
        }
        val encoding = response.header("Content-Encoding")
        if (encoding != null && !encoding.equals("identity", ignoreCase = true)) {
            if (ranged) throw RangeUnsupported()
            throw IOException("安装包响应编码异常")
        }
    }

    private fun requireRange(response: Response, first: Long, last: Long, size: Long) {
        requireStatus(response, 206, true)
        if (!validContentRange(response.header("Content-Range"), first, last, size) ||
            !validLength(response, last - first + 1)) throw RangeUnsupported()
    }

    private fun validLength(response: Response, size: Long): Boolean =
        response.body.contentLength().let { it < 0 || it == size }

    private suspend fun probe(release: MozhouRelease) {
        execute(request(release, "bytes=0-0")) { response, _ ->
            requireRange(response, 0, 0, release.size)
            val input = response.body.byteStream()
            if (input.read() == -1 || input.read() != -1) throw RangeUnsupported()
        }
    }

    private suspend fun fetchRange(release: MozhouRelease, part: Part, i: Int, reporter: Reporter) {
        val offset = part.length()
        reporter.update(i, offset)
        if (offset == part.size) return
        val first = part.first + offset
        execute(request(release, "bytes=$first-${part.last}")) { response, job ->
            requireRange(response, first, part.last, release.size)
            transfer(response, job, part, i, reporter, offset, append = true)
        }
    }

    private suspend fun fetchSingleWithRetry(
        release: MozhouRelease, single: Part, progress: (DownloadProgress) -> Unit
    ) {
        val reporter = Reporter(release.size, listOf(single), progress, allowResume = false)
        reporter.update(0, 0)
        withReporter(reporter) {
            retry(onRetry = { waiting -> reporter.retry(0, waiting) }) {
                execute(request(release)) { response, job ->
                    requireStatus(response, 200, false)
                    if (!validLength(response, single.size)) throw IOException("安装包大小异常")
                    transfer(response, job, single, 0, reporter, 0, append = false)
                }
            }
        }
    }

    private fun transfer(
        response: Response, job: Job, part: Part, i: Int, reporter: Reporter, offset: Long, append: Boolean
    ) {
        var written = offset
        FileOutputStream(part.file, append).use { output ->
            reporter.update(i, written)
            val input = response.body.byteStream()
            val buffer = ByteArray(64 * 1024)
            while (written < part.size) {
                job.ensureActive()
                val n = input.read(buffer, 0, minOf(buffer.size.toLong(), part.size - written).toInt())
                if (n < 0) throw IOException("下载中断")
                if (n == 0) continue
                output.write(buffer, 0, n)
                written += n
                reporter.update(i, written)
            }
            job.ensureActive()
            if (input.read() != -1) {
                // Do not retain an overlong/malformed response, even if a prefix fits.
                output.flush()
                RandomAccessFile(part.file, "rw").use { it.setLength(offset) }
                reporter.update(i, offset)
                throw IOException("安装包分段超出预期大小")
            }
        }
    }

    private suspend fun <T> withReporter(reporter: Reporter, block: suspend () -> T): T = coroutineScope {
        val ticker = launch {
            while (isActive) {
                delay(1000)
                reporter.tick()
            }
        }
        try { block() } finally { ticker.cancel() }
    }

    private suspend fun <T> retry(onRetry: (Boolean) -> Unit = {}, action: suspend () -> T): T {
        var failures = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            try {
                return action()
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                if (e is RangeUnsupported || (e is HttpFailure && !e.retryable) || failures >= 3) throw e
                val wait = 1000L shl failures
                failures++
                onRetry(true)
                try { delay(maxOf(wait, (e as? HttpFailure)?.waitMillis ?: 0)) }
                finally { onRetry(false) }
            }
        }
    }

    private class Reporter(total: Long, parts: List<Part>, private val emit: (DownloadProgress) -> Unit,
        private val allowResume: Boolean = true) {
        private val total = total
        private val lengths = LongArray(parts.size) { parts[it].length() }
        private var sampleBytes = lengths.sum()
        private var sampleTime = System.nanoTime()
        private var speed = 0L
        private val retryingParts = mutableSetOf<Int>()
        private var resumed = allowResume && sampleBytes > 0

        private fun report(downloaded: Long) = emit(DownloadProgress(downloaded, total, speed,
            retrying = retryingParts.isNotEmpty(), resumed = resumed))

        init { report(sampleBytes) }

        @Synchronized
        fun retry(index: Int, waiting: Boolean) {
            if (waiting) {
                retryingParts.add(index)
                if (allowResume && lengths[index] > 0) resumed = true
            } else retryingParts.remove(index)
            report(lengths.sum())
        }

        @Synchronized
        fun update(index: Int, length: Long) {
            lengths[index] = length
            publish()
        }

        @Synchronized
        fun tick() = publish()

        private fun publish() {
            val now = System.nanoTime()
            val downloaded = lengths.sum()
            val elapsed = now - sampleTime
            if (downloaded < sampleBytes) {
                sampleBytes = downloaded
                sampleTime = now
                speed = 0
                report(downloaded)
            } else if (elapsed >= 400_000_000L || downloaded == total) {
                val instant = if (elapsed > 0) (downloaded - sampleBytes) * 1_000_000_000.0 / elapsed else 0.0
                speed = if (instant == 0.0 || speed == 0L) instant.toLong()
                    else (speed * .6 + instant * .4).toLong()
                sampleBytes = downloaded
                sampleTime = now
                report(downloaded)
            }
        }
    }

    companion object {
        private val contentRange = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)", RegexOption.IGNORE_CASE)
        internal fun validContentRange(header: String?, first: Long, last: Long, total: Long): Boolean {
            val values = header?.let(contentRange::matchEntire)?.groupValues ?: return false
            return values[1].toLongOrNull() == first && values[2].toLongOrNull() == last &&
                values[3].toLongOrNull() == total
        }
    }
}
