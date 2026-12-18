package dev.wooboo.memos.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.wooboo.memos.MemosApplication
import dev.wooboo.memos.data.AppSettings
import dev.wooboo.memos.model.ChecklistMarkdown
import dev.wooboo.memos.model.Memo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class NotesFilter { ALL, CHECKLISTS, PINNED }

sealed interface Screen {
    data object Notes : Screen
    data class Editor(val memoName: String?, val initialContent: String = "") : Screen
    data object Settings : Screen
}

data class MainUiState(
    val screen: Screen = Screen.Notes,
    val settings: AppSettings = AppSettings(),
    val memos: List<Memo> = emptyList(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val searchQuery: String = "",
    val filter: NotesFilter = NotesFilter.ALL,
    val selectedTag: String? = null,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
    val showVoiceCapture: Boolean = false,
    val voiceTargetEditor: Boolean = false,
    val pendingVoiceInsert: String? = null,
    val memosTestStatus: String? = null,
    val sttTestStatus: String? = null,
) {
    val availableTags: List<String>
        get() = memos.flatMap { it.tags }.distinct().sorted()

    val filteredMemos: List<Memo>
        get() = memos.filter { memo ->
            val matchesFilter = when (filter) {
                NotesFilter.ALL -> true
                NotesFilter.CHECKLISTS -> memo.hasChecklist
                NotesFilter.PINNED -> memo.pinned
            }
            val matchesTag = selectedTag == null || selectedTag in memo.tags
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                memo.content.contains(q, ignoreCase = true) ||
                memo.tags.any { it.contains(q, ignoreCase = true) }
            matchesFilter && matchesTag && matchesQuery
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MemosApplication
    private val repository = app.repository
    private val settingsStore = app.settingsStore

    private val _uiState = MutableStateFlow(
        MainUiState(
            settings = settingsStore.current(),
            screen = if (settingsStore.current().isMemosConfigured) Screen.Notes else Screen.Settings,
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsStore.settings.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }
        if (settingsStore.current().isMemosConfigured) {
            refreshMemos()
        }
    }

    fun refreshMemos() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            repository.listMemos()
                .onSuccess { memos ->
                    _uiState.update { it.copy(memos = memos, isLoading = false, errorMessage = null) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Nie udało się pobrać notatek",
                        )
                    }
                }
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setFilter(filter: NotesFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun setSelectedTag(tag: String?) {
        _uiState.update { it.copy(selectedTag = if (it.selectedTag == tag) null else tag) }
    }

    fun openNotes() {
        _uiState.update { it.copy(screen = Screen.Notes, pendingVoiceInsert = null) }
    }

    fun openSettings() {
        _uiState.update { it.copy(screen = Screen.Settings, memosTestStatus = null, sttTestStatus = null) }
    }

    fun openNewMemo(initialContent: String = "") {
        _uiState.update {
            it.copy(
                screen = Screen.Editor(memoName = null, initialContent = initialContent),
                pendingVoiceInsert = null,
            )
        }
    }

    fun openMemo(memoName: String) {
        val existing = _uiState.value.memos.firstOrNull { it.name == memoName }
            ?: repository.widgetStateStore.getCachedMemo(memoName)
        _uiState.update {
            it.copy(
                screen = Screen.Editor(memoName = memoName, initialContent = existing?.content.orEmpty()),
                pendingVoiceInsert = null,
            )
        }
        viewModelScope.launch {
            repository.getMemo(memoName).onSuccess { fresh ->
                _uiState.update { state ->
                    val updatedList = state.memos.map { if (it.name == fresh.name) fresh else it }
                        .let { list -> if (list.any { it.name == fresh.name }) list else listOf(fresh) + list }
                    state.copy(memos = updatedList)
                }
            }
        }
    }

    fun openVoiceCapture(forEditor: Boolean = false) {
        _uiState.update { it.copy(showVoiceCapture = true, voiceTargetEditor = forEditor) }
    }

    fun dismissVoiceCapture() {
        _uiState.update { it.copy(showVoiceCapture = false) }
    }

    fun consumePendingVoiceInsert() {
        _uiState.update { it.copy(pendingVoiceInsert = null) }
    }

    fun insertVoiceTextIntoEditor(text: String) {
        _uiState.update {
            it.copy(
                showVoiceCapture = false,
                pendingVoiceInsert = text,
            )
        }
    }

    suspend fun transcribeAudio(file: File): Result<String> = repository.transcribeVoice(file)

    fun saveVoiceMemo(content: String, audioFile: File?, attachAudio: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, showVoiceCapture = false) }
            val result = repository.createMemo(
                content = content,
                audioAttachment = if (attachAudio) audioFile else null,
            )
            audioFile?.delete()
            result
                .onSuccess { created ->
                    _uiState.update { state ->
                        state.copy(
                            isSaving = false,
                            memos = listOf(created) + state.memos.filterNot { it.name == created.name },
                            snackbarMessage = "Zapisano notatkę głosową",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = err.message ?: "Błąd zapisu notatki głosowej",
                        )
                    }
                }
        }
    }

    fun saveMemo(memoName: String?, content: String, onSaved: (Memo) -> Unit = {}) {
        val trimmed = content.trimEnd()
        if (trimmed.isBlank()) {
            _uiState.update { it.copy(snackbarMessage = "Notatka jest pusta") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = if (memoName == null) {
                repository.createMemo(trimmed)
            } else {
                repository.updateMemoContent(memoName, trimmed)
            }
            result
                .onSuccess { saved ->
                    _uiState.update { state ->
                        val nextMemos = if (state.memos.any { it.name == saved.name }) {
                            state.memos.map { if (it.name == saved.name) saved else it }
                        } else {
                            listOf(saved) + state.memos
                        }
                        state.copy(
                            isSaving = false,
                            memos = nextMemos,
                            screen = Screen.Notes,
                            snackbarMessage = "Zapisano",
                        )
                    }
                    onSaved(saved)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            snackbarMessage = err.message ?: "Nie udało się zapisać notatki",
                        )
                    }
                }
        }
    }

    fun toggleChecklistItemInList(memo: Memo, lineIndex: Int, expectedText: String) {
        val toggled = ChecklistMarkdown.toggleTaskAt(memo.content, lineIndex, expectedText) ?: return
        val optimistic = memo.copy(content = toggled)
        _uiState.update { state ->
            state.copy(memos = state.memos.map { if (it.name == memo.name) optimistic else it })
        }
        viewModelScope.launch {
            repository.widgetStateStore.saveCachedMemo(memo, synced = false)
            repository.toggleChecklistItem(memo.name, lineIndex, expectedText)
                .onSuccess { synced ->
                    _uiState.update { state ->
                        state.copy(memos = state.memos.map { if (it.name == synced.name) synced else it })
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(snackbarMessage = err.message ?: "Zapisano lokalnie — zsynchronizuje się online")
                    }
                }
        }
    }

    fun togglePin(memo: Memo) {
        viewModelScope.launch {
            repository.updateMemoPinned(memo.name, !memo.pinned)
                .onSuccess { updated ->
                    _uiState.update { state ->
                        val next = state.memos
                            .map { if (it.name == updated.name) updated else it }
                            .sortedByDescending { it.pinned }
                        state.copy(
                            memos = next,
                            snackbarMessage = if (updated.pinned) "Przypięto" else "Odpięto",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Błąd przypinania") }
                }
        }
    }

    fun archiveMemo(memoName: String) {
        viewModelScope.launch {
            repository.archiveMemo(memoName)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            memos = state.memos.filterNot { it.name == memoName },
                            screen = Screen.Notes,
                            snackbarMessage = "Zarchiwizowano notatkę",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Błąd archiwizacji") }
                }
        }
    }

    fun deleteMemo(memoName: String) {
        viewModelScope.launch {
            repository.deleteMemo(memoName)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            memos = state.memos.filterNot { it.name == memoName },
                            screen = Screen.Notes,
                            snackbarMessage = "Usunięto notatkę",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(snackbarMessage = err.message ?: "Błąd usuwania") }
                }
        }
    }

    fun saveSettings(updated: AppSettings) {
        settingsStore.save(updated)
        _uiState.update {
            it.copy(
                settings = settingsStore.current(),
                snackbarMessage = "Zapisano ustawienia",
                screen = if (updated.isMemosConfigured) Screen.Notes else Screen.Settings,
            )
        }
        if (updated.isMemosConfigured) {
            refreshMemos()
        }
    }

    fun testMemosConnection(serverUrl: String, accessToken: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(memosTestStatus = "Sprawdzanie połączenia...") }
            repository.verifyMemosConnection(serverUrl, accessToken)
                .onSuccess { user ->
                    val label = user.displayName.ifBlank { user.username }.ifBlank { user.name }
                    _uiState.update { it.copy(memosTestStatus = "OK · zalogowano jako $label") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(memosTestStatus = "Błąd: ${err.message}") }
                }
        }
    }

    fun testSttConnection(sttBaseUrl: String, apiKey: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(sttTestStatus = "Sprawdzanie STT...") }
            repository.verifySttConnection(sttBaseUrl, apiKey)
                .onSuccess { status ->
                    _uiState.update { it.copy(sttTestStatus = "OK · $status") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(sttTestStatus = "Błąd: ${err.message}") }
                }
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
