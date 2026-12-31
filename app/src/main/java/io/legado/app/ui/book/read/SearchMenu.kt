package io.legado.app.ui.book.read

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.animation.Animation
import android.widget.FrameLayout
import androidx.core.view.isVisible
import io.legado.app.R
import io.legado.app.databinding.ViewSearchMenuBinding
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.lib.theme.bottomBackground
import io.legado.app.model.ReadBook
import io.legado.app.ui.book.searchContent.SearchResult
import io.legado.app.ui.main.InkAppearance
import io.legado.app.ui.main.InkGlass
import io.legado.app.ui.main.InkPalette
import io.legado.app.ui.main.dp
import io.legado.app.ui.main.inkSurface
import io.legado.app.utils.ColorUtils
import io.legado.app.utils.activity
import io.legado.app.utils.applyNavigationBarPadding
import io.legado.app.utils.invisible
import io.legado.app.utils.loadAnimation
import io.legado.app.utils.visible

/**
 * Floating ink dock for full-text search matches in the reader.
 * The side shortcuts remain available when the bottom dock is dismissed.
 */
class SearchMenu @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val callBack: CallBack get() = activity as CallBack
    private val binding = ViewSearchMenuBinding.inflate(LayoutInflater.from(context), this, true)
    private val menuBottomIn: Animation = loadAnimation(context, R.anim.anim_readbook_bottom_in)
    private val menuBottomOut: Animation = loadAnimation(context, R.anim.anim_readbook_bottom_out)
    private var onMenuOutEnd: (() -> Unit)? = null
    private var isMenuOutAnimating = false

    private val searchResultList: MutableList<SearchResult> = mutableListOf()
    private var currentSearchResultIndex: Int = -1
    private var lastSearchResultIndex: Int = -1
    val selectedSearchResult: SearchResult?
        get() = searchResultList.getOrNull(currentSearchResultIndex)
    val previousSearchResult: SearchResult?
        get() = searchResultList.getOrNull(lastSearchResultIndex)
    val bottomMenuVisible get() = isVisible && binding.llBottomMenu.isVisible

    init {
        initAnimation()
        initView()
        applyNavigationBarPadding()
        bindEvent()
        updateSearchInfo()
    }

    fun upSearchResultList(resultList: List<SearchResult>) {
        searchResultList.clear()
        searchResultList.addAll(resultList)
        currentSearchResultIndex = -1
        lastSearchResultIndex = -1
        updateSearchInfo()
    }

    private fun initView() = binding.run {
        // Match the reading dock's palette, including the optional page-following mode.
        val pageColor = if (AppConfig.readBarStyleFollowPage && ReadBookConfig.durConfig.curBgType() == 0) {
            runCatching { Color.parseColor(ReadBookConfig.durConfig.curBgStr()) }
                .getOrDefault(context.bottomBackground)
        } else context.bottomBackground
        val eink = AppConfig.isEInkMode
        val dark = !eink && !ColorUtils.isColorLight(pageColor)
        val ink = if (eink) Color.BLACK else if (dark) InkPalette.moonWhite else InkPalette.deep
        val jade = if (eink) Color.BLACK else if (dark) InkPalette.mint else InkPalette.jade

        llBottomMenu.inkSurface(InkGlass.panelRadius, dark)
        listOf(fabLeft, fabRight).forEach {
            it.inkSurface(24, dark)
            it.setColorFilter(ink, PorterDuff.Mode.SRC_IN)
            it.actionPress(jade, 24)
        }
        listOf(ivSearchContentUp, ivSearchContentDown).forEach {
            it.setColorFilter(ink, PorterDuff.Mode.SRC_IN)
            it.actionPress(jade, 24)
        }
        listOf(ivMainMenu, ivSearchResults, ivSearchExit).forEach {
            it.setColorFilter(ink, PorterDuff.Mode.SRC_IN)
        }
        listOf(tvMainMenu, tvSearchResults, tvSearchExit, tvCurrentChapter).forEach {
            it.setTextColor(ink)
        }
        tvCurrentSearchInfo.setTextColor(jade)
        searchDivider.setBackgroundColor(
            if (eink) Color.BLACK else ColorUtils.adjustAlpha(jade, .16f)
        )
        listOf(llMainMenu, llSearchResults, llSearchExit).forEach {
            it.actionPress(jade, InkGlass.controlRadius)
        }
    }

    private fun View.actionPress(color: Int, radius: Int) {
        fun shape(tint: Int) = GradientDrawable().apply {
            cornerRadius = context.dp(radius).toFloat()
            setColor(tint)
        }
        val pressed = ColorUtils.adjustAlpha(color, .16f)
        foreground = if (!AppConfig.isEInkMode && InkAppearance.motionEnabled) {
            RippleDrawable(ColorStateList.valueOf(pressed), null, shape(Color.WHITE))
        } else {
            StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), shape(pressed))
                addState(intArrayOf(), shape(Color.TRANSPARENT))
            }
        }
    }

    fun runMenuIn() {
        if (isMenuOutAnimating) return
        // Refresh colors and state on reopen in case the user changed day/night or reader paper.
        initView()
        updateSearchInfo()
        this.visible()
        binding.llBottomMenu.visible()
        binding.vwMenuBg.visible()
        binding.llBottomMenu.clearAnimation()
        if (animateMenu) {
            binding.llBottomMenu.startAnimation(menuBottomIn)
        } else {
            showMenuStarted()
            showMenuFinished()
        }
    }

    fun runMenuOut(onMenuOutEnd: (() -> Unit)? = null) {
        if (isMenuOutAnimating) return
        this.onMenuOutEnd = onMenuOutEnd
        hideMenuStarted()
        if (bottomMenuVisible && animateMenu) {
            binding.llBottomMenu.startAnimation(menuBottomOut)
        } else {
            hideMenuFinished()
        }
    }

    private val animateMenu: Boolean
        get() = !AppConfig.isEInkMode && InkAppearance.motionEnabled

    fun updateSearchInfo() = binding.run {
        val selected = selectedSearchResult
        tvCurrentSearchInfo.text = context.getString(
            R.string.reader_search_match_position,
            if (selected != null) currentSearchResultIndex + 1 else 0,
            searchResultList.size
        )
        // The selected match's chapter title is available even while the chapter is loading.
        tvCurrentChapter.text = selected?.chapterTitle?.takeIf { it.isNotBlank() }
            ?: ReadBook.curTextChapter?.title.orEmpty()
        tvCurrentChapter.isVisible = tvCurrentChapter.text.isNotBlank()

        val hasResult = searchResultList.isNotEmpty()
        fabLeft.visible(hasResult)
        fabRight.visible(hasResult)
        val canGoBack = currentSearchResultIndex > 0
        val canGoForward = hasResult && currentSearchResultIndex < searchResultList.lastIndex
        listOf(fabLeft, ivSearchContentUp).forEach { it.setAvailable(canGoBack) }
        listOf(fabRight, ivSearchContentDown).forEach { it.setAvailable(canGoForward) }
    }

    private fun View.setAvailable(available: Boolean) {
        isEnabled = available
        alpha = if (available) 1f else .38f
    }

    fun updateSearchResultIndex(updateIndex: Int) {
        lastSearchResultIndex = currentSearchResultIndex
        currentSearchResultIndex = if (searchResultList.isEmpty()) -1 else
            updateIndex.coerceIn(0, searchResultList.lastIndex)
        updateSearchInfo()
    }

    private fun navigate(step: Int) {
        val target = currentSearchResultIndex + step
        val result = searchResultList.getOrNull(target) ?: return
        updateSearchResultIndex(target)
        callBack.navigateToSearch(result, currentSearchResultIndex)
    }

    private fun bindEvent() = binding.run {
        llSearchResults.setOnClickListener {
            runMenuOut { callBack.openSearchActivity(selectedSearchResult?.query) }
        }
        llMainMenu.setOnClickListener {
            runMenuOut {
                callBack.cancelSelect()
                callBack.showMenuBar()
                this@SearchMenu.invisible()
            }
        }
        llSearchExit.setOnClickListener {
            runMenuOut { callBack.exitSearchMenu() }
        }
        fabLeft.setOnClickListener { navigate(-1) }
        ivSearchContentUp.setOnClickListener { navigate(-1) }
        ivSearchContentDown.setOnClickListener { navigate(1) }
        fabRight.setOnClickListener { navigate(1) }
    }

    private fun showMenuStarted() {
        callBack.upSystemUiVisibility()
        updateSearchInfo()
    }

    private fun showMenuFinished() {
        if (!isMenuOutAnimating) binding.vwMenuBg.setOnClickListener { runMenuOut() }
        callBack.upSystemUiVisibility()
    }

    private fun hideMenuStarted() {
        isMenuOutAnimating = true
        binding.vwMenuBg.setOnClickListener(null)
    }

    private fun hideMenuFinished() {
        isMenuOutAnimating = false
        binding.llBottomMenu.invisible()
        binding.vwMenuBg.invisible()
        val completed = onMenuOutEnd
        onMenuOutEnd = null
        completed?.invoke()
        callBack.upSystemUiVisibility()
    }

    private fun initAnimation() {
        menuBottomIn.setAnimationListener(object : Animation.AnimationListener {
            override fun onAnimationStart(animation: Animation) = showMenuStarted()
            override fun onAnimationEnd(animation: Animation) = showMenuFinished()
            override fun onAnimationRepeat(animation: Animation) = Unit
        })
        menuBottomOut.setAnimationListener(object : Animation.AnimationListener {
            override fun onAnimationStart(animation: Animation) = hideMenuStarted()
            override fun onAnimationEnd(animation: Animation) = hideMenuFinished()
            override fun onAnimationRepeat(animation: Animation) = Unit
        })
    }

    interface CallBack {
        var isShowingSearchResult: Boolean
        fun openSearchActivity(searchWord: String?)
        fun showSearchSetting()
        fun upSystemUiVisibility()
        fun exitSearchMenu()
        fun showMenuBar()
        fun navigateToSearch(searchResult: SearchResult, index: Int)
        fun onMenuShow()
        fun onMenuHide()
        fun cancelSelect()
    }
}
