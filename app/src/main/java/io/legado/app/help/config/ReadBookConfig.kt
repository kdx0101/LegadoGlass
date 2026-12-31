package io.legado.app.help.config

import io.legado.app.utils.stackBlur
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.annotation.Keep
import androidx.core.graphics.toColorInt
import io.legado.app.R
import io.legado.app.constant.AppLog
import io.legado.app.constant.PageAnim
import io.legado.app.constant.PreferKey
import io.legado.app.help.DefaultData
import io.legado.app.help.coroutine.Coroutine
import io.legado.app.utils.BitmapUtils
import io.legado.app.utils.FileUtils
import io.legado.app.utils.GSON
import io.legado.app.ui.book.read.ReadingThemes
import io.legado.app.ui.book.read.readingPaper
import io.legado.app.utils.compress.ZipUtils
import io.legado.app.utils.createFolderReplace
import io.legado.app.utils.externalCache
import io.legado.app.utils.externalFiles
import io.legado.app.utils.fromJsonArray
import io.legado.app.utils.fromJsonObject
import io.legado.app.utils.getCompatColor
import io.legado.app.utils.getFile
import io.legado.app.utils.getMeanColor
import io.legado.app.utils.getPrefBoolean
import io.legado.app.utils.getPrefInt
import io.legado.app.utils.hexString
import io.legado.app.utils.printOnDebug
import io.legado.app.utils.putPrefBoolean
import io.legado.app.utils.putPrefInt
import io.legado.app.utils.resizeAndRecycle
import splitties.init.appCtx
import java.io.File

/** Explicit target of a palette edit, independent of the actual reading mode. */
enum class ReadingColorPeriod(val label: String) {
    DAY("日间"), NIGHT("夜间"), E_INK("墨水屏");

    companion object {
        fun current() = when {
            AppConfig.isEInkMode -> E_INK
            AppConfig.isNightTheme -> NIGHT
            else -> DAY
        }
    }
}

/** Reference equality is intentional: two value-equal themes can be independent. */
internal fun paletteRefreshRequired(
    edited: ReadingColorPeriod,
    live: ReadingColorPeriod,
    editedLayout: Any? = null,
    liveLayout: Any? = null
): Boolean = edited == live || (editedLayout != null && editedLayout === liveLayout)

/** 阅读界面配置 */
@Suppress("ConstPropertyName")
@Keep
object ReadBookConfig {
    const val configFileName = "readConfig.json"
    const val shareConfigFileName = "shareReadConfig.json"
    val configFilePath = FileUtils.getPath(appCtx.filesDir, configFileName)
    val shareConfigFilePath = FileUtils.getPath(appCtx.filesDir, shareConfigFileName)
    val configList: ArrayList<Config> = arrayListOf()
    lateinit var shareConfig: Config
    var durConfig
        get() = ReadingThemes.active?.config ?: getConfig(styleSelect)
        set(value) {
            ReadingThemes.active?.let { it.config = value; return }
            configList[styleSelect] = value
            if (shareLayout) {
                shareConfig = value
            }
        }

    var isComic: Boolean = false
    var bg: Drawable? = null
    var bgMeanColor: Int = 0
    val textColor: Int get() = durConfig.curTextColor()

    init {
        initConfigs()
        initShareConfig()
    }

    @Synchronized
    fun getConfig(index: Int): Config {
        if (configList.size < 5) {
            resetAll()
        }
        return configList.getOrNull(index) ?: configList[0]
    }

    fun initConfigs() {
        val configFile = File(configFilePath)
        var configs: List<Config>? = null
        if (configFile.exists()) {
            try {
                val json = configFile.readText()
                configs = GSON.fromJsonArray<Config>(json).getOrThrow()
            } catch (e: Exception) {
                AppLog.put("读取排版配置文件出错", e)
            }
        }
        (configs ?: DefaultData.readConfigs).let {
            configList.clear()
            configList.addAll(it)
        }
    }

    fun initShareConfig() {
        val configFile = File(shareConfigFilePath)
        var c: Config? = null
        if (configFile.exists()) {
            try {
                val json = configFile.readText()
                c = GSON.fromJsonObject<Config>(json).getOrThrow()
            } catch (e: Exception) {
                e.printOnDebug()
            }
        }
        shareConfig = c ?: configList.getOrNull(5) ?: Config()
    }

    fun readingBackground(width: Int, height: Int): Drawable = durConfig.curBgDrawable(width, height)

