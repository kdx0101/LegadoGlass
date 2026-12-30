package io.legado.app.ui.main

import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.R
import io.legado.app.data.appDb
import io.legado.app.data.entities.ReadRecordShow
import io.legado.app.help.config.AppConfig
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class ReadingStats(val days: Map<LocalDate, Long>, val books: List<ReadRecordShow>) {
    val total = books.sumOf { it.readTime }
    fun streak(today: LocalDate): Int {
        // An unfinished day does not break yesterday’s streak.
        var day = if (today in days) today else today.minusDays(1)
        var count = 0
        while (day in days) { count++; day = day.minusDays(1) }
        return count
    }
}

@Composable
internal fun readingStats(): ReadingStats? {
    val flow = remember {
        val dao = appDb.readRecordDao
        combine(dao.days(), dao.ranking()) { days, books ->
            ReadingStats(days.associate { LocalDate.ofEpochDay(it.day) to it.millis }, books)
        }.flowOn(Dispatchers.Default)
    }
    return flow.collectAsStateWithLifecycle(null).value
}

@Composable
internal fun currentDay(): LocalDate {
    val clock = remember {
        flow {
            while (true) {
                emit(LocalDate.now())
                delay(60000L - System.currentTimeMillis() % 60000L)
            }
        }
    }
    return clock.collectAsStateWithLifecycle(LocalDate.now()).value
}

internal fun duration(ms: Long): String {
    val min = ms / 60000
    return when {
        ms == 0L -> "0分"
        ms < 1000 -> "<1秒"
        min == 0L -> "${ms / 1000}秒"
        min < 60 -> "${min}分"
        min >= 6000 || min % 60 == 0L -> "${min / 60}小时"
        else -> "${min / 60}时${min % 60}分"
    }
}

private fun LocalDate.monday() = minusDays(dayOfWeek.value - 1L)
private const val weekdays = "一二三四五六日"

