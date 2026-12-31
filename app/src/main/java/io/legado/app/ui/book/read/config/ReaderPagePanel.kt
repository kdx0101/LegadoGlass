package io.legado.app.ui.book.read.config

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.ui.book.read.*
import io.legado.app.ui.main.*
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import io.legado.app.R
import io.legado.app.base.BaseDialogFragment
import io.legado.app.constant.EventBus
import io.legado.app.utils.postEvent
import io.legado.app.utils.setLayout
import kotlin.math.roundToInt

abstract class ReaderPagePanel : BaseDialogFragment(R.layout.dialog_reader_page_panel) {
    protected abstract val panelTitle: String
    protected abstract val sections: List<String>
    protected open val initialSection: Int = 0
    private var revision by mutableIntStateOf(0)

    protected fun update(vararg flags: Int) {
        revision++
        if (flags.isNotEmpty()) postEvent(EventBus.UP_CONFIG, ArrayList(flags.toList()))
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.run {
            inkBottom()
            setDimAmount(.06f)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private var returnRequested = false

    /** Only a top-level child launched from the reader typography sheet can return there. */
    internal fun returnToTypographyOnDismiss() = apply {
        arguments = Bundle(arguments ?: Bundle()).apply { putBoolean("returnTypography", true) }
    }

    override fun onCancel(dialog: android.content.DialogInterface) {
        returnRequested = true
        super.onCancel(dialog)
    }

    private fun done() {
        returnRequested = true
        dismiss()
    }

    override fun onDismiss(dialog: android.content.DialogInterface) {
        // DialogFragment can also dismiss on view destruction. Only intentional completion
        // or cancellation may reopen the parent, not configuration changes or teardown.
        val returnManager = if (returnRequested && arguments?.getBoolean("returnTypography") == true && isAdded)
            parentFragmentManager else null
        returnRequested = false
        super.onDismiss(dialog)
        ReadBookConfig.save()
        returnManager?.setFragmentResult(io.legado.app.ui.font.FontSelectDialog.RETURN_TYPOGRAPHY, Bundle())
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        view.background = null
        view.clipToOutline = false
        (view as ComposeView).setContent {
            var tab by rememberSaveable { mutableIntStateOf(initialSection.coerceIn(sections.indices)) }
            val tabStates = rememberSaveableStateHolder()
            val night = isSystemInDarkTheme()
            val colors = if (night) darkColorScheme(primary = Jade, onSurface = Ink)
                else lightColorScheme(primary = Jade, onSurface = Ink)
            MaterialTheme(colorScheme = colors) {
                CompositionLocalProvider(LocalContentColor provides Ink) {
                    InkPanel(night, Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()
                            .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * .74f)
                            .padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Box(Modifier.align(Alignment.CenterHorizontally).size(34.dp, 4.dp)
                                .background(Ink.copy(.16f), CircleShape))
                            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(panelTitle, Modifier.weight(1f), fontSize = 21.sp, fontWeight = FontWeight.Bold,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                InkDoneButton(::done, lightweight = true)
                            }
                            Spacer(Modifier.height(10.dp))
                            ReaderTabs(sections, tab, Modifier.fillMaxWidth()) { tab = it }
                            tabStates.SaveableStateProvider(tab) {
                                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                                    .padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Controls(tab, revision)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    protected abstract fun Controls(tab: Int, revision: Int)
}

@Composable
internal fun PageMeasure(label: String, value: Int, max: Int, min: Int = 0, write: (Int) -> Unit) {
    var draft by remember(value) { mutableIntStateOf(value) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp)
        IconButton({ write(draft - 1) }, enabled = draft > min) { AdjustGlyph("−") }
        InkSlider((draft - min).toFloat(), max - min, Modifier.weight(1f),
            change = { draft = it.roundToInt() + min }) { write(draft) }
        IconButton({ write(draft + 1) }, enabled = draft < max) { AdjustGlyph("+") }
        Text("$draft", Modifier.width(34.dp), color = Jade, textAlign = TextAlign.End, fontSize = 14.sp)
    }
}
