package io.legado.app.ui.main

import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookGroup
import io.legado.app.help.book.*
import java.text.Collator
import java.util.Locale

internal fun acceptDirectory(received: Int, stored: Int) = received > 0 && received >= stored

private val statusField = Regex("""(?:书籍状态|连载状态|作品状态|状态)\s*[:：]\s*(已?完[结本]|连载中?)""")
private val categoryField = Regex("""(?:书籍分类|作品分类|分类)\s*[:：]\s*([\p{L}]{2,10})""")
private val tagBreak = Regex("""[,，、|/\s·]+""")

internal class ShelfEntry(val book: Book, recorded: Boolean, marked: Int = 0, val pinned: Boolean = false) {
    private val tags = book.kind.orEmpty().split(tagBreak).filter { it.isNotBlank() }
    private val state = tags.firstOrNull { it in listOf("连载","连载中","已完结","已完本","完结","完本") }
        ?: statusField.find(book.intro.orEmpty())?.groupValues?.get(1)
    val ongoing = state?.startsWith("连载") == true
    val completed = state != null && !ongoing
    val serialLabel = state?.let { if (ongoing) "连载中" else "已完结" }
    val category = categoryField.find(book.intro.orEmpty())?.groupValues?.get(1)
        ?: tags.firstOrNull { it != state && it.length in 2..8 && it.all(Char::isLetter) }
    val labels = listOfNotNull(category, serialLabel).distinct()
    val total = book.totalChapterNum.coerceAtLeast(0)
    // Loading the directory also fills durChapterTitle for unopened books.
    val read = if (recorded || book.durChapterIndex > 0 || book.durChapterPos > 0)
        (book.durChapterIndex + 1).coerceIn(0, total) else 0
    val available = book.simulatedTotalChapterNum()
    val unread = (available - maxOf(read,marked)).coerceAtLeast(0)
    val progress = if (total == 0) 0f else read.toFloat() / total
    val endLabel = when {
        read == 0 || read < total -> null
        completed || book.isLocal -> "已读完"
        else -> "已追至最新"
    }
    val percent = when {
        read == 0 -> "待读"
        progress < .01f -> "<1%"
        else -> "${(progress * 100).toInt()}%"
    }
    val updateCount = book.lastCheckCount.takeIf {
        !book.isLocal && unread > 0 && it in 1 until total && book.latestChapterTime > book.durChapterTime
    }?.coerceAtMost(unread) ?: 0
    val hasUpdates = updateCount > 0
    val latest = book.latestChapterTitle?.takeIf { it.any(Char::isLetterOrDigit) }
}

internal val ShelfEntry.failed get() = book.isUpError

internal fun List<ShelfEntry>.recentReading(lastUrl: String?) =
    asSequence().filter { it.read > 0 }
        .sortedWith(compareByDescending<ShelfEntry> { it.book.durChapterTime }
            .thenByDescending { it.book.bookUrl == lastUrl })
        .take(5).toList()

// Keep the exact column when returning from a carousel, until that row scrolls away.
internal fun shelfAnchor(first: Int, previous: Int, columns: Int, size: Int): Int {
    if (size == 0) return -1
    val start = first.coerceIn(0, size - 1)
    return if (previous in start until minOf(size, start + columns)) previous else start
}
internal val ShelfEntry.online get() = !book.isLocal && !book.isWebFile
internal val ShelfEntry.supportsDirectory get() = !book.isAudio
internal val ShelfEntry.supportsSourceChange get() = online && !book.isAudio

/** An intentional book selection wins over a passive scroll anchor for one layout switch. */
internal fun switchShelfAnchor(size: Int, explicit: Int, current: Int, lastRead: Int,
                               firstVisible: Int?, columns: Int, fromCarousel: Boolean,
                               keepCurrent: Boolean): Int = when {
    size <= 0 -> -1
    fromCarousel && current in 0 until size -> current
    explicit in 0 until size -> explicit
    firstVisible == null && lastRead in 0 until size -> lastRead
    keepCurrent && current in 0 until size -> current
    else -> shelfAnchor(firstVisible ?: 0, current, columns, size)
}

internal fun shelfBadgeNumber(count: Int, compact: Boolean): String =
    if (compact && count > 999) "999+" else count.toString()
internal const val RECENT_GROUP = -101L
internal const val UPDATED_GROUP = -102L
internal val smartNames = linkedMapOf(RECENT_GROUP to "最近阅读",UPDATED_GROUP to "有更新",
    BookGroup.IdError to "更新失败",BookGroup.IdLocal to "本地书籍")

