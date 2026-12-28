package io.legado.app.ui.book.read.config

import android.annotation.SuppressLint
import android.content.DialogInterface
import android.content.SharedPreferences
import android.os.Bundle
import android.widget.TextView
import io.legado.app.ui.main.dp
import io.legado.app.ui.main.inkAction
import android.view.Gravity
import io.legado.app.ui.main.inkSurface
import io.legado.app.ui.main.inkHeader
import io.legado.app.ui.main.inkBottom
import io.legado.app.ui.main.inkRows
import android.view.LayoutInflater
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import androidx.preference.Preference
import io.legado.app.R
import io.legado.app.base.BasePrefDialogFragment
import io.legado.app.constant.EventBus
import io.legado.app.constant.PreferKey
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.lib.prefs.fragment.PreferenceFragment
import io.legado.app.lib.theme.bottomBackground
import io.legado.app.lib.theme.primaryColor
import io.legado.app.model.ReadBook
import io.legado.app.ui.book.read.ReadBookActivity
import io.legado.app.ui.book.read.page.provider.ChapterProvider
import io.legado.app.ui.widget.number.NumberPickerDialog
import io.legado.app.utils.canvasrecorder.CanvasRecorderFactory
import io.legado.app.utils.dpToPx
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.postEvent
import io.legado.app.utils.removePref
import io.legado.app.utils.setEdgeEffectColor

class MoreConfigDialog : BasePrefDialogFragment() {
    private val readPreferTag = "readPreferenceFragment"

    override fun onStart() {
        super.onStart()
        dialog?.window?.run {
            inkBottom()
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, minOf(590.dpToPx(), (resources.displayMetrics.heightPixels * .74f).toInt()))
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        (activity as? ReadBookActivity)?.let { it.bottomDialog++ }
        val view = LinearLayout(context)
        view.orientation = LinearLayout.VERTICAL
        view.inkSurface(26)
        view.addView(requireContext().inkHeader("阅读偏好") { dismiss() })
        view.id = R.id.tag1
        container?.addView(view)
        return view
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        var preferenceFragment = childFragmentManager.findFragmentByTag(readPreferTag)
        if (preferenceFragment == null) preferenceFragment = ReadPreferenceFragment()
        childFragmentManager.beginTransaction()
            .replace(view.id, preferenceFragment, readPreferTag)
            .commit()
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        (activity as? ReadBookActivity)?.let { it.bottomDialog-- }
    }

    class ReadPreferenceFragment : PreferenceFragment(),
        SharedPreferences.OnSharedPreferenceChangeListener {

        private var section = 0
        private val slopSquare by lazy { ViewConfiguration.get(requireContext()).scaledTouchSlop }

        @SuppressLint("RestrictedApi")
        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            addPreferencesFromResource(R.xml.pref_config_read)
            upPreferenceSummary(PreferKey.pageTouchSlop, slopSquare.toString())
            if (!CanvasRecorderFactory.isSupport) {
                removePref(PreferKey.optimizeRender)
                preferenceScreen.removePreferenceRecursively(PreferKey.optimizeRender)
            }
            section = savedInstanceState?.getInt("section") ?: 0
            filterOptions(section)
        }

