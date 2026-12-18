package dev.wooboo.memos.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import dev.wooboo.memos.MemosApplication
import dev.wooboo.memos.model.Memo
import dev.wooboo.memos.ui.screens.MemoEditorScreen
import dev.wooboo.memos.ui.screens.NotesListScreen
import dev.wooboo.memos.ui.screens.SettingsScreen
import dev.wooboo.memos.ui.screens.VoiceCaptureSheet
import dev.wooboo.memos.ui.theme.MemosTheme
import dev.wooboo.memos.widget.MemoWidgetReceiver
import dev.wooboo.memos.widget.PinWidgetCallbackReceiver

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)

        setContent {
            MemosTheme {
                val state by viewModel.uiState.collectAsState()
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(state.snackbarMessage) {
                    val msg = state.snackbarMessage ?: return@LaunchedEffect
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearSnackbar()
                }

                when (val screen = state.screen) {
                    Screen.Notes -> {
                        NotesListScreen(
                            state = state,
                            snackbarHostState = snackbarHostState,
                            onSearchChange = viewModel::setSearchQuery,
                            onFilterChange = viewModel::setFilter,
                            onTagSelect = viewModel::setSelectedTag,
                            onRefresh = viewModel::refreshMemos,
                            onOpenSettings = viewModel::openSettings,
                            onOpenMemo = { viewModel.openMemo(it.name) },
                            onToggleTask = viewModel::toggleChecklistItemInList,
                            onNewMemo = { viewModel.openNewMemo() },
                            onStartVoice = { viewModel.openVoiceCapture(forEditor = false) },
                        )
                    }

                    is Screen.Editor -> {
                        val currentMemo = screen.memoName?.let { name ->
                            state.memos.firstOrNull { it.name == name }
                        }
                        MemoEditorScreen(
                            memo = currentMemo,
                            initialContent = screen.initialContent,
                            isSaving = state.isSaving,
                            pendingVoiceInsert = state.pendingVoiceInsert,
                            onConsumeVoiceInsert = viewModel::consumePendingVoiceInsert,
                            onBack = viewModel::openNotes,
                            onSave = { content -> viewModel.saveMemo(screen.memoName, content) },
                            onTogglePin = { currentMemo?.let(viewModel::togglePin) },
                            onPinWidget = { memo -> requestPinNoteWidget(memo) },
                            onArchive = { screen.memoName?.let(viewModel::archiveMemo) },
                            onDelete = { screen.memoName?.let(viewModel::deleteMemo) },
                            onDictate = { viewModel.openVoiceCapture(forEditor = true) },
                        )
                    }

                    Screen.Settings -> {
                        SettingsScreen(
                            settings = state.settings,
                            canNavigateBack = state.settings.isMemosConfigured,
                            memosTestStatus = state.memosTestStatus,
                            sttTestStatus = state.sttTestStatus,
                            onBack = viewModel::openNotes,
                            onTestMemos = viewModel::testMemosConnection,
                            onTestStt = viewModel::testSttConnection,
                            onSave = viewModel::saveSettings,
                        )
                    }
                }

                if (state.showVoiceCapture) {
                    VoiceCaptureSheet(
                        sttConfigured = state.settings.isSttConfigured,
                        defaultAttachAudio = state.settings.attachVoiceAudio,
                        forEditorInsert = state.voiceTargetEditor,
                        onTranscribe = viewModel::transcribeAudio,
                        onSaveNewMemo = viewModel::saveVoiceMemo,
                        onInsertIntoEditor = viewModel::insertVoiceTextIntoEditor,
                        onOpenSettings = viewModel::openSettings,
                        onDismiss = viewModel::dismissVoiceCapture,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            ACTION_QUICK_VOICE -> {
                if (MemosApplication.from(this).settingsStore.current().isMemosConfigured) {
                    viewModel.openVoiceCapture(forEditor = false)
                } else {
                    viewModel.openSettings()
                }
            }

            ACTION_QUICK_NEW -> {
                if (MemosApplication.from(this).settingsStore.current().isMemosConfigured) {
                    viewModel.openNewMemo()
                } else {
                    viewModel.openSettings()
                }
            }

            Intent.ACTION_SEND -> {
                if (intent.type == "text/plain") {
                    val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                    if (shared.isNotBlank()) {
                        viewModel.openNewMemo(shared)
                    }
                }
            }

            else -> {
                val memoName = intent.getStringExtra(EXTRA_MEMO_NAME)
                if (!memoName.isNullOrBlank()) {
                    viewModel.openMemo(memoName)
                }
            }
        }
    }

    private fun requestPinNoteWidget(memo: Memo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            viewModel.showMessage("Dodaj widget Memos z ekranu głównego i wybierz tę notatkę.")
            return
        }
        val appWidgetManager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, MemoWidgetReceiver::class.java)
        if (!appWidgetManager.isRequestPinAppWidgetSupported) {
            viewModel.showMessage("Twój launcher wymaga dodania widgetu ręcznie z ekranu głównego.")
            return
        }
        val app = MemosApplication.from(this)
        app.widgetStateStore.saveCachedMemo(memo, synced = true)
        app.widgetStateStore.setPendingPinMemoName(memo.name)

        val callbackIntent = Intent(this, PinWidgetCallbackReceiver::class.java).apply {
            putExtra(PinWidgetCallbackReceiver.EXTRA_MEMO_NAME, memo.name)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val successCallback = PendingIntent.getBroadcast(
            this,
            memo.name.hashCode(),
            callbackIntent,
            flags,
        )
        appWidgetManager.requestPinAppWidget(provider, null, successCallback)
    }

    companion object {
        const val ACTION_QUICK_VOICE = "dev.wooboo.memos.ACTION_QUICK_VOICE"
        const val ACTION_QUICK_NEW = "dev.wooboo.memos.ACTION_QUICK_NEW"
        const val EXTRA_MEMO_NAME = "dev.wooboo.memos.EXTRA_MEMO_NAME"
    }
}