internal fun List<ShelfEntry>.inGroup(id: Long,mask: Long) = when(id) {
    RECENT_GROUP -> filter { it.read > 0 }.sortedByDescending { it.book.durChapterTime }.take(20)
    UPDATED_GROUP -> filter { it.hasUpdates }
    BookGroup.IdError -> filter { it.failed }
    BookGroup.IdLocal -> filter { it.book.isLocal }
    BookGroup.IdAudio -> filter { it.book.isAudio }
    else -> filter { inShelfGroup(it.book.group,id,mask) }
}

// Each category occupies two bits. Quick filters use the same values as the sheet.
internal fun List<ShelfEntry>.shelfFilter(code: Int) = filter { e ->
    val reading = when { e.read == 0 -> 2; e.total > 0 && e.read >= e.total -> 3; else -> 1 }
    val state = when { e.ongoing -> 1; e.completed -> 2; else -> 3 }
    val type = when { e.book.isAudio -> 3; e.book.isLocal -> 2; else -> 1 }
    (code and 3 == 0 || code and 3 == reading) &&
        (code shr 2 and 3 == 0 || code shr 2 and 3 == state) &&
        (code shr 6 and 3 == 0 || code shr 6 and 3 == type) &&
        when (code shr 4 and 3) { 1 -> e.hasUpdates; 2 -> e.unread > 0; 3 -> e.failed; else -> true }
}

internal fun List<ShelfEntry>.sortedForShelf(order: Int): List<ShelfEntry> = when (order) {
    1 -> sortedByDescending { it.book.durChapterTime }
    2 -> sortedByDescending { it.unread }
    4 -> sortedBy { it.book.order }
    5 -> sortedByDescending { maxOf(it.book.latestChapterTime,it.book.durChapterTime) }
    3 -> {
        val collator = Collator.getInstance(Locale.CHINA)
        sortedWith { a,b -> collator.compare(a.book.name,b.book.name) }
    }
    else -> sortedByDescending { it.book.latestChapterTime }
}


/** Fit the 5:7 cover within the measured remaining viewport, even on short screens. */
internal fun carouselCoverWidth(viewportWidth: Float, availableHeight: Float, size: Int): Float {
    val safeWidth = viewportWidth.coerceAtLeast(0f)
    val preferred = minOf(safeWidth * .51f, 272f) * (.88f + .12f * size.coerceIn(0, 2))
    return minOf(preferred, availableHeight.coerceAtLeast(0f) * (5f / 7f), safeWidth)
}

// The shelf grid has a pinned toolbar and one scrollable hero before its books.
internal const val SHELF_HEADER_ITEM_COUNT = 2

internal fun shelfToolbarCompact(heroTopPx: Int?, toolbarHeightPx: Int,
                                 thresholdPx: Int, scrolledBeyondHero: Boolean): Boolean =
    heroTopPx?.let { it < toolbarHeightPx - thresholdPx } ?: scrolledBeyondHero

// The shared primary-page dock and its content reserves use the same dimensions.
internal const val PRIMARY_DOCK_HEIGHT = 62
internal const val PRIMARY_DOCK_MARGIN = 12
internal const val PRIMARY_DOCK_OCCUPIED = PRIMARY_DOCK_HEIGHT + 2 * PRIMARY_DOCK_MARGIN

internal fun shelfAllFilterLabel(count: Int, summaryVisible: Boolean): String =
    if (summaryVisible) "全部" else "全部 $count"

internal fun primaryShelfRoutes(showDiscovery: Boolean): List<String> =
    if (showDiscovery) listOf("shelf", "discover", "settings") else listOf("shelf", "settings")

/** The physical shelves have their own column preference; the other three modes are unchanged. */
internal fun shelfLayoutColumns(mode: String?, gridColumns: Int, physicalColumns: Int): Int = when (mode) {
    "list" -> 1
    "grouped" -> GROUPED_SHELF_COLUMNS
    "physical" -> 3 + physicalColumns.coerceIn(0, 1)
    else -> 3 + gridColumns.coerceIn(0, 2)
}

internal fun physicalShelfFillers(size: Int, columns: Int): Int {
    if (size <= 0 || columns <= 0) return 0
    return (columns - size % columns) % columns
}