    fun upBg(width: Int, height: Int) {
        val drawable = readingBackground(width, height)
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            bgMeanColor = drawable.bitmap.getMeanColor()
        } else if (drawable is ColorDrawable) {
            bgMeanColor = drawable.color
        }
        val tmp = bg
        bg = drawable
        (tmp as? BitmapDrawable)?.bitmap?.recycle()
    }

    fun save() {
        if (ReadingThemes.active != null) ReadingThemes.save()
        saveOriginalConfigs()
    }

    private fun saveOriginalConfigs() {
        Coroutine.async {
            synchronized(this) {
                GSON.toJson(configList).let {
                    FileUtils.delete(configFilePath)
                    FileUtils.createFileIfNotExist(configFilePath).writeText(it)
                }
                GSON.toJson(shareConfig).let {
                    FileUtils.delete(shareConfigFilePath)
                    FileUtils.createFileIfNotExist(shareConfigFilePath).writeText(it)
                }
            }
        }
    }

    fun getAllPicBgStr(): ArrayList<String> {
        val list = arrayListOf<String>()
        configList.forEach {
            if (it.bgType == 2) {
                list.add(it.bgStr)
            }
            if (it.bgTypeNight == 2) {
                list.add(it.bgStrNight)
            }
            if (it.bgTypeEInk == 2) {
                list.add(it.bgStrEInk)
            }
        }
        return list
    }

    fun deleteDur(): Boolean = deletePaletteStyle(ReadingColorPeriod.current())

    internal fun deletePaletteStyle(period: ReadingColorPeriod): Boolean {
        if (ReadingThemes.forPeriod(period) != null) return false
        if (configList.size > 5) {
            val removeIndex = paletteStyleIndex(period)
            if (removeIndex !in configList.indices) return false
            configList.removeAt(removeIndex)
            remapStyles { if (it >= removeIndex) (it - 1).coerceAtLeast(0) else it }
            return true
        }
        return false
    }

    fun clearBgAndCache() {
        val bgs = hashSetOf<String>()
        (configList + ReadingThemes.items.map { it.config }).forEach { config ->
            repeat(3) {
                config.getBgPath(it)?.let { path ->
                    bgs.add(path)
                }
            }
        }
        appCtx.externalFiles.getFile("bg").listFiles()?.forEach {
            if (!bgs.contains(it.absolutePath)) {
                it.delete()
            }
        }
        FileUtils.delete(appCtx.externalCache.getFile("readConfig"))
        val configZipPath = FileUtils.getPath(appCtx.externalCache, "readConfig.zip")
        FileUtils.delete(configZipPath)
    }

    private fun resetAll() {
        DefaultData.readConfigs.let {
            configList.clear()
            configList.addAll(it)
            save()
        }
    }

    //配置写入读取
    var readBodyToLh = appCtx.getPrefBoolean(PreferKey.readBodyToLh, true)
    var autoReadSpeed = appCtx.getPrefInt(PreferKey.autoReadSpeed, 10)
        set(value) {
            field = value
            appCtx.putPrefInt(PreferKey.autoReadSpeed, value)
        }
    private var nightSelection = appCtx.getPrefInt("inkNightSelection", -1)
        set(value) {
            field = value
            appCtx.putPrefInt("inkNightSelection", value)
        }

    private fun remapStyles(map: (Int) -> Int) {
        if (nightSelection >= 0) nightSelection = map(nightSelection)
        readStyleSelect = map(readStyleSelect)
        comicStyleSelect = map(comicStyleSelect)
    }

    fun moveStyle(from: Int, to: Int) {
        if (from == to || from !in configList.indices || to !in configList.indices) return
        configList.add(to, configList.removeAt(from))
        remapStyles { i ->
            when {
                i == from -> to
                i in (from + 1)..to -> i - 1
                i in to until from -> i + 1
                else -> i
            }
        }
        saveOriginalConfigs()
    }

    var styleSelect: Int
        get() = when {
            isComic -> comicStyleSelect
            AppConfig.isNightTheme && nightSelection in configList.indices -> nightSelection
            else -> readStyleSelect
        }
        set(value) {
            if (isComic) {
                comicStyleSelect = value
            } else {
                if (AppConfig.isNightTheme) nightSelection = value else {
                    if (nightSelection < 0) nightSelection = readStyleSelect
                    readStyleSelect = value
                }
            }
        }
    // Explicit editing never changes the live reader mode.
    fun paletteStyleIndex(period: ReadingColorPeriod): Int = when {
        isComic -> comicStyleSelect
        period == ReadingColorPeriod.E_INK -> styleSelect
        period == ReadingColorPeriod.NIGHT && nightSelection in configList.indices -> nightSelection
        else -> readStyleSelect
    }

    fun selectPaletteStyle(period: ReadingColorPeriod, index: Int) {
        if (index !in configList.indices) return
        when {
            isComic || period == ReadingColorPeriod.E_INK -> styleSelect = index
            period == ReadingColorPeriod.NIGHT -> nightSelection = index
            else -> {
                if (nightSelection < 0) nightSelection = readStyleSelect
                readStyleSelect = index
            }
        }
    }

    internal fun paletteConfig(period: ReadingColorPeriod) =
        ReadingThemes.forPeriod(period)?.config ?: getConfig(paletteStyleIndex(period))

    internal fun paletteLayout(period: ReadingColorPeriod) =
        ReadingThemes.forPeriod(period)?.config ?: if (shareLayout) shareConfig else paletteConfig(period)

    /** A whole legacy palette may be replaced, but an inactive edit must not reset
     * the common layout which the live reader may be using. */
    internal fun replacePaletteConfig(period: ReadingColorPeriod, value: Config) {
        require(ReadingThemes.forPeriod(period) == null)
        val index = paletteStyleIndex(period)
        require(index in configList.indices)
        configList[index] = value
        if (period == ReadingColorPeriod.current() && shareLayout) {
            shareConfig = value
        }
    }

    internal fun savePalette(period: ReadingColorPeriod) {
        val preset = ReadingThemes.forPeriod(period)
        if (preset != null) ReadingThemes.savePreset(preset)
        else saveOriginalConfigs()
    }

    /** Colors are period-local; only shared layout fields can affect the other period. */
    internal fun paletteEditAffectsReader(period: ReadingColorPeriod, sharedLayoutEdit: Boolean = false): Boolean =
        paletteRefreshRequired(period, ReadingColorPeriod.current(),
            if (sharedLayoutEdit) paletteLayout(period) else null,
            if (sharedLayoutEdit) config else null)


    var readStyleSelect = appCtx.getPrefInt(PreferKey.readStyleSelect)
        set(value) {
            field = value
            if (appCtx.getPrefInt(PreferKey.readStyleSelect) != value) {
                appCtx.putPrefInt(PreferKey.readStyleSelect, value)
            }
        }
    var comicStyleSelect = appCtx.getPrefInt(PreferKey.comicStyleSelect, readStyleSelect)
        set(value) {
            field = value
            if (appCtx.getPrefInt(PreferKey.comicStyleSelect) != value) {
                appCtx.putPrefInt(PreferKey.comicStyleSelect, value)
            }
        }
    var shareLayout = appCtx.getPrefBoolean(PreferKey.shareLayout)
        set(value) {
            field = value
            if (appCtx.getPrefBoolean(PreferKey.shareLayout) != value) {
                appCtx.putPrefBoolean(PreferKey.shareLayout, value)
            }
        }

    /**
     * 两端对齐
     */
    val textFullJustify get() = appCtx.getPrefBoolean(PreferKey.textFullJustify, true)

    /**
     * 底部对齐
     */
    val textBottomJustify get() = appCtx.getPrefBoolean(PreferKey.textBottomJustify, true)
    var hideStatusBar = appCtx.getPrefBoolean(PreferKey.hideStatusBar)
    var hideNavigationBar = appCtx.getPrefBoolean(PreferKey.hideNavigationBar)
    var useZhLayout = appCtx.getPrefBoolean(PreferKey.useZhLayout)

    private val originalLayout get() = if (shareLayout) shareConfig else getConfig(styleSelect)
    val config get() = ReadingThemes.active?.config ?: originalLayout

    var bgAlpha: Int
        get() = config.currentBackgroundEffects.alpha
        set(value) {
            config.currentBackgroundEffects = config.currentBackgroundEffects.copy(alpha = value)
        }

    var pageAnim: Int
        get() = originalLayout.curPageAnim()
        set(@PageAnim.Anim value) {
            originalLayout.setCurPageAnim(value)
        }

    var textFont: String
        get() = config.textFont
        set(value) {
            config.textFont = value
        }

    var textBold: Int
        get() = config.textBold
        set(value) {
            config.textBold = value
            config.textWeight = 0
        }

    /** The exact reading weight; old layouts still resolve their original three styles. */
    var textWeight: Int
        get() = config.effectiveTextWeight
        set(value) {
            val weight = value.coerceIn(100, 900)
            config.textWeight = weight
            config.textBold = legacyTextBold(weight)
        }

    var textSize: Int
        get() = config.textSize
        set(value) {
            config.textSize = value
        }

    var letterSpacing: Float
        get() = config.letterSpacing
        set(value) {
            config.letterSpacing = value
        }

    var lineSpacingExtra: Int
        get() = config.lineSpacingExtra
        set(value) {
            config.lineSpacingExtra = value
        }

    var paragraphSpacing: Int
        get() = config.paragraphSpacing
        set(value) {
            config.paragraphSpacing = value
        }

    /**
     * 标题位置 0:居左 1:居中 2:隐藏
     */
    var titleMode: Int
        get() = config.titleMode
        set(value) {
            config.titleMode = value
        }
    var titleSize: Int
        get() = config.titleSize
        set(value) {
            config.titleSize = value
        }

    /**
     * 是否标题居中
     */
    val isMiddleTitle get() = titleMode == 1

    var titleTopSpacing: Int
        get() = config.titleTopSpacing
        set(value) {
            config.titleTopSpacing = value
        }

    var titleBottomSpacing: Int
        get() = config.titleBottomSpacing
        set(value) {
            config.titleBottomSpacing = value
        }

    var paragraphIndent: String
        get() = config.paragraphIndent
        set(value) {
            config.paragraphIndent = value
        }

    var underline: Boolean
        get() = config.underline
        set(value) {
            config.underline = value
        }

    var paddingBottom: Int
        get() = config.paddingBottom
        set(value) {
            config.paddingBottom = value
        }

    var paddingLeft: Int
        get() = config.paddingLeft
        set(value) {
            config.paddingLeft = value
        }

    var paddingRight: Int
        get() = config.paddingRight
        set(value) {
            config.paddingRight = value
        }

    var paddingTop: Int
        get() = config.paddingTop
        set(value) {
            config.paddingTop = value
        }

    var headerPaddingBottom: Int
        get() = config.headerPaddingBottom
        set(value) {
            config.headerPaddingBottom = value
        }

    var headerPaddingLeft: Int
        get() = config.headerPaddingLeft
        set(value) {
            config.headerPaddingLeft = value
        }

    var headerPaddingRight: Int
        get() = config.headerPaddingRight
        set(value) {
            config.headerPaddingRight = value
        }

    var headerPaddingTop: Int
        get() = config.headerPaddingTop
        set(value) {
            config.headerPaddingTop = value
        }

    var footerPaddingBottom: Int
        get() = config.footerPaddingBottom
        set(value) {
            config.footerPaddingBottom = value
        }

    var footerPaddingLeft: Int
        get() = config.footerPaddingLeft
        set(value) {
            config.footerPaddingLeft = value
        }

    var footerPaddingRight: Int
        get() = config.footerPaddingRight
        set(value) {
            config.footerPaddingRight = value
        }

    var footerPaddingTop: Int
        get() = config.footerPaddingTop
        set(value) {
            config.footerPaddingTop = value
        }

    var showHeaderLine: Boolean
        get() = config.showHeaderLine
        set(value) {
            config.showHeaderLine = value
        }

    var showFooterLine: Boolean
        get() = config.showFooterLine
        set(value) {
            config.showFooterLine = value
        }

    fun getExportConfig(): Config = getExportConfig(ReadingColorPeriod.current())

    internal fun getExportConfig(period: ReadingColorPeriod): Config {
        val preset = ReadingThemes.forPeriod(period)
        val exportConfig = (preset?.config ?: getConfig(paletteStyleIndex(period))).copy()
        if (shareLayout && preset == null) {
            exportConfig.inkTitle = shareConfig.inkTitle
            exportConfig.inkTitleStyle = shareConfig.inkTitleStyle
            exportConfig.inkProgress = shareConfig.inkProgress
            exportConfig.inkTipsSize = shareConfig.inkTipsSize
            exportConfig.inkTipsOpacity = shareConfig.inkTipsOpacity
            exportConfig.inkTipsRadius = shareConfig.inkTipsRadius
            exportConfig.separateTipStyles = shareConfig.separateTipStyles
            exportConfig.commonTipAppearance = shareConfig.commonTipAppearance
            exportConfig.headerTipAppearance = shareConfig.headerTipAppearance
            exportConfig.footerTipAppearance = shareConfig.footerTipAppearance
            exportConfig.titleFace = shareConfig.titleFace
            exportConfig.titleCustomFont = shareConfig.titleCustomFont
            exportConfig.underline = shareConfig.underline
            exportConfig.underlineStyle = shareConfig.underlineStyle
            exportConfig.paragraphIndent = shareConfig.paragraphIndent
            exportConfig.bgAlpha = shareConfig.bgAlpha
            exportConfig.tipDividerColor = shareConfig.tipDividerColor
            exportConfig.textFont = shareConfig.textFont
            exportConfig.textBold = shareConfig.textBold
            exportConfig.textWeight = shareConfig.textWeight
            exportConfig.textSize = shareConfig.textSize
            exportConfig.letterSpacing = shareConfig.letterSpacing
            exportConfig.lineSpacingExtra = shareConfig.lineSpacingExtra
            exportConfig.paragraphSpacing = shareConfig.paragraphSpacing
            exportConfig.titleMode = shareConfig.titleMode
            exportConfig.titleSize = shareConfig.titleSize
            exportConfig.titleTopSpacing = shareConfig.titleTopSpacing
            exportConfig.titleBottomSpacing = shareConfig.titleBottomSpacing
            exportConfig.paddingBottom = shareConfig.paddingBottom
            exportConfig.paddingLeft = shareConfig.paddingLeft
            exportConfig.paddingRight = shareConfig.paddingRight
            exportConfig.paddingTop = shareConfig.paddingTop
            exportConfig.headerPaddingBottom = shareConfig.headerPaddingBottom
            exportConfig.headerPaddingLeft = shareConfig.headerPaddingLeft
            exportConfig.headerPaddingRight = shareConfig.headerPaddingRight
            exportConfig.headerPaddingTop = shareConfig.headerPaddingTop
            exportConfig.footerPaddingBottom = shareConfig.footerPaddingBottom
            exportConfig.footerPaddingLeft = shareConfig.footerPaddingLeft
            exportConfig.footerPaddingRight = shareConfig.footerPaddingRight
            exportConfig.footerPaddingTop = shareConfig.footerPaddingTop
            exportConfig.showHeaderLine = shareConfig.showHeaderLine
            exportConfig.showFooterLine = shareConfig.showFooterLine
            exportConfig.tipHeaderLeft = shareConfig.tipHeaderLeft
            exportConfig.tipHeaderMiddle = shareConfig.tipHeaderMiddle
            exportConfig.tipHeaderRight = shareConfig.tipHeaderRight
            exportConfig.tipFooterLeft = shareConfig.tipFooterLeft
            exportConfig.tipFooterMiddle = shareConfig.tipFooterMiddle
            exportConfig.tipFooterRight = shareConfig.tipFooterRight
            exportConfig.tipColor = shareConfig.tipColor
            exportConfig.headerMode = shareConfig.headerMode
            exportConfig.footerMode = shareConfig.footerMode
        }
        return exportConfig
    }

    fun import(byteArray: ByteArray): Config {
        val configZipPath = FileUtils.getPath(appCtx.externalCache, "readConfig.zip")
        FileUtils.delete(configZipPath)
        val zipFile = FileUtils.createFileIfNotExist(configZipPath)
        zipFile.writeBytes(byteArray)
        val configDir = appCtx.externalCache.getFile("readConfig")
        configDir.createFolderReplace()
        ZipUtils.unZipToPath(zipFile, configDir)
        val configFile = configDir.getFile(configFileName)
        val config: Config = GSON.fromJsonObject<Config>(configFile.readText()).getOrThrow()
        // Imported legacy archives must not select device-local font copies.
        config.titleCustomFont = ""
        config.commonTipAppearance = config.commonTipAppearance?.copy(customFont = "")
        config.headerTipAppearance = config.headerTipAppearance?.copy(customFont = "")
        config.footerTipAppearance = config.footerTipAppearance?.copy(customFont = "")
        if (config.textFont.isNotEmpty()) {
            val fontName = config.textFont
            val fontPath =
                FileUtils.getPath(appCtx.externalFiles, "font", fontName)
            val fontFile = configDir.getFile(fontName)
            if (fontFile.exists()) {
                if (!FileUtils.exist(fontPath)) {
                    fontFile.copyTo(File(fontPath))
                }
                config.textFont = fontPath
            } else {
                config.textFont = ""
            }
        }
        if (config.bgType == 2) {
            val bgName = FileUtils.getName(config.bgStr)
            config.bgStr = bgName
            val bgPath = FileUtils.getPath(appCtx.externalFiles, "bg", bgName)
            if (!FileUtils.exist(bgPath)) {
                val bgFile = configDir.getFile(bgName)
                if (bgFile.exists()) {
                    bgFile.copyTo(File(bgPath))
                }
            }
            config.bgStr = bgPath
        } else if (config.bgType == 0) {
            config.bgStr.toColorInt()
        }
        if (config.bgTypeNight == 2) {
            val bgName = FileUtils.getName(config.bgStrNight)
            config.bgStrNight = bgName
            val bgPath = FileUtils.getPath(appCtx.externalFiles, "bg", bgName)
            if (!FileUtils.exist(bgPath)) {
                val bgFile = configDir.getFile(bgName)
                if (bgFile.exists()) {
                    bgFile.copyTo(File(bgPath))
                }
            }
            config.bgStrNight = bgPath
        } else if (config.bgTypeNight == 0) {
            config.bgStrNight.toColorInt()
        }
        if (config.bgTypeEInk == 2) {
            val bgName = FileUtils.getName(config.bgStrEInk)
            config.bgStrEInk = bgName
            val bgPath = FileUtils.getPath(appCtx.externalFiles, "bg", bgName)
            if (!FileUtils.exist(bgPath)) {
                val bgFile = configDir.getFile(bgName)
                if (bgFile.exists()) {
                    bgFile.copyTo(File(bgPath))
                }
            }
            config.bgStrEInk = bgPath
        } else if (config.bgTypeEInk == 0) {
            config.bgStrEInk.toColorInt()
        }
        config.curTextColor()
        return config
    }

    @Keep
    data class Config(
        var name: String = "",
        var bgStr: String = "#EEEEEE",//白天背景
        var bgStrNight: String = "#000000",//夜间背景
        var bgStrEInk: String = "#FFFFFF",//EInk背景
        var inkProgress: Boolean = false,
        var inkTitle: Boolean = false,
        var letteringDay: String? = null,
        var letteringNight: String? = null,
        var letteringEInk: String? = null,
        var inkTipsSize: Int = 12,
        var inkTipsOpacity: Int = 100,
        var inkTipsRadius: Int = 0,
        var inkBlur: Int = 0,
        var inkBrightness: Int = 100,
        var inkMask: Int = 0,
        var bgAlpha: Int = 100,//背景透明度
        // -1 preserves the old shared effect until a reading preset is initialized.
        var inkBlurNight: Int = -1,
        var inkBrightnessNight: Int = -1,
        var inkMaskNight: Int = -1,
        var bgAlphaNight: Int = -1,
        var bgType: Int = 0,//白天背景类型 0:颜色, 1:assets图片, 2其它图片
        var bgTypeNight: Int = 0,//夜间背景类型
        var bgTypeEInk: Int = 0,//EInk背景类型
        private var darkStatusIcon: Boolean = true,//白天是否暗色状态栏
        private var darkStatusIconNight: Boolean = false,//晚上是否暗色状态栏
        private var darkStatusIconEInk: Boolean = true,
        private var textColor: String = "#3E3D3B",//白天文字颜色
        private var textColorNight: String = "#ADADAD",//夜间文字颜色
        private var textColorEInk: String = "#000000",
        private var pageAnim: Int = 0,//翻页动画
        private var pageAnimEInk: Int = 4,
        var textFont: String = "",//字体
        var textBold: Int = 0,//旧版三档字重，为兼容旧版主题保留
        var textWeight: Int = 0,//0 = 按旧版 textBold；100..900 = 精确字重
        var textSize: Int = 20,//文字大小
        var letterSpacing: Float = 0.1f,//字间距
        var lineSpacingExtra: Int = 12,//行间距
        var paragraphSpacing: Int = 2,//段距
        var commentTint: Int = 0,
        var titleFace: Int = 0,
        var titleCustomFont: String = "", // app-owned imported font name
        var titleMode: Int = 0,//标题位置 0:居左 1:居中 2:隐藏
        var titleSize: Int = 0,
        var titleTopSpacing: Int = 0,
        var titleBottomSpacing: Int = 0,
        var paragraphIndent: String = "　　",//段落缩进
        var underlineStyle: String? = null,
        var underline: Boolean = false, //下划线
        var paddingBottom: Int = 6,
        var paddingLeft: Int = 16,
        var paddingRight: Int = 16,
        var paddingTop: Int = 6,
        var headerPaddingBottom: Int = 0,
        var headerPaddingLeft: Int = 16,
        var headerPaddingRight: Int = 16,
        var headerPaddingTop: Int = 0,
        var footerPaddingBottom: Int = 6,
        var footerPaddingLeft: Int = 16,
        var footerPaddingRight: Int = 16,
        var footerPaddingTop: Int = 6,
        var showHeaderLine: Boolean = false,
        var showFooterLine: Boolean = true,
        var tipHeaderLeft: Int = ReadTipConfig.time,
        var tipHeaderMiddle: Int = ReadTipConfig.none,
        var tipHeaderRight: Int = ReadTipConfig.battery,
        var tipFooterLeft: Int = ReadTipConfig.chapterTitle,
        var tipFooterMiddle: Int = ReadTipConfig.none,
        var tipFooterRight: Int = ReadTipConfig.pageAndTotal,
        var tipColor: Int = 0,
        var tipDividerColor: Int = -1,
        var headerMode: Int = 0,
        var footerMode: Int = 0,
        var separateTipStyles: Boolean = false,
        var commonTipAppearance: TipAppearance? = null,
        var headerTipAppearance: TipAppearance? = null,
        var footerTipAppearance: TipAppearance? = null,
        // Stable template ids; 0 retains the original water-ink motif.
        var inkTitleStyle: Int = 0
    ) {

        val effectiveTextWeight: Int
            get() = resolveReaderTextWeight(textWeight, textBold)

        internal val legacyTitleBold: Int
            get() = if (textWeight in 100..900) legacyTextBold(textWeight) else textBold

        internal fun withTextWeight(weight: Int): Config = weight.coerceIn(100, 900).let {
            copy(textWeight = it, textBold = legacyTextBold(it))
        }

        /** Old layouts have no appearance object; retain all original values until edited. */
        fun tipAppearance(header: Boolean? = null): TipAppearance {
            val common = commonTipAppearance ?: TipAppearance(
                size = inkTipsSize, opacity = inkTipsOpacity, radius = inkTipsRadius,
                colorDay = tipColor, dividerDay = tipDividerColor)
            return when {
                header == null || !separateTipStyles -> common
                header == true -> headerTipAppearance ?: common
                else -> footerTipAppearance ?: common
            }.normalized()
        }

        fun switchTipStyles(separate: Boolean) {
            if (separate && !separateTipStyles) {
                val common = tipAppearance()
                if (headerTipAppearance == null) headerTipAppearance = common
                if (footerTipAppearance == null) footerTipAppearance = common
            }
            separateTipStyles = separate
        }

        fun writeTipAppearance(header: Boolean?, appearance: TipAppearance) {
            when {
                header == null || !separateTipStyles -> {
                    commonTipAppearance = appearance
                    // Keep the original shared fields usable by legacy imports/readers.
                    inkTipsSize = appearance.size
                    inkTipsOpacity = appearance.opacity
                    inkTipsRadius = appearance.radius
                    tipColor = appearance.colorDay
                    tipDividerColor = appearance.dividerDay
                }
                header == true -> headerTipAppearance = appearance
                else -> footerTipAppearance = appearance
            }
        }

        @Transient
        private var textColorIntEInk = -1

        @Transient
        private var textColorIntNight = -1

        @Transient
        private var textColorInt = -1

        @Transient
        private var initColorInt = false

        private fun initColorInt() {
            textColorIntEInk = Color.parseColor(textColorEInk)
            textColorIntNight = Color.parseColor(textColorNight)
            textColorInt = Color.parseColor(textColor)
            initColorInt = true
        }

        fun setCurTextColor(color: Int, period: ReadingColorPeriod = ReadingColorPeriod.current()) {
            when (period) {
                ReadingColorPeriod.E_INK -> {
                    textColorEInk = "#${color.hexString}"
                    textColorIntEInk = color
                }

                ReadingColorPeriod.NIGHT -> {
                    textColorNight = "#${color.hexString}"
                    textColorIntNight = color
                }

                else -> {
                    textColor = "#${color.hexString}"
                    textColorInt = color
                }
            }
        }

        var currentLettering: String?
            get() = lettering(ReadingColorPeriod.current())
            set(value) = setLettering(ReadingColorPeriod.current(), value)

        fun lettering(period: ReadingColorPeriod): String? = when (period) {
            ReadingColorPeriod.E_INK -> letteringEInk
            ReadingColorPeriod.NIGHT -> letteringNight
            ReadingColorPeriod.DAY -> letteringDay
        }

        fun setLettering(period: ReadingColorPeriod, value: String?) {
            when (period) {
                ReadingColorPeriod.E_INK -> letteringEInk = value
                ReadingColorPeriod.NIGHT -> letteringNight = value
                ReadingColorPeriod.DAY -> letteringDay = value
            }
        }

        fun curTextColor(period: ReadingColorPeriod = ReadingColorPeriod.current()): Int {
            if (!initColorInt) initColorInt()
            return when (period) {
                ReadingColorPeriod.E_INK -> textColorIntEInk
                ReadingColorPeriod.NIGHT -> textColorIntNight
                ReadingColorPeriod.DAY -> textColorInt
            }
        }

        fun setCurStatusIconDark(isDark: Boolean, period: ReadingColorPeriod = ReadingColorPeriod.current()) {
            when (period) {
                ReadingColorPeriod.E_INK -> darkStatusIconEInk = isDark
                ReadingColorPeriod.NIGHT -> darkStatusIconNight = isDark
                ReadingColorPeriod.DAY -> darkStatusIcon = isDark
            }
        }

        fun curStatusIconDark(period: ReadingColorPeriod = ReadingColorPeriod.current()): Boolean = when (period) {
            ReadingColorPeriod.E_INK -> darkStatusIconEInk
            ReadingColorPeriod.NIGHT -> darkStatusIconNight
            ReadingColorPeriod.DAY -> darkStatusIcon
        }

        fun setCurPageAnim(@PageAnim.Anim anim: Int) {
            when {
                AppConfig.isEInkMode -> pageAnimEInk = anim
                else -> pageAnim = anim
            }
        }

        fun curPageAnim(): Int {
            return when {
                AppConfig.isEInkMode -> pageAnimEInk
                else -> pageAnim
            }
        }

        data class BackgroundEffects(val blur: Int, val brightness: Int, val mask: Int, val alpha: Int)

        fun backgroundEffects(night: Boolean): BackgroundEffects = if (night) {
            BackgroundEffects(
                inkBlurNight.takeIf { it >= 0 } ?: inkBlur,
                inkBrightnessNight.takeIf { it >= 0 } ?: inkBrightness,
                inkMaskNight.takeIf { it >= 0 } ?: inkMask,
                bgAlphaNight.takeIf { it >= 0 } ?: bgAlpha
            )
        } else BackgroundEffects(inkBlur, inkBrightness, inkMask, bgAlpha)

        fun setBackgroundEffects(night: Boolean, effects: BackgroundEffects) {
            if (night) {
                inkBlurNight = effects.blur
                inkBrightnessNight = effects.brightness
                inkMaskNight = effects.mask
                bgAlphaNight = effects.alpha
            } else {
                inkBlur = effects.blur
                inkBrightness = effects.brightness
                inkMask = effects.mask
                bgAlpha = effects.alpha
            }
        }

        internal fun initializeNightBackgroundEffects() {
            // Read the old shared values once, before either period can be edited.
            setBackgroundEffects(true, backgroundEffects(true))
        }

        private val independentBackgroundEffects get() =
            inkBlurNight >= 0 || inkBrightnessNight >= 0 || inkMaskNight >= 0 || bgAlphaNight >= 0

        var currentBackgroundEffects: BackgroundEffects
            get() = paletteEffects(ReadingColorPeriod.current())
            set(value) = setPaletteEffects(ReadingColorPeriod.current(), value)

        fun paletteEffects(period: ReadingColorPeriod): BackgroundEffects =
            backgroundEffects(period == ReadingColorPeriod.NIGHT)

        fun setPaletteEffects(period: ReadingColorPeriod, value: BackgroundEffects) =
            setBackgroundEffects(independentBackgroundEffects && period == ReadingColorPeriod.NIGHT, value)

        internal fun textColorForPeriod(night: Boolean): Int {
            if (!initColorInt) initColorInt()
            return if (night) textColorIntNight else textColorInt
        }

        fun setCurBg(bgType: Int, bg: String, period: ReadingColorPeriod = ReadingColorPeriod.current()) {
            when (period) {
                ReadingColorPeriod.E_INK -> {
                    bgTypeEInk = bgType
                    bgStrEInk = bg
                }
                ReadingColorPeriod.NIGHT -> {
                    bgTypeNight = bgType
                    bgStrNight = bg
                }
                ReadingColorPeriod.DAY -> {
                    this.bgType = bgType
                    bgStr = bg
                }
            }
        }

        fun curBgStr(period: ReadingColorPeriod = ReadingColorPeriod.current()): String = when (period) {
            ReadingColorPeriod.E_INK -> bgStrEInk
            ReadingColorPeriod.NIGHT -> bgStrNight
            ReadingColorPeriod.DAY -> bgStr
        }

        fun curBgType(period: ReadingColorPeriod = ReadingColorPeriod.current()): Int = when (period) {
            ReadingColorPeriod.E_INK -> bgTypeEInk
            ReadingColorPeriod.NIGHT -> bgTypeNight
            ReadingColorPeriod.DAY -> bgType
        }

        private fun renderPaper(source: android.graphics.Bitmap, w: Int, h: Int, period: ReadingColorPeriod): android.graphics.Bitmap {
            val (inkBlur, inkBrightness, inkMask) = paletteEffects(period)
            if (inkBrightness == 100 && inkMask == 0 && inkBlur == 0) return source.resizeAndRecycle(w, h)
            val scale = if (inkBlur > 0) minOf(1f, 680f / maxOf(w, h)) else 1f
            val small = source.resizeAndRecycle((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            val paper = if (inkBlur > 0) small.stackBlur(inkBlur.coerceIn(1, 25)) else small
            val output = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(output)
            val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
            val gain = inkBrightness.coerceIn(50, 150) / 100f
            paint.colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply {
                setScale(gain, gain, gain, 1f)
            })
            canvas.drawBitmap(paper, null, android.graphics.Rect(0, 0, w, h), paint)
            val shade = if (period == ReadingColorPeriod.NIGHT) 0x00102223 else 0x00f7faf9
            canvas.drawColor(shade or ((inkMask.coerceIn(0, 100) * 255 / 100) shl 24))
            if (paper !== small) small.recycle()
            paper.recycle()
            return output
        }

        fun curBgDrawable(width: Int, height: Int, period: ReadingColorPeriod = ReadingColorPeriod.current()): Drawable {
            if (width == 0 || height == 0) {
                return ColorDrawable(appCtx.getCompatColor(R.color.background))
            }
            var bgDrawable: Drawable? = null
            val resources = appCtx.resources
            try {
                bgDrawable = when (curBgType(period)) {
                    0 -> ColorDrawable(Color.parseColor(curBgStr(period)))
                    3 -> BitmapDrawable(resources, renderPaper(readingPaper(curBgStr(period), width, height), width, height, period))
                    1 -> {
                        val path = "bg" + File.separator + curBgStr(period)
                        val bitmap = BitmapUtils.decodeAssetsBitmap(appCtx, path, width, height)
                        BitmapDrawable(resources, bitmap?.let { renderPaper(it, width, height, period) })
                    }

                    else -> {
                        val path = curBgStr(period).let {
                            if (it.contains(File.separator)) it
                            else FileUtils.getPath(appCtx.externalFiles, "bg", curBgStr(period))
                        }
                        val bitmap = BitmapUtils.decodeBitmap(path, width, height)
                        BitmapDrawable(resources, bitmap?.let { renderPaper(it, width, height, period) })
                    }
                }
            } catch (e: OutOfMemoryError) {
                e.printOnDebug()
            } catch (e: Exception) {
                e.printOnDebug()
            }
            return bgDrawable ?: ColorDrawable(appCtx.getCompatColor(R.color.background))
        }

        fun getBgPath(bgIndex: Int): String? {
            val bgType = when (bgIndex) {
                0 -> bgType
                1 -> bgTypeNight
                2 -> bgTypeEInk
                else -> error("unknown bgIndex: $bgIndex")
            }
            if (bgType != 2) {
                return null
            }
            val bgStr = when (bgIndex) {
                0 -> bgStr
                1 -> bgStrNight
                2 -> bgStrEInk
                else -> error("unknown bgIndex: $bgIndex")
            }
            val path = if (bgStr.contains(File.separator)) {
                bgStr
            } else {
                FileUtils.getPath(appCtx.externalFiles, "bg", bgStr)
            }
            return path
        }
    }
}
