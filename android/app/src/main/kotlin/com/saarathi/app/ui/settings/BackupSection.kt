package com.saarathi.app.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.saarathi.app.AppContainer
import com.saarathi.app.backup.BackupCrypto
import com.saarathi.app.backup.BackupManager
import com.saarathi.app.ui.components.SectionCard
import com.saarathi.app.ui.components.SectionTitle
import com.saarathi.app.ui.theme.SaarathiTheme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface BackupStep {
    data object NewPassword : BackupStep
    data class RestorePassword(val uri: Uri) : BackupStep
    data class ConfirmRestore(val uri: Uri, val summary: BackupManager.Summary) : BackupStep
}

@Composable
fun BackupSection(container: AppContainer) {
    val c = SaarathiTheme.colors
    val scope = rememberCoroutineScope()
    val manager = remember { BackupManager(container) }
    var step by remember { mutableStateOf<BackupStep?>(null) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun fail(e: Throwable) {
        busy = null
        message = when (e) {
            is BackupCrypto.WrongPasswordException -> "Wrong password, or the file is damaged. Nothing was changed."
            is BackupCrypto.NotABackupException -> "That file is not a Saarathi backup. Nothing was changed."
            else -> "Something went wrong: ${e.message ?: e.javaClass.simpleName}. Nothing was changed."
        }
    }

    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) { password = ""; return@rememberLauncherForActivityResult }
        busy = "Saving your backup…"
        scope.launch {
            runCatching { manager.backup(uri, password.toCharArray()) }
                .onSuccess { s -> busy = null; message = "Backup saved and checked: ${s.conversations} conversations, ${s.journal} journal entries. Keep the file somewhere safe, like your computer." }
                .onFailure(::fail)
            password = ""
        }
    }
    val openFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { password = ""; step = BackupStep.RestorePassword(uri) }
    }

    SectionCard {
        SectionTitle("Backup")
        Text(
            "Save your conversations, journal, Karma Steps, bookmarks, memories and settings into one file locked with a password. " +
                "Keep it on your computer or a pen drive. If this phone is lost or reset, Restore brings everything back. Works offline.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { message = null; password = ""; step = BackupStep.NewPassword }, enabled = busy == null) { Text("Back up now") }
            OutlinedButton(onClick = { message = null; openFrom.launch(arrayOf("*/*")) }, enabled = busy == null) { Text("Restore") }
        }
        busy?.let {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent)
            Text(it, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        }
        message?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodySmall, color = c.textPrimary) }
    }

    when (val s = step) {
        BackupStep.NewPassword -> {
            var repeat by remember { mutableStateOf("") }
            val tooShort = password.length < BackupCrypto.MIN_PASSWORD
            val mismatch = repeat.isNotEmpty() && repeat != password
            AlertDialog(
                onDismissRequest = { step = null; password = "" },
                title = { Text("Choose a backup password") },
                text = {
                    Column {
                        Text("You will need this password to restore. If you forget it, the backup can't be opened by anyone, including you.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        Spacer(Modifier.height(8.dp))
                        PasswordField(password, "Password (at least ${BackupCrypto.MIN_PASSWORD} characters)") { password = it }
                        PasswordField(repeat, "Type it again") { repeat = it }
                        if (mismatch) Text("The two passwords are different.", style = MaterialTheme.typography.labelSmall, color = c.danger)
                    }
                },
                confirmButton = {
                    Button(enabled = !tooShort && repeat == password, onClick = {
                        step = null
                        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        saveTo.launch("saarathi-backup-$date.${BackupManager.FILE_EXTENSION}")
                    }) { Text("Choose where to save") }
                },
                dismissButton = { TextButton(onClick = { step = null; password = "" }) { Text("Cancel") } },
            )
        }
        is BackupStep.RestorePassword -> AlertDialog(
            onDismissRequest = { step = null; password = "" },
            title = { Text("Open backup") },
            text = {
                Column {
                    Text("Enter the password you chose when you made this backup.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    Spacer(Modifier.height(8.dp))
                    PasswordField(password, "Backup password") { password = it }
                }
            },
            confirmButton = {
                Button(enabled = password.isNotEmpty(), onClick = {
                    step = null
                    busy = "Opening the backup…"
                    scope.launch {
                        runCatching { manager.inspect(s.uri, password.toCharArray()) }
                            .onSuccess { summary -> busy = null; step = BackupStep.ConfirmRestore(s.uri, summary) }
                            .onFailure { fail(it); password = "" }
                    }
                }) { Text("Open") }
            },
            dismissButton = { TextButton(onClick = { step = null; password = "" }) { Text("Cancel") } },
        )
        is BackupStep.ConfirmRestore -> {
            val made = if (s.summary.createdAt > 0) SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(s.summary.createdAt)) else "an unknown date"
            AlertDialog(
                onDismissRequest = { step = null; password = "" },
                title = { Text("Restore this backup?") },
                text = {
                    Text(
                        "Backup from $made: ${s.summary.conversations} conversations (${s.summary.messages} messages) and ${s.summary.journal} journal entries.\n\n" +
                            "This replaces everything currently in Saarathi on this phone. The app will restart.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        step = null
                        busy = "Restoring…"
                        scope.launch {
                            runCatching { manager.restore(s.uri, password.toCharArray()) }
                                .onSuccess { manager.restartApp() }
                                .onFailure(::fail)
                            password = ""
                        }
                    }) { Text("Restore and restart") }
                },
                dismissButton = { TextButton(onClick = { step = null; password = "" }) { Text("Cancel") } },
            )
        }
        null -> {}
    }
}

@Composable
private fun PasswordField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}
