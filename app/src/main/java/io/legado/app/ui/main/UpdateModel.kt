package io.legado.app.ui.main

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.help.update.DownloadProgress
import io.legado.app.help.update.MozhouRelease
import io.legado.app.help.update.MozhouUpdater
import io.legado.app.utils.getPrefBoolean
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException

internal class UpdateModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("mozhou_update", 0)
    private val notification = UpdateNotification(app)
    private var task: Job? = null
    private var downloadAttempt = 0L
    private var downloadStarted by mutableStateOf(false)
    var visible by mutableStateOf(false)
        private set
    var checking by mutableStateOf(false)
        private set
    var release by mutableStateOf<MozhouRelease?>(null)
        private set
    var progress by mutableIntStateOf(-1)
        private set
    var downloadDetail by mutableStateOf<DownloadProgress?>(null)
        private set
    var apk by mutableStateOf<File?>(null)
        private set
    var message by mutableStateOf("")
        private set
    var openInstaller by mutableStateOf(false)

    // These states belong to MainActivity's ViewModel, not the update sheet.
    val downloadStatus: String?
        get() = when {
            progress == 100 -> "正在校验"
            progress >= 0 -> "下载中 $progress%"
            apk != null -> "已下载，待安装"
            downloadStarted -> "查看下载结果"
            else -> null
        }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            File(app.cacheDir, "mozhou-updates").listFiles()?.filter {
                it.isFile && it.lastModified() < System.currentTimeMillis() - 86400000L
            }?.forEach { it.delete() }
        }
        if (app.getPrefBoolean(MozhouRelease.AUTO, true)) check(false)
    }

    fun check(manual: Boolean) {
        if (manual) visible = true
        if (checking || progress >= 0 || apk != null || (manual && downloadStarted && release != null)) return
        checking = true
        message = ""
        release = null
        task = viewModelScope.launch {
            try {
                val latest = MozhouUpdater.latest()
                release = latest
                if (latest == null) message = "已是最新版本"
                else if (!manual && getApplication<Application>().getPrefBoolean(MozhouRelease.AUTO, true) &&
                    MozhouRelease.shouldPrompt(latest.tag, prefs.getString("ignored", null),
                        prefs.getString("later", null), prefs.getLong("until", 0), System.currentTimeMillis())) {
                    visible = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = if (e is IOException && e.javaClass == IOException::class.java)
                    e.message ?: "检查失败" else "无法获取版本信息，请检查网络后重试"
            } finally {
                checking = false
            }
        }
    }

    fun shouldAskNotificationPermission(): Boolean {
        val app = getApplication<Application>()
        if (Build.VERSION.SDK_INT < 33 || prefs.getBoolean("askedNotificationPermission", false) ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return false
        prefs.edit().putBoolean("askedNotificationPermission", true).apply()
        return true
    }

    fun notificationsEnabled(): Boolean = runCatching { notification.enabled() }.getOrDefault(false)

    fun refreshDownloadNotification() {
        val info = release ?: return
        val detail = downloadDetail ?: return
        if (progress >= 0) notification.progress(info, detail)
    }

    fun hide() {
        visible = false
        openInstaller = false
    }

    fun dismiss(ignore: Boolean = false) {
        when (updateDismissAction(checking, progress, apk != null, ignore)) {
            UpdateDismissAction.HIDE -> {
                hide()
                return
            }
            UpdateDismissAction.IGNORE -> release?.let {
                prefs.edit().putString("ignored", it.tag).apply()
            }
            UpdateDismissAction.LATER -> release?.let {
                prefs.edit().putString("later", it.tag)
                    .putLong("until", System.currentTimeMillis() + 86400000L).apply()
            }
        }
        downloadStarted = false
        notification.clear()
        hide()
    }

    fun cancelDownload() {
        if (progress < 0) return
        // Ignore any progress messages queued by the previous download.
        downloadAttempt++
        task?.cancel()
        progress = -1
        downloadDetail = null
        message = "下载已暂停，支持断点续传时下次继续"
        release?.let { notification.result(it, "下载已暂停", "点击打开更新页面继续下载") }
    }

    fun download() {
        val info = release ?: return
        if (checking || progress >= 0 || apk != null) return
        val attempt = ++downloadAttempt
        downloadStarted = true
        progress = 0
        downloadDetail = DownloadProgress(0, info.size)
        message = ""
        refreshDownloadNotification()
        task = viewModelScope.launch {
            try {
                val downloaded = MozhouUpdater.download(getApplication(), info) { value ->
                    launch(Dispatchers.Main.immediate) {
                        if (attempt == downloadAttempt && progress >= 0) {
                            downloadDetail = value
                            progress = value.percent
                            notification.progress(info, value)
                        }
                    }
                }
                if (attempt != downloadAttempt) {
                    downloaded.delete()
                    return@launch
                }
                apk = downloaded
                downloadDetail = null
                progress = -1
                message = "已通过文件与签名校验"
                openInstaller = visible
                val notified = notification.result(info, "下载完成", "安装包已通过校验，点击打开更新页面安装")
                if (!visible && !notified) notifyDownload("更新已下载，可在版本与更新中安装")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt == downloadAttempt) {
                    downloadDetail = null
                    progress = -1
                    message = if (e is IllegalArgumentException) "安装包校验失败，已阻止安装"
                        else "下载失败，请检查网络或存储空间后重试（已保留可续传部分）"
                    val notified = notification.result(info, "下载失败", message + "。点击查看")
                    if (!visible && !notified) notifyDownload("更新下载失败，请在版本与更新中查看")
                }
            }
        }
    }

    private fun notifyDownload(text: String) {
        runCatching {
            android.widget.Toast.makeText(getApplication<Application>(), text,
                android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCleared() {
        notification.clear()
        super.onCleared()
    }

    fun installError(missing: Boolean = false) {
        openInstaller = false
        if (missing) {
            apk = null
            notification.clear()
        }
        message = if (missing) "缓存已清除，请重新下载" else "无法启动安装，请检查安装权限或前往发布页下载"
    }
}
