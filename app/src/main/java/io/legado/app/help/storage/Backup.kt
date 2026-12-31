package io.legado.app.help.storage

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import io.legado.app.constant.AppLog
import io.legado.app.constant.PreferKey
import io.legado.app.data.appDb
import io.legado.app.help.AppWebDav
import io.legado.app.help.DirectLinkUpload
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.LocalConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.config.ThemeConfig
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.model.BookCover
import io.legado.app.ui.font.ImportedFontArchive
import io.legado.app.ui.font.ImportedFontReferences
import io.legado.app.ui.font.ImportedFontStore
import io.legado.app.utils.FileUtils
import io.legado.app.utils.GSON
import io.legado.app.utils.LogUtils
import io.legado.app.utils.compress.ZipUtils
import io.legado.app.utils.createFolderIfNotExist
import io.legado.app.utils.defaultSharedPreferences
import io.legado.app.utils.externalFiles
import io.legado.app.utils.getFile
import io.legado.app.utils.getSharedPreferences
import io.legado.app.utils.isContentScheme
import io.legado.app.utils.normalizeFileName
import io.legado.app.utils.openOutputStream
import io.legado.app.utils.outputStream
import io.legado.app.utils.writeToOutputStream
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import splitties.init.appCtx
import java.io.File
import java.io.IOException
import java.util.UUID
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 备份
 */
object Backup {

    val backupPath: String by lazy {
        appCtx.filesDir.getFile("backup").createFolderIfNotExist().absolutePath
    }
    val zipFilePath = "${appCtx.externalFiles.absolutePath}${File.separator}tmp_backup.zip"

    private const val TAG = "Backup"

    private val mutex = Mutex()

    private val backupFileNames by lazy {
        arrayOf(
            "bookshelf.json",
            "bookmark.json",
            "bookGroup.json",
            "bookSource.json",
            "rssSources.json",
            "rssStar.json",
            "rssReadRecords.json",
            "replaceRule.json",
            "readRecord.json",
            "dailyReading.json",
            "chapterReading.json",
            MozhouPreferences.FILE,
            "searchHistory.json",
            "sourceSub.json",
            "txtTocRule.json",
            "httpTTS.json",
            "keyboardAssists.json",
            "dictRule.json",
            "servers.json",
            DirectLinkUpload.ruleFileName,
            ReadBookConfig.configFileName,
            ReadBookConfig.shareConfigFileName,
            ThemeConfig.configFileName,
            BookCover.configFileName,
            "config.xml"
        )
    }

    private fun getNowZipFileName(): String {
        val backupDate = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            .format(Date(System.currentTimeMillis()))
        val deviceName = AppConfig.webDavDeviceName
        return if (deviceName?.isNotBlank() == true) {
            "backup${backupDate}-${deviceName}.zip"
        } else {
            "backup${backupDate}.zip"
        }.normalizeFileName()
    }

    private fun shouldBackup(): Boolean = BackupRetryPolicy.shouldAttempt(
        System.currentTimeMillis(), LocalConfig.lastBackup, LocalConfig.lastBackupAttempt
    )

    fun autoBack(context: Context) {
        if (shouldBackup()) {
            Coroutine.async {
                mutex.withLock {
                    if (shouldBackup()) {
                        LocalConfig.lastBackupAttempt = System.currentTimeMillis()
                        val backupZipFileName = getNowZipFileName()
                        val cloudExists = try {
                            AppWebDav.hasBackUp(backupZipFileName)
                        } catch (e: Exception) {
                            currentCoroutineContext().ensureActive()
                            AppLog.put("检查 WebDAV 备份失败，继续本地备份", e)
                            false
                        }
                        if (!cloudExists) {
                            backup(context, AppConfig.backupPath)
                        } else {
                            LocalConfig.lastBackup = System.currentTimeMillis()
                        }
                    }
                }
            }.onError {
                AppLog.put("自动备份失败\n${it.localizedMessage}")
            }
        }
    }

    suspend fun backupLocked(context: Context, path: String?) {
        mutex.withLock {
            withContext(IO) {
                backup(context, path)
            }
        }
    }

    private suspend fun backup(context: Context, path: String?) {
        LogUtils.d(TAG, "开始备份 path:$path")
        try {
            backupFiles(context, path)
        } finally {
            FileUtils.delete(backupPath)
            FileUtils.delete(zipFilePath)
        }
    }

