package dev.wooboo.memos.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.wooboo.memos.MemosApplication
import dev.wooboo.memos.data.WidgetBinding
import dev.wooboo.memos.model.ChecklistMarkdown
import dev.wooboo.memos.model.Memo
import dev.wooboo.memos.ui.MainActivity
import dev.wooboo.memos.ui.theme.MemosTheme
import kotlinx.coroutines.launch

class MemoWidgetConfigureActivity : ComponentActivity() {
    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setResult(RESULT_CANCELED)
        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val app = MemosApplication.from(this)
        val existingBinding = app.widgetStateStore.getBinding(appWidgetId)

        setContent {
            MemosTheme {
                WidgetConfigureScreen(
                    initialHideCompleted = existingBinding?.hideCompleted ?: false,
                    currentMemoName = existingBinding?.memoName,
                    isConfigured = app.settingsStore.current().isMemosConfigured,
                    onLoadMemos = { app.repository.listMemos() },
                    onOpenAppSettings = {
                        startActivity(Intent(this, MainActivity::class.java))
                    },
                    onSelectMemo = { memo, hideCompleted ->
                        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main)
                        scope.launch {
                            app.widgetStateStore.bindWidget(
                                binding = WidgetBinding(
                                    appWidgetId = appWidgetId,
                                    memoName = memo.name,
                                    hideCompleted = hideCompleted,
                                ),
                                memo = memo,
                            )
                            MemoWidgetUpdater.updateWidget(this@MemoWidgetConfigureActivity, appWidgetId)
                            val resultIntent = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                            setResult(RESULT_OK, resultIntent)
                            finish()
                        }
                    },
                    onCancel = { finish() },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetConfigureScreen(
    initialHideCompleted: Boolean,
    currentMemoName: String?,
    isConfigured: Boolean,
    onLoadMemos: suspend () -> Result<List<Memo>>,
    onOpenAppSettings: () -> Unit,
    onSelectMemo: (Memo, Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var memos by remember { mutableStateOf<List<Memo>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var checklistsOnly by remember { mutableStateOf(false) }
    var hideCompleted by remember { mutableStateOf(initialHideCompleted) }

    fun load() {
        scope.launch {
            loading = true
            error = null
            onLoadMemos()
                .onSuccess { memos = it }
                .onFailure { error = it.message ?: "Błąd pobierania notatek" }
            loading = false
        }
    }

    LaunchedEffect(isConfigured) {
        if (isConfigured) load()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Wybierz notatkę na widget") },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Default.Close, contentDescription = "Anuluj")
                    }
                },
                actions = {
                    if (isConfigured) {
                        IconButton(onClick = { load() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Odśwież")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (!isConfigured) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            "Najpierw skonfiguruj serwer Memos i token w aplikacji.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Button(onClick = onOpenAppSettings) {
                            Text("Otwórz aplikację Memos")
                        }
                    }
                }
                return@Column
            }

            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Ukryj ukończone pozycje", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Odhaczone elementy znikną z widgetu (w notatce zostają jako [x]).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = hideCompleted,
                    onCheckedChange = { hideCompleted = it },
                )
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Szukaj notatki...") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )

            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = !checklistsOnly,
                    onClick = { checklistsOnly = false },
                    label = { Text("Wszystkie") },
                )
                FilterChip(
                    selected = checklistsOnly,
                    onClick = { checklistsOnly = true },
                    label = { Text("Tylko checklisty") },
                    leadingIcon = { Icon(Icons.Default.CheckBox, null, Modifier.size(16.dp)) },
                )
            }

            if (!error.isNullOrBlank()) {
                Text(
                    text = error!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            val filtered = memos.filter { memo ->
                val matchesChecklist = !checklistsOnly || memo.hasChecklist
                val q = search.trim()
                val matchesQuery = q.isEmpty() || memo.content.contains(q, ignoreCase = true)
                matchesChecklist && matchesQuery
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(filtered, key = { it.name }) { memo ->
                    val stats = ChecklistMarkdown.stats(memo.content)
                    val isCurrent = memo.name == currentMemoName
                    Card(
                        onClick = { onSelectMemo(memo, hideCompleted) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = memo.displayTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (stats.hasTasks) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${stats.completed}/${stats.total}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Text(
                                text = memo.content.lines().take(3).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
