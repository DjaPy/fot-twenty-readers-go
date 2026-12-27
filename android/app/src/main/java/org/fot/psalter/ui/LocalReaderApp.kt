package org.fot.psalter.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.fot.psalter.data.FIRST_LOCAL_YEAR
import org.fot.psalter.data.LAST_LOCAL_YEAR
import org.fot.psalter.data.LocalState
import java.time.LocalDate

internal val ReaderYears = FIRST_LOCAL_YEAR..LAST_LOCAL_YEAR
internal val ReaderNumbers = 1..20

private val ReaderLight = lightColorScheme(
    primary = Color(0xFF174B38),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1EBDD),
    onPrimaryContainer = Color(0xFF0F3628),
    secondary = Color(0xFF4B6154),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE8DE),
    onSecondaryContainer = Color(0xFF1A3528),
    tertiary = Color(0xFF735B32),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCEBCB),
    onTertiaryContainer = Color(0xFF37260D),
    background = Color(0xFFFBF9F2),
    onBackground = Color(0xFF222820),
    surface = Color(0xFFFBF9F2),
    onSurface = Color(0xFF222820),
    surfaceVariant = Color(0xFFE2E8DE),
    onSurfaceVariant = Color(0xFF444D45),
    outline = Color(0xFF6E796E),
    outlineVariant = Color(0xFFC2CDC1),
    surfaceDim = Color(0xFFE0E3D9),
    surfaceBright = Color(0xFFFBF9F2),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F3EC),
    surfaceContainer = Color(0xFFEEEEE6),
    surfaceContainerHigh = Color(0xFFE8EAE1),
    surfaceContainerHighest = Color(0xFFE2E6DD),
    inverseSurface = Color(0xFF303831),
    inverseOnSurface = Color(0xFFF0F4EB),
    inversePrimary = Color(0xFFA6D7B7),
)

private val ReaderDark = darkColorScheme(
    primary = Color(0xFFA6D7B7),
    onPrimary = Color(0xFF0C3625),
    primaryContainer = Color(0xFF224735),
    onPrimaryContainer = Color(0xFFD4EDDD),
    secondary = Color(0xFFB9CEBE),
    onSecondary = Color(0xFF23392D),
    secondaryContainer = Color(0xFF304A3B),
    onSecondaryContainer = Color(0xFFDAECDF),
    tertiary = Color(0xFFDDC598),
    onTertiary = Color(0xFF3B2E15),
    tertiaryContainer = Color(0xFF524021),
    onTertiaryContainer = Color(0xFFF9E2B9),
    background = Color(0xFF131A16),
    onBackground = Color(0xFFE3EDE5),
    surface = Color(0xFF131A16),
    onSurface = Color(0xFFE3EDE5),
    surfaceVariant = Color(0xFF404D44),
    onSurfaceVariant = Color(0xFFBBC9BE),
    outline = Color(0xFF8A998E),
    outlineVariant = Color(0xFF404D44),
    surfaceDim = Color(0xFF131A16),
    surfaceBright = Color(0xFF343D37),
    surfaceContainerLowest = Color(0xFF0E150F),
    surfaceContainerLow = Color(0xFF18211B),
    surfaceContainer = Color(0xFF1E2821),
    surfaceContainerHigh = Color(0xFF263029),
    surfaceContainerHighest = Color(0xFF303A33),
    inverseSurface = Color(0xFFE3EDE5),
    inverseOnSurface = Color(0xFF27332B),
    inversePrimary = Color(0xFF174B38),
)

private enum class ReaderTab(val label: String) {
    Today("Сегодня"),
    Calendar("Календарь"),
    Pomin("Помин"),
    Groups("Группы"),
    Settings("Настройки"),
}

