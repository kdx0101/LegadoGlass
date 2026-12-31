package io.legado.app.ui.font

import android.content.DialogInterface
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import io.legado.app.ui.main.*
import android.view.View
import android.view.ViewGroup
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.legado.app.R
import io.legado.app.base.BaseDialogFragment
import io.legado.app.constant.AppLog
import io.legado.app.constant.PreferKey
import io.legado.app.constant.EventBus
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.utils.postEvent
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 字体选择对话框
 */
class FontSelectDialog : BaseDialogFragment(R.layout.dialog_font_select),
    FontAdapter.CallBack {
    private enum class Role { BODY, TITLE, TIPS }
    private val role: Role
        get() = arguments?.getString("fontRole")?.let { runCatching { Role.valueOf(it) }.getOrNull() } ?: Role.BODY
    private val period: ReadingColorPeriod
        get() = arguments?.getString("fontPeriod")?.let { runCatching { ReadingColorPeriod.valueOf(it) }.getOrNull() }
            ?: ReadingColorPeriod.current()
    private val tipHeader: Boolean?
        get() = when (arguments?.getInt("tipHeader", -1)) { 1 -> true; 0 -> false; else -> null }

    private fun customName(): String = when (role) {
        Role.TITLE -> ReadBookConfig.config.titleCustomFont
        Role.TIPS -> ReadBookConfig.paletteLayout(period).tipAppearance(tipHeader).customFont
        Role.BODY -> ""
    }

    private fun selectedPath(): String = if (role == Role.BODY) callBack?.curFontPath.orEmpty()
        else ImportedFontStore.pathForName(requireContext(), customName())

    private fun selectedSystemIndex(): Int = when (role) {
        Role.BODY -> when (val path = selectedPath()) {
            "serif" -> 1
            "" -> AppConfig.systemTypefaces.coerceIn(0, 2)
            else -> -1
        }
        Role.TITLE -> if (customName().isNotEmpty()) -1 else when (ReadBookConfig.config.titleFace) {
            1 -> 2; 2 -> 1; 3 -> 3; else -> 0
        }
        Role.TIPS -> if (customName().isNotEmpty()) -1 else
            ReadBookConfig.paletteLayout(period).tipAppearance(tipHeader).face.coerceIn(0, 3)
    }

    private val fontRegex = Regex("(?i).*\\.[ot]tf")
    private val binding by viewBinding(DialogFontSelectBinding::bind)
    private val adapter by lazy {
        val curFontPath = selectedPath()
        FontAdapter(requireContext(), curFontPath, this)
    }
    private enum class FontTab { LIBRARY, FOLDER }

    private var tab = FontTab.LIBRARY
    private var localCount = 0
    private var listGeneration = 0
    private var importing = false
    private var pendingRemoval: FileDoc? = null
    private var removingPath: String? = null
    private var swipeHelper: ItemTouchHelper? = null
    private var shouldReturn = false
    private val headerAdapter by lazy { FontHeaderAdapter() }
    private val combinedAdapter by lazy { ConcatAdapter(headerAdapter, adapter) }

    private val importFonts = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importSelectedFonts(uris)
    }
    private val selectFontDir = registerForActivityResult(HandleFileContract()) {
        it.uri?.let { uri ->
            showFolderFonts(load = false)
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
        resizeFonts(adapter.itemCount)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        binding.toolBar.setBackgroundColor(primaryColor)
        binding.toolBar.title = when (role) {
            Role.TITLE -> "选择标题字体"
            Role.TIPS -> when (tipHeader) { true -> "选择页眉字体"; false -> "选择页脚字体"; null -> "选择页眉页脚字体" }
            Role.BODY -> getString(R.string.select_font)
        }
        binding.folderFonts.isVisible = role == Role.BODY
        binding.toolBar.setNavigationIcon(R.drawable.ic_baseline_close)
        binding.toolBar.setNavigationOnClickListener { shouldReturn = true; dismiss() }
        binding.recyclerView.layoutManager = LinearLayoutManager(context)
        binding.recyclerView.adapter = combinedAdapter

        inkDialog(view, binding.toolBar)
        binding.deletePanel.inkCard()
        binding.deleteLabel.setTextColor(InkPalette.text)
        binding.deleteCancel.inkAction()
        binding.deleteConfirm.inkAction(true)
        binding.deleteCancel.setOnClickListener { clearRemoval() }
        binding.deleteConfirm.setOnClickListener { confirmRemoval() }
        binding.importFonts.inkAction(true)
        binding.folderFonts.inkAction()
        binding.fontFolder.inkAction()
        binding.importFonts.setOnClickListener {
            if (!importing) importFonts.launch(arrayOf("*/*"))
        }
        binding.folderFonts.setOnClickListener {
            if (tab == FontTab.FOLDER) showLibrary()
            else {
                showFolderFonts()
                if (getPrefString(PreferKey.fontFolder).isNullOrEmpty()) openFolder()
            }
        }
        binding.fontFolder.setOnClickListener { openFolder() }
        attachSwipeToRemove()
        // Start at the unified library; the folder action reopens the saved source.
        if (role == Role.BODY && savedInstanceState?.getString("fontTab") == FontTab.FOLDER.name) {
            showFolderFonts()
        } else showLibrary()
    }

    override fun onCancel(dialog: DialogInterface) {
        shouldReturn = true
        super.onCancel(dialog)
    }

    override fun onDismiss(dialog: DialogInterface) {
        val returnManager = if (shouldReturn && arguments?.getBoolean("returnTypography") == true && isAdded)
            parentFragmentManager else null
        shouldReturn = false
        super.onDismiss(dialog)
        returnManager?.setFragmentResult(RETURN_TYPOGRAPHY, Bundle())
    }

    override fun onDestroyView() {
        swipeHelper?.attachToRecyclerView(null)
        swipeHelper = null
        binding.recyclerView.adapter = null
        removingPath = null
        importing = false
        super.onDestroyView()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("fontTab", tab.name)
        super.onSaveInstanceState(outState)
    }

    private fun selectTab(target: FontTab) {
        tab = target
        listGeneration++
        clearRemoval()
        binding.folderFonts.text = if (target == FontTab.FOLDER) "‹ 字体库" else "文件夹"
        binding.fontFolder.isVisible = target == FontTab.FOLDER
        binding.importFonts.isEnabled = !importing
        binding.importFonts.text = if (importing) "正在导入…" else "＋ 导入字体"
        localCount = 0
        adapter.setItems(emptyList())
        headerAdapter.notifyItemChanged(0)
        binding.recyclerView.scrollToPosition(0)
        resizeFonts(0)
    }

    private fun showLibrary() {
        selectTab(FontTab.LIBRARY)
        binding.toolBar.subtitle = "字体库"
        reloadImportedFonts()
    }

    private fun reloadImportedFonts() {
        val generation = ++listGeneration
        val ctx = requireContext().applicationContext
        val selected = selectedPath()
        execute(scope = viewLifecycleOwner.lifecycleScope) {
            val recent = ImportedFontStore.recent(ctx)
            ImportedFontStore.list(ctx).sortedWith { a, b ->
                fun rank(item: FileDoc): Int = if (item.toString() == selected) -1
                    else recent.indexOf(item.name).takeIf { it >= 0 } ?: Int.MAX_VALUE
                val order = rank(a).compareTo(rank(b))
                if (order == 0) a.name.cnCompare(b.name) else order
            }
        }.onSuccess {
            if (tab != FontTab.LIBRARY || generation != listGeneration) return@onSuccess
            localCount = it.size
            adapter.setItems(it)
            headerAdapter.notifyItemChanged(0)
            binding.toolBar.subtitle = "已导入 · ${it.size} 款"
            resizeFonts(it.size)
        }.onError {
            AppLog.put("读取导入字体失败", it)
            toastOnUi("读取导入字体失败")
        }
    }

    private fun importSelectedFonts(uris: List<Uri>) {
        if (importing || view == null) return
        importing = true
        showLibrary()
        val ctx = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val counts = withContext(Dispatchers.IO) {
                    var success = 0
                    var failure = 0
                    for (uri in uris.distinct()) {
                        ensureActive()
                        try {
                            ImportedFontStore.importFont(ctx, uri)
                            success++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failure++
                            AppLog.put("导入字体失败", e)
                        }
                    }
                    success to failure
                }
                toastOnUi("已导入 ${counts.first} 款字体" +
                    if (counts.second > 0) "，${counts.second} 款失败（需有效 TTF/OTF，单文件不超过 64 MB）" else "")
            } finally {
                importing = false
                if (isActive && view != null && tab == FontTab.LIBRARY) {
                    binding.importFonts.isEnabled = true
                    binding.importFonts.text = "＋ 导入字体"
                    reloadImportedFonts()
                }
            }
        }
    }

    private fun showFolderFonts(load: Boolean = true) {
        selectTab(FontTab.FOLDER)
        binding.toolBar.subtitle = "文件夹字体"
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

    private fun attachSwipeToRemove() {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        swipeHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            override fun getSwipeDirs(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
                if (viewHolder.bindingAdapter !== adapter) return 0
                val item = adapter.getItem(viewHolder.bindingAdapterPosition)
                return if (tab == FontTab.LIBRARY && item != null &&
                    ImportedFontStore.owns(requireContext(), item.toString())) ItemTouchHelper.LEFT else 0
            }

            override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder): Boolean = false

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                if (viewHolder.bindingAdapter !== adapter) return
                val position = viewHolder.bindingAdapterPosition
                val item = adapter.getItem(position)
                if (position != RecyclerView.NO_POSITION) adapter.notifyItemChanged(position)
                if (item != null) requestRemoval(item)
            }

            override fun onChildDraw(c: Canvas, recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder, dX: Float, dY: Float,
                actionState: Int, isCurrentlyActive: Boolean) {
                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && dX < 0f) {
                    val row = viewHolder.itemView
                    paint.color = if (AppConfig.isEInkMode) Color.BLACK else 0xffa54c4c.toInt()
                    val left = (row.right + dX).coerceAtLeast(row.left.toFloat())
                    c.drawRoundRect(left, row.top.toFloat(), row.right.toFloat(),
                        row.bottom.toFloat(), 12.dpToPx().toFloat(), 12.dpToPx().toFloat(), paint)
                    if (-dX >= 60.dpToPx()) {
                        paint.color = Color.WHITE
                        paint.textAlign = Paint.Align.CENTER
                        paint.textSize = 14 * resources.displayMetrics.scaledDensity
                        c.drawText("移除", row.right - 36.dpToPx().toFloat(),
                            (row.top + row.bottom) / 2f - (paint.ascent() + paint.descent()) / 2, paint)
                    }
                }
                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            }
        }).also { it.attachToRecyclerView(binding.recyclerView) }
    }

    override fun onFontRemove(docItem: FileDoc): Boolean {
        if (tab != FontTab.LIBRARY) return false
        requestRemoval(docItem)
        return true
    }

    private fun clearRemoval() {
        pendingRemoval = null
        binding.deletePanel.isVisible = false
    }

    private fun fontInUse(item: FileDoc): Boolean {
        val active = ReadBookConfig.config
        return item.toString() == ReadBookConfig.textFont || item.toString() == selectedPath() ||
            item.name == active.titleCustomFont ||
            item.name == active.tipAppearance(true).customFont ||
            item.name == active.tipAppearance(false).customFont
    }

    private fun requestRemoval(item: FileDoc) {
        if (tab != FontTab.LIBRARY || removingPath != null || !ImportedFontStore.owns(requireContext(), item.toString())) return
        if (fontInUse(item)) {
            toastOnUi("该字体正在使用，请先切换其他字体")
            return
        }
        pendingRemoval = item
        binding.deleteLabel.text = "移除 ${item.name}？仅删除墨舟副本，使用该字体的其他主题将回退至原有字体设置。"
        binding.deletePanel.isVisible = true
        resizeFonts((localCount + 1).coerceAtLeast(2))
    }

    private fun confirmRemoval() {
        val item = pendingRemoval ?: return
        clearRemoval()
        if (tab != FontTab.LIBRARY || fontInUse(item)) return
        val ctx = requireContext().applicationContext
        removingPath = item.toString()
        execute(scope = viewLifecycleOwner.lifecycleScope) {
            ImportedFontStore.remove(ctx, item.toString())
        }.onSuccess {
            removingPath = null
            toastOnUi(if (it) "已移除字体，原文件不受影响" else "移除失败")
            if (tab == FontTab.LIBRARY) reloadImportedFonts()
        }.onError {
            removingPath = null
            toastOnUi("移除字体失败")
        }
    }

    private fun resizeFonts(count: Int) {
        if (dialog?.isShowing != true) return
        val height = resources.configuration.screenHeightDp.coerceAtLeast(1)
        val fixed = if (tab == FontTab.LIBRARY) 320 else 220
        setLayout(1f, ((fixed + count.coerceIn(1, 8) * 84).toFloat() / height).coerceIn(.48f, .84f))
    }

    private class HeaderHolder(val column: LinearLayout) : RecyclerView.ViewHolder(column)

    /** One scrolling list: compact system choices first, imported previews immediately below. */
    private inner class FontHeaderAdapter : RecyclerView.Adapter<HeaderHolder>() {
        override fun getItemCount() = 1
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HeaderHolder {
            return HeaderHolder(LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                setPadding(14.dpToPx(), 2.dpToPx(), 14.dpToPx(), 2.dpToPx())
            })
        }

        override fun onBindViewHolder(holder: HeaderHolder, position: Int) = holder.column.run {
            removeAllViews()
            fun heading(text: String, description: String = "") {
                addView(TextView(context).apply {
                    this.text = text
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(InkPalette.text)
                    setPadding(4.dpToPx(), 9.dpToPx(), 4.dpToPx(), 5.dpToPx())
                })
                if (description.isNotEmpty()) addView(TextView(context).apply {
                    this.text = description
                    textSize = 12f
                    setTextColor(InkPalette.text)
                    alpha = .76f
                    setPadding(4.dpToPx(), 0, 4.dpToPx(), 5.dpToPx())
                })
            }
            if (tab == FontTab.FOLDER) {
                heading("文件夹字体 · $localCount 款", "只读取文件夹中的字体，不会删除原文件。")
                return@run
            }
            heading("系统字体")
            val selected = selectedSystemIndex()
            val names = if (role == Role.BODY) resources.getStringArray(R.array.system_typefaces).toList()
                else listOf("跟随正文", "系统无衬线", "系统衬线", "系统等宽")
            names.indices.chunked(2).forEach { indices ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                indices.forEachIndexed { column, index ->
                    val choice = TextView(context).apply {
                        text = (if (index == selected) "✓ " else "") + names[index] + "\n山色入墨 123"
                        inkAction(index == selected)
                        gravity = Gravity.CENTER
                        setSingleLine(false)
                        textSize = 14f
                        minHeight = 56.dpToPx()
                        typeface = if (role == Role.BODY) when (index) {
                            1 -> Typeface.SERIF
                            2 -> Typeface.MONOSPACE
                            else -> Typeface.SANS_SERIF
                        } else when (index) {
                            0 -> io.legado.app.ui.book.read.page.provider.ChapterProvider.typeface
                            2 -> Typeface.SERIF
                            3 -> Typeface.MONOSPACE
                            else -> Typeface.SANS_SERIF
                        }
                        setOnClickListener { applySystem(index) }
                    }
                    row.addView(choice, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (column > 0) marginStart = 8.dpToPx()
                    })
                }
                if (indices.size == 1) row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 6.dpToPx()
                })
            }
            heading("已导入 · $localCount 款", if (localCount == 0)
                "支持 TTF / OTF 多选导入" else "最近使用优先 · 左滑移除副本，原文件不受影响")
        }
    }

    private fun applySystem(index: Int) {
        if (role == Role.BODY) {
            val host = callBack
            if (host == null) {
                toastOnUi("暂时无法应用字体，请重新打开阅读设置")
                return
            }
            AppConfig.systemTypefaces = index
            host.selectFont("")
        } else {
            when (role) {
                Role.TITLE -> {
                    ReadBookConfig.config.titleCustomFont = ""
                    ReadBookConfig.config.titleFace = when (index) { 1 -> 2; 2 -> 1; 3 -> 3; else -> 0 }
                }
                Role.TIPS -> {
                    val config = ReadBookConfig.paletteLayout(period)
                    config.writeTipAppearance(tipHeader, config.tipAppearance(tipHeader).copy(face = index, customFont = ""))
                }
                Role.BODY -> Unit
            }
            saveAuxiliary()
        }
        shouldReturn = true
        dismissAllowingStateLoss()
    }

    private fun saveAuxiliary() {
        if (role == Role.TIPS) {
            ReadBookConfig.savePalette(period)
            if (ReadBookConfig.paletteEditAffectsReader(period, sharedLayoutEdit = true)) {
                postEvent(EventBus.UP_CONFIG, arrayListOf(2, 10, 5, 6))
            }
            // Parent needs to refresh the sheet even when the live reader was unaffected.
            parentFragmentManager.setFragmentResult(TIP_FONT_CHANGED, Bundle())
        } else {
            ReadBookConfig.save()
            postEvent(EventBus.UP_CONFIG, arrayListOf(8, 2, 10, 5, 9, 11))
        }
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
            !it.isDir && it.name.matches(fontRegex)
        }
    }

    private fun loadFontFilesByPermission(path: String) {
        val generation = listGeneration
        PermissionsCompat.Builder()
            .addPermissions(*Permissions.Group.STORAGE)
            .rationale(R.string.tip_perm_request_storage)
            .onGranted {
                if (tab != FontTab.FOLDER || generation != listGeneration) return@onGranted
                loadFontFiles(
                    FileDoc.fromFile(File(path))
                )
            }
            .request()
    }

    private fun loadFontFiles(fileDoc: FileDoc?) {
        val generation = ++listGeneration
        execute(scope = viewLifecycleOwner.lifecycleScope) {
            val fontItems = fileDoc?.list {
                it.name.matches(fontRegex)
            } ?: ArrayList()
            mergeFontItems(fontItems, getLocalFonts())
        }.onSuccess {
            if (tab != FontTab.FOLDER || generation != listGeneration) return@onSuccess
            localCount = it.size
            adapter.setItems(it)
            headerAdapter.notifyItemChanged(0)
            binding.toolBar.subtitle = "文件夹字体 · ${it.size} 款"
            resizeFonts(it.size)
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
        if (docItem.toString() == removingPath ||
            (tab == FontTab.LIBRARY && docItem.asFile()?.isFile != true)) {
            toastOnUi("字体已移除或正在移除")
            return
        }
        if (role != Role.BODY) {
            if (!ImportedFontStore.owns(requireContext(), docItem.toString())) return
            when (role) {
                Role.TITLE -> ReadBookConfig.config.titleCustomFont = docItem.name
                Role.TIPS -> {
                    val config = ReadBookConfig.paletteLayout(period)
                    config.writeTipAppearance(tipHeader, config.tipAppearance(tipHeader).copy(customFont = docItem.name))
                }
                Role.BODY -> Unit
            }
            saveAuxiliary()
        } else {
            val host = callBack
            if (host == null) {
                toastOnUi("暂时无法应用字体，请重新打开阅读设置")
                return
            }
            host.selectFont(docItem.toString())
        }
        if (tab == FontTab.LIBRARY) ImportedFontStore.recordRecent(requireContext(), docItem.name)
        shouldReturn = true
        dismissAllowingStateLoss()
    }

    private val callBack: CallBack?
        get() = (parentFragment as? CallBack) ?: (activity as? CallBack)

    companion object {
        const val TIP_FONT_CHANGED = "tipFontChanged"
        const val RETURN_TYPOGRAPHY = "fontReturnTypography"

        fun forBody() = FontSelectDialog().apply {
            arguments = Bundle().apply { putBoolean("returnTypography", true) }
        }

        fun forTitle() = FontSelectDialog().apply {
            arguments = Bundle().apply { putString("fontRole", Role.TITLE.name); putBoolean("returnTypography", true) }
        }

        fun forTips(period: ReadingColorPeriod, header: Boolean?) = FontSelectDialog().apply {
            arguments = Bundle().apply {
                putString("fontRole", Role.TIPS.name)
                putString("fontPeriod", period.name)
                putInt("tipHeader", when (header) { true -> 1; false -> 0; null -> -1 })
            }
        }
    }

    interface CallBack {
        fun selectFont(path: String)
        val curFontPath: String
    }
}
