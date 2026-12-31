package io.legado.app.ui.main

import io.legado.app.data.entities.RssArticle
import io.legado.app.data.entities.RssSource

/** Standard feeds keep native reading; rule-based and single-page sources favor the web reader. */
internal fun subscriptionStartsInWeb(source: RssSource?, article: RssArticle): Boolean {
    if (source == null || !(source.singleUrl || !source.ruleArticles.isNullOrBlank() ||
            !source.sortUrl.isNullOrBlank())) return false
    return rssArticleWebUrl(article.origin, article.link, source) != null ||
        !article.content.isNullOrBlank() || !article.description.isNullOrBlank()
}

/** Do not prefetch inactive categories, load repeatedly on errors, or start concurrent page requests. */
internal fun shouldLoadMoreSubscription(active: Boolean, scrolling: Boolean, nearEnd: Boolean,
                                        pending: Boolean, error: Boolean, next: String?): Boolean =
    active && scrolling && nearEnd && !pending && !error && !next.isNullOrBlank()
