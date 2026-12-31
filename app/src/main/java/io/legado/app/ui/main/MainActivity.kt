@file:Suppress("DEPRECATION")

package io.legado.app.ui.main

import android.os.Bundle
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.entities.BookSource
import io.legado.app.ui.book.changesource.ChangeBookSourceDialog
import io.legado.app.ui.book.info.BookInfoViewModel
import android.text.format.DateUtils
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.core.view.postDelayed
import androidx.lifecycle.lifecycleScope
import io.legado.app.BuildConfig
import io.legado.app.R
import io.legado.app.base.VMBaseActivity
import io.legado.app.constant.AppConst.appInfo
import io.legado.app.constant.EventBus
import io.legado.app.constant.PreferKey
import io.legado.app.databinding.ActivityMainBinding
import io.legado.app.databinding.DialogEditTextBinding
import io.legado.app.help.AppWebDav
import io.legado.app.help.book.BookHelp
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.LocalConfig
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.help.storage.Backup
import io.legado.app.lib.dialogs.alert
import io.legado.app.service.BaseReadAloudService
import io.legado.app.ui.about.CrashLogsDialog
import io.legado.app.utils.observeEvent
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.toastOnUi
import io.legado.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * 主界面
 */
@Suppress("PrivatePropertyName")
class MainActivity : VMBaseActivity<ActivityMainBinding, MainViewModel>(),
    io.legado.app.ui.book.changecover.ChangeCoverDialog.CallBack, ChangeBookSourceDialog.CallBack, io.legado.app.ui.book.read.ReaderAppearanceHost {
    companion object {
        const val OPEN_SOURCE_MANAGER = "io.legado.app.action.OPEN_SOURCE_MANAGER"
        const val OPEN_UPDATE = "io.legado.app.action.OPEN_UPDATE"
        const val OPEN_UPDATE_INSTALL = "io.legado.app.action.OPEN_UPDATE_INSTALL"
    }

    internal var sourceManagerVisible by mutableStateOf(false)
    internal val sourceImports = SourceImportController(this)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == OPEN_SOURCE_MANAGER) sourceManagerVisible = true
        if (intent.action == OPEN_UPDATE) updates.check(true)
        if (intent.action == OPEN_UPDATE_INSTALL) updates.installFromNotification(intent)
    }

    internal val updates by viewModels<UpdateModel>()
    private val shelfSource by viewModels<BookInfoViewModel>()

    override val oldBook: Book? get() = shelfSource.bookData.value

    private var coverBook: String? = null

    internal fun changeShelfCover(book: Book) {
        coverBook = book.bookUrl
        io.legado.app.ui.book.changecover.ChangeCoverDialog(book.name,book.author)
            .show(supportFragmentManager,"shelfCover")
    }

    override fun coverChangeTo(coverUrl: String) {
        coverBook?.let { url -> viewModel.editShelfBook(url) { it.customCoverUrl = coverUrl } }
    }

    fun chooseShelfSource(book: Book) {
        if (supportFragmentManager.isStateSaved || supportFragmentManager.findFragmentByTag("shelf-source") != null) return
        shelfSource.inBookshelf = true
        shelfSource.bookData.value = book
        ChangeBookSourceDialog(book.name, book.author).show(supportFragmentManager, "shelf-source")
    }

    override fun changeTo(source: BookSource, book: Book, toc: List<BookChapter>) {
        if (oldBook != null) shelfSource.changeTo(source, book, toc)
    }


    override val binding by viewBinding(ActivityMainBinding::inflate)
    override val viewModel by viewModels<MainViewModel>()
    private var exitTime = 0L
    private val EXIT_INTERVAL = 2000L
    override fun onActivityCreated(savedInstanceState: Bundle?) {
        coverBook = savedInstanceState?.getString("coverBook")
        sourceManagerVisible = savedInstanceState?.getBoolean("sourceManagerVisible")
            ?: (intent.action == OPEN_SOURCE_MANAGER)
        binding.root.addView(androidx.compose.ui.platform.ComposeView(this).apply { setContent { LakeHome(this@MainActivity) } })
        if (savedInstanceState == null) {
            if (intent.action == OPEN_UPDATE) updates.check(true)
            if (intent.action == OPEN_UPDATE_INSTALL) updates.installFromNotification(intent)
        }
        onBackPressedDispatcher.addCallback(this) {
            if (System.currentTimeMillis() - exitTime > EXIT_INTERVAL) {
                toastOnUi(R.string.double_click_exit)
                exitTime = System.currentTimeMillis()
            } else {
                if (BaseReadAloudService.pause) {
                    finish()
                } else {
                    moveTaskToBack(true)
                }
            }
        }
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        lifecycleScope.launch {
            //隐私协议
            if (!privacyPolicy()) return@launch
            //版本更新
            LocalConfig.versionCode = appInfo.versionCode
            //设置本地密码
            setLocalPassword()
            notifyAppCrash()
            //备份同步
            backupSync()
            //自动更新书籍
            val isAutoRefreshedBook = savedInstanceState?.getBoolean("isAutoRefreshedBook") ?: false
            if (AppConfig.autoRefreshBook && !isAutoRefreshedBook) {
                binding.root.postDelayed(1000) {
                    viewModel.upAllBookToc()
                }
            }
            binding.root.postDelayed(3000) {
                viewModel.postLoad()
            }
        }
    }

    private suspend fun privacyPolicy(): Boolean = suspendCancellableCoroutine sc@{ block ->
        if (LocalConfig.privacyPolicyOk) {
            block.resume(true)
            return@sc
        }
        val privacyPolicy = String(assets.open("privacyPolicy.md").readBytes())
        alert(getString(R.string.privacy_policy), privacyPolicy) {
            positiveButton(R.string.agree) {
                LocalConfig.privacyPolicyOk = true
                block.resume(true)
            }
            negativeButton(R.string.refuse) {
                finish()
                block.resume(false)
            }
        }
    }

    /**
     * 设置本地密码
     */
    private suspend fun setLocalPassword() = suspendCancellableCoroutine sc@{ block ->
        if (LocalConfig.password != null) {
            block.resume(null)
            return@sc
        }
        alert(R.string.set_local_password, R.string.set_local_password_summary) {
            val editTextBinding = DialogEditTextBinding.inflate(layoutInflater).apply {
                editView.hint = "password"
            }
            customView {
                editTextBinding.root
            }
            onDismiss {
                block.resume(null)
            }
            okButton {
                LocalConfig.password = editTextBinding.editView.text.toString()
            }
            cancelButton {
                LocalConfig.password = ""
            }
        }
    }

    private fun notifyAppCrash() {
        if (!LocalConfig.appCrash || BuildConfig.DEBUG) {
            return
        }
        LocalConfig.appCrash = false
        alert(getString(R.string.draw), "检测到阅读发生了崩溃，是否打开崩溃日志以便报告问题？") {
            yesButton {
                showDialogFragment<CrashLogsDialog>()
            }
            noButton()
        }
    }

    /**
     * 备份同步
     */
    private fun backupSync() {
        if (!AppConfig.autoCheckNewBackup) {
            return
        }
        lifecycleScope.launch {
            val lastBackupFile =
                withContext(IO) { AppWebDav.lastBackUp().getOrNull() } ?: return@launch
            if (lastBackupFile.lastModify - LocalConfig.lastBackup > DateUtils.MINUTE_IN_MILLIS) {
                LocalConfig.lastBackup = lastBackupFile.lastModify
                alert(R.string.restore, R.string.webdav_after_local_restore_confirm) {
                    cancelButton()
                    okButton {
                        viewModel.restoreWebDav(lastBackupFile.displayName)
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("coverBook",coverBook)
        outState.putBoolean("sourceManagerVisible", sourceManagerVisible)
        super.onSaveInstanceState(outState)
        if (AppConfig.autoRefreshBook) {
            outState.putBoolean("isAutoRefreshedBook", true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Coroutine.async {
            BookHelp.clearInvalidCache()
        }
        if (!BuildConfig.DEBUG) {
            Backup.autoBack(this)
        }
    }

    override fun observeLiveBus() {
        observeEvent<String>(EventBus.RECREATE) { recreate() }
        observeEvent<String>(PreferKey.threadCount) { viewModel.upPool() }
    }
}
