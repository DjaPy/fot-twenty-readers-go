package org.fot.psalter.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.fot.psalter.data.LocalGroup
import org.fot.psalter.domain.CalendarEngine
import org.fot.psalter.domain.ScheduleEntry
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val RussianLocale = Locale.forLanguageTag("ru-RU")
private val TodayDateFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM uuuu 'г.'", RussianLocale)
private val CalendarDayFormat = DateTimeFormatter.ofPattern("d MMMM, EEEE", RussianLocale)
private val MonthFormat = DateTimeFormatter.ofPattern("LLLL uuuu", RussianLocale)
private val FirstMonth = YearMonth.of(ReaderYears.first, 1)
private val LastMonth = YearMonth.of(ReaderYears.last, 12)

@Composable
internal fun TodayScreen(group: LocalGroup?, today: LocalDate, onOpenGroups: () -> Unit) {
    val schedule = remember(group, today.year) { scheduleFor(group, today.year) }
    val reading = schedule.getOrNull(today.dayOfYear - 1)?.kathisma
    val nextReading = remember(group, today, schedule) {
        if (group == null || today.year !in ReaderYears) {
            null
        } else if (today.year < group.baseYear) {
            scheduleFor(group, group.baseYear).firstOrNull { it.kathisma > 0 }
        } else {
            schedule.firstOrNull { it.date > today && it.kathisma > 0 }
                ?: scheduleFor(group, today.year + 1).firstOrNull { it.kathisma > 0 }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionHeading("Сегодня")
        Text(today.format(TodayDateFormat).capitalized(), style = MaterialTheme.typography.titleMedium)
        if (group == null) {
            Text("Создайте или выберите группу, чтобы увидеть своё чтение.")
            Button(onClick = onOpenGroups) { Text("К группам") }
        } else {
            GroupIdentity(group)
            val hasReading = reading != null && reading > 0
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = if (hasReading) {
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else {
                    CardDefaults.cardColors()
                },
            ) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = when (reading) {
                            null -> if (today.year < group.baseYear && today.year in ReaderYears) {
                                "Расписание ещё не началось"
                            } else {
                                "Расписание недоступно"
                            }
                            0 -> "Сегодня чтения нет"
                            else -> "Кафизма № $reading"
                        },
                        style = if (hasReading) {
                            MaterialTheme.typography.displaySmall
                        } else {
                            MaterialTheme.typography.headlineSmall
                        },
                    )
                    when {
                        today.year !in ReaderYears -> Text("Поддерживаются даты с ${ReaderYears.first} по ${ReaderYears.last} год.")
                        today.year < group.baseYear -> Text("Расписание группы начинается в ${group.baseYear} г.")
                    }
                }
            }
            if (nextReading != null) {
                Column(
                    Modifier.semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Следующее чтение", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${nextReading.date.format(TodayDateFormat).capitalized()} · Кафизма № ${nextReading.kathisma}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CalendarScreen(group: LocalGroup?, today: LocalDate) {
    val currentMonth = YearMonth.from(today)
    var browsedMonth by rememberSaveable { mutableStateOf<String?>(null) }
    var todayJump by rememberSaveable { mutableStateOf(0) }
    val month = browsedMonth?.let(YearMonth::parse) ?: currentMonth.coerceIn(FirstMonth, LastMonth)
    val schedule = remember(group, month.year) { scheduleFor(group, month.year) }

    Column(Modifier.fillMaxSize()) {
        SectionHeading(
            month.format(MonthFormat).capitalized(),
            Modifier.padding(start = 20.dp, top = 16.dp, end = 20.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonthArrow("‹", "Предыдущий месяц", enabled = month > FirstMonth) {
                browsedMonth = month.minusMonths(1).toString()
            }
            TextButton(
                onClick = {
                    browsedMonth = null
                    todayJump++
                },
                enabled = currentMonth in FirstMonth..LastMonth && (month != currentMonth || group != null),
                modifier = Modifier.weight(1f).sizeIn(minHeight = 48.dp),
            ) { Text("К сегодняшнему дню", textAlign = TextAlign.Center) }
            MonthArrow("›", "Следующий месяц", enabled = month < LastMonth) {
                browsedMonth = month.plusMonths(1).toString()
            }
        }
        if (group != null) {
            Text(
                "Чтец № ${group.readerNumber} · ${group.name}",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (group != null && month.year < group.baseYear) {
            Text(
                "Расписание группы начинается в ${group.baseYear} г.",
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        key(month, todayJump, group?.id) {
            val initialDayIndex = if (month == currentMonth && group != null) {
                (today.dayOfMonth - 2).coerceAtLeast(0)
            } else {
                0
            }
            LazyColumn(
                state = rememberLazyListState(initialFirstVisibleItemIndex = initialDayIndex),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (group == null) {
                    item { Text("Создайте или выберите группу на вкладке «Группы», чтобы увидеть расписание.") }
                } else {
                    items(month.lengthOfMonth(), key = { it + 1 }) { index ->
                        val date = month.atDay(index + 1)
                        CalendarDay(date, date == today, schedule.getOrNull(date.dayOfYear - 1)?.kathisma)
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupIdentity(group: LocalGroup) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(group.name, style = MaterialTheme.typography.titleMedium)
        Text("Чтец № ${group.readerNumber}", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MonthArrow(symbol: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = label },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(symbol, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun CalendarDay(date: LocalDate, isToday: Boolean, kathisma: Int?) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (isToday) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.semantics(mergeDescendants = true) {}.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(date.format(CalendarDayFormat), style = MaterialTheme.typography.bodyLarge)
                if (isToday) Text("Сегодня", style = MaterialTheme.typography.labelMedium)
            }
            Text(
                text = when (kathisma) {
                    null -> "Нет расписания"
                    0 -> "Нет чтения"
                    else -> "Кафизма № $kathisma"
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.End,
            )
        }
    }
}

private fun scheduleFor(group: LocalGroup?, year: Int): List<ScheduleEntry> {
    if (group == null || year !in ReaderYears || year < group.baseYear) return emptyList()
    val offset = CalendarEngine.offsetForYear(group.baseYear, group.startOffset, year)
    return CalendarEngine.build(year, offset, group.readerNumber)
}

private fun String.capitalized(): String = replaceFirstChar { it.titlecase(RussianLocale) }
