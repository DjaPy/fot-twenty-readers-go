package org.fot.psalter.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.fot.psalter.data.LocalGroup
import org.fot.psalter.data.MAX_GROUP_NAME_LENGTH
import org.fot.psalter.data.ReminderSettings

@Composable
internal fun GroupsScreen(
    groups: List<LocalGroup>,
    activeGroupId: String?,
    defaultYear: Int,
    onCreateGroup: (String, Int, Int, Int) -> Unit,
    onSelectGroup: (String) -> Unit,
    onDeleteGroup: (String) -> Unit,
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    if (creating) {
        CreateGroupForm(
            defaultYear = defaultYear,
            onCancel = { creating = false },
            onCreate = { name, year, offset, reader ->
                onCreateGroup(name, year, offset, reader)
                creating = false
            },
        )
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().selectableGroup(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeading("Группы")
                    Text(
                        if (groups.isEmpty()) {
                            "Групп пока нет. Добавьте группу, чтобы получить расписание чтения на этом устройстве."
                        } else {
                            "Выберите группу, чтобы открыть её расписание на вкладках «Сегодня» и «Календарь»."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = { creating = true }) { Text("Создать группу") }
                }
            }
            items(groups, key = { it.id }) { group ->
                GroupCard(
                    group = group,
                    selected = group.id == activeGroupId,
                    onSelect = { onSelectGroup(group.id) },
                    onDelete = { pendingDeleteId = group.id },
                )
            }
        }
    }

    val groupToDelete = groups.find { it.id == pendingDeleteId }
    if (groupToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Удалить группу?") },
            text = { Text("Группа «${groupToDelete.name}» будет удалена с этого устройства.") },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) { Text("Отмена") }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDeleteId = null
                    onDeleteGroup(groupToDelete.id)
                }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}

@Composable
private fun CreateGroupForm(
    defaultYear: Int,
    onCancel: () -> Unit,
    onCreate: (String, Int, Int, Int) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var year by rememberSaveable { mutableStateOf(defaultYear.toString()) }
    var offset by rememberSaveable { mutableStateOf("1") }
    var reader by rememberSaveable { mutableStateOf("1") }
    val trimmedName = name.trim()
    val nameValid = trimmedName.isNotEmpty() && trimmedName.length <= MAX_GROUP_NAME_LENGTH
    val parsedYear = year.readIn(ReaderYears)
    val parsedOffset = offset.readIn(ReaderNumbers)
    val parsedReader = reader.readIn(ReaderNumbers)
    BackHandler(onBack = onCancel)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeading("Новая группа")
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.replace('\n', ' ').replace('\r', ' ') },
            label = { Text("Название группы") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = name.isNotEmpty() && !nameValid,
            supportingText = { Text("От 1 до $MAX_GROUP_NAME_LENGTH знаков") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        )
        NumberField(year, { year = it }, "Год начала", ReaderYears)
        NumberField(offset, { offset = it }, "Начальная кафизма первого чтеца", ReaderNumbers)
        NumberField(reader, { reader = it }, "Ваш номер чтеца", ReaderNumbers, imeAction = ImeAction.Done)
        Button(
            onClick = {
                if (nameValid && parsedYear != null && parsedOffset != null && parsedReader != null) {
                    onCreate(trimmedName, parsedYear, parsedOffset, parsedReader)
                }
            },
            enabled = nameValid && parsedYear != null && parsedOffset != null && parsedReader != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Создать группу") }
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Отмена") }
    }
}

@Composable
private fun GroupCard(group: LocalGroup, selected: Boolean, onSelect: () -> Unit, onDelete: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null)
            Column {
                Text(group.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Чтец № ${group.readerNumber} · С ${group.baseYear} г. · Начальная кафизма № ${group.startOffset}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (selected) {
                    Text("Выбрана", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        TextButton(
            onClick = onDelete,
            modifier = Modifier.padding(horizontal = 8.dp).semantics {
                contentDescription = "Удалить группу «${group.name}»"
            },
        ) { Text("Удалить", Modifier.clearAndSetSemantics {}, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
internal fun ReminderScreen(
    reminder: ReminderSettings,
    notificationsGranted: Boolean,
    onSetReminder: (Boolean, Int, Int) -> Unit,
    onRequestNotifications: () -> Unit,
    backupContent: @Composable () -> Unit,
) {
    var enabled by rememberSaveable(reminder.enabled) { mutableStateOf(reminder.enabled) }
    var hour by rememberSaveable(reminder.hour) { mutableStateOf(reminder.hour.toString().padStart(2, '0')) }
    var minute by rememberSaveable(reminder.minute) { mutableStateOf(reminder.minute.toString().padStart(2, '0')) }
    val parsedHour = hour.readIn(0..23)
    val parsedMinute = minute.readIn(0..59)
    val changed = enabled != reminder.enabled || parsedHour != reminder.hour || parsedMinute != reminder.minute

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SectionHeading("Настройки")
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth().toggleable(
                        value = enabled,
                        role = Role.Switch,
                        onValueChange = { enabled = it },
                    ).heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Напоминать о чтении", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(checked = enabled, onCheckedChange = null)
                }
                Text(
                    "Напоминание относится к выбранной группе. Android может показать его позже заданного времени.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NumberField(hour, { hour = it }, "Часы", 0..23, Modifier.weight(1f))
                    NumberField(minute, { minute = it }, "Минуты", 0..59, Modifier.weight(1f), ImeAction.Done)
                }
                Button(
                    onClick = {
                        if (parsedHour != null && parsedMinute != null) {
                            onSetReminder(enabled, parsedHour, parsedMinute)
                        }
                    },
                    enabled = changed && parsedHour != null && parsedMinute != null,
                ) { Text("Сохранить") }
            }
        }
        Text(
            "Уведомления",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        if (notificationsGranted) {
            Text("Уведомления разрешены.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("Уведомления отключены. Разрешите их, чтобы получать напоминания.")
            TextButton(onClick = onRequestNotifications) { Text("Разрешить уведомления") }
        }
        backupContent()
    }
}

@Composable
private fun NumberField(
    text: String,
    onValueChange: (String) -> Unit,
    label: String,
    range: IntRange,
    modifier: Modifier = Modifier.fillMaxWidth(),
    imeAction: ImeAction = ImeAction.Next,
) {
    OutlinedTextField(
        value = text,
        onValueChange = { value ->
            if (value.length <= range.last.toString().length && value.all { it in '0'..'9' }) {
                onValueChange(value)
            }
        },
        label = { Text(label) },
        modifier = modifier,
        isError = text.isNotEmpty() && text.readIn(range) == null,
        supportingText = { Text("От ${range.first} до ${range.last}") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
    )
}

private fun String.readIn(range: IntRange): Int? = toIntOrNull()?.takeIf { it in range }
