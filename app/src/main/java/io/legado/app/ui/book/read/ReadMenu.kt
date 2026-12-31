package io.legado.app.ui.book.read

import io.legado.app.ui.main.inkMenu
import android.annotation.SuppressLint
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import android.content.Context
import io.legado.app.ui.main.InkPanel
import io.legado.app.ui.main.frost
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
import android.view.animation.Animation
import android.widget.FrameLayout
import android.widget.SeekBar
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isGone
import androidx.core.view.isVisible
import io.legado.app.R
import io.legado.app.constant.PreferKey
import io.legado.app.databinding.ViewReadMenuBinding
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.config.ReadingColorPeriod
import io.legado.app.help.config.ThemeConfig
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.help.source.getSourceType
import io.legado.app.lib.dialogs.alert
import io.legado.app.lib.theme.Selector
import io.legado.app.lib.theme.accentColor
import io.legado.app.lib.theme.bottomBackground
import io.legado.app.lib.theme.buttonDisabledColor
import io.legado.app.lib.theme.getPrimaryTextColor
import io.legado.app.lib.theme.primaryColor
import io.legado.app.lib.theme.primaryTextColor
import io.legado.app.model.ReadBook
import io.legado.app.ui.browser.WebViewActivity
import io.legado.app.ui.widget.seekbar.SeekBarChangeListener
import io.legado.app.utils.ColorUtils
import io.legado.app.utils.ConstraintModify
import io.legado.app.utils.activity
import io.legado.app.utils.applyNavigationBarPadding
import io.legado.app.utils.dpToPx
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.gone
import io.legado.app.utils.invisible
import io.legado.app.utils.loadAnimation
import io.legado.app.utils.modifyBegin
import io.legado.app.utils.openUrl
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.startActivity
import io.legado.app.utils.visible
import splitties.views.onClick
import splitties.views.onLongClick

/**
 * 阅读界面菜单
 */