        private fun filterOptions(index: Int) {
            for (i in 0 until preferenceScreen.preferenceCount) {
                val pref = preferenceScreen.getPreference(i)
                val group = when (pref.key) {
                    "screenOrientation", "keep_light", PreferKey.statusBarProtection, "hideStatusBar", "hideNavigationBar",
                    "paddingDisplayCutouts", "doubleHorizontalPage", "showBrightnessView" -> 0
                    "readBodyToLh", "useZhLayout", "textFullJustify", "textBottomJustify",
                    "showReadTitleAddition", "readBarStyleFollowPage", "optimizeRender" -> 1
                    "progressBarBehavior", "mouseWheelPage", "volumeKeyPage", "volumeKeyPageOnPlay",
                    "keyPageOnLongPress", "pageTouchSlop", "customPageKey", "noAnimScrollPage" -> 2
                    else -> 3
                }
                pref.isVisible = group == index
            }
        }

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            super.onViewCreated(view, savedInstanceState)
            listView.itemAnimator = null
            listView.setEdgeEffectColor(primaryColor)
            setDivider(null)
            listView.inkRows()
            val host = requireParentFragment().requireView() as LinearLayout
            val bar = LinearLayout(requireContext()).apply {
                setPadding(context.dp(12), context.dp(3), context.dp(12), context.dp(8))
            }
            host.addView(bar, 1)
            val labels = listOf("显示与屏幕", "正文与排版", "翻页与动画", "手势与按键")
            val buttons = labels.map { label ->
                TextView(requireContext()).apply {
                    text = label
                    textSize = 13f
                    maxLines = 1
                    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        this, 10, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP
                    )
                    bar.addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply {
                        marginStart = context.dp(2)
                        marginEnd = context.dp(2)
                    })
                }
            }
            fun select(index: Int) {
                buttons.forEachIndexed { i, b ->
                    b.isSelected = i == index
                    b.inkAction(b.isSelected)
                    b.setPadding(0, 0, 0, 0)
                }
                if (index != section) {
                    section = index
                    filterOptions(index)
                    (listView.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager)
                        ?.scrollToPositionWithOffset(0, 0)
                }
            }
            buttons.forEachIndexed { i, b -> b.setOnClickListener { select(i) } }
            select(section)
        }

        override fun onSaveInstanceState(outState: Bundle) {
            outState.putInt("section", section)
            super.onSaveInstanceState(outState)
        }

        override fun onResume() {
            super.onResume()
            preferenceManager
                .sharedPreferences
                ?.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onPause() {
            preferenceManager
                .sharedPreferences
                ?.unregisterOnSharedPreferenceChangeListener(this)
            super.onPause()
        }

        override fun onSharedPreferenceChanged(
            sharedPreferences: SharedPreferences?,
            key: String?
        ) {
            when (key) {
                PreferKey.readBodyToLh -> activity?.recreate()
                PreferKey.statusBarProtection -> postEvent(EventBus.UP_CONFIG, arrayListOf(0))
                PreferKey.hideStatusBar -> {
                    ReadBookConfig.hideStatusBar = getPrefBoolean(PreferKey.hideStatusBar)
                    postEvent(EventBus.UP_CONFIG, arrayListOf(0, 2))
                }

                PreferKey.hideNavigationBar -> {
                    ReadBookConfig.hideNavigationBar = getPrefBoolean(PreferKey.hideNavigationBar)
                    postEvent(EventBus.UP_CONFIG, arrayListOf(0, 2))
                }

                PreferKey.keepLight -> postEvent(key, true)
                PreferKey.textSelectAble -> postEvent(key, getPrefBoolean(key))
                PreferKey.screenOrientation -> {
                    (activity as? ReadBookActivity)?.setOrientation()
                }

                PreferKey.textFullJustify,
                PreferKey.textBottomJustify,
                PreferKey.useZhLayout -> {
                    postEvent(EventBus.UP_CONFIG, arrayListOf(5))
                }

                PreferKey.showBrightnessView -> {
                    postEvent(PreferKey.showBrightnessView, "")
                }

                PreferKey.expandTextMenu -> {
                    (activity as? ReadBookActivity)?.textActionMenu?.upMenu()
                }

                PreferKey.doublePageHorizontal -> {
                    ChapterProvider.upLayout()
                    if (activity is ReadBookActivity) ReadBook.loadContent(false)
                }

                PreferKey.showReadTitleAddition,
                PreferKey.readBarStyleFollowPage -> {
                    postEvent(EventBus.UPDATE_READ_ACTION_BAR, true)
                }

                PreferKey.progressBarBehavior -> {
                    postEvent(EventBus.UP_SEEK_BAR, true)
                }

                PreferKey.noAnimScrollPage -> {
                    ReadBook.callBack?.upPageAnim()
                }

                PreferKey.optimizeRender -> {
                    ChapterProvider.upStyle()
                    ReadBook.callBack?.upPageAnim(true)
                    ReadBook.loadContent(false)
                }

                PreferKey.paddingDisplayCutouts -> {
                    postEvent(EventBus.UP_CONFIG, arrayListOf(2))
                }
            }
        }

        override fun onPreferenceTreeClick(preference: Preference): Boolean {
            when (preference.key) {
                "customPageKey" -> PageKeyDialog(requireContext()).show()
                "clickRegionalConfig" -> {
                    ClickActionConfigDialog().show(parentFragmentManager, "readerClickRegions")
                }

                PreferKey.pageTouchSlop -> {
                    NumberPickerDialog(requireContext())
                        .setTitle(getString(R.string.page_touch_slop_dialog_title))
                        .setMaxValue(9999)
                        .setMinValue(0)
                        .setValue(AppConfig.pageTouchSlop)
                        .show {
                            AppConfig.pageTouchSlop = it
                            postEvent(EventBus.UP_CONFIG, arrayListOf(4))
                        }
                }
            }
            return super.onPreferenceTreeClick(preference)
        }

        @Suppress("SameParameterValue")
        private fun upPreferenceSummary(preferenceKey: String, value: String?) {
            val preference = findPreference<Preference>(preferenceKey) ?: return
            when (preferenceKey) {
                PreferKey.pageTouchSlop -> preference.summary =
                    getString(R.string.page_touch_slop_summary, value)
            }
        }

    }
}
