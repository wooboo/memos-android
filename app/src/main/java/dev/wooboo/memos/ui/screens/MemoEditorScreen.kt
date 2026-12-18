package dev.wooboo.memos.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import dev.wooboo.memos.model.ChecklistMarkdown
import dev.wooboo.memos.model.Memo
import dev.wooboo.memos.model.NoteLine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoEditorScreen(
    memo: Memo?,
    initialContent: String,
    isSaving: Boolean,
    pendingVoiceInsert: String?,
    onConsumeVoiceInsert: () -> Unit,
    onBack: () -> Unit,
    onSave: (String) -> Unit,
    onTogglePin: () -> Unit,
    onPinWidget: (Memo) -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    onDictate: () -> Unit,
) {
    var content by remember(memo?.name, initialContent) {
        mutableStateOf(memo?.content ?: initialContent)
    }
    var checklistMode by remember(memo?.name) {
        mutableStateOf(ChecklistMarkdown.hasChecklist(memo?.content ?: initialContent))
    }
    var newTaskInput by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }

    LaunchedEffect(pendingVoiceInsert) {
        if (!pendingVoiceInsert.isNullOrBlank()) {
            content = when {
                content.isBlank() -> pendingVoiceInsert
                content.endsWith("\n") -> "$content$pendingVoiceInsert"
                else -> "$content\n$pendingVoiceInsert"
            }
            onConsumeVoiceInsert()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (memo == null) "Nowa notatka" else "Edycja") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Wstecz")
                    }
                },
                actions = {
                    if (memo != null) {
                        IconButton(onClick = onTogglePin) {
                            Icon(
                                imageVector = if (memo.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                contentDescription = if (memo.pinned) "Odepnij" else "Przypnij",
                            )
                        }
                        IconButton(onClick = { onPinWidget(memo.copy(content = content)) }) {
                            Icon(
                                imageVector = Icons.Default.Widgets,
                                contentDescription = "Przypnij jako widget na ekran główny",
                            )
                        }
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Więcej")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Archiwizuj") },
                                leadingIcon = { Icon(Icons.Default.Archive, null) },
                                onClick = {
                                    showMenu = false
                                    onArchive()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Usuń") },
                                leadingIcon = { Icon(Icons.Default.Delete, null) },
                                onClick = {
                                    showMenu = false
                                    onDelete()
                                },
                            )
                        }
                    }
                    IconButton(
                        onClick = { onSave(content) },
                        enabled = !isSaving && content.isNotBlank(),
                    ) {
                        Icon(Icons.Default.Check, contentDescription = "Zapisz")
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 2.dp, modifier = Modifier.imePadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !checklistMode,
                            onClick = { checklistMode = false },
                            label = { Text("Markdown") },
                            leadingIcon = { Icon(Icons.Default.EditNote, null, Modifier.size(16.dp)) },
                        )
                        FilterChip(
                            selected = checklistMode,
                            onClick = { checklistMode = true },
                            label = { Text("Checklista") },
                            leadingIcon = { Icon(Icons.Default.CheckBox, null, Modifier.size(16.dp)) },
                        )
                    }
                    TextButton(onClick = onDictate) {
                        Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Dyktuj")
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (isSaving) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (checklistMode) {
                val lines = ChecklistMarkdown.parseLines(content)
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(lines, key = { "${it.lineIndex}_${it.hashCode()}" }) { line ->
                        when (line) {
                            is NoteLine.Task -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = (line.indentLevel * 16).dp),
                                ) {
                                    Checkbox(
                                        checked = line.checked,
                                        onCheckedChange = {
                                            ChecklistMarkdown.toggleTaskAt(content, line.lineIndex, line.text)
                                                ?.let { content = it }
                                        },
                                    )
                                    Text(
                                        text = line.text,
                                        style = MaterialTheme.typography.bodyLarge,
                                        textDecoration = if (line.checked) TextDecoration.LineThrough else TextDecoration.None,
                                        color = if (line.checked) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }

                            is NoteLine.Text -> {
                                Text(
                                    text = line.text,
                                    style = if (line.isHeading) {
                                        MaterialTheme.typography.titleMedium
                                    } else {
                                        MaterialTheme.typography.bodyMedium
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    item(key = "add_task_row") {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                        ) {
                            OutlinedTextField(
                                value = newTaskInput,
                                onValueChange = { newTaskInput = it },
                                placeholder = { Text("Dodaj pozycję checklisty...") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        if (newTaskInput.isNotBlank()) {
                                            content = ChecklistMarkdown.appendTask(content, newTaskInput)
                                            newTaskInput = ""
                                        }
                                    },
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    if (newTaskInput.isNotBlank()) {
                                        content = ChecklistMarkdown.appendTask(content, newTaskInput)
                                        newTaskInput = ""
                                    }
                                },
                                enabled = newTaskInput.isNotBlank(),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Dodaj pozycję")
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    placeholder = { Text("Wpisz notatkę w Markdown...\n\nWskazówka: użyj `- [ ] Zadanie`, żeby zrobić interaktywną checklistę.") },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                )
            }
        }
    }
}
