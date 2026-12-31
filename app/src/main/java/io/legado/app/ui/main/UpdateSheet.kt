package io.legado.app.ui.main

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.legado.app.BuildConfig
import io.legado.app.constant.AppConst
import io.legado.app.help.update.MozhouRelease
import io.legado.app.utils.toastOnUi

@Composable
internal fun UpdateSheet(host: MainActivity, model: UpdateModel) {
    if (!model.visible) return
    val release = model.release
    val progress = model.progress
    val ready = model.apk != null
    fun permitted() = Build.VERSION.SDK_INT < 26 || host.packageManager.canRequestPackageInstalls()
    fun install() {
        val file = model.apk ?: return
        if (!file.exists()) return model.installError(true)
        runCatching {
            val uri = FileProvider.getUriForFile(host, AppConst.authority, file)
            host.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        }.onFailure { model.installError() }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (permitted()) install() else model.installError()
    }
    var notificationsEnabled by remember { mutableStateOf(model.notificationsEnabled()) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsEnabled = model.notificationsEnabled()
        model.download()
    }
    fun beginDownload() {
        if (model.shouldAskNotificationPermission()) {
            runCatching { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                .onFailure { model.download() }
        } else model.download()
    }
    LifecycleResumeEffect(Unit) {
        notificationsEnabled = model.notificationsEnabled()
        model.refreshDownloadNotification()
        onPauseOrDispose { }
    }
    LifecycleResumeEffect(model.openInstaller) {
        if (model.openInstaller) {
            model.openInstaller = false
            if (permitted()) install()
        }
        onPauseOrDispose { }
    }
    InkSheet({ model.dismiss() }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            SheetTitle(when {
                model.checking -> "正在检查更新"
                release != null -> "墨舟  ${release.tag}"
                else -> model.message
            }, "当前版本 ${BuildConfig.VERSION_NAME}" +
                if (release != null) "   ·   ${Formatter.formatShortFileSize(host, release.size)}" else "")
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (model.checking) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Jade)
                } else if (release != null) {
                    var expanded by remember(release.tag) { mutableStateOf(false) }
                    var truncated by remember(release.tag) { mutableStateOf(false) }
                    Text(release.notes.ifBlank { "新版本已发布" }, Modifier.fillMaxWidth()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                        .background(Jade.copy(.08f)).padding(13.dp), color = Ink, fontSize = 15.sp, lineHeight = 23.sp,
                        maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        onTextLayout = { if (!expanded) truncated = it.hasVisualOverflow })
                    if (expanded || truncated) TextButton({ expanded = !expanded }) {
                        Text(if (expanded) "收起说明" else "展开更新说明", color = Jade)
                    }
                    if (progress >= 0) {
                        LinearProgressIndicator(progress = { progress / 100f },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                            color = Jade, trackColor = Jade.copy(.14f))
                        val state = when {
                            progress == 100 -> "正在校验安装包…"
                            model.downloadDetail?.retrying == true -> "网络重试中  $progress%"
                            model.downloadDetail?.resumed == true -> "断点续传  $progress%"
                            else -> "正在下载  $progress%"
                        }
                        Text(state, color = Jade)
                        if (progress < 100) model.downloadDetail?.let { detail ->
                            val received = Formatter.formatShortFileSize(host, detail.downloaded)
                            val total = Formatter.formatShortFileSize(host, detail.total)
                            val speed = if (detail.bytesPerSecond > 0)
                                Formatter.formatShortFileSize(host, detail.bytesPerSecond) + "/s" else "正在估算"
                            Text("$received / $total · $speed", color = Ink.copy(.75f), fontSize = 13.sp)
                            detail.secondsRemaining?.let { seconds ->
                                Text("预计剩余 " + formatDownloadEta(seconds), color = Ink.copy(.75f), fontSize = 13.sp)
                            }
                        }
                        if (!notificationsEnabled) {
                            TextButton({
                                runCatching {
                                    host.startActivity(if (Build.VERSION.SDK_INT >= 26)
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(Settings.EXTRA_APP_PACKAGE, host.packageName)
                                    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${host.packageName}")))
                                }.onFailure { host.toastOnUi("无法打开通知设置") }
                            }) { Text("开启通知栏下载进度", color = Jade) }
                        }
                    } else if (model.message.isNotBlank()) Text(model.message, color = Ink.copy(.78f), fontSize = 14.sp)
                    if (ready && !permitted()) Text("请允许墨舟安装应用，返回后继续安装。",
                        color = Ink.copy(.75f), fontSize = 14.sp)
                }
                if (!model.checking && release != null) {
                    Button(onClick = {
                        when {
                            progress >= 0 -> model.hide()
                            !ready -> beginDownload()
                            permitted() -> install()
                            else -> runCatching {
                                permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:${host.packageName}")))
                            }.onFailure { model.installError() }
                        }
                    }, modifier = Modifier.fillMaxWidth().height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Jade, contentColor = Paper)) {
                        Text(when {
                            progress >= 0 -> "后台下载"
                            !ready -> if (model.message.startsWith("下载已暂停")) "继续下载" else "下载并安装"
                            permitted() -> "继续安装"
                            else -> "允许安装"
                        }, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    if (progress >= 0) {
                        Text("收起后继续下载", color = Ink.copy(.75f), fontSize = 13.sp)
                        TextButton({ model.cancelDownload() }) { Text("暂停下载", color = Ink) }
                    } else if (release != null && !ready) {
                        TextButton({ model.dismiss(true) }) { Text("忽略此版本", color = Ink.copy(.7f)) }
                    }
                    if (!model.checking && progress < 0) TextButton({
                        runCatching { host.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MozhouRelease.RELEASES))) }
                            .onFailure { host.toastOnUi("无法打开 GitHub 发布页") }
                    }) { Text("发布记录", color = Jade) }
                    if (progress < 0) TextButton({ model.dismiss() }) {
                        Text(if (ready) "收起" else if (release == null) "关闭" else "稍后", color = Ink)
                    }
                }
            }
        }
    }
}
