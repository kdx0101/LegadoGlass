package io.legado.app.ui.book.source.manage

import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import io.legado.app.base.BaseActivity
import io.legado.app.databinding.ActivityMainBinding
import io.legado.app.ui.main.Jade
import io.legado.app.ui.main.SourceImportController
import io.legado.app.ui.main.SourceManagerSheet
import io.legado.app.utils.viewbindingdelegate.viewBinding

/**
 * Compatibility entry point used by search and reader dialogs.
 * Hosts the exact same new source manager as the home screen, without inflating
 * the old list/menu or clearing the reader's back stack via MainActivity.
 */
class BookSourceActivity : BaseActivity<ActivityMainBinding>() {
    override val binding by viewBinding(ActivityMainBinding::inflate)
    private val sourceImports = SourceImportController(this)
    private var legacyAction by mutableIntStateOf(0)

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        legacyAction = savedInstanceState?.getInt("legacyAction")
            ?: intent.getIntExtra("sourceAction", 0)
        binding.root.addView(ComposeView(this).apply {
            setContent {
                val colors = if (isSystemInDarkTheme()) darkColorScheme(primary = Jade)
                    else lightColorScheme(primary = Jade)
                MaterialTheme(colorScheme = colors) {
                    SourceManagerSheet(this@BookSourceActivity, sourceImports, standalone = true,
                        legacyAction = legacyAction, onActionConsumed = { legacyAction = 0 }) { finish() }
                }
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        legacyAction = intent.getIntExtra("sourceAction", 0)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("legacyAction", legacyAction)
        super.onSaveInstanceState(outState)
    }

}
