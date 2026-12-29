package io.legado.app.ui.main

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import io.legado.app.ui.association.ImportBookSourceDialog
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.ui.qrcode.QrCodeResult
import io.legado.app.utils.showDialogFragment
import kotlinx.coroutines.launch

/**
 * Activity-owned result handlers shared by both source-manager entry points.
 * Closing the import-method sheet cannot unregister a pending file/QR result.
 */
internal class SourceImportController(private val host: AppCompatActivity) {
    private val fileResult = host.registerForActivityResult(HandleFileContract()) { result ->
        result.uri?.let { previewSourceImport(it.toString()) }
    }
    private val qrResult = host.registerForActivityResult(QrCodeResult()) { result ->
        result?.let { previewSourceImport(it) }
    }

    fun importSourceFile() {
        fileResult.launch({
            mode = HandleFileContract.FILE
            allowExtensions = arrayOf("txt", "json")
        })
    }

    fun scanSourceQr() {
        qrResult.launch(null)
    }

    fun previewSourceImport(input: String) {
        if (input.isBlank()) return
        host.lifecycleScope.launch {
            host.lifecycle.withResumed {
                if (!host.supportFragmentManager.isStateSaved &&
                    host.supportFragmentManager.findFragmentByTag("ImportBookSourceDialog") == null) {
                    host.showDialogFragment(ImportBookSourceDialog(input))
                }
            }
        }
    }
}