@Composable
internal fun Metrics(vararg pairs: Pair<String, String>) {
    Row(Modifier.fillMaxWidth()) {
        pairs.forEach { (label, value) ->
            Column(Modifier.weight(1f)) {
                Text(value, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp)
                Text(label, color = Ink.copy(.68f), fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable
private fun Bars(values: List<Long>, labels: List<String>, active: Int, compact: Boolean = false, select: ((Int) -> Unit)? = null) {
    val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (values.size > 12) 3.dp else 6.dp)) {
        values.forEachIndexed { i, value ->
            val color = if (i == active) Jade else Jade.copy(.65f)
            Column(Modifier.weight(1f).then(if (select == null) Modifier else Modifier.inkClick(true) { select(i) }).semantics { contentDescription = "${labels[i]}，${duration(value)}" },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(if (compact) 28.dp else 96.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    val fill = if (value == 0L) Ink.copy(.11f) else color
                    Spacer(Modifier.widthIn(max = if (compact) 9.dp else 22.dp).fillMaxWidth()
                        .heightIn(min = if (value == 0L) 2.dp else 5.dp)
                        .fillMaxHeight(value.toFloat() / max)
                        .background(Brush.verticalGradient(listOf(fill,fill.copy(alpha = fill.alpha * .48f))),
                            if (compact) CircleShape else RoundedCornerShape(5.dp)))
                }
                if (values.size <= 12) Text(labels[i], color = if (i == active) Jade else Ink.copy(.63f),
                    fontSize = 11.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable
internal fun ReadingCard(recording: Boolean, open: () -> Unit, enable: () -> Unit) {
    val today = currentDay()
    val summary = remember(today) {
        appDb.readRecordDao.homeDays(today.monday().toEpochDay(), today.toEpochDay()).map { rows ->
            ReadingStats(rows.associate { LocalDate.ofEpochDay(it.day) to it.millis }, emptyList())
        }.flowOn(Dispatchers.Default)
    }.collectAsStateWithLifecycle(null).value
    val week = remember(today, summary) { summary?.week(today) }
    val eink = AppConfig.isEInkMode
    GlassPane(Modifier.fillMaxWidth().padding(bottom = 12.dp), 24.dp, dark = isSystemInDarkTheme()) {
        if (!eink) {
            LakeArt(Modifier.matchParentSize().alpha(.21f), grid = true)
            Icon(painterResource(R.drawable.mozhou_sail), null,
                Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 14.dp).size(82.dp), tint = Jade.copy(.24f))
        }
        Column(Modifier.fillMaxWidth().inkClick { open() }.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("阅读足迹", Modifier.weight(1f), color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("详情", color = Jade, fontSize = 13.sp)
                Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(17.dp), tint = Jade)
            }
            if (!recording) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("已暂停记录阅读时长", Modifier.weight(1f), color = Ink.copy(.76f), fontSize = 14.sp)
                    Text("开启记录", Modifier.background(Jade.copy(.12f), CircleShape).inkClick(true, enable)
                        .padding(horizontal = 14.dp, vertical = 12.dp), color = Jade, fontSize = 14.sp)
                }
            } else if (week == null || summary == null) {
                Column(Modifier.fillMaxWidth().height(149.dp).semantics { contentDescription = "加载阅读统计" },
                    verticalArrangement = Arrangement.SpaceEvenly) {
                    listOf(.45f,.25f,1f,.82f).forEachIndexed { i, width ->
                        Spacer(Modifier.fillMaxWidth(width).height(if (i == 2) 38.dp else 16.dp)
                            .background(Ink.copy(.065f), RoundedCornerShape(8.dp)))
                    }
                }
            } else {
                var selected by remember(today) { mutableIntStateOf(today.dayOfWeek.value - 1) }
                Text(readingDuration(week[selected]), color = Ink, fontSize = 29.sp, lineHeight = 36.sp,
                    fontWeight = FontWeight.SemiBold, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                Text(if (selected == today.dayOfWeek.value - 1) "今日阅读" else "周${weekdays[selected]}阅读",
                    color = Jade, fontSize = 13.sp, lineHeight = 17.sp)
                Bars(week, weekdays.map { it.toString() }, selected, true) { selected = it }
                val streak = remember(summary, today) { summary.streak(today) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("连续阅读 $streak 天", Modifier.weight(1f), color = Ink.copy(.78f), fontSize = 13.sp)
                    Text("本周 ${duration(week.sum())}", color = Jade, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

internal fun ReadingStats.week(today: LocalDate): List<Long> {
    val start = today.monday()
    return List(7) { days[start.plusDays(it.toLong())] ?: 0L }
}

internal fun readingDuration(ms: Long): String {
    val minutes = ms / 60000
    return when {
        ms <= 0 -> "0 分钟"
        minutes == 0L -> "不足 1 分钟"
        minutes < 60 -> "$minutes 分钟"
        minutes % 60 == 0L -> "${minutes / 60} 小时"
        else -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
    }
}

@Composable
private fun Panel(body: @Composable ColumnScope.() -> Unit) {
    GlassPane(Modifier.fillMaxWidth(), 22.dp, dark = isSystemInDarkTheme()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = body)
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun Trends(stats: ReadingStats, today: LocalDate) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val start = when (mode) {
        0 -> today.monday()
        1 -> today.withDayOfMonth(1)
        else -> today.withDayOfYear(1)
    }
    val count = when (mode) { 0 -> 7; 1 -> start.lengthOfMonth(); else -> 12 }
    val values = remember(start, mode, stats) {
        if (mode == 2) {
            val months = LongArray(12)
            stats.days.forEach { (d, ms) -> if (d.year == start.year) months[d.monthValue - 1] += ms }
            months.toList()
        } else List(count) { stats.days[start.plusDays(it.toLong())] ?: 0L }
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(duration(values.sum()), Modifier.weight(1f), fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Ink)
            Row(Modifier.background(Jade.copy(.08f), CircleShape).padding(3.dp)) {
                listOf("本周","本月","今年").forEachIndexed { i, label ->
                    Text(label, Modifier.background(if (mode == i) Jade else Color.Transparent, CircleShape)
                        .inkClick(tick = true) { mode = i }.padding(horizontal = 10.dp, vertical = 8.dp),
                        fontSize = 13.sp, color = if (mode == i) Paper else Ink)
                }
            }
        }
        val labels = if (mode == 0) weekdays.map { it.toString() } else List(count) { (it + 1).toString() }
        Bars(values, labels, when (mode) { 0 -> today.dayOfWeek.value; 1 -> today.dayOfMonth; else -> today.monthValue } - 1)
        if (mode == 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(1, 8, 15, 22, count).forEach { Text("${it}日",fontSize = 11.sp,color = Ink.copy(.65f)) }
        }
        Metrics("累计阅读" to duration(stats.total), "累计书籍" to "${stats.books.size}本",
            "连续阅读" to "${stats.streak(today)}天")
    }
}

@Composable
private fun ReadingCalendar(stats: ReadingStats, today: LocalDate) {
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.from(today).plusMonths(offset.toLong())
    var selected by rememberSaveable(month.toString(), today.toEpochDay()) { mutableIntStateOf(if (offset == 0) today.dayOfMonth else 1) }
    val first = month.atDay(1).dayOfWeek.value - 1
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading("阅读日历")
            Spacer(Modifier.weight(1f))
            androidx.compose.material3.IconButton({ offset-- }, Modifier.size(38.dp)) {
                Icon(painterResource(R.drawable.ic_arrow_back), "上个月", Modifier.size(16.dp), tint = Jade)
            }
            Text("${month.year}年${month.monthValue}月", fontSize = 14.sp, color = Ink)
            androidx.compose.material3.IconButton({ offset++ }, Modifier.size(38.dp), enabled = offset < 0) {
                Icon(painterResource(R.drawable.ic_arrow_right), "下个月", Modifier.size(18.dp),
                    tint = if (offset == 0) Ink.copy(.2f) else Jade)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                weekdays.forEach { Text(it.toString(), Modifier.weight(1f), color = Ink.copy(.64f),
                    fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            }
            repeat((first + month.lengthOfMonth() + 6) / 7) { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(7) { column ->
                        val day = week * 7 + column - first + 1
                        val cell = Modifier.weight(1f).heightIn(min = 35.dp)
                        if (day !in 1..month.lengthOfMonth()) Spacer(cell) else {
                            val date = month.atDay(day)
                            val ms = stats.days[date] ?: 0L
                            val opacity = if (ms == 0L) .045f else .19f + .81f * (ms / 3600000f).coerceAtMost(1f)
                            val shape = RoundedCornerShape(10.dp)
                            val tap = if (date > today) Modifier else Modifier.inkClick(tick = true) { selected = day }
                            Box(cell.background(Jade.copy(opacity), shape)
                                .border(1.dp, if (day == selected) Jade else Color.Transparent, shape)
                                .then(tap), contentAlignment = Alignment.Center) {
                                Text(day.toString(), fontSize = 13.sp, color = when {
                                    date > today -> Ink.copy(.32f)
                                    opacity > .62f -> Paper
                                    else -> Ink
                                })
                            }
                        }
                    }
                }
            }
        }
        val time = stats.days[month.atDay(selected)]
        Text("${month.monthValue}月${selected}日  ·  " + (time?.let { duration(it) } ?: "暂无记录"),
            color = Jade, fontSize = 13.sp)
    }
}

@Composable
internal fun ReadingDetails(stats: ReadingStats?, today: LocalDate) {
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    if (stats == null) InkRipple() else LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottom + 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { Trends(stats, today) }
        item { ReadingCalendar(stats, today) }
        item {
            Text("累计时长和排行含历史记录。天数与趋势仅统计本机升级后的阅读。",
                color = Ink.copy(.7f), fontSize = 12.sp, lineHeight = 18.sp)
        }
        item { Heading("阅读时长排行") }
        if (stats.books.isEmpty()) item { InkStatus("暂无阅读记录") }
        itemsIndexed(stats.books, key = { _, book -> book.bookName }) { i, book ->
            GlassPane(Modifier.fillMaxWidth(), 18.dp, dark = isSystemInDarkTheme()) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text((i + 1).toString(), Modifier.padding(end = 12.dp), color = Jade, fontWeight = FontWeight.Bold)
                    Text(book.bookName, Modifier.weight(1f).padding(end = 8.dp), maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = Ink, fontSize = 15.sp)
                    Text(duration(book.readTime),color = Jade, fontSize = 14.sp)
                }
            }
        }
    }
}
