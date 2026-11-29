package app.mymenu.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import app.mymenu.R
import app.mymenu.data.backup.BackupInfo
import app.mymenu.data.settings.BackupConfig
import app.mymenu.ui.body.whenLabel
import java.time.OffsetDateTime

@Composable
internal fun BackupSection(config: BackupConfig, vm: SettingsViewModel) {
    val busy by vm.backupBusy.collectAsStateWithLifecycle()
    val message by vm.backupMessage.collectAsStateWithLifecycle()
    val candidate by vm.restoreCandidate.collectAsStateWithLifecycle()
    var url by rememberSaveable(config.url) { mutableStateOf(config.url.orEmpty()) }
    var token by rememberSaveable { mutableStateOf("") }

    Text(stringResource(R.string.backup_hint), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (config.isConfigured) {
        Text(
            config.lastAt?.let { stringResource(R.string.backup_last, whenLabel(it)) } ?: stringResource(R.string.backup_never),
            style = MaterialTheme.typography.bodyMedium,
        )
        config.lastError?.let {
            Text(stringResource(R.string.backup_last_failed, it), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error)
        }
    }
    OutlinedTextField(
        value = url,
        onValueChange = { url = it.trim() },
        label = { Text(stringResource(R.string.backup_url)) },
        placeholder = { Text("https://backup.example.com") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = token,
        onValueChange = { token = it.trim() },
        label = { Text(stringResource(if (config.hasToken) R.string.backup_token_saved else R.string.backup_token)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    val validUrl = url.startsWith("https://") || url.startsWith("http://localhost") || url.startsWith("http://127.0.0.1")
    val changed = url != config.url.orEmpty() || token.isNotEmpty()
    if (changed) {
        Button(
            onClick = { vm.saveBackupServer(url, token); token = "" },
            enabled = validUrl && (token.isNotEmpty() || config.hasToken) && !busy,
        ) { Text(stringResource(R.string.backup_save_and_test)) }
        if (url.isNotEmpty() && !validUrl) {
            Text(stringResource(R.string.backup_https_only), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)
        }
    }
    if (config.isConfigured) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::backUpNow, enabled = !busy) { Text(stringResource(R.string.backup_now)) }
            OutlinedButton(onClick = vm::findBackupToRestore, enabled = !busy) { Text(stringResource(R.string.backup_restore)) }
        }
        TextButton(onClick = vm::removeBackupServer, enabled = !busy) { Text(stringResource(R.string.backup_remove)) }
    }
    if (busy) Text(stringResource(R.string.backup_working), style = MaterialTheme.typography.bodyMedium)
    message?.let { m ->
        Text(
            when (m) {
                is BackupMessage.Saved -> stringResource(if (m.unchanged) R.string.backup_unchanged else R.string.backup_saved)
                BackupMessage.Restored -> stringResource(R.string.backup_restored)
                BackupMessage.NoBackups -> stringResource(R.string.backup_none)
                is BackupMessage.Failed -> stringResource(R.string.backup_failed, m.message)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (m is BackupMessage.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
    }

    candidate?.let { RestoreDialog(it, onConfirm = vm::confirmRestore, onDismiss = vm::cancelRestore) }
}

@Composable
private fun RestoreDialog(info: BackupInfo, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val created = runCatching { OffsetDateTime.parse(info.createdAt).toInstant().toEpochMilli() }.getOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_restore_title)) },
        text = {
            Text(
                buildString {
                    created?.let { append(stringResource(R.string.backup_restore_from, whenLabel(it))).append("\n") }
                    append(pluralStringResource(R.plurals.backup_entries, info.logEntries, info.logEntries)).append(", ")
                    append(pluralStringResource(R.plurals.backup_measurements, info.bodyMeasurements, info.bodyMeasurements)).append(", ")
                    append(pluralStringResource(R.plurals.backup_products, info.products, info.products)).append(".\n\n")
                    append(stringResource(R.string.backup_restore_warning))
                },
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.backup_restore_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
