package io.legado.app.help.book

import io.legado.app.constant.AppPattern
import io.legado.app.constant.PreferKey
import io.legado.app.utils.getPrefBoolean
import splitties.init.appCtx
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.utils.GSON
import io.legado.app.utils.fromJsonObject

/** Some sources store a tap handler in the URL transformation field. Never run it on fetch. */
internal data class CommentImage(val image: String, val url: String?, val title: String) {
    companion object {
        private val target = Regex("""^\s*['"](https?://[^'"\s]+)['"]""", RegexOption.IGNORE_CASE)

        fun displayFilter(): (String) -> String {
            val chapters = appCtx.getPrefBoolean(PreferKey.showChapterComments,true)
            val paragraphs = appCtx.getPrefBoolean(PreferKey.showParagraphComments,true)
            if (chapters && paragraphs) return { it }
            return filter@{ line ->
                if (!line.contains("showFanqieComment") && !line.contains("showCmt")) return@filter line
                val matcher = AppPattern.imgPattern.matcher(line)
                val result = StringBuffer()
                while (matcher.find()) {
                    val comment = matcher.group(1)?.let { parse(it) } ?: continue
                    if ((comment.title == "本章说" && !chapters) || (comment.title == "段评" && !paragraphs)) {
                        matcher.appendReplacement(result,"")
                    }
                }
                matcher.appendTail(result).toString()
            }
        }

        fun parse(src: String): CommentImage? {
            if (!src.contains("showFanqieComment") && !src.contains("showCmt")) return null
            val separator = AnalyzeUrl.paramPattern.matcher(src)
            if (!separator.find()) return null
            val options = GSON.fromJsonObject<Map<String, Any>>(src.substring(separator.end()))
                .getOrNull() ?: return null
            for (key in listOf("js", "click")) {
                val action = (options[key] as? String)?.trimStart() ?: continue
                val title = when (action.substringBefore('(').trim()) {
                    "showFanqieComment" -> "本章说"
                    "showCmt" -> "段评"
                    else -> continue
                }
                val url = target.find(action.substringAfter('('))?.groupValues?.get(1)
                    ?.takeIf { it.length < 65536 }
                return CommentImage(src.substring(0, separator.start()), url, title)
            }
            return null
        }
    }
}
