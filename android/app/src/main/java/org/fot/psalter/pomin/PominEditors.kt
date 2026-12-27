package org.fot.psalter.pomin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun ChoosePominReaderDialog(
    document: PominDocument,
    replacing: Boolean,
    onDismiss: () -> Unit,
    onChoose: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (replacing) "Кого заменить?" else "Чьи строки изменить?") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                for (number in PominReaderNumbers) {
                    val displayName = document.readerAt(number).displayName
                    TextButton(onClick = { onChoose(number) }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (displayName.isBlank()) "Чтец № $number" else "Чтец № $number · $displayName",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
internal fun EditPominReaderDialog(
    number: Int,
    previous: PominReaderNames,
    replacing: Boolean,
    onDismiss: () -> Unit,
    onSave: (displayName: String, health: String, repose: String) -> Unit,
) {
    var name by remember(number, replacing) { mutableStateOf(if (replacing) "" else previous.displayName) }
    var healthText by remember(number, replacing) { mutableStateOf(if (replacing) "" else previous.health) }
    var reposeText by remember(number, replacing) { mutableStateOf(if (replacing) "" else previous.repose) }
    var healthEmpty by remember(number, replacing) { mutableStateOf(!replacing && previous.health.isEmpty()) }
    var reposeEmpty by remember(number, replacing) { mutableStateOf(!replacing && previous.repose.isEmpty()) }
    val health = replacementLine(healthText, healthEmpty)
    val repose = replacementLine(reposeText, reposeEmpty)
    val canSave = (!replacing || name.isNotBlank()) && health != null && repose != null &&
        (replacing || health != previous.health || repose != previous.repose)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (replacing) "Замена чтеца № $number" else "Строки чтеца № $number") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (replacing) {
                    Text("Номер и расписание не изменятся. Имя чтеца и обе строки сохранятся вместе.")
                    Text("Сейчас: ${previous.displayName.ifBlank { "—" }}", style = MaterialTheme.typography.titleSmall)
                    Text("О здравии: ${previous.health.ifBlank { "—" }}", style = MaterialTheme.typography.bodyMedium)
                    Text("Об упокоении: ${previous.repose.ifBlank { "—" }}", style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Имя нового чтеца") },
                        singleLine = true,
                    )
                } else {
                    Text("Чтец: ${previous.displayName.ifBlank { "—" }}. Имя и расписание не изменятся.")
                }
                PominReplacementLine(
                    label = "Имена о здравии",
                    emptyLabel = "Оставить без имён о здравии",
                    value = healthText,
                    onValueChange = { healthText = it },
                    empty = healthEmpty,
                    onEmptyChange = { healthEmpty = it },
                )
                PominReplacementLine(
                    label = "Имена об упокоении",
                    emptyLabel = "Оставить без имён об упокоении",
                    value = reposeText,
                    onValueChange = { reposeText = it },
                    empty = reposeEmpty,
                    onEmptyChange = { reposeEmpty = it },
                )
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                onClick = {
                    if (canSave) onSave(name, health, repose)
                },
            ) { Text(if (replacing) "Сохранить замену" else "Сохранить строки") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

private fun replacementLine(text: String, explicitlyEmpty: Boolean): String? = when {
    text.isNotBlank() -> text
    explicitlyEmpty -> ""
    else -> null
}

@Composable
private fun PominReplacementLine(
    label: String,
    emptyLabel: String,
    value: String,
    onValueChange: (String) -> Unit,
    empty: Boolean,
    onEmptyChange: (Boolean) -> Unit,
) {
    Column {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = !empty,
            label = { Text(label) },
            maxLines = 4,
        )
        if (value.isNotBlank()) NamesPreview(value)
        val canMarkEmpty = value.isBlank()
        Row(
            modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp).toggleable(
                value = empty,
                enabled = canMarkEmpty,
                role = Role.Checkbox,
                onValueChange = { checked ->
                    if (checked) onValueChange("")
                    onEmptyChange(checked)
                },
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = empty, onCheckedChange = null, enabled = canMarkEmpty)
            Text(
                emptyLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = if (canMarkEmpty) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun EditPominNamesDialog(original: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember(original) { mutableStateOf(original) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Изменить имена") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Разделяйте записи запятыми. При чтении переносы строк заменяются пробелами.")
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Имена") },
                    minLines = 3,
                    maxLines = 8,
                )
                if (text.isNotBlank()) NamesPreview(text)
            }
        },
        confirmButton = { Button(onClick = { onSave(text) }, enabled = text != original) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun NamesPreview(value: String) {
    Text("При чтении", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    Text(remember(value) { readingNames(value) }, style = MaterialTheme.typography.bodyMedium)
}
