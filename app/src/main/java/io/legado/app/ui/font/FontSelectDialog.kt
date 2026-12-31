package io.legado.app.ui.font

import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import io.legado.app.ui.main.*
import android.view.View
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import io.legado.app.R
import io.legado.app.base.BaseDialogFragment
import io.legado.app.constant.AppLog
import io.legado.app.constant.PreferKey
import io.legado.app.databinding.DialogFontSelectBinding
import io.legado.app.help.config.AppConfig
import io.legado.app.lib.dialogs.SelectItem
import io.legado.app.lib.permission.Permissions
import io.legado.app.lib.permission.PermissionsCompat
import io.legado.app.lib.theme.primaryColor
import io.legado.app.ui.file.HandleFileContract
import io.legado.app.utils.FileDoc
import io.legado.app.utils.FileUtils
import io.legado.app.utils.RealPathUtil
import io.legado.app.utils.cnCompare
import io.legado.app.utils.dpToPx
import io.legado.app.utils.externalFiles
import io.legado.app.utils.getPrefString
import io.legado.app.utils.isContentScheme
import io.legado.app.utils.list
import io.legado.app.utils.listFileDocs
import io.legado.app.utils.putPrefString
import io.legado.app.utils.setLayout
import io.legado.app.utils.toastOnUi
import io.legado.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.launch
import java.io.File

/**
 * 字体选择对话框
 */
