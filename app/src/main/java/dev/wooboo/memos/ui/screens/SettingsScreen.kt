package dev.wooboo.memos.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.wooboo.memos.data.AppSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    canNavigateBack: Boolean,
    memosTestStatus: String?,
    sttTestStatus: String?,
    onBack: () -> Unit,
    onTestMemos: (String, String) -> Unit,
    onTestStt: (String, String) -> Unit,
    onSave: (AppSettings) -> Unit,
) {
    var serverUrl by remember(settings) { mutableStateOf(settings.serverUrl) }
    var accessToken by remember(settings) { mutableStateOf(settings.accessToken) }
    var sttBaseUrl by remember(settings) { mutableStateOf(settings.sttBaseUrl) }
    var sttApiKey by remember(settings) { mutableStateOf(settings.sttApiKey) }
    var attachVoiceAudio by remember(settings) { mutableStateOf(settings.attachVoiceAudio) }
    var showToken by remember { mutableStateOf(false) }
    var showSttKey by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ustawienia") },
                navigationIcon = {
                    if (canNavigateBack) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Wstecz")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Serwer Memos", style = MaterialTheme.typography.titleMedium)
            Text(
                "Wygeneruj token w Memos: Settings → My Account → Access Tokens.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = { Text("Adres URL Memos") },
                placeholder = { Text("https://memos.example.com") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = accessToken,
                onValueChange = { accessToken = it },
                label = { Text("Personal Access Token") },
                singleLine = true,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showToken = !showToken }) {
                        Icon(
                            imageVector = if (showToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Pokaż lub ukryj token",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { onTestMemos(serverUrl, accessToken) },
                    enabled = serverUrl.isNotBlank() && accessToken.isNotBlank(),
                ) {
                    Text("Testuj Memos")
                }
                if (!memosTestStatus.isNullOrBlank()) {
                    Text(
                        text = memosTestStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (memosTestStatus.startsWith("OK")) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            HorizontalDivider()
            Spacer(Modifier.height(4.dp))

            Text("Notatki głosowe (STT — Parakeet / OpenAI)", style = MaterialTheme.typography.titleMedium)
            Text(
                "Dowolny serwer zgodny z /v1/audio/transcriptions (np. Parakeet Ultra MLX). Klucz API jest opcjonalny.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = sttBaseUrl,
                onValueChange = { sttBaseUrl = it },
                label = { Text("Adres URL STT") },
                placeholder = { Text("https://stt.example.com") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = sttApiKey,
                onValueChange = { sttApiKey = it },
                label = { Text("Klucz API STT (opcjonalny)") },
                singleLine = true,
                visualTransformation = if (showSttKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showSttKey = !showSttKey }) {
                        Icon(
                            imageVector = if (showSttKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Pokaż lub ukryj klucz",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { onTestStt(sttBaseUrl, sttApiKey) },
                    enabled = sttBaseUrl.isNotBlank(),
                ) {
                    Text("Testuj STT")
                }
                if (!sttTestStatus.isNullOrBlank()) {
                    Text(
                        text = sttTestStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (sttTestStatus.startsWith("OK")) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Załączaj nagranie audio (.m4a)", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Poza tekstem z transkrypcji zapisuje też oryginalny plik audio w Memos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = attachVoiceAudio,
                    onCheckedChange = { attachVoiceAudio = it },
                )
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = {
                    onSave(
                        AppSettings(
                            serverUrl = serverUrl,
                            accessToken = accessToken,
                            sttBaseUrl = sttBaseUrl,
                            sttApiKey = sttApiKey,
                            attachVoiceAudio = attachVoiceAudio,
                        )
                    )
                },
                enabled = serverUrl.isNotBlank() && accessToken.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Zapisz ustawienia")
            }
        }
    }
}