    private suspend fun backupFiles(context: Context, path: String?) {
        val aes = BackupAES()
        FileUtils.delete(backupPath)
        writeListToJson(appDb.bookDao.all, "bookshelf.json", backupPath)
        writeListToJson(appDb.bookmarkDao.all, "bookmark.json", backupPath)
        writeListToJson(appDb.bookGroupDao.all, "bookGroup.json", backupPath)
        writeListToJson(appDb.bookSourceDao.all, "bookSource.json", backupPath)
        writeListToJson(appDb.rssSourceDao.all, "rssSources.json", backupPath)
        writeListToJson(appDb.rssStarDao.all, "rssStar.json", backupPath)
        writeListToJson(appDb.rssReadRecordDao.getRecords(), "rssReadRecords.json", backupPath)
        writeListToJson(appDb.replaceRuleDao.all, "replaceRule.json", backupPath)
        val (records, days, chapters) = appDb.readRecordDao.readingSnapshot()
        writeListToJson(records, "readRecord.json", backupPath)
        writeListToJson(days, "dailyReading.json", backupPath)
        writeListToJson(chapters, "chapterReading.json", backupPath)
        MozhouPreferences.write(backupPath)
        writeListToJson(appDb.searchKeywordDao.all, "searchHistory.json", backupPath)
        writeListToJson(appDb.ruleSubDao.all, "sourceSub.json", backupPath)
        writeListToJson(appDb.txtTocRuleDao.all, "txtTocRule.json", backupPath)
        writeListToJson(appDb.httpTTSDao.all, "httpTTS.json", backupPath)
        writeListToJson(appDb.keyboardAssistsDao.all, "keyboardAssists.json", backupPath)
        writeListToJson(appDb.dictRuleDao.all, "dictRule.json", backupPath)
        GSON.toJson(appDb.serverDao.all).let { json ->
            aes.runCatching {
                encryptBase64(json)
            }.getOrDefault(json).let {
                FileUtils.createFileIfNotExist(backupPath + File.separator + "servers.json")
                    .writeText(it)
            }
        }
        currentCoroutineContext().ensureActive()
        // Snapshot the font library before serializing configs; names in the backup refer
        // only to font bytes actually present in its private-font archive.
        val backedFonts = if (!BackupConfig.ignoreReadConfig)
            ImportedFontStore.backup(appCtx, File(backupPath, ImportedFontArchive.FILE))
        else null
        val configs = backedFonts?.let { names -> ReadBookConfig.configList.map {
            ImportedFontReferences.forBackup(appCtx, it, names, keepExternal = true)
        } } ?: ReadBookConfig.configList
        GSON.toJson(configs).let {
            FileUtils.createFileIfNotExist(backupPath + File.separator + ReadBookConfig.configFileName)
                .writeText(it)
        }
        val sharedConfig = backedFonts?.let {
            ImportedFontReferences.forBackup(appCtx, ReadBookConfig.shareConfig, it, keepExternal = true)
        } ?: ReadBookConfig.shareConfig
        GSON.toJson(sharedConfig).let {
            FileUtils.createFileIfNotExist(backupPath + File.separator + ReadBookConfig.shareConfigFileName)
                .writeText(it)
        }
        GSON.toJson(ThemeConfig.configList).let {
            FileUtils.createFileIfNotExist(backupPath + File.separator + ThemeConfig.configFileName)
                .writeText(it)
        }
        DirectLinkUpload.getConfig()?.let {
            FileUtils.createFileIfNotExist(backupPath + File.separator + DirectLinkUpload.ruleFileName)
                .writeText(GSON.toJson(it))
        }
        BookCover.getConfig()?.let {
            FileUtils.createFileIfNotExist(backupPath + File.separator + BookCover.configFileName)
                .writeText(GSON.toJson(it))
        }
        currentCoroutineContext().ensureActive()
        appCtx.getSharedPreferences(backupPath, "config")?.let { sp ->
            val edit = sp.edit()
            appCtx.defaultSharedPreferences.all.forEach { (key, value) ->
                if (BackupConfig.keyIsNotIgnore(key)) {
                    when (key) {
                        PreferKey.webDavPassword -> {
                            edit.putString(key, aes.runCatching {
                                encryptBase64(value.toString())
                            }.getOrDefault(value.toString()))
                        }

                        else -> when (value) {
                            is Int -> edit.putInt(key, value)
                            is Boolean -> edit.putBoolean(key, value)
                            is Long -> edit.putLong(key, value)
                            is Float -> edit.putFloat(key, value)
                            is String -> edit.putString(key, value)
                        }
                    }
                }
            }
            edit.commit()
        }
        currentCoroutineContext().ensureActive()
        val zipFileName = getNowZipFileName()
        val paths = arrayListOf(*backupFileNames)
        if (backedFonts != null) {
            val reader = io.legado.app.ui.book.read.ReadingThemes
            reader.backup(File(backupPath, reader.FILE), backedFonts)
            paths.add(reader.FILE)
            paths.add(ImportedFontArchive.FILE)
        }
        if (!BackupConfig.ignoreThemeConfig) {
            val themes = io.legado.app.ui.main.InkThemes
            themes.backup(File(backupPath, themes.fileName))
            paths.add(themes.fileName)
        }
        for (i in 0 until paths.size) {
            paths[i] = backupPath + File.separator + paths[i]
        }
        FileUtils.delete(zipFilePath)
        val backupFileName = if (AppConfig.onlyLatestBackup) {
            "backup.zip"
        } else {
            zipFileName
        }
        if (!ZipUtils.zipFiles(paths, zipFilePath)) {
            throw IOException("创建备份压缩包失败")
        }
        run {
            when {
                path.isNullOrBlank() -> {
                    copyBackup(context.getExternalFilesDir(null)!!, backupFileName)
                }

                path.isContentScheme() -> {
                    copyBackup(context, path.toUri(), backupFileName)
                }

                else -> {
                    copyBackup(File(path), backupFileName)
                }
            }
            val status = context.getSharedPreferences("lake_backup_status", 0)
            status.edit().putLong("localSuccess", System.currentTimeMillis()).remove("upload").apply()
            val upload = try {
                AppWebDav.backUpWebDav(zipFileName)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                AppLog.put("上传备份至webdav失败\n$e", e)
                AppWebDav.BackupUpload.FAILED
            }
            status.edit().putString("upload", upload.name).apply()
            if (upload == AppWebDav.BackupUpload.SUCCESS || upload == AppWebDav.BackupUpload.UNCONFIGURED) {
                LocalConfig.lastBackup = System.currentTimeMillis()
            }
        }
        currentCoroutineContext().ensureActive()
        ReadBookConfig.getAllPicBgStr().map {
            if (it.contains(File.separator)) {
                File(it)
            } else {
                appCtx.externalFiles.getFile("bg", it)
            }
        }.let {
            AppWebDav.upBgs(it.toTypedArray())
        }
    }