class FontSelectDialog : BaseDialogFragment(R.layout.dialog_font_select),
    FontAdapter.CallBack {
    private val fontRegex = Regex("(?i).*\\.[ot]tf")
    private val binding by viewBinding(DialogFontSelectBinding::bind)
    private val adapter by lazy {
        val curFontPath = callBack?.curFontPath ?: ""
        FontAdapter(requireContext(), curFontPath, this)
    }
    private var showingSystemFonts = false
    private var localCount = 0
    private val selectFontDir = registerForActivityResult(HandleFileContract()) {
        it.uri?.let { uri ->
            showLocalFonts(load = false)
            if (uri.isContentScheme()) {
                putPrefString(PreferKey.fontFolder, uri.toString())
                val doc = DocumentFile.fromTreeUri(requireContext(), uri)
                if (doc != null) {
                    loadFontFiles(FileDoc.fromDocumentFile(doc))
                } else {
                    RealPathUtil.getPath(requireContext(), uri)?.let { path ->
                        loadFontFilesByPermission(path)
                    }
                }
            } else {
                uri.path?.let { path ->
                    putPrefString(PreferKey.fontFolder, path)
                    loadFontFilesByPermission(path)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        inkSheet()
        resizeFonts(if (showingSystemFonts) 3 else adapter.itemCount)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        binding.toolBar.setBackgroundColor(primaryColor)
        binding.toolBar.setTitle(R.string.select_font)
        binding.toolBar.setNavigationIcon(R.drawable.ic_baseline_close)
        binding.toolBar.setNavigationOnClickListener { dismiss() }
        binding.recyclerView.layoutManager = LinearLayoutManager(context)
        binding.recyclerView.adapter = adapter

        inkDialog(view, binding.toolBar)
        binding.recyclerView.inkRows()
        binding.fontHint.inkCard()
        binding.systemFonts.inkAction()
        binding.fontFolder.inkAction(true)
        binding.systemFonts.setOnClickListener {
            if (showingSystemFonts) showLocalFonts() else showSystemFonts()
        }
        binding.fontFolder.setOnClickListener { openFolder() }
        val system = savedInstanceState?.getBoolean("showSystemFonts") ?: (callBack?.curFontPath.isNullOrEmpty() || callBack?.curFontPath == "serif")
        if (system) showSystemFonts() else showLocalFonts()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("showSystemFonts", showingSystemFonts)
        super.onSaveInstanceState(outState)
    }

    private fun showLocalFonts(load: Boolean = true) {
        showingSystemFonts = false
        binding.systemFonts.text = "系统字体"
        binding.systemFontChoices.isVisible = false
        binding.recyclerView.isVisible = true
        binding.fontHint.isVisible = localCount == 0
        binding.toolBar.subtitle = "本地字体 · $localCount 款"
        resizeFonts(localCount)
        if (!load) return
        val fontPath = getPrefString(PreferKey.fontFolder)
        if (fontPath.isNullOrEmpty()) {
            loadFontFiles(null)
        } else {
            if (fontPath.isContentScheme()) {
                val doc = DocumentFile.fromTreeUri(requireContext(), Uri.parse(fontPath))
                if (doc?.canRead() == true) {
                    loadFontFiles(FileDoc.fromDocumentFile(doc))
                } else {
                    loadFontFiles(null)
                }
            } else {
                loadFontFilesByPermission(fontPath)
            }
        }
    }

    private fun resizeFonts(count: Int) {
        if (dialog?.isShowing != true) return
        val height = resources.configuration.screenHeightDp.coerceAtLeast(1)
        setLayout(1f, ((170 + count.coerceIn(1, 8) * 84).toFloat() / height).coerceIn(.32f, .78f))
    }

    /** Keep the system font choices in this window, not an activity dialog behind it. */
    private fun showSystemFonts() {
        showingSystemFonts = true
        binding.systemFonts.text = "本地字体"
        binding.recyclerView.isVisible = false
        binding.fontHint.isVisible = false
        binding.systemFontChoices.isVisible = true
        binding.toolBar.subtitle = "系统字体"
        val currentPath = callBack?.curFontPath
        val selected = when {
            currentPath == "serif" -> 1
            currentPath.isNullOrEmpty() -> AppConfig.systemTypefaces.coerceIn(0, 2)
            else -> -1
        }
        binding.systemFontList.removeAllViews()
        resources.getStringArray(R.array.system_typefaces).forEachIndexed { index, name ->
            val row = TextView(requireContext()).apply {
                text = (if (index == selected) "✓ " else "") + name + "\n山色入墨，湖光照书。 123"
                inkAction(index == selected)
                gravity = Gravity.CENTER_VERTICAL
                setSingleLine(false)
                textSize = 15f
                minHeight = 64.dpToPx()
                setLineSpacing(3.dpToPx().toFloat(), 1f)
                typeface = when (index) {
                    1 -> Typeface.SERIF
                    2 -> Typeface.MONOSPACE
                    else -> Typeface.SANS_SERIF
                }
                setOnClickListener {
                    val host = callBack
                    if (host == null) {
                        toastOnUi("暂时无法应用字体，请重新打开阅读设置")
                    } else {
                        AppConfig.systemTypefaces = index
                        host.selectFont("")
                        dismissAllowingStateLoss()
                    }
                }
            }
            binding.systemFontList.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8.dpToPx() })
        }
        resizeFonts(3)
    }

    private fun openFolder() {
        lifecycleScope.launch {
            val defaultPath = "SD${File.separator}Fonts"
            selectFontDir.launch {
                otherActions = arrayListOf(SelectItem(defaultPath, -1))
            }
        }
    }

    private fun getLocalFonts(): ArrayList<FileDoc> {
        val path = FileUtils.getPath(requireContext().externalFiles, "font")
        return File(path).listFileDocs {
            it.name.matches(fontRegex)
        }
    }

    private fun loadFontFilesByPermission(path: String) {
        PermissionsCompat.Builder()
            .addPermissions(*Permissions.Group.STORAGE)
            .rationale(R.string.tip_perm_request_storage)
            .onGranted {
                loadFontFiles(
                    FileDoc.fromFile(File(path))
                )
            }
            .request()
    }

    private fun loadFontFiles(fileDoc: FileDoc?) {
        execute {
            val fontItems = fileDoc?.list {
                it.name.matches(fontRegex)
            } ?: ArrayList()
            mergeFontItems(fontItems, getLocalFonts())
        }.onSuccess {
            localCount = it.size
            adapter.setItems(it)
            if (!showingSystemFonts) {
                binding.fontHint.isVisible = it.isEmpty()
                binding.toolBar.subtitle = "本地字体 · ${it.size} 款"
                resizeFonts(it.size)
            }
        }.onError {
            AppLog.put("加载字体文件失败\n${it.localizedMessage}", it)
            toastOnUi("getFontFiles:${it.localizedMessage}")
        }
    }

    private fun mergeFontItems(
        items1: ArrayList<FileDoc>,
        items2: ArrayList<FileDoc>
    ): List<FileDoc> {
        val items = ArrayList(items1)
        items2.forEach { item2 ->
            var isInFirst = false
            items1.forEach for1@{ item1 ->
                if (item2.name == item1.name) {
                    isInFirst = true
                    return@for1
                }
            }
            if (!isInFirst) {
                items.add(item2)
            }
        }
        return items.sortedWith { o1, o2 ->
            o1.name.cnCompare(o2.name)
        }
    }

    override fun onFontSelect(docItem: FileDoc) {
        val host = callBack
        if (host == null) {
            toastOnUi("暂时无法应用字体，请重新打开阅读设置")
            return
        }
        host.selectFont(docItem.toString())
        dismissAllowingStateLoss()
    }

    private val callBack: CallBack?
        get() = (parentFragment as? CallBack) ?: (activity as? CallBack)

    interface CallBack {
        fun selectFont(path: String)
        val curFontPath: String
    }
}
