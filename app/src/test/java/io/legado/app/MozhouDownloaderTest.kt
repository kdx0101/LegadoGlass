package io.legado.app

import io.legado.app.help.update.DownloadProgress
import io.legado.app.help.update.MozhouDownloader
import io.legado.app.help.update.MozhouRelease
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean

class MozhouDownloaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun release(bytes: ByteArray): MozhouRelease {
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return MozhouRelease.fromAsset("V1.0.99", "", "Mozhou-V1.0.99.apk",
            bytes.size.toLong(), "sha256:$sha")
    }

    private fun response(request: Request, code: Int, body: ResponseBody, range: String? = null): Response =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code)
            .message("test").body(body).apply {
                if (range != null) header("Content-Range", range)
            }.build()

    private fun client(handler: (Request) -> Response): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            assertEquals("identity", chain.request().header("Accept-Encoding"))
            handler(chain.request())
        }.build()

    private fun requestedRange(request: Request): Pair<Int, Int> {
        val value = requireNotNull(request.header("Range")).removePrefix("bytes=").split("-")
        return value[0].toInt() to value[1].toInt()
    }

    private fun rangeResponse(request: Request, bytes: ByteArray): Response {
        val (first, last) = requestedRange(request)
        return response(request, 206, bytes.copyOfRange(first, last + 1).toResponseBody(),
            "bytes $first-$last/${bytes.size}")
    }

    private fun cache(dir: File, release: MozhouRelease) =
        File(dir, "parts-${release.tag}-${release.digest}").apply { mkdirs() }

    @Test fun rangeValidationAndProgress() {
        assertTrue(MozhouDownloader.validContentRange("bytes 10-19/20", 10, 19, 20))
        for (invalid in listOf(null, "bytes 0-19/20", "bytes 10-19/*", "bytes 10-19/21", "bytes 10-20/20"))
            assertFalse(MozhouDownloader.validContentRange(invalid, 10, 19, 20))
        val progress = DownloadProgress(100, 200, 25)
        assertEquals(50, progress.percent)
        assertEquals(4L, progress.secondsRemaining)
        assertEquals(99, DownloadProgress(200, 200).percent)
        assertEquals(100, DownloadProgress(200, 200, verifying = true).percent)
    }

    @Test fun reusesPartialSegmentsAndVerifiesFourPartDownload() = runBlocking {
        val bytes = ByteArray(16 * 1024 * 1024) { (it % 251).toByte() }
        val info = release(bytes)
        val dir = tmp.newFolder()
        val quarter = bytes.size / 4
        File(cache(dir, info), "range-0-${quarter - 1}.part").writeBytes(bytes.copyOfRange(0, 1024))
        val requested = Collections.synchronizedList(mutableListOf<String>())
        val downloader = MozhouDownloader(client { request ->
            requested.add(requireNotNull(request.header("Range")))
            rangeResponse(request, bytes)
        })
        val progress = Collections.synchronizedList(mutableListOf<DownloadProgress>())
        val file = downloader.download(info, dir) { progress.add(it) }
        assertArrayEquals(bytes, file.readBytes())
        assertTrue(progress.any { it.resumed })
        assertEquals(setOf("bytes=0-0", "bytes=1024-${quarter - 1}",
            "bytes=$quarter-${quarter * 2 - 1}", "bytes=${quarter * 2}-${quarter * 3 - 1}",
            "bytes=${quarter * 3}-${bytes.lastIndex}"), requested.toSet())
        assertFalse(File(dir, "parts-${info.tag}-${info.digest}").exists())
    }

    @Test fun retriesInterruptedRangeFromBytesAlreadyWritten() = runBlocking {
        val bytes = ByteArray(8192) { it.toByte() }
        val info = release(bytes)
        val dir = tmp.newFolder()
        val truncated = AtomicBoolean(false)
        val requests = Collections.synchronizedList(mutableListOf<String>())
        val downloader = MozhouDownloader(client { request ->
            val range = requireNotNull(request.header("Range"))
            requests.add(range)
            if (range == "bytes=0-${bytes.lastIndex}" && truncated.compareAndSet(false, true)) {
                val body = object : ResponseBody() {
                    private val buffer = Buffer().write(bytes, 0, 4096)
                    override fun contentType() = null
                    override fun contentLength() = bytes.size.toLong()
                    override fun source() = buffer
                }
                response(request, 206, body, "bytes 0-${bytes.lastIndex}/${bytes.size}")
            } else rangeResponse(request, bytes)
        })
        val progress = Collections.synchronizedList(mutableListOf<DownloadProgress>())
        assertArrayEquals(bytes, downloader.download(info, dir) { progress.add(it) }.readBytes())
        assertTrue(requests.contains("bytes=4096-${bytes.lastIndex}"))
        assertTrue(progress.any { it.retrying })
        assertTrue(progress.any { it.resumed })
    }

    @Test fun inconsistentRangeFallsBackToOneStreamWithoutAppending() = runBlocking {
        val bytes = "correct asset".toByteArray()
        val info = release(bytes)
        val dir = tmp.newFolder()
        File(cache(dir, info), "range-0-${bytes.lastIndex}.part").writeBytes("bad".toByteArray())
        val downloader = MozhouDownloader(client { request ->
            when (request.header("Range")) {
                "bytes=0-0" -> rangeResponse(request, bytes)
                null -> response(request, 200, bytes.toResponseBody())
                else -> response(request, 206, bytes.toResponseBody(), "bytes 0-${bytes.lastIndex}/${bytes.size}")
            }
        })
        assertArrayEquals(bytes, downloader.download(info, dir) {}.readBytes())
    }

    @Test fun wrongDigestCannotBecomeAnInstallableFile() = runBlocking {
        val info = release("abc".toByteArray())
        val dir = tmp.newFolder()
        val downloader = MozhouDownloader(client { request ->
            // Range ignored by server.
            response(request, 200, "xyz".toResponseBody())
        })
        val error = runCatching { downloader.download(info, dir) {} }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }
}
