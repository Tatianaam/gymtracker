package com.tatiana.gymtracker.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tatiana.gymtracker.data.GymRepository
import com.tatiana.gymtracker.data.ProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** First-run profile setup ([isSetup]) and the Profile page. */
@Composable
fun ProfileScreen(
    repository: GymRepository,
    profile: ProfileEntity?,
    isSetup: Boolean,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var height by rememberSaveable { mutableStateOf(profile?.height?.toString().orEmpty()) }
    var weight by rememberSaveable { mutableStateOf(profile?.weight?.toString().orEmpty()) }
    var age by rememberSaveable { mutableStateOf(profile?.age?.toString().orEmpty()) }
    var message by rememberSaveable { mutableStateOf("") }
    var importMessage by rememberSaveable { mutableStateOf("") }

    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importMessage = try {
                val json = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                }
                val result = repository.importExerciseBackup(json)
                "✅ Imported ${result.added} exercises" +
                    if (result.skippedDuplicates > 0) " (${result.skippedDuplicates} already in your library)" else ""
            } catch (e: Exception) {
                "Could not import this file: ${e.message}"
            }
        }
    }

    var backupMessage by rememberSaveable { mutableStateOf("") }
    var pendingRestore by remember { mutableStateOf<android.net.Uri?>(null) }

    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            backupMessage = try {
                val json = repository.exportBackup()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(json) }
                }
                "✅ Backup saved"
            } catch (e: Exception) {
                "Couldn't save the backup: ${e.message}"
            }
        }
    }
    val pickRestore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRestore = uri
    }

    pendingRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore this backup?") },
            text = { Text("Everything in the app now (exercises, workouts and history) will be replaced by the backup. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch {
                        backupMessage = try {
                            val json = withContext(Dispatchers.IO) {
                                context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                            }
                            val result = repository.restoreBackup(json)
                            "✅ Restored ${result.exercises} exercises and ${result.workouts} workouts"
                        } catch (e: Exception) {
                            "Couldn't restore: ${e.message}"
                        }
                    }
                }) { Text("Replace my data") }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } },
        )
    }

    Scaffold(
        topBar = {
            GymTopBar(if (isSetup) "💪 Complete Your Profile" else "👤 Your Profile", onBack = onBack.takeIf { !isSetup })
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isSetup) Text("Help us get to know you better")
            NumberField("Height (cm)", height) { height = it }
            NumberField("Weight (kg)", weight) { weight = it }
            NumberField("Age", age) { age = it }
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val h = height.toIntOrNull()
                    val w = weight.toIntOrNull()
                    val a = age.toIntOrNull()
                    if (h == null || w == null || a == null) {
                        message = "Please fill in all fields"
                    } else {
                        scope.launch {
                            repository.saveProfile(h, w, a)
                            message = if (isSetup) "" else "Profile saved."
                        }
                    }
                },
            ) { Text(if (isSetup) "Complete Profile" else "Save Changes") }
            if (message.isNotEmpty()) Text(message)

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Exercise library", style = MaterialTheme.typography.titleMedium)
            Text(
                "Import the exercises file made from your old web app (gymtracker-export.json).",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { pickBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            ) { Text("Import exercises file") }
            if (importMessage.isNotEmpty()) Text(importMessage)

            if (!isSetup) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("Backup", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Save all your data to one file in a folder you choose, then upload it to Google Drive. " +
                        "Restore replaces everything in the app with the file's data.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                        createBackup.launch("gymtracker-backup-$date.json")
                    },
                ) { Text("Back up data") }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { pickRestore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                ) { Text("Restore from backup") }
                if (backupMessage.isNotEmpty()) Text(backupMessage)
            }
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}
