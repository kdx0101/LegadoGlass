package io.legado.app.ui.main

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssSource
import io.legado.app.help.source.removeSortCache
import io.legado.app.help.source.sortUrls
import io.legado.app.model.analyzeRule.AnalyzeUrl
import io.legado.app.model.rss.Rss
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.coroutines.coroutineContext

/**
 * The ordinary RSS address path remains strictly HTTP(S). Only the explicit advanced editor
 * accepts legacy request options or script expressions; preserve an imported address verbatim.
 * Validation never evaluates a rule.
 */
internal fun rssDraftAddress(input: String, original: String, advanced: Boolean): String? {
    if (original.isNotBlank() && input == original) return original
    val value = input.trim()
    rssWebUrl(value)?.let { return it }
    if (!advanced || value.isBlank()) return null
    if (value.startsWith("@js:", true) || value.startsWith("<js>", true) || value.startsWith("{{")) {
        return value
    }
    val firstRule = Regex("""\{\{|<js>|@js:|,\s*\{""", RegexOption.IGNORE_CASE)
        .find(value)?.range?.first ?: return null
    val prefix = value.substring(0, firstRule).trimEnd()
    val parsed = prefix.toHttpUrlOrNull()
    return value.takeIf {
        (parsed != null && parsed.username.isEmpty() && parsed.password.isEmpty()) ||
            // A complete authority may be supplied by a trusted dynamic expression.
            prefix.equals("http://", true) || prefix.equals("https://", true)
    }
}

/** Copy the entire imported source, not just fields visible in the simple editor. */
internal fun buildRssDraft(
    rules: RssSource,
    address: String,
    name: String,
    group: String,
    enabled: Boolean
): RssSource = rules.copy(sourceUrl = address, sourceName = name.trim(),
    sourceGroup = group.trim(), enabled = enabled)

/** Probe one category and the first matching article without inserting any articles or sources. */
internal suspend fun probeRssDraft(source: RssSource): String {
    val contentRule = source.ruleContent
    if (source.singleUrl) {
        if (contentRule.isNullOrBlank()) {
            val response = AnalyzeUrl(source.sourceUrl, source = source, coroutineContext = coroutineContext,
                hasLoginHeader = false).getStrResponseAwait()
            return if (response.raw.isSuccessful && !response.body.isNullOrBlank())
                "单页请求成功，正文显示请在网页模式中确认"
            else "单页请求未返回有效内容"
        }
        val content = Rss.getContentAwait(RssArticle(origin = source.sourceUrl, link = source.sourceUrl,
            title = source.sourceName), contentRule, source)
        return if (content.isNotBlank()) "单页正文解析成功（${content.length} 字符）"
        else "单页正文规则未匹配内容"
    }

    // A changed request header or JS library can affect an unchanged sort rule. Test fresh.
    source.removeSortCache()
    val categories = source.sortUrls()
    val (sort, address) = categories.firstOrNull()
        ?: return "分类规则未返回有效分类，请检查分类配置"
    val (articles, next) = Rss.getArticlesAwait(sort, address, source, 1)
    val valid = articles.filter { it.link.isNotBlank() }.distinctBy { it.link }
    if (valid.isEmpty()) return "未解析出有效文章，请检查列表、标题和链接规则"
    val sample = valid.first()
    val bodyStatus = if (contentRule.isNullOrBlank()) {
        "未设置正文规则，使用订阅正文或摘要"
    } else {
        val body = Rss.getContentAwait(sample, contentRule, source)
        if (body.isNotBlank()) "正文规则匹配成功（${body.length} 字符）" else "正文规则未匹配内容"
    }
    return buildString {
        append("解析成功 · ${valid.size} 篇文章")
        if (sort.isNotBlank()) append(" · ${sort.take(40)}")
        append("\n首篇：${sample.title.take(100)}")
        append("\n下一页：${if (next.isNullOrBlank()) "无" else "已解析"}")
        append("\n$bodyStatus")
    }
}

private fun String.ruleValue(): String? = takeUnless { it.isBlank() }

