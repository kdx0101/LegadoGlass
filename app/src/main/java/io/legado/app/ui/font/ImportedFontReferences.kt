package io.legado.app.ui.font

import android.content.Context
import io.legado.app.help.config.ReadBookConfig.Config
import java.io.File

/** A backup transports a private font's plain name, never its absolute device path. */
internal object ImportedFontReferences {
    private const val FONT_PREFIX = "mozhou-font:"

    internal fun backedName(name: String, names: Set<String>): String =
        name.takeIf { it in names }?.let { FONT_PREFIX + it }.orEmpty()

    internal fun restoredName(value: String, names: Map<String, String>?, keepLegacy: Boolean): String =
        when {
            value.startsWith(FONT_PREFIX) -> names?.get(value.removePrefix(FONT_PREFIX)).orEmpty()
            names != null -> names[value].orEmpty()
            keepLegacy -> value
            else -> ""
        }

    fun forBackup(context: Context, config: Config, names: Set<String>, keepExternal: Boolean): Config =
        config.copy().apply {
            textFont = when {
                textFont == "serif" -> "serif"
                ImportedFontStore.owns(context, textFont) ->
                    backedName(File(textFont).name, names)
                keepExternal -> textFont
                else -> ""
            }
            titleCustomFont = backedName(titleCustomFont, names)
            commonTipAppearance = commonTipAppearance?.let { it.copy(customFont = backedName(it.customFont, names)) }
            headerTipAppearance = headerTipAppearance?.let { it.copy(customFont = backedName(it.customFont, names)) }
            footerTipAppearance = footerTipAppearance?.let { it.copy(customFont = backedName(it.customFont, names)) }
        }

    fun restoredBody(context: Context, value: String, names: Map<String, String>?, keepExternal: Boolean): String =
        when {
            value == "serif" -> value
            value.startsWith(FONT_PREFIX) -> names?.get(value.removePrefix(FONT_PREFIX))
                ?.let { ImportedFontStore.pathForName(context, it) }.orEmpty()
            keepExternal -> value
            else -> ""
        }

    /** Older backups (no font archive) retain their previous local reference behavior. */
    fun restoreLayout(context: Context, config: Config, names: Map<String, String>?): Config =
        config.copy().apply {
            textFont = restoredBody(context, textFont, names, keepExternal = true)
            titleCustomFont = restoredName(titleCustomFont, names, keepLegacy = true)
            commonTipAppearance = commonTipAppearance?.let { it.copy(customFont = restoredName(it.customFont, names, keepLegacy = true)) }
            headerTipAppearance = headerTipAppearance?.let { it.copy(customFont = restoredName(it.customFont, names, keepLegacy = true)) }
            footerTipAppearance = footerTipAppearance?.let { it.copy(customFont = restoredName(it.customFont, names, keepLegacy = true)) }
        }
}
