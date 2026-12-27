package org.fot.psalter.pomin

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import org.fot.psalter.data.PrivatePominStore
import java.util.concurrent.Executors
import java.util.concurrent.Future

internal sealed interface PominImportStatus {
    data object Idle : PominImportStatus
    data class Loading(val groupId: String) : PominImportStatus
    data class Failed(val groupId: String) : PominImportStatus
    data class Preview(val groupId: String, val document: PominDocument) : PominImportStatus
}

/** A draft is kept only in memory, including on rotation. Preview never writes to the store. */
internal class PominImportViewModel : ViewModel() {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var task: Future<*>? = null
    var status by mutableStateOf<PominImportStatus>(PominImportStatus.Idle)
        private set

    fun read(store: PrivatePominStore, groupId: String, uri: Uri) {
        dismiss()
        val request = PominImportStatus.Loading(groupId)
        status = request
        task = worker.submit {
            // Don't propagate a provider or parser error that might quote names from the document.
            val document = try { store.readImport(uri) } catch (_: Exception) { null }
            main.post {
                if (status === request) {
                    task = null
                    status = if (document == null) PominImportStatus.Failed(groupId)
                    else PominImportStatus.Preview(groupId, document)
                }
            }
        }
    }

    fun dismiss() {
        status = PominImportStatus.Idle
        task?.cancel(true)
        task = null
    }

    override fun onCleared() {
        dismiss()
        worker.shutdownNow()
    }
}

@Composable
internal fun PominImportProgress(onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Читаем файл помина") },
        text = { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = onCancel) { Text("Отмена") } },
    )
}

@Composable
internal fun PominImportError(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Не удалось прочитать помин") },
        text = {
            Text("Выберите текстовый PDF, Word (.docx) по шаблону помина или подготовленный JSON. " +
                "Сканы PDF без текстового слоя не поддерживаются. Текущий помин не изменён.")
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Закрыть") } },
    )
}

@Composable
internal fun PominImportPreview(
    groupName: String,
    candidate: PominDocument,
    replacesExisting: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize()) {
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Предпросмотр импорта", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Проверьте молитвы и номера чтецов во всех трёх славах. Пока ничего не сохранено.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
                Box(Modifier.weight(1f)) {
                    PominScreen(
                        groupName = groupName,
                        document = candidate,
                        isOrganizer = false,
                        onSave = {},
                        onImport = {},
                        onOpenPdf = {},
                        hasPdf = false,
                    )
                }
                HorizontalDivider()
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
                    if (replacesExisting) {
                        Text(
                            "Замена удалит прежний текст и правки помина этой группы.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onDismiss) { Text("Отмена") }
                        Button(onClick = onSave, modifier = Modifier.padding(start = 8.dp)) {
                            Text(if (replacesExisting) "Заменить помин" else "Сохранить помин")
                        }
                    }
                }
            }
        }
    }
}