class ReadMenu @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    var canShowMenu: Boolean = false
    private val callBack: CallBack get() = activity as CallBack
    private val binding = ViewReadMenuBinding.inflate(LayoutInflater.from(context), this, true)
    private var confirmSkipToChapter: Boolean = false
    private var isMenuOutAnimating = false
    private val menuTopIn: Animation by lazy {
        loadAnimation(context, R.anim.anim_readbook_top_in)
    }
    private val menuTopOut: Animation by lazy {
        loadAnimation(context, R.anim.anim_readbook_top_out)
    }
    private val menuBottomIn: Animation by lazy {
        loadAnimation(context, R.anim.anim_readbook_bottom_in)
    }
    private val menuBottomOut: Animation by lazy {
        loadAnimation(context, R.anim.anim_readbook_bottom_out)
    }
    private val immersiveMenu: Boolean
        get() = AppConfig.readBarStyleFollowPage && ReadBookConfig.durConfig.curBgType() == 0
    private var bgColor: Int = if (immersiveMenu) {
        kotlin.runCatching {
            Color.parseColor(ReadBookConfig.durConfig.curBgStr())
        }.getOrDefault(context.bottomBackground)
    } else {
        context.bottomBackground
    }
    private var textColor: Int = if (immersiveMenu) {
        ReadBookConfig.textColor
    } else {
        context.getPrimaryTextColor(ColorUtils.isColorLight(bgColor))
    }

    private var bottomBackgroundList: ColorStateList = Selector.colorBuild()
        .setDefaultColor(bgColor)
        .setPressedColor(ColorUtils.darkenColor(bgColor))
        .create()
    private var onMenuOutEnd: (() -> Unit)? = null
    private val showBrightnessView
        get() = context.getPrefBoolean(
            PreferKey.showBrightnessView,
            true
        )
    private val sourceMenu by lazy {
        PopupMenu(context, binding.tvSourceAction).apply {
            inflate(R.menu.book_read_source)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    R.id.menu_login -> callBack.showLogin()
                    R.id.menu_chapter_pay -> callBack.payAction()
                    R.id.menu_edit_source -> callBack.openSourceEditActivity()
                    R.id.menu_disable_source -> callBack.disableSource()
                }
                true
            }
        }
    }
    private val menuInListener = object : Animation.AnimationListener {
        override fun onAnimationStart(animation: Animation) {
            binding.tvSourceAction.text =
                ReadBook.bookSource?.bookSourceName ?: context.getString(R.string.book_source)
            binding.tvSourceAction.isGone = ReadBook.isLocalBook
            callBack.upSystemUiVisibility()
            binding.llBrightness.gone()
        }

        @SuppressLint("RtlHardcoded")
        override fun onAnimationEnd(animation: Animation) {
            binding.vwMenuBg.setOnClickListener { dismissOptionsOrMenu() }
            callBack.upSystemUiVisibility()

        }

        override fun onAnimationRepeat(animation: Animation) = Unit
    }
    private val menuOutListener = object : Animation.AnimationListener {
        override fun onAnimationStart(animation: Animation) {
            isMenuOutAnimating = true
            binding.vwMenuBg.setOnClickListener(null)
        }

        override fun onAnimationEnd(animation: Animation) {
            this@ReadMenu.invisible()
            binding.readerHeader.invisible()
            binding.bottomMenu.invisible()
            canShowMenu = false
            isMenuOutAnimating = false
            val completed = onMenuOutEnd
            onMenuOutEnd = null
            completed?.invoke()
            callBack.upSystemUiVisibility()
        }

        override fun onAnimationRepeat(animation: Animation) = Unit
    }

    private val optionsSheet = androidx.compose.runtime.mutableStateOf<ReadingOptionGrid?>(null)

    internal fun showOptionGrid(title: String, items: List<android.view.MenuItem>, select: (android.view.MenuItem) -> Unit) {
        optionsSheet.value = ReadingOptionGrid(title, items, select)
    }

    internal fun openOriginal() { binding.tvChapterName.performClick() }
    internal fun openSourceTools() { binding.tvSourceAction.performClick() }

    // Reuse the original menu and its callbacks for inline reader tools.
    internal fun sourceToolsItems(): List<android.view.MenuItem> {
        if (ReadBook.isLocalBook) return emptyList()
        val options = sourceMenu.menu
        val canLogin = !ReadBook.bookSource?.loginUrl.isNullOrEmpty()
        options.findItem(R.id.menu_login).isVisible = canLogin
        options.findItem(R.id.menu_chapter_pay).isVisible =
            canLogin && ReadBook.curTextChapter?.isVip == true &&
                ReadBook.curTextChapter?.isPay != true
        return (0 until options.size()).map(options::getItem).filter { it.isVisible }
    }

    internal fun selectSourceTool(item: android.view.MenuItem) {
        // Recheck visibility before performing the action (chapter/source may have changed).
        if (sourceToolsItems().none { it.itemId == item.itemId && it.isEnabled }) return
        sourceMenu.menu.performIdentifierAction(item.itemId, 0)
    }

    private val dockPosition = androidx.compose.runtime.mutableStateOf(Position())
    private val reopenTypography = androidx.compose.runtime.mutableStateOf(false)

    private fun showTypographyChild(child: io.legado.app.ui.book.read.config.ReaderPagePanel, tag: String) {
        runMenuOut(anim = false) {
            (activity as? ReadBookActivity)?.let { host ->
                if (!host.isFinishing && !host.isDestroyed && !host.supportFragmentManager.isStateSaved) {
                    child.returnToTypographyOnDismiss().show(host.supportFragmentManager, tag)
                }
            }
        }
    }

    internal fun returnToTypography() {
        if (!isAttachedToWindow) return
        runMenuIn(anim = false)
        reopenTypography.value = true
    }

    private fun refreshDock() {
        val slider = binding.seekReadPage
        dockPosition.value = Position(ReadBook.book?.bookUrl.orEmpty(), ReadBook.durChapterIndex,
            ReadBook.simulatedChapterSize, if (slider.max == 0) ReadBook.durChapterIndex else slider.progress,
            if (slider.max == 0) (ReadBook.simulatedChapterSize - 1).coerceAtLeast(0) else slider.max,
            !ColorUtils.isColorLight(bgColor), AppConfig.progressBarBehavior == "chapter" || slider.max == 0,
            brightnessAuto(), AppConfig.readBrightness, AppConfig.isNightTheme,
            io.legado.app.service.BaseReadAloudService.isPlay(),
            ReadBook.book?.name.orEmpty(), ReadBook.book?.author.orEmpty(), ReadBook.durChapterPos, dockPosition.value.autoPage,
            ReadBook.curTextChapter?.title ?: ReadBook.book?.durChapterTitle.orEmpty())
    }

    init {
        initView()
        upBrightnessState()
        bindEvent()
        binding.llBottomBg.gone()
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.readerHeader) { view, insets ->
            view.setPadding(0,insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top,0,0)
            insets
        }
        binding.readerOptions.setContent {
            optionsSheet.value?.let { grid ->
                ReadingOptionsSheet(grid, dockPosition.value.night, rules = {
                    optionsSheet.value = null
                    callBack.openReplaceRule()
                }) { optionsSheet.value = null }
            }
        }
        binding.headerGlass.setContent {
            ReaderHeader(dockPosition.value,
                back = { (activity as? ReadBookActivity)?.onBackPressedDispatcher?.onBackPressed() },
                details = { callBack.openBookInfoActivity() },
                search = { binding.fabSearch.performClick() },
                bookmark = { callBack.toggleQuickMark() },
                options = {
                    if (optionsSheet.value != null) optionsSheet.value = null
                    else (activity as? ReadBookActivity)?.openInkOptions()
                })
        }
        binding.bottomMenu.addView(androidx.compose.ui.platform.ComposeView(context).apply {
            setContent {
                ReaderDock(dockPosition.value,
                    step = { if (it < 0) binding.tvPre.performClick() else binding.tvNext.performClick() },
                    seek = { pos ->
                        if (AppConfig.progressBarBehavior == "chapter" || binding.seekReadPage.max == 0) callBack.skipToChapter(pos)
                        else ReadBook.skipToPage(pos)
                    },
                    brightness = { level ->
                        AppConfig.readBrightness = level
                        binding.seekBrightness.progress = level
                        setScreenBrightness(level.toFloat())
                        refreshDock()
                    },
                    closeOptions = { optionsSheet.value = null },
                    preview = { binding.readerHeader.alpha = if (it) 0f else 1f },
                    reopenTypography = reopenTypography.value,
                    consumeReopen = { reopenTypography.value = false },
                    actions = { n ->
                        optionsSheet.value = null
                        when(n) {
                            16 -> {
                                io.legado.app.help.config.AppConfig.progressBarBehavior =
                                    if (dockPosition.value.chapterMode) "page" else "chapter"
                                upSeekBar()
                            }
                            0 -> binding.llCatalog.performClick()
                            1 -> {
                                binding.ivBrightnessAuto.performClick()
                                refreshDock()
                            }
                            11 -> runMenuOut { callBack.showReadAloudDialog() }
                            13 -> runMenuOut { callBack.showReadAloudSettings() }
                            5 -> binding.fabAutoPage.performClick()
                            6 -> binding.fabNightTheme.performClick()
                            7 -> binding.fabReplaceRule.performClick()
                            14 -> showTypographyChild(
                                io.legado.app.ui.book.read.config.TipConfigDialog(), "pageTips")
                            15 -> showTypographyChild(
                                io.legado.app.ui.book.read.config.PaddingConfigDialog(), "pagePadding")
                            10 -> runMenuOut(anim = false) { (activity as? ReadBookActivity)?.chooseReaderFont() }
                            20 -> runMenuOut(anim = false) {
                                (activity as? ReadBookActivity)?.let {
                                    io.legado.app.ui.font.FontSelectDialog.forTitle().show(it.supportFragmentManager, "titleFont")
                                }
                            }
                            17, 18, 19 -> showTypographyChild(
                                io.legado.app.ui.book.read.config.BgTextConfigDialog.backgrounds(when (n) {
                                    18 -> ReadingColorPeriod.DAY
                                    19 -> ReadingColorPeriod.NIGHT
                                    else -> ReadingColorPeriod.current()
                                }), "readerBackgrounds")
                            2, 21, 22 -> showTypographyChild(
                                io.legado.app.ui.book.read.config.BgTextConfigDialog.manage(when (n) {
                                    21 -> ReadingColorPeriod.DAY
                                    22 -> ReadingColorPeriod.NIGHT
                                    else -> ReadingColorPeriod.current()
                                }), "readerPalette")
                            3 -> binding.llSetting.performClick()
                        }
                    })
            }
        }, -1, -2)
    }

    private fun initView(reset: Boolean = false) = binding.run {
        if (AppConfig.isNightTheme) {
            fabNightTheme.setImageResource(R.drawable.ic_daytime)
        } else {
            fabNightTheme.setImageResource(R.drawable.ic_brightness)
        }
        initAnimation()
        if (immersiveMenu) {
            val lightTextColor = ColorUtils.withAlpha(ColorUtils.lightenColor(textColor), 0.75f)
            titleBar.setTextColor(textColor)
            titleBar.setBackgroundColor(bgColor)
            titleBar.setColorFilter(textColor)
            tvChapterName.setTextColor(lightTextColor)
            tvChapterUrl.setTextColor(lightTextColor)
        } else if (reset) {
            val bgColor = context.primaryColor
            val textColor = context.primaryTextColor
            titleBar.setTextColor(textColor)
            titleBar.setBackgroundColor(bgColor)
            titleBar.setColorFilter(textColor)
            tvChapterName.setTextColor(textColor)
            tvChapterUrl.setTextColor(textColor)
        }
        val brightnessBackground = GradientDrawable()
        brightnessBackground.cornerRadius = 5F.dpToPx()
        brightnessBackground.setColor(ColorUtils.adjustAlpha(bgColor, 0.5f))
        llBrightness.background = brightnessBackground
        if (AppConfig.isEInkMode) {
            titleBar.setBackgroundResource(R.drawable.bg_eink_border_bottom)
            llBottomBg.setBackgroundResource(R.drawable.bg_eink_border_top)
        } else {
            llBottomBg.frost(30, !ColorUtils.isColorLight(bgColor))
            seekReadPage.progressTintList = ColorStateList.valueOf(io.legado.app.ui.main.InkPalette.accent)
            seekReadPage.thumbTintList = ColorStateList.valueOf(io.legado.app.ui.main.InkPalette.accent)
        }
        fabSearch.backgroundTintList = bottomBackgroundList
        fabSearch.setColorFilter(textColor)
        fabAutoPage.backgroundTintList = bottomBackgroundList
        fabAutoPage.setColorFilter(textColor)
        fabReplaceRule.backgroundTintList = bottomBackgroundList
        fabReplaceRule.setColorFilter(textColor)
        fabNightTheme.backgroundTintList = bottomBackgroundList
        fabNightTheme.setColorFilter(textColor)
        tvPre.setTextColor(textColor)
        tvNext.setTextColor(textColor)
        ivCatalog.setColorFilter(textColor, PorterDuff.Mode.SRC_IN)
        tvCatalog.setTextColor(textColor)
        ivReadAloud.setColorFilter(textColor, PorterDuff.Mode.SRC_IN)
        tvReadAloud.setTextColor(textColor)
        ivFont.setColorFilter(textColor, PorterDuff.Mode.SRC_IN)
        tvFont.setTextColor(textColor)
        ivSetting.setColorFilter(textColor, PorterDuff.Mode.SRC_IN)
        tvSetting.setTextColor(textColor)
        vwBrightnessPosAdjust.setColorFilter(textColor, PorterDuff.Mode.SRC_IN)
        llBrightness.setOnClickListener(null)
        seekBrightness.post {
            seekBrightness.progress = AppConfig.readBrightness
        }
        titleBarAddition.gone()
        val dark = !ColorUtils.isColorLight(bgColor)
        val ink = if (dark) io.legado.app.ui.main.InkPalette.moonWhite else io.legado.app.ui.main.InkPalette.deep
        val jade = if (dark) 0xff89dfcf.toInt() else 0xff00695f.toInt()
        titleBar.elevation = 0f
        titleBar.setBackgroundColor(Color.TRANSPARENT)
        titleBar.toolbar.setBackgroundColor(Color.TRANSPARENT)
        titleBar.toolbar.setTitleTextAppearance(context,androidx.appcompat.R.style.TextAppearance_AppCompat_Medium)
        titleBar.setTextColor(ink)
        titleBar.setColorFilter(ink)
        titleBar.toolbar.setSubtitleTextColor(jade)
        titleBar.toolbar.minimumHeight = 72f.dpToPx().toInt()
        tvChapterName.setTextColor(jade)
        tvSourceAction.setTextColor(jade)
        tvSourceAction.background = GradientDrawable().apply {
            cornerRadius = 18f.dpToPx()
            setColor(ColorUtils.adjustAlpha(jade, .11f))
        }
        refreshDock()
        upBrightnessVwPos()
        /**
         * 确保视图不被导航栏遮挡
         */
        applyNavigationBarPadding()
    }

    fun reset() {
        upColorConfig()
        initView(true)
    }

    fun refreshMenuColorFilter() {
        binding.titleBar.setColorFilter(if (ColorUtils.isColorLight(bgColor)) io.legado.app.ui.main.InkPalette.deep else io.legado.app.ui.main.InkPalette.moonWhite)
    }

    private fun upColorConfig() {
        bgColor = if (immersiveMenu) {
            kotlin.runCatching {
                Color.parseColor(ReadBookConfig.durConfig.curBgStr())
            }.getOrDefault(context.bottomBackground)
        } else {
            context.bottomBackground
        }
        textColor = if (immersiveMenu) {
            ReadBookConfig.textColor
        } else {
            context.getPrimaryTextColor(ColorUtils.isColorLight(bgColor))
        }
        bottomBackgroundList = Selector.colorBuild()
            .setDefaultColor(bgColor)
            .setPressedColor(ColorUtils.darkenColor(bgColor))
            .create()
    }

    fun upBrightnessState() {
        if (brightnessAuto()) {
            binding.ivBrightnessAuto.setColorFilter(context.accentColor)
            binding.seekBrightness.isEnabled = false
        } else {
            binding.ivBrightnessAuto.setColorFilter(context.buttonDisabledColor)
            binding.seekBrightness.isEnabled = true
        }
        setScreenBrightness(AppConfig.readBrightness.toFloat())
    }

    /**
     * 设置屏幕亮度
     */
    fun setScreenBrightness(value: Float) {
        activity?.run {
            var brightness = BRIGHTNESS_OVERRIDE_NONE
            if (!brightnessAuto() && value != BRIGHTNESS_OVERRIDE_NONE) {
                brightness = value
                if (brightness < 1f) brightness = 1f
                brightness /= 255f
            }
            val params = window.attributes
            params.screenBrightness = brightness
            window.attributes = params
        }
    }

    fun runMenuIn(anim: Boolean = !AppConfig.isEInkMode) {
        callBack.onMenuShow()
        refreshDock()
        this.visible()
        binding.readerHeader.visible()
        binding.bottomMenu.visible()
        if (anim && io.legado.app.ui.main.InkAppearance.motionEnabled) {
            binding.readerHeader.startAnimation(menuTopIn)
            binding.bottomMenu.startAnimation(menuBottomIn)
        } else {
            menuInListener.onAnimationStart(menuBottomIn)
            menuInListener.onAnimationEnd(menuBottomIn)
        }
    }

    private fun dismissOptionsOrMenu() {
        if (optionsSheet.value != null) optionsSheet.value = null else runMenuOut()
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN && optionsSheet.value != null &&
            event.y >= binding.bottomMenu.top) {
            // Collapse the panel without consuming the tap or drag intended for the dock.
            optionsSheet.value = null
        }
        return super.dispatchTouchEvent(event)
    }

    fun runMenuOut(anim: Boolean = !AppConfig.isEInkMode, onMenuOutEnd: (() -> Unit)? = null) {
        if (isMenuOutAnimating) {
            if (this.onMenuOutEnd == null) this.onMenuOutEnd = onMenuOutEnd
            return
        }
        optionsSheet.value = null
        callBack.onMenuHide()
        this.onMenuOutEnd = onMenuOutEnd
        if (this.isVisible) {
            if (anim && io.legado.app.ui.main.InkAppearance.motionEnabled) {
                binding.readerHeader.startAnimation(menuTopOut)
                binding.bottomMenu.startAnimation(menuBottomOut)
            } else {
                menuOutListener.onAnimationStart(menuBottomOut)
                menuOutListener.onAnimationEnd(menuBottomOut)
            }
        } else {
            val completed = this.onMenuOutEnd
            this.onMenuOutEnd = null
            completed?.invoke()
            callBack.upSystemUiVisibility()
        }
    }

    private fun brightnessAuto(): Boolean {
        return context.getPrefBoolean("brightnessAuto", true) || !showBrightnessView
    }

    private fun bindEvent() = binding.run {
        vwMenuBg.setOnClickListener { dismissOptionsOrMenu() }
        titleBar.toolbar.setOnClickListener {
            callBack.openBookInfoActivity()
        }
        val chapterViewClickListener = OnClickListener {
            if (ReadBook.isLocalBook) {
                return@OnClickListener
            }
            if (AppConfig.readUrlInBrowser) {
                context.openUrl(tvChapterUrl.text.toString().substringBefore(",{"))
            } else {
                Coroutine.async {
                    context.startActivity<WebViewActivity> {
                        val url = tvChapterUrl.text.toString()
                        val bookSource = ReadBook.bookSource
                        putExtra("title", tvChapterName.text)
                        putExtra("url", url)
                        putExtra("sourceOrigin", bookSource?.bookSourceUrl)
                        putExtra("sourceName", bookSource?.bookSourceName)
                        putExtra("sourceType", bookSource?.getSourceType())
                    }
                }
            }
        }
        val chapterViewLongClickListener = OnLongClickListener {
            if (ReadBook.isLocalBook) {
                return@OnLongClickListener true
            }
            context.alert(R.string.open_fun) {
                setMessage(R.string.use_browser_open)
                okButton {
                    AppConfig.readUrlInBrowser = true
                }
                noButton {
                    AppConfig.readUrlInBrowser = false
                }
            }
            true
        }
        tvChapterName.setOnClickListener(chapterViewClickListener)
        tvChapterName.setOnLongClickListener(chapterViewLongClickListener)
        tvChapterUrl.setOnClickListener(chapterViewClickListener)
        tvChapterUrl.setOnLongClickListener(chapterViewLongClickListener)
        //书源操作
        tvSourceAction.onClick {
            val visible = sourceToolsItems()
            activity?.inkMenu("书源操作",mapOf("" to visible)) {
                selectSourceTool(it)
            }
        }
        //亮度跟随
        ivBrightnessAuto.setOnClickListener {
            val follow = !brightnessAuto()
            if (!showBrightnessView) context.putPrefBoolean(PreferKey.showBrightnessView, true)
            context.putPrefBoolean("brightnessAuto", follow)
            upBrightnessState()
        }
        //亮度调节
        seekBrightness.setOnSeekBarChangeListener(object : SeekBarChangeListener {

            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    setScreenBrightness(progress.toFloat())
                }
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                AppConfig.readBrightness = seekBar.progress
            }

        })
        vwBrightnessPosAdjust.setOnClickListener {
            AppConfig.brightnessVwPos = !AppConfig.brightnessVwPos
            upBrightnessVwPos()
        }
        //阅读进度
        seekReadPage.setOnSeekBarChangeListener(object : SeekBarChangeListener {

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                binding.vwMenuBg.setOnClickListener(null)
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                binding.vwMenuBg.setOnClickListener { dismissOptionsOrMenu() }
                when (AppConfig.progressBarBehavior) {
                    "page" -> ReadBook.skipToPage(seekBar.progress)
                    "chapter" -> {
                        if (confirmSkipToChapter) {
                            callBack.skipToChapter(seekBar.progress)
                        } else {
                            context.alert("章节跳转确认", "确定要跳转章节吗？") {
                                yesButton {
                                    confirmSkipToChapter = true
                                    callBack.skipToChapter(seekBar.progress)
                                }
                                noButton {
                                    upSeekBar()
                                }
                                onCancelled {
                                    upSeekBar()
                                }
                            }
                        }
                    }
                }
            }

        })

        //搜索
        fabSearch.setOnClickListener {
            runMenuOut {
                callBack.openSearchActivity(null)
            }
        }

        //自动翻页
        fabAutoPage.setOnClickListener {
            runMenuOut {
                callBack.autoPage()
            }
        }

        //替换
        fabReplaceRule.setOnClickListener { callBack.openReplaceRule() }

        //夜间模式
        fabNightTheme.setOnClickListener {
            AppConfig.isNightTheme = !AppConfig.isNightTheme
            ThemeConfig.applyDayNight(context)
        }

        //上一章
        tvPre.setOnClickListener { ReadBook.moveToPrevChapter(upContent = true, toLast = false) }

        //下一章
        tvNext.setOnClickListener { ReadBook.moveToNextChapter(true) }

        //目录
        llCatalog.setOnClickListener {
            runMenuOut {
                callBack.openChapterList()
            }
        }

        ivReadAloud.setImageResource(R.drawable.ic_brightness)
        tvReadAloud.text = "亮度"
        tvFont.text = "字体"
        tvSetting.text = "更多"
        tvPre.contentDescription = tvPre.text
        tvNext.contentDescription = tvNext.text
        tvPre.minWidth = (48 * resources.displayMetrics.density).toInt()
        tvNext.minWidth = tvPre.minWidth
        tvPre.gravity = android.view.Gravity.CENTER
        tvNext.gravity = android.view.Gravity.CENTER
        tvPre.textSize = 21f
        tvNext.textSize = 21f
        tvPre.text = "←"
        tvNext.text = "→"
        llReadAloud.setOnClickListener {
            llBrightness.isGone = !llBrightness.isGone
        }
        //界面
        llFont.setOnClickListener {
            runMenuOut {
                callBack.showBgTextConfig()
            }
        }

        //设置
        llSetting.setOnClickListener {
            runMenuOut {
                callBack.showMoreSetting()
            }
        }
    }

    private fun initAnimation() {
        menuTopIn.setAnimationListener(menuInListener)
        menuTopOut.setAnimationListener(menuOutListener)
    }

    fun upBookView() {
        refreshDock()
        ReadBook.curTextChapter?.let {
            binding.tvChapterName.text = it.title
            binding.tvChapterName.gone()
            if (!ReadBook.isLocalBook) {
                binding.tvChapterUrl.text = it.chapter.getAbsoluteURL()
                binding.tvChapterUrl.gone()
            } else {
                binding.tvChapterUrl.gone()
            }
            upSeekBar()
            binding.tvPre.isEnabled = ReadBook.durChapterIndex != 0
            binding.tvNext.isEnabled = ReadBook.durChapterIndex != ReadBook.simulatedChapterSize - 1
        } ?: let {
            binding.tvChapterName.gone()
            binding.tvChapterUrl.gone()
        }
    }

    fun upSeekBar() {
        binding.seekReadPage.apply {
            when (AppConfig.progressBarBehavior) {
                "page" -> {
                    ReadBook.curTextChapter?.let {
                        max = it.pageSize.minus(1)
                        progress = ReadBook.durPageIndex
                    }
                }

                "chapter" -> {
                    max = ReadBook.simulatedChapterSize - 1
                    progress = ReadBook.durChapterIndex
                }
            }
        }
        refreshDock()
    }

    fun setSeekPage(seek: Int) {
        binding.seekReadPage.progress = seek
        refreshDock()
    }

    fun setAutoPage(autoPage: Boolean) = binding.run {
        dockPosition.value = dockPosition.value.copy(autoPage = autoPage)
        if (autoPage) {
            fabAutoPage.setImageResource(R.drawable.ic_auto_page_stop)
            fabAutoPage.contentDescription = context.getString(R.string.auto_next_page_stop)
        } else {
            fabAutoPage.setImageResource(R.drawable.ic_auto_page)
            fabAutoPage.contentDescription = context.getString(R.string.auto_next_page)
        }
        fabAutoPage.setColorFilter(textColor)
    }

    private fun upBrightnessVwPos() {
        if (AppConfig.brightnessVwPos) {
            binding.root.modifyBegin()
                .clear(R.id.ll_brightness, ConstraintModify.Anchor.LEFT)
                .rightToRightOf(R.id.ll_brightness, R.id.vw_menu_root)
                .commit()
        } else {
            binding.root.modifyBegin()
                .clear(R.id.ll_brightness, ConstraintModify.Anchor.RIGHT)
                .leftToLeftOf(R.id.ll_brightness, R.id.vw_menu_root)
                .commit()
        }
    }

    interface CallBack {
        fun autoPage()
        fun openReplaceRule()
        fun openChapterList()
        fun openSearchActivity(searchWord: String?)
        fun openSourceEditActivity()
        fun openBookInfoActivity()
        fun showBgTextConfig()
        fun showMoreSetting()
        fun showReadAloudDialog()
        fun showReadAloudSettings()
        fun upSystemUiVisibility()
        fun toggleQuickMark()
        fun onClickReadAloud()
        fun showLogin()
        fun payAction()
        fun disableSource()
        fun skipToChapter(index: Int)
        fun onMenuShow()
        fun onMenuHide()
    }

}