@Composable
fun LocalReaderApp(
    state: LocalState,
    today: LocalDate,
    onCreateGroup: (String, Int, Int, Int) -> Unit,
    onSelectGroup: (String) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onSetReminder: (Boolean, Int, Int) -> Unit,
    notificationsGranted: Boolean,
    onRequestNotifications: () -> Unit,
    backupContent: @Composable () -> Unit,
    pominContent: @Composable () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(ReaderTab.Today) }
    val tabStates = rememberSaveableStateHolder()
    BackHandler(enabled = tab != ReaderTab.Today) { tab = ReaderTab.Today }

    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) ReaderDark else ReaderLight) {
        Scaffold(
            bottomBar = { ReaderNavigation(tab, onSelect = { tab = it }) },
        ) { insets ->
            Column(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding()) {
                Text(
                    text = "Псалтирь",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                tabStates.SaveableStateProvider(tab.name) {
                    when (tab) {
                        ReaderTab.Today -> TodayScreen(state.activeGroup, today) { tab = ReaderTab.Groups }
                        ReaderTab.Calendar -> CalendarScreen(state.activeGroup, today)
                        ReaderTab.Pomin -> pominContent()
                        ReaderTab.Groups -> GroupsScreen(
                            groups = state.groups,
                            activeGroupId = state.activeGroup?.id,
                            defaultYear = today.year.coerceIn(ReaderYears),
                            onCreateGroup = onCreateGroup,
                            onSelectGroup = onSelectGroup,
                            onDeleteGroup = onDeleteGroup,
                        )
                        ReaderTab.Settings -> ReminderScreen(
                            reminder = state.reminder,
                            notificationsGranted = notificationsGranted,
                            onSetReminder = onSetReminder,
                            onRequestNotifications = onRequestNotifications,
                            backupContent = backupContent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderNavigation(selected: ReaderTab, onSelect: (ReaderTab) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Keep labels legible on narrow screens and when system text is enlarged.
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val barWidth = maxOf(maxWidth, (64 * ReaderTab.entries.size * fontScale).dp)
        NavigationBar(
            modifier = Modifier.horizontalScroll(rememberScrollState()).width(barWidth),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            ReaderTab.entries.forEach { item ->
                val requester = remember { BringIntoViewRequester() }
                if (item == selected) LaunchedEffect(selected, barWidth) { requester.bringIntoView() }
                NavigationBarItem(
                    selected = item == selected,
                    onClick = { onSelect(item) },
                    modifier = Modifier.bringIntoViewRequester(requester),
                    icon = { ReaderTabIcon(item) },
                    label = {
                        Text(item.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                    },
                )
            }
        }
    }
}

@Composable
private fun ReaderTabIcon(tab: ReaderTab) {
    val tint = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        withTransform({ scale(size.width / 24f, size.height / 24f, Offset.Zero) }) {
            val line = Stroke(width = 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val path = Path()
            when (tab) {
                ReaderTab.Today -> {
                    path.moveTo(12f, 6f)
                    path.quadraticTo(7.5f, 2.5f, 3f, 5f)
                    path.lineTo(3f, 19f)
                    path.quadraticTo(7.5f, 16.5f, 12f, 20f)
                    path.quadraticTo(16.5f, 16.5f, 21f, 19f)
                    path.lineTo(21f, 5f)
                    path.quadraticTo(16.5f, 2.5f, 12f, 6f)
                    path.lineTo(12f, 20f)
                }
                ReaderTab.Calendar -> {
                    path.moveTo(4f, 5f)
                    path.lineTo(20f, 5f)
                    path.lineTo(20f, 21f)
                    path.lineTo(4f, 21f)
                    path.close()
                    path.moveTo(8f, 3f)
                    path.lineTo(8f, 7f)
                    path.moveTo(16f, 3f)
                    path.lineTo(16f, 7f)
                    path.moveTo(4f, 10f)
                    path.lineTo(20f, 10f)
                    drawCircle(tint, radius = 1.4f, center = Offset(12f, 15.5f))
                }
                ReaderTab.Pomin -> {
                    path.moveTo(12f, 3f)
                    path.cubicTo(11f, 5.5f, 8.5f, 7f, 8.5f, 9.4f)
                    path.cubicTo(8.5f, 14f, 15.5f, 14f, 15.5f, 9.4f)
                    path.cubicTo(15.5f, 7f, 13f, 5.5f, 12f, 3f)
                    path.moveTo(9f, 15.5f)
                    path.lineTo(15f, 15.5f)
                    path.lineTo(15f, 21f)
                    path.moveTo(9f, 15.5f)
                    path.lineTo(9f, 21f)
                    path.moveTo(7f, 21f)
                    path.lineTo(17f, 21f)
                }
                ReaderTab.Groups -> {
                    drawCircle(tint, radius = 3f, center = Offset(9f, 8f), style = line)
                    path.moveTo(3f, 20f)
                    path.lineTo(3f, 18.5f)
                    path.cubicTo(3f, 12.5f, 15f, 12.5f, 15f, 18.5f)
                    path.lineTo(15f, 20f)
                    path.moveTo(16f, 5.2f)
                    path.cubicTo(20f, 4.7f, 20.8f, 10.5f, 17f, 11f)
                    path.moveTo(17f, 14.5f)
                    path.quadraticTo(21f, 15.5f, 21f, 20f)
                }
                ReaderTab.Settings -> {
                    for ((y, knob) in listOf(6f to 9f, 12f to 16f, 18f to 11f)) {
                        path.moveTo(3f, y)
                        path.lineTo(knob - 2f, y)
                        path.moveTo(knob + 2f, y)
                        path.lineTo(21f, y)
                        drawCircle(tint, radius = 2f, center = Offset(knob, y), style = line)
                    }
                }
            }
            drawPath(path, tint, style = line)
        }
    }
}

@Composable
internal fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineSmall,
    )
}
