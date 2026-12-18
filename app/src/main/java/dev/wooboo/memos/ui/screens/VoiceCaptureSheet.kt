package dev.wooboo.memos.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.wooboo.memos.audio.VoiceRecorder
import dev.wooboo.memos.model.ChecklistMarkdown
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private enum class VoicePhase { IDLE, RECORDING, TRANSCRIBING, READY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceCaptureSheet(
    sttConfigured: Boolean,
    defaultAttachAudio: Boolean,
    forEditorInsert: Boolean,
    onTranscribe: suspend (File) -> Result<String>,
    onSaveNewMemo: (content: String, audioFile: File?, attachAudio: Boolean) -> Unit,
    onInsertIntoEditor: (content: String) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recorder = remember { VoiceRecorder(context) }

    var phase by remember { mutableStateOf(VoicePhase.IDLE) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var level by remember { mutableFloatStateOf(0f) }
    var recordedFile by remember { mutableStateOf<File?>(null) }
    var rawTranscript by remember { mutableStateOf("") }
    var editableText by remember { mutableStateOf("") }
    var asChecklist by remember { mutableStateOf(false) }
    var attachAudio by remember { mutableStateOf(defaultAttachAudio) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun startRecordingInternal() {
        errorText = null
        recordedFile?.delete()
        recordedFile = null
        runCatching {
            recorder.start()
            phase = VoicePhase.RECORDING
            elapsedMs = 0L
        }.onFailure { err ->
            errorText = "Nie udało się uruchomić mikrofonu: ${err.message}"
            phase = VoicePhase.IDLE
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startRecordingInternal()
        } else {
            errorText = "Potrzebne jest uprawnienie do mikrofonu."
        }
    }

    fun requestAndStartRecording() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            startRecordingInternal()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun stopAndTranscribe() {
        val file = recorder.stop()
        if (file == null) {
            errorText = "Nagranie było zbyt krótkie lub puste."
            phase = VoicePhase.IDLE
            return
        }
        recordedFile = file
        phase = VoicePhase.TRANSCRIBING
        errorText = null
        scope.launch {
            onTranscribe(file)
                .onSuccess { text ->
                    rawTranscript = text
                    editableText = if (asChecklist) ChecklistMarkdown.transcriptToChecklist(text) else text
                    phase = VoicePhase.READY
                    if (text.isBlank()) {
                        errorText = "STT zwróciło pusty tekst — możesz wpisać notatkę ręcznie lub nagrać ponownie."
                    }
                }
                .onFailure { err ->
                    errorText = err.message ?: "Błąd transkrypcji STT"
                    phase = VoicePhase.READY
                }
        }
    }

    LaunchedEffect(sttConfigured) {
        if (sttConfigured && phase == VoicePhase.IDLE) {
            requestAndStartRecording()
        }
    }

    LaunchedEffect(phase) {
        while (phase == VoicePhase.RECORDING) {
            elapsedMs = recorder.elapsedMillis()
            val amp = recorder.currentAmplitude()
            level = (amp / 16000f).coerceIn(0.05f, 1f)
            delay(100)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (recorder.isRecording) {
                recorder.cancel()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            recorder.cancel()
            recordedFile?.delete()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = if (forEditorInsert) "Dyktowanie (Parakeet STT)" else "Notatka głosowa (Parakeet STT)",
                style = MaterialTheme.typography.titleMedium,
            )

            if (!sttConfigured) {
                Text(
                    "Najpierw podaj adres serwera Parakeet STT w Ustawieniach.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = {
                    onDismiss()
                    onOpenSettings()
                }) {
                    Text("Otwórz ustawienia")
                }
            } else {
                when (phase) {
                    VoicePhase.IDLE -> {
                        FilledIconButton(
                            onClick = { requestAndStartRecording() },
                            modifier = Modifier.size(76.dp),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                            ),
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = "Nagrywaj", modifier = Modifier.size(36.dp))
                        }
                        Text("Dotknij, aby rozpocząć nagrywanie", style = MaterialTheme.typography.bodyMedium)
                    }

                    VoicePhase.RECORDING -> {
                        val secs = (elapsedMs / 1000).toInt()
                        val formatted = String.format(Locale.US, "%02d:%02d", secs / 60, secs % 60)
                        Text(
                            text = formatted,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        LinearProgressIndicator(
                            progress = { level },
                            modifier = Modifier.fillMaxWidth(0.75f).height(8.dp),
                            color = MaterialTheme.colorScheme.error,
                        )
                        FilledIconButton(
                            onClick = { stopAndTranscribe() },
                            modifier = Modifier.size(76.dp),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = "Zatrzymaj i transkrybuj", modifier = Modifier.size(36.dp))
                        }
                        Text("Zatrzymaj i wyślij do Parakeet STT", style = MaterialTheme.typography.bodyMedium)
                    }

                    VoicePhase.TRANSCRIBING -> {
                        Spacer(Modifier.height(8.dp))
                        CircularProgressIndicator()
                        Text("Transkrypcja przez Parakeet Ultra...", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                    }

                    VoicePhase.READY -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            FilterChip(
                                selected = !asChecklist,
                                onClick = {
                                    asChecklist = false
                                    if (rawTranscript.isNotBlank()) editableText = rawTranscript
                                },
                                label = { Text("Notatka") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Notes, null, Modifier.size(16.dp)) },
                            )
                            FilterChip(
                                selected = asChecklist,
                                onClick = {
                                    asChecklist = true
                                    val source = rawTranscript.ifBlank { editableText }
                                    editableText = ChecklistMarkdown.transcriptToChecklist(source)
                                },
                                label = { Text("Checklista") },
                                leadingIcon = { Icon(Icons.Default.CheckBox, null, Modifier.size(16.dp)) },
                            )
                        }

                        OutlinedTextField(
                            value = editableText,
                            onValueChange = { editableText = it },
                            label = { Text("Transkrypcja") },
                            minLines = 3,
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (!forEditorInsert && recordedFile != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Checkbox(
                                    checked = attachAudio,
                                    onCheckedChange = { attachAudio = it },
                                )
                                Text(
                                    "Załącz oryginalne audio (.m4a)",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(
                                onClick = { requestAndStartRecording() },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Nagraj ponownie")
                            }
                            Button(
                                onClick = {
                                    if (forEditorInsert) {
                                        recordedFile?.delete()
                                        onInsertIntoEditor(editableText)
                                    } else {
                                        onSaveNewMemo(editableText, recordedFile, attachAudio)
                                    }
                                },
                                enabled = editableText.isNotBlank(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(if (forEditorInsert) "Wstaw tekst" else "Zapisz w Memos")
                            }
                        }
                    }
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