/** Place the selected recent book in the center and each other book once on either side. */
internal fun recentVolumeOffset(index: Int, selected: Int, size: Int): Int {
    if (size <= 1) return 0
    val forward = ((index - selected) % size + size) % size
    return if (forward > size / 2) forward - size else forward
}

internal const val GROUPED_SHELF_COLUMNS = 3

internal data class GroupedShelfSection(val id: Long, val title: String, val books: List<ShelfEntry>)

/** Only real user groups and ungrouped books. A book in two groups appears in both,
 * but never twice within one group or in the ungrouped section. Smart groups remain filters. */
internal fun groupedShelfSections(visible: List<ShelfEntry>, groups: List<BookGroup>, mask: Long): List<GroupedShelfSection> =
    (groups.filter { it.groupId > 0 }.distinctBy { it.groupId }.map { it.groupId to it.groupName } +
        (0L to "未分组")).mapNotNull { (id, name) ->
        val matching = visible.filter { inShelfGroup(it.book.group, id, mask) }.distinctBy { it.book.bookUrl }
        if (matching.isEmpty()) null else GroupedShelfSection(id, name, matching)
    }

/** The cover display always shows exactly three; narrower spines use available screen width. */
internal fun groupedShelfColumns(spines: Boolean, screenWidthDp: Int): Int =
    if (!spines) GROUPED_SHELF_COLUMNS else (screenWidthDp / 52).coerceIn(5, 10)

internal enum class ShelfSwipeAction { Pin, Move, More }

internal fun listSwipeActions(index: Int): List<ShelfSwipeAction> = when (index) {
    1 -> listOf(ShelfSwipeAction.Pin, ShelfSwipeAction.More)
    2 -> listOf(ShelfSwipeAction.Move, ShelfSwipeAction.More)
    else -> listOf(ShelfSwipeAction.Pin, ShelfSwipeAction.Move)
}

internal enum class PhysicalBookBinding(val spine: Float, val rise: Float, val base: Float) {
    Hardcover(.16f, .055f, .036f),
    Paperback(.085f, .027f, .018f),
    InkClassic(.135f, .045f, .03f)
}

internal fun physicalBookBinding(index: Int): PhysicalBookBinding =
    PhysicalBookBinding.entries.getOrNull(index) ?: PhysicalBookBinding.Hardcover

internal enum class PhysicalShelfMaterial { Glass, Wood, Minimal }

/** Stable persisted indices; unknown values fall back to the original glass shelf. */
internal fun physicalShelfMaterial(index: Int): PhysicalShelfMaterial =
    PhysicalShelfMaterial.entries.getOrNull(index) ?: PhysicalShelfMaterial.Glass

/** Only the all-group folder overview is two columns; opening a folder shows its books. */
internal fun groupedShelfGridColumns(presentation: Int, overview: Boolean, screenWidthDp: Int): Int =
    if (presentation == 2 && overview) 2 else groupedShelfColumns(presentation == 1, screenWidthDp)

internal fun groupedShelfFolderPreview(books: List<ShelfEntry>): List<ShelfEntry> = books.take(4)

internal fun groupedShelfPageCount(size: Int, columns: Int = GROUPED_SHELF_COLUMNS): Int =
    if (size <= 0) 0 else 1 + (size - 1) / columns.coerceAtLeast(1)

internal fun groupedShelfPageIndex(index: Int, columns: Int = GROUPED_SHELF_COLUMNS): Int =
    index.coerceAtLeast(0) / columns.coerceAtLeast(1)

internal fun groupedShelfPageStart(page: Int, columns: Int = GROUPED_SHELF_COLUMNS): Int =
    page.coerceAtLeast(0) * columns.coerceAtLeast(1)

/** Retain the precise selected book when changing density, if it remains on this page. */
internal fun groupedPageAnchorIndex(anchor: Int, page: Int, columns: Int, size: Int): Int {
    if (size <= 0) return -1
    val start = groupedShelfPageStart(page, columns).coerceIn(0, size - 1)
    return if (anchor in start until minOf(size, start + columns.coerceAtLeast(1))) anchor else start
}

/** Preserve supplementary characters in titles rather than splitting UTF-16 surrogate pairs. */
internal fun verticalSpineTitle(title: String): String = buildString {
    var index = 0
    val clean = title.trim()
    while (index < clean.length) {
        val code = clean.codePointAt(index)
        val next = index + Character.charCount(code)
        if (!Character.isWhitespace(code)) {
            if (isNotEmpty()) append('\n')
            append(clean.substring(index, next))
        }
        index = next
    }
}
