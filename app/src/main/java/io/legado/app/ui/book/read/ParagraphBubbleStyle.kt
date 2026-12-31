package io.legado.app.ui.book.read

import io.legado.app.constant.EventBus
import io.legado.app.constant.PreferKey
import io.legado.app.utils.getPrefInt
import io.legado.app.utils.putPrefInt
import io.legado.app.utils.postEvent
import splitties.init.appCtx

internal enum class ParagraphBubbleStyle(val id: Int, val label: String) {
    OUTLINE(0, "留白线框"),
    JADE(1, "青玉胶囊"),
    DOT(2, "墨点数字"),
    DOUBLE(3, "叠语"),
    CLOUD(4, "云纹水墨"),
    CORNER(5, "极简角标");

    companion object {
        fun fromId(id: Int) = entries.firstOrNull { it.id == id } ?: JADE
    }
}

/** One style for all books and themes, recolored for the actual reading background. */
internal object ParagraphBubbleSetting {
    @Volatile var style = ParagraphBubbleStyle.fromId(appCtx.getPrefInt(PreferKey.paragraphBubbleStyle, ParagraphBubbleStyle.JADE.id))
        private set

    fun select(next: ParagraphBubbleStyle) {
        if (style == next) return
        appCtx.putPrefInt(PreferKey.paragraphBubbleStyle, next.id)
        style = next
        postEvent(EventBus.UP_CONFIG, arrayListOf(9, 6, 11))
    }
}
