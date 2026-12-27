package org.fot.psalter

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.ViewModel
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import org.fot.psalter.data.ReaderBackup
import org.fot.psalter.data.LocalState
import org.fot.psalter.data.LocalStateStore
import org.fot.psalter.data.PrivatePominStore
import org.fot.psalter.data.ReminderSettings
import org.fot.psalter.pomin.PominDocument
import org.fot.psalter.pomin.PominImportError
import org.fot.psalter.pomin.PominImportPreview
import org.fot.psalter.pomin.PominImportProgress
import org.fot.psalter.pomin.PominImportStatus
import org.fot.psalter.pomin.PominImportViewModel
import org.fot.psalter.pomin.PominScreen
import org.fot.psalter.reminder.DailyReminder
import org.fot.psalter.ui.LocalReaderApp
import java.time.LocalDate
import java.util.concurrent.Executors

internal class TransferState : ViewModel() {
    var running by mutableStateOf(false)
    var result by mutableStateOf<Result<LocalState?>?>(null)
}

class MainActivity : ComponentActivity() {
    private lateinit var localStore: LocalStateStore
    private lateinit var pominStore: PrivatePominStore
    private var state by mutableStateOf(LocalState())
    private var document by mutableStateOf<PominDocument?>(null)
    private var hasPdf by mutableStateOf(false)
    private var today by mutableStateOf(LocalDate.now())
    private var notificationsGranted by mutableStateOf(false)
    private var pendingGroupId: String? = null
    private val importFlow by lazy { ViewModelProvider(this)[PominImportViewModel::class.java] }
    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val refreshDay = object : Runnable {
        override fun run() {
            today = LocalDate.now()
            handler.postDelayed(this, 15_000)
        }
    }

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshNotificationPermission()
    }
    private val selectPomin = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val groupId = pendingGroupId.also { pendingGroupId = null }
        if (uri != null && groupId != null && state.activeGroup?.id == groupId) {
            importFlow.read(pominStore, groupId, uri)
        }
    }
    private val selectPdf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val groupId = pendingGroupId.also { pendingGroupId = null }
        if (uri != null && groupId != null) io.execute {
            val result = runCatching { pominStore.attachPdf(groupId, uri) }
            runOnUiThread {
                if (!isDestroyed && state.groups.any { it.id == groupId }) result.fold(
                    onSuccess = { if (state.activeGroup?.id == groupId) hasPdf = true },
                    onFailure = { message("Не удалось сохранить PDF. Допустимый размер — до 10 МБ.") },
                ) else if (!isDestroyed) {
                    pominStore.remove(groupId)
                }
            }
        }
    }

    private val transferState by lazy { ViewModelProvider(this)[TransferState::class.java] }
    private val exportBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val snapshot = state
            transfer {
                requireNotNull(contentResolver.openOutputStream(uri, "wt")).use { ReaderBackup(pominStore).write(snapshot, it) }
                null
            }
        }
    }
    private val restoreBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && state.groups.isEmpty()) {
            transfer {
                requireNotNull(contentResolver.openInputStream(uri)).use { ReaderBackup(pominStore).read(it) }
            }
        }
    }

    private fun transfer(action: () -> LocalState?) {
        val progress = transferState
        if (progress.running) return
        progress.running = true
        io.execute {
            val result = runCatching(action)
            handler.post { progress.result = result }
        }
    }

    @Composable
    private fun TransferProgress() {
        if (!transferState.running) return
        AlertDialog(onDismissRequest = {}, title = { Text("Перенос данных…") }, confirmButton = {})
        val result = transferState.result ?: return
        LaunchedEffect(result) {
            transferState.result = null
            transferState.running = false
            result.fold(
                onSuccess = { restored ->
                    if (restored == null) {
                        message("Копия сохранена")
                    } else if (localStore.load().groups.isEmpty()) {
                        saveLocal(restored)
                        message("Группы восстановлены")
                    } else {
                        restored.groups.forEach { pominStore.remove(it.id) }
                        message("Восстановление доступно только в пустом приложении")
                    }
                },
                onFailure = { message("Не удалось перенести данные. Проверьте файл и свободное место.") },
            )
        }
    }

    @Composable
    private fun BackupControls() {
        Text("Перенос данных", style = MaterialTheme.typography.titleLarge)
        if (state.groups.isEmpty()) {
            Text("Восстановите группы, помины, PDF и настройки из своей копии до создания первой группы.")
            Button(onClick = { restoreBackup.launch(arrayOf("application/zip", "application/x-zip-compressed")) }) {
                Text("Восстановить из ZIP")
            }
        } else {
            Text("В ZIP войдут группы, помины с именами, PDF и настройки. Храните файл в личной папке.")
            Button(onClick = { exportBackup.launch("psalter-$today.zip") }) { Text("Сохранить копию") }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingGroupId = savedInstanceState?.getString("pendingPominGroup")
        localStore = LocalStateStore(applicationContext)
        pominStore = PrivatePominStore(applicationContext)
        state = localStore.load()
        loadActivePomin()
        DailyReminder.ensureChannel(applicationContext)
        setContent {
            LocalReaderApp(
                state = state,
                today = today,
                onCreateGroup = { name, year, offset, reader -> saveLocal(state.createGroup(name, year, offset, reader)) },
                onSelectGroup = { id -> saveLocal(state.selectGroup(id)) },
                onDeleteGroup = { id ->
                    pominStore.remove(id)
                    saveLocal(state.deleteGroup(id))
                },
                onSetReminder = { enabled, hour, minute ->
                    saveLocal(state.copy(reminder = ReminderSettings(enabled, hour, minute)))
                },
                notificationsGranted = notificationsGranted,
                onRequestNotifications = ::requestNotifications,
                backupContent = { BackupControls() },
                pominContent = { ActivePomin() },
            )
            TransferProgress()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pendingPominGroup", pendingGroupId)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        handler.post(refreshDay)
        refreshNotificationPermission()
    }

    override fun onPause() {
        handler.removeCallbacks(refreshDay)
        super.onPause()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun refreshNotificationPermission() {
        notificationsGranted = DailyReminder.canNotify(applicationContext)
        DailyReminder.schedule(applicationContext)
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED &&
            (!localStore.requestedNotificationPermission || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
        ) {
            localStore.requestedNotificationPermission = true
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    private fun saveLocal(next: LocalState) {
        val groupChanged = next.activeGroup?.id != state.activeGroup?.id
        val reminderChanged = next.reminder != state.reminder
        localStore.save(next)
        state = next
        if (groupChanged) {
            importFlow.dismiss()
            loadActivePomin()
        }
        if (groupChanged || reminderChanged) DailyReminder.schedule(applicationContext, replace = true)
    }

    private fun loadActivePomin() {
        val id = state.activeGroup?.id
        document = id?.let(pominStore::load)
        hasPdf = id?.let(pominStore::hasPdf) ?: false
    }

    private fun savePomin(groupId: String, next: PominDocument) {
        pominStore.save(groupId, next)
        if (state.activeGroup?.id == groupId) document = next
    }

    private fun showPdf(groupId: String) {
        try {
            val uri = pominStore.pdfUri(groupId)
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: ActivityNotFoundException) {
            message("На устройстве нет приложения для PDF.")
        } catch (_: IllegalArgumentException) {
            message("Не удалось открыть прикреплённый PDF.")
        }
    }

    private fun message(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    @Composable
    private fun ActivePomin() {
        val group = state.activeGroup
        if (group == null) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Создайте локальную группу, чтобы открыть помин.")
            }
            return
        }
        key(group.id) {
            // Local groups belong to the device owner. This is a reading view, not authentication.
            var readingOnly by rememberSaveable { mutableStateOf(true) }
            fun importPomin() {
                pendingGroupId = group.id
                selectPomin.launch(arrayOf(
                    "application/pdf",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "application/json", "text/plain", "application/zip", "application/octet-stream",
                ))
            }
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                    if (!readingOnly) TextButton(onClick = {
                        pendingGroupId = group.id
                        selectPdf.launch(arrayOf("application/pdf"))
                    }) { Text(if (hasPdf) "Заменить оригинал" else "Прикрепить оригинал") }
                    TextButton(onClick = { readingOnly = !readingOnly }) {
                        Text(if (readingOnly) "Режим организатора" else "Вернуться к чтению")
                    }
                }
                HorizontalDivider()
                Box(Modifier.weight(1f)) {
                    PominScreen(
                        groupName = group.name,
                        document = document,
                        isOrganizer = !readingOnly,
                        onSave = { if (!readingOnly) savePomin(group.id, it) },
                        onImport = { if (!readingOnly) importPomin() },
                        onOpenPdf = { showPdf(group.id) },
                        hasPdf = hasPdf,
                    )
                }
            }
            if (!readingOnly) when (val pending = importFlow.status) {
                PominImportStatus.Idle -> Unit
                is PominImportStatus.Loading -> if (pending.groupId == group.id) {
                    PominImportProgress(onCancel = importFlow::dismiss)
                }
                is PominImportStatus.Failed -> if (pending.groupId == group.id) {
                    PominImportError(onClose = importFlow::dismiss)
                }
                is PominImportStatus.Preview -> if (pending.groupId == group.id) {
                    PominImportPreview(
                        groupName = group.name,
                        candidate = pending.document,
                        replacesExisting = document != null,
                        onDismiss = importFlow::dismiss,
                        onSave = {
                            if (!readingOnly && state.activeGroup?.id == pending.groupId && importFlow.status === pending) {
                                savePomin(pending.groupId, pending.document)
                                importFlow.dismiss()
                            }
                        },
                    )
                }
            }
        }
    }
}
