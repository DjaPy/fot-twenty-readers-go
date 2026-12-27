package org.fot.psalter.pomin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun PominScreen(
    groupName: String,
    document: PominDocument?,
    isOrganizer: Boolean,
    onSave: (PominDocument) -> Unit,
    onImport: () -> Unit,
    onOpenPdf: () -> Unit,
    hasPdf: Boolean,
) {
    var slava by rememberSaveable(groupName) { mutableIntStateOf(1) }
    var editor by remember(groupName, document, isOrganizer) { mutableStateOf<PominEditor?>(null) }
    val section = document?.sections?.firstOrNull { it.slava == slava }

    Column(Modifier.fillMaxSize()) {
        if (document != null) {
            PrimaryScrollableTabRow(selectedTabIndex = slava - 1, edgePadding = 12.dp) {
                document.sections.forEach { option ->
                    Tab(
                        selected = option.slava == slava,
                        onClick = { slava = option.slava },
                        text = { Text("Слава ${option.slava}", maxLines = 1) },
                    )
                }
            }
        }
        key(groupName, slava) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "document-info") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PominHeading(document?.title ?: "Помин")
                        if (groupName.isNotBlank()) {
                            Text(groupName, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (document == null) {
                            Text("Помин для этой группы ещё не загружен.")
                        }
                        if (isOrganizer) {
                            if (document != null) {
                                OutlinedButton(onClick = { editor = PominEditor.ChooseReader(replacing = true) }) {
                                    Text("Заменить чтеца")
                                }
                                TextButton(onClick = { editor = PominEditor.ChooseReader(replacing = false) }) {
                                    Text("Изменить строки чтеца")
                                }
                            }
                            if (document == null) {
                                Button(onClick = onImport) { Text("Импортировать помин") }
                            } else {
                                TextButton(onClick = onImport) { Text("Импортировать помин") }
                            }
                            Text(
                                "PDF, Word (.docx) или JSON",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (hasPdf) {
                            TextButton(onClick = onOpenPdf) { Text("Открыть PDF") }
                        }
                    }
                }
                if (document != null && section != null) {
                    item(key = "section-heading") { PominHeading("Слава ${section.slava}") }
                    section.blocks.forEach { block ->
                        when (block) {
                            is PominBlock.Text -> item(key = "text:${block.id}") {
                                PrayerText(block.text)
                            }
                            is PominBlock.Names -> item(key = "names:${block.id}") {
                                Column(Modifier.fillMaxWidth()) {
                                    if (block.text.isNotEmpty()) {
                                        NamesText(remember(block.text) { readingNames(block.text) })
                                    }
                                    if (isOrganizer) {
                                        TextButton(onClick = { editor = PominEditor.Names(section.slava, block) }) {
                                            Text(if (block.text.isEmpty()) "Добавить имена" else "Изменить эти имена")
                                        }
                                    }
                                }
                            }
                            is PominBlock.Slots -> {
                                item(key = "slots:${block.id}") {
                                    if (block.list == PominList.Roster && !isOrganizer) {
                                        ReaderRoster(document)
                                    } else {
                                        ReaderLines(document, block.list, isOrganizer) { number ->
                                            editor = PominEditor.EditReader(number, replacing = block.list == PominList.Roster)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (isOrganizer && document != null) {
        val dismiss = { editor = null }
        val save: (PominDocument) -> Unit = { updated ->
            dismiss()
            onSave(updated)
        }
        when (val open = editor) {
            is PominEditor.ChooseReader -> ChoosePominReaderDialog(document, open.replacing, dismiss) { number ->
                editor = PominEditor.EditReader(number, open.replacing)
            }
            is PominEditor.EditReader -> EditPominReaderDialog(
                open.number, document.readerAt(open.number), open.replacing, dismiss,
            ) { name, health, repose ->
                save(if (open.replacing) document.replaceReader(open.number, name, health, repose)
                     else document.editReaderLines(open.number, health, repose))
            }
            is PominEditor.Names -> EditPominNamesDialog(open.block.text, dismiss) { text ->
                save(document.editFreeNames(open.slava, open.block.id, text))
            }
            null -> Unit
        }
    }
}

private sealed interface PominEditor {
    data class ChooseReader(val replacing: Boolean) : PominEditor
    data class EditReader(val number: Int, val replacing: Boolean) : PominEditor
    data class Names(val slava: Int, val block: PominBlock.Names) : PominEditor
}

@Composable
private fun PominHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
}

@Composable
private fun PrayerText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun NamesText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodyLarge, fontSize = 18.sp, lineHeight = 27.sp)
}

@Composable
private fun ReaderRoster(document: PominDocument) {
    val color = MaterialTheme.colorScheme.primary
    val names = remember(document, color) {
        buildAnnotatedString {
            for (number in PominReaderNumbers) {
                if (number > 1) append(", ")
                withStyle(SpanStyle(color = color, fontSize = 14.sp)) { append("$number.\u00a0") }
                append(singleLine(document.readerAt(number).displayName).ifBlank { "—" })
            }
        }
    }
    Text(names, style = MaterialTheme.typography.bodyLarge, fontSize = 18.sp, lineHeight = 27.sp)
}

@Composable
private fun ReaderLines(
    document: PominDocument,
    list: PominList,
    isOrganizer: Boolean,
    onEdit: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (number in PominReaderNumbers) {
            val line = document.readerAt(number).line(list)
            val formatted = remember(line, list) {
                if (list == PominList.Roster) singleLine(line) else readingNames(line)
            }
            val action = if (isOrganizer) {
                Modifier.heightIn(min = 48.dp).clickable(onClickLabel = "Изменить запись") { onEdit(number) }
            } else Modifier
            Row(Modifier.fillMaxWidth().then(action), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "$number.",
                    modifier = Modifier.width(36.dp).alignByBaseline(),
                    textAlign = TextAlign.End,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                NamesText(formatted.ifBlank { "—" }, Modifier.weight(1f).alignByBaseline())
            }
        }
    }
}
