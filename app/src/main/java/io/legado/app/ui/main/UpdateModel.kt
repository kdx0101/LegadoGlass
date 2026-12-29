package io.legado.app.ui.main

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.help.update.MozhouRelease
import io.legado.app.help.update.MozhouUpdater
import io.legado.app.utils.getPrefBoolean
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException

internal class UpdateModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("mozhou_update", 0)
    private var task: Job? = null
    var visible by mutableStateOf(false)
        private set
    var checking by mutableStateOf(false)
        private set
    var release by mutableStateOf<MozhouRelease?>(null)
        private set
    var progress by mutableIntStateOf(-1)
        private set
    var apk by mutableStateOf<File?>(null)
        private set
    var message by mutableStateOf("")
        private set
    var openInstaller by mutableStateOf(false)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            File(app.cacheDir, "mozhou-updates").listFiles()?.filter {
                it.lastModified() < System.currentTimeMillis() - 86400000L
            }?.forEach { it.delete() }
        }
        if (app.getPrefBoolean(MozhouRelease.AUTO, true)) check(false)
    }

    fun check(manual: Boolean) {
        if (manual) visible = true
        if (checking || progress >= 0 || apk != null) return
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

    fun dismiss(ignore: Boolean = false) {
        if (checking) task?.cancel()
        if (progress >= 0) cancelDownload()
        release?.let {
            if (ignore) prefs.edit().putString("ignored", it.tag).apply()
            else prefs.edit().putString("later", it.tag)
                .putLong("until", System.currentTimeMillis() + 86400000L).apply()
        }
        visible = false
        openInstaller = false
        apk = null
    }

    fun cancelDownload() {
        task?.cancel()
        progress = -1
        message = "下载已取消"
    }

    fun download() {
        val info = release ?: return
        if (progress >= 0) return
        progress = 0
        message = ""
        task = viewModelScope.launch {
            try {
                apk = MozhouUpdater.download(getApplication(), info) { value ->
                    launch(Dispatchers.Main.immediate) { progress = value }
                }
                progress = -1
                message = "已通过文件与签名校验"
                openInstaller = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                progress = -1
                message = if (e is IllegalArgumentException) "安装包校验失败，已阻止安装"
                    else "下载失败，请检查网络和存储空间后重试"
            }
        }
    }

    fun installError(missing: Boolean = false) {
        openInstaller = false
        if (missing) apk = null
        message = if (missing) "缓存已清除，请重新下载" else "无法启动安装，请检查安装权限或前往发布页下载"
    }
}
