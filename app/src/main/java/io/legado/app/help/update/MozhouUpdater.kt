package io.legado.app.help.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import io.legado.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

internal object MozhouUpdater {
    // Keep release checks independent of book-source cookies, proxies and custom trust settings.
    private val http by lazy {
        OkHttpClient.Builder().followSslRedirects(false)
            .connectTimeout(12, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.MINUTES).build()
    }

    private val downloadLock = Mutex()
    // A live transfer can take longer than ten minutes on a slow connection.
    // Keep the read/connect timeouts, but retry stalled requests rather than imposing
    // a total deadline on a healthy slow download.
    private val downloader by lazy {
        MozhouDownloader(http.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).build())
    }

    suspend fun latest(): MozhouRelease? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/${MozhouRelease.REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Mozhou/${BuildConfig.VERSION_NAME}").build()
        val call = http.newCall(request)
        call.timeout().timeout(20, TimeUnit.SECONDS)
        call.execute().use { response ->
            when (response.code) {
                403, 429 -> throw IOException("GitHub 暂时限制了请求，请稍后重试")
                404 -> throw IOException("暂时无法访问公开发布页")
            }
            if (!response.isSuccessful) throw IOException("无法检查更新（${response.code}）")
            val json = JSONObject(response.body.string())
            val tag = json.getString("tag_name")
            if (json.optBoolean("draft") || json.optBoolean("prerelease") ||
                !MozhouRelease.newer(tag, BuildConfig.VERSION_NAME.removeSuffix("debug"))) return@withContext null
            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val name = asset.getString("name")
                if (name == "Mozhou-$tag.apk" && asset.optString("state") == "uploaded") {
                    return@withContext MozhouRelease.fromAsset(tag,
                        json.optString("body").substringBefore("SHA-256").trim().take(2500),
                        name, asset.getLong("size"), asset.optString("digest"))
                }
            }
            throw IOException("新版暂未提供兼容的安装包")
        }
    }

    suspend fun download(context: Context, release: MozhouRelease, progress: (DownloadProgress) -> Unit): File =
        withContext(Dispatchers.IO) {
            // Cancellation/restart must not write the same part files simultaneously.
            downloadLock.withLock {
                val dir = File(context.cacheDir, "mozhou-updates").apply { mkdirs() }
                val file = downloader.download(release, dir, progress)
                try {
                    ensureActive()
                    verifyPackage(context, file, release)
                    ensureActive()
                    file
                } catch (e: Throwable) {
                    file.delete()
                    throw e
                }
            }
        }

    @Suppress("DEPRECATION")
    private fun verifyPackage(context: Context, file: File, release: MozhouRelease) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
            else PackageManager.GET_SIGNATURES
        val apk = requireNotNull(pm.getPackageArchiveInfo(file.path, flags)) { "无法识别安装包" }
        val installed = pm.getPackageInfo(context.packageName, flags)
        require(apk.packageName == context.packageName && apk.versionName == release.tag &&
            PackageInfoCompat.getLongVersionCode(apk) > PackageInfoCompat.getLongVersionCode(installed)) {
            "安装包与当前应用或版本不匹配"
        }
        fun signers(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28)
            info.signingInfo?.apkContentsSigners?.toSet() else info.signatures?.toSet()
        val trusted = signers(installed)
        require(!trusted.isNullOrEmpty() && trusted == signers(apk)) { "签名不一致，已阻止安装" }
    }
}
