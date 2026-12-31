package io.legado.app.help.book

import com.google.gson.Gson
import io.legado.app.constant.AppPattern
import io.legado.app.constant.PreferKey
import io.legado.app.utils.getPrefBoolean
import splitties.init.appCtx
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.utils.GSON
import io.legado.app.utils.fromJsonObject
import java.net.URI

/** Some sources store a tap handler in the URL transformation field. Never run it on fetch. */
internal data class CommentImage(
    val image: String,
    val url: String?,
    val title: String,
    val cardText: String? = null,
    val countLabel: String? = null
) {
    val isGodComment get() = title == GOD_TITLE

    companion object {
        const val GOD_TITLE = "神评论"
        const val GOD_PREFERENCE = PreferKey.showGodComments
        private val godMarkers = listOf("【神评论】", "神评论：")
        private val compactJson = Gson()
        private val target = Regex("""^\s*['"](https?://[^'"\s]+)['"]""", RegexOption.IGNORE_CASE)

        fun displayFilter(): (String) -> String {
            val chapters = appCtx.getPrefBoolean(PreferKey.showChapterComments, true)
            val paragraphs = appCtx.getPrefBoolean(PreferKey.showParagraphComments, true)
            val god = appCtx.getPrefBoolean(GOD_PREFERENCE, true)
            return { line -> filter(line, chapters, paragraphs, god) }
        }

        /** Explicitly marked source text is shown as a local card; ordinary prose is not classified. */
        fun filter(line: String, chapters: Boolean, paragraphs: Boolean, god: Boolean): String {
            val trimmed = line.trimStart()
            val marker = godMarkers.firstOrNull { trimmed.startsWith(it) }
            if (marker != null) {
                val card = trimmed.removePrefix(marker).trim()
                if (!god || card.isEmpty()) return ""
                val metadata = compactJson.toJson(mapOf("commentType" to "god", "commentText" to card.take(4096)))
                return "<img src='mozhou:god-comment,$metadata'>"
            }
            if (chapters && paragraphs && god) return line
            if (!hasCommentMarker(line)) return line
            val matcher = AppPattern.imgPattern.matcher(line)
            val result = StringBuffer()
            while (matcher.find()) {
                val comment = matcher.group(1)?.let { parse(it) } ?: continue
                if ((comment.title == "本章说" && !chapters) ||
                    (comment.title == "段评" && !paragraphs) ||
                    (comment.isGodComment && !god)) {
                    matcher.appendReplacement(result, "")
                }
            }
            matcher.appendTail(result)
            return result.toString()
        }

        /** Split block cards out before layout so adjacent paragraph badges still stay inline. */
        fun splitGodCards(line: String): List<String> {
            if (!line.contains("commentType") && !line.contains("showGodComment") &&
                !line.contains("showGodCmt")) return listOf(line)
            val matcher = AppPattern.imgPattern.matcher(line)
            val parts = ArrayList<String>()
            var offset = 0
            while (matcher.find()) {
                if (parse(matcher.group(1).orEmpty())?.isGodComment != true) continue
                line.substring(offset, matcher.start()).takeIf { it.isNotBlank() }?.let(parts::add)
                parts.add(matcher.group())
                offset = matcher.end()
            }
            if (parts.isEmpty()) return listOf(line)
            line.substring(offset).takeIf { it.isNotBlank() }?.let(parts::add)
            return parts
        }

        /** Paragraph badges keep their inline layout; chapter banners and god comments are block cards. */
        fun hasBlockCard(line: String): Boolean {
            if (line.contains("showFanqieComment(") && line.contains("qtbzs")) return true
            if (!line.contains("commentType") && !line.contains("showGodComment") &&
                !line.contains("showGodCmt")) return false
            val matcher = AppPattern.imgPattern.matcher(line)
            while (matcher.find()) if (parse(matcher.group(1).orEmpty())?.isGodComment == true) return true
            return false
        }

        private fun hasCommentMarker(src: String): Boolean =
            src.contains("showFanqieComment") || src.contains("showCmt") ||
                src.contains("showGodComment") || src.contains("showGodCmt") ||
                src.contains("commentType")

        private fun explicitUrl(value: String?): String? {
            val url = value?.trim()?.takeIf { it.length in 1..65535 && it.none(Char::isWhitespace) }
                ?: return null
            val uri = runCatching { URI(url) }.getOrNull() ?: return null
            return url.takeIf { uri.scheme.equals("http", true) || uri.scheme.equals("https", true) }
                ?.takeIf { !uri.host.isNullOrBlank() && uri.userInfo == null }
        }

        fun parse(src: String): CommentImage? {
            if (!hasCommentMarker(src)) return null
            val separator = AnalyzeUrl.paramPattern.matcher(src)
            if (!separator.find()) return null
            val options = GSON.fromJsonObject<Map<String, Any>>(src.substring(separator.end()))
                .getOrNull() ?: return null
            val image = src.substring(0, separator.start())
            val kind = options["commentType"] as? String
            val explicitGod = kind == "god" || kind == "godComment" || kind == GOD_TITLE
            val handler = listOf("js", "click").firstNotNullOfOrNull { key ->
                val action = (options[key] as? String)?.trimStart() ?: return@firstNotNullOfOrNull null
                val title = when (action.substringBefore('(').trim()) {
                    "showFanqieComment" -> "本章说"
                    "showCmt" -> "段评"
                    "showGodComment", "showGodCmt" -> GOD_TITLE
                    else -> return@firstNotNullOfOrNull null
                }
                val url = target.find(action.substringAfter('('))?.groupValues?.get(1)
                    ?.takeIf { it.length < 65536 }
                title to url
            }
            val title = if (explicitGod) GOD_TITLE else handler?.first ?: return null
            if (title != GOD_TITLE) return CommentImage(image, handler?.second, title, countLabel =
                if (title == "段评") listOf("commentCount", "reviewCount", "cmtCount", "count")
                    .firstNotNullOfOrNull { key -> ParagraphCountLabel.fromValue(options[key]) } else null)

            // Only source-provided text and validated HTTP(S) links are used for native cards.
            val card = (options["commentText"] as? String)?.trim()?.take(4096)?.takeIf { it.isNotEmpty() }
            return CommentImage(image, explicitUrl(options["commentUrl"] as? String)
                ?: explicitUrl(handler?.second), GOD_TITLE, card)
        }
    }
}