    private suspend fun writeListToJson(list: List<Any>, fileName: String, path: String) {
        currentCoroutineContext().ensureActive()
        withContext(IO) {
            if (list.isNotEmpty()) {
                LogUtils.d(TAG, "阅读备份 $fileName 列表大小 ${list.size}")
                val file = FileUtils.createFileIfNotExist(path + File.separator + fileName)
                file.outputStream().buffered().use {
                    GSON.writeToOutputStream(it, list)
                }
                LogUtils.d(TAG, "阅读备份 $fileName 写入大小 ${file.length()}")
            } else {
                LogUtils.d(TAG, "阅读备份 $fileName 列表为空")
            }
        }
    }

    @Throws(Exception::class)
    @Suppress("SameParameterValue")
    private fun copyBackup(context: Context, uri: Uri, fileName: String) {
        val treeDoc = DocumentFile.fromTreeUri(context, uri)
            ?: throw IOException("无法访问备份目录")
        val source = File(zipFilePath)
        val expected = VerifiedBackupCopy.digest(source.inputStream())
        val nonce = UUID.randomUUID().toString()
        val existing = treeDoc.findFile(fileName)
        val stagedName = if (existing == null) fileName else "mozhou-staged-$nonce.zip"
        val staged = treeDoc.createFile("application/zip", stagedName)
            ?: throw IOException("无法创建临时备份")
        var movedOld = false
        var installed = false
        try {
            val output = staged.openOutputStream() ?: throw IOException("无法写入临时备份")
            output.use { target -> source.inputStream().use { it.copyTo(target) } }
            val stagedInput = context.contentResolver.openInputStream(staged.uri)
                ?: throw IOException("无法验证临时备份")
            if (!VerifiedBackupCopy.digest(stagedInput).contentEquals(expected)) {
                throw IOException("临时备份完整性校验失败")
            }
            if (existing == null) {
                // First backup: no previous file is at risk, and providers without rename
                // support can still save it under the requested name.
                if (staged.name != fileName) throw IOException("备份文件名称不匹配")
                return
            }
            run {
                // Only move the previous complete backup after the replacement was read back.
                if (!existing.renameTo("backup-previous-$nonce.zip")) {
                    throw IOException("此目录不支持安全替换备份，已保留旧备份")
                }
                movedOld = true
            }
            if (!staged.renameTo(fileName)) {
                throw IOException("无法提交新备份，已保留旧备份")
            }
            installed = true
            if (staged.name != fileName) throw IOException("备份文件名称不匹配")
            val installedInput = context.contentResolver.openInputStream(staged.uri)
                ?: throw IOException("无法读取新备份")
            if (!VerifiedBackupCopy.digest(installedInput).contentEquals(expected)) {
                throw IOException("新备份完整性校验失败")
            }
            if (movedOld) runCatching { existing.delete() }
        } catch (e: Exception) {
            // Never discard a prior backup on failure even if this provider cannot rename it back.
            runCatching { if (installed || staged.exists()) staged.delete() }
            if (movedOld && runCatching { existing?.renameTo(fileName) }.getOrNull() != true) {
                AppLog.put("无法恢复旧备份名称，旧备份已保留为 backup-previous-$nonce.zip")
            }
            throw e
        }
    }

    @Throws(Exception::class)
    @Suppress("SameParameterValue")
    private fun copyBackup(rootFile: File, fileName: String) {
        VerifiedBackupCopy.replace(File(zipFilePath), File(rootFile, fileName))
    }

    fun clearCache() {
        FileUtils.delete(backupPath)
        FileUtils.delete(zipFilePath)
    }
}