@Composable
internal fun RssRuleFields(
    tab: Int,
    draft: RssSource,
    address: String,
    name: String,
    group: String,
    enabled: Boolean,
    changeUrl: (String) -> Unit,
    changeName: (String) -> Unit,
    changeGroup: (String) -> Unit,
    changeEnabled: (Boolean) -> Unit,
    change: (RssSource) -> Unit
) {
    when (tab) {
        0 -> {
            InkInput(address, "订阅地址 / 请求规则", lines = 3, update = changeUrl)
            InkInput(name, "订阅名称", update = changeName)
            InkInput(group, "分组", update = changeGroup)
            InkInput(draft.sourceIcon, "图标地址") { change(draft.copy(sourceIcon = it)) }
            InkInput(draft.sourceComment.orEmpty(), "订阅说明", lines = 3) {
                change(draft.copy(sourceComment = it.ruleValue()))
            }
            RssRuleSwitch("启用订阅", enabled, changeEnabled)
            RssRuleSwitch("单页订阅（不解析列表）", draft.singleUrl) { change(draft.copy(singleUrl = it)) }
        }
        1 -> {
            Text("普通 RSS / Atom 无需设置列表规则。网页源可配置分类与文章解析。",
                color = Ink.copy(.65f), fontSize = 13.sp)
            InkInput(draft.sortUrl.orEmpty(), "分类规则（名称::地址）", lines = 5) {
                change(draft.copy(sortUrl = it.ruleValue()))
            }
            Text("内容布局", color = Ink, fontSize = 14.sp)
            PersonalTabs(listOf("列表", "大图", "双列", "瀑布流"),
                draft.articleStyle.takeIf { it in 0..3 } ?: 0,
                { change(draft.copy(articleStyle = it)) }, Modifier.fillMaxWidth())
            InkInput(draft.ruleArticles.orEmpty(), "文章列表", lines = 4) {
                change(draft.copy(ruleArticles = it.ruleValue()))
            }
            InkInput(draft.ruleNextPage.orEmpty(), "下一页规则", lines = 3) {
                change(draft.copy(ruleNextPage = it.ruleValue()))
            }
            InkInput(draft.ruleTitle.orEmpty(), "标题规则", lines = 3) {
                change(draft.copy(ruleTitle = it.ruleValue()))
            }
            RuleDetails("日期、摘要与图片") {
                InkInput(draft.rulePubDate.orEmpty(), "发布日期规则", lines = 3) {
                    change(draft.copy(rulePubDate = it.ruleValue()))
                }
                InkInput(draft.ruleDescription.orEmpty(), "摘要规则", lines = 4) {
                    change(draft.copy(ruleDescription = it.ruleValue()))
                }
                InkInput(draft.ruleImage.orEmpty(), "封面图片规则", lines = 3) {
                    change(draft.copy(ruleImage = it.ruleValue()))
                }
            }
            InkInput(draft.ruleLink.orEmpty(), "正文链接规则", lines = 3) {
                change(draft.copy(ruleLink = it.ruleValue()))
            }
            InkInput(draft.coverDecodeJs.orEmpty(), "封面解密 JS（兼容字段）", lines = 4) {
                change(draft.copy(coverDecodeJs = it.ruleValue()))
            }
        }
        2 -> {
            InkInput(draft.ruleContent.orEmpty(), "正文提取规则", lines = 5) {
                change(draft.copy(ruleContent = it.ruleValue()))
            }
            RuleDetails("网页显示与兼容规则") {
                Text("普通网页 JavaScript 按此源开关，规则注入与正文脚本仍需单独确认。",
                    color = Ink.copy(.65f), fontSize = 13.sp)
                RssRuleSwitch("允许 JavaScript", draft.enableJs) { change(draft.copy(enableJs = it)) }
                RssRuleSwitch("使用基础网址加载 HTML", draft.loadWithBaseUrl) {
                    change(draft.copy(loadWithBaseUrl = it))
                }
                InkInput(draft.style.orEmpty(), "网页 CSS 样式", lines = 4) { change(draft.copy(style = it.ruleValue())) }
                InkInput(draft.contentWhitelist.orEmpty(), "正文 URL 白名单", lines = 4) {
                    change(draft.copy(contentWhitelist = it.ruleValue()))
                }
                InkInput(draft.contentBlacklist.orEmpty(), "正文 URL 黑名单", lines = 4) {
                    change(draft.copy(contentBlacklist = it.ruleValue()))
                }
                InkInput(draft.injectJs.orEmpty(), "网页注入 JS（兼容字段）", lines = 5) {
                    change(draft.copy(injectJs = it.ruleValue()))
                }
                InkInput(draft.shouldOverrideUrlLoading.orEmpty(), "跳转拦截 JS（兼容字段）", lines = 5) {
                    change(draft.copy(shouldOverrideUrlLoading = it.ruleValue()))
                }
            }
        }
        else -> {
            InkInput(draft.header.orEmpty(), "请求头（JSON / JS）", lines = 5) {
                change(draft.copy(header = it.ruleValue()))
            }
            RssRuleSwitch("自动保存 Cookie", draft.enabledCookieJar != false) {
                change(draft.copy(enabledCookieJar = it))
            }
            InkInput(draft.concurrentRate.orEmpty(), "并发限制") { change(draft.copy(concurrentRate = it.ruleValue())) }
            InkInput(draft.jsLib.orEmpty(), "公共 JS 库", lines = 5) { change(draft.copy(jsLib = it.ruleValue())) }
            InkInput(draft.variableComment.orEmpty(), "自定义变量说明", lines = 3) {
                change(draft.copy(variableComment = it.ruleValue()))
            }
            InkInput(draft.loginUrl.orEmpty(), "登录地址 / 登录脚本", lines = 5) {
                change(draft.copy(loginUrl = it.ruleValue()))
            }
            InkInput(draft.loginUi.orEmpty(), "登录 UI（JSON）", lines = 5) {
                change(draft.copy(loginUi = it.ruleValue()))
            }
            InkInput(draft.loginCheckJs.orEmpty(), "登录检测 JS（兼容字段）", lines = 4) {
                change(draft.copy(loginCheckJs = it.ruleValue()))
            }
        }
    }
}

@Composable
private fun RuleDetails(label: String, fields: @Composable () -> Unit) {
    var expanded by rememberSaveable(label) { mutableStateOf(false) }
    TextButton({ expanded = !expanded }, Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), color = Ink)
        Text(if (expanded) "收起" else "展开", color = Jade)
    }
    if (expanded) fields()
}

@Composable
private fun RssRuleSwitch(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Ink, fontSize = 14.sp)
        InkToggle(value, change)
    }
}
