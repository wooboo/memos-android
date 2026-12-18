package dev.wooboo.memos.data

import android.content.Context
import dev.wooboo.memos.model.ChecklistMarkdown
import dev.wooboo.memos.model.Memo
import dev.wooboo.memos.model.MemoUser
import dev.wooboo.memos.widget.MemoWidgetUpdater
import dev.wooboo.memos.widget.WidgetSyncWorker
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class MemoRepository(
    private val appContext: Context,
    val settingsStore: SettingsStore,
    val widgetStateStore: WidgetStateStore,
    private val memosApi: MemosApiClient = MemosApiClient(),
    private val sttClient: SttClient = SttClient(),
) {
    private val toggleSyncMutex = Mutex()

    suspend fun verifyMemosConnection(serverUrl: String, accessToken: String): Result<MemoUser> =
        memosApi.getCurrentUser(serverUrl, accessToken)

    suspend fun verifySttConnection(sttBaseUrl: String, apiKey: String): Result<String> =
        sttClient.checkHealth(sttBaseUrl, apiKey)

    suspend fun listMemos(): Result<List<Memo>> {
        val cfg = settingsStore.current()
        if (!cfg.isMemosConfigured) {
            return Result.failure(IllegalStateException("Skonfiguruj serwer Memos i token w Ustawieniach."))
        }
        val result = memosApi.listMemos(cfg.serverUrl, cfg.accessToken)
        result.onSuccess { memos ->
            val pendingMemoNames = widgetStateStore.getPendingToggles().map { it.memoName }.toSet()
            val boundNames = widgetStateStore.getAllBindings().map { it.memoName }.toSet()
            memos.forEach { memo ->
                if (memo.name in boundNames && memo.name !in pendingMemoNames) {
                    widgetStateStore.saveCachedMemo(memo, synced = true)
                }
            }
            MemoWidgetUpdater.updateAllWidgets(appContext)
        }
        return result
    }

    suspend fun getMemo(memoName: String): Result<Memo> {
        val cfg = settingsStore.current()
        if (!cfg.isMemosConfigured) {
            return Result.failure(IllegalStateException("Brak konfiguracji Memos."))
        }
        val result = memosApi.getMemo(cfg.serverUrl, cfg.accessToken, memoName)
        result.onSuccess { memo ->
            widgetStateStore.saveCachedMemo(memo, synced = true)
            MemoWidgetUpdater.updateWidgetsForMemo(appContext, memo.name)
        }
        return result
    }

    suspend fun createMemo(content: String, audioAttachment: File? = null): Result<Memo> {
        val cfg = settingsStore.current()
        if (!cfg.isMemosConfigured) {
            return Result.failure(IllegalStateException("Skonfiguruj serwer Memos i token w Ustawieniach."))
        }
        val created = memosApi.createMemo(cfg.serverUrl, cfg.accessToken, content)
        val memo = created.getOrElse { return Result.failure(it) }

        if (audioAttachment != null && audioAttachment.exists() && audioAttachment.length() > 0L) {
            val bytes = runCatching { audioAttachment.readBytes() }.getOrNull()
            if (bytes != null) {
                memosApi.uploadAttachment(
                    serverUrl = cfg.serverUrl,
                    accessToken = cfg.accessToken,
                    filename = audioAttachment.name,
                    mimeType = "audio/mp4",
                    bytes = bytes,
                    memoName = memo.name,
                )
            }
        }
        return memosApi.getMemo(cfg.serverUrl, cfg.accessToken, memo.name)
            .recover { memo }
            .onSuccess { fresh ->
                if (widgetStateStore.getWidgetIdsForMemo(fresh.name).isNotEmpty()) {
                    widgetStateStore.saveCachedMemo(fresh, synced = true)
                    MemoWidgetUpdater.updateWidgetsForMemo(appContext, fresh.name)
                }
            }
    }

    suspend fun updateMemoContent(memoName: String, content: String): Result<Memo> {
        val cfg = settingsStore.current()
        if (!cfg.isMemosConfigured) {
            return Result.failure(IllegalStateException("Brak konfiguracji Memos."))
        }
        return memosApi.updateMemoContent(cfg.serverUrl, cfg.accessToken, memoName, content)
            .onSuccess { updated ->
                widgetStateStore.clearPendingTogglesForMemo(updated.name)
                widgetStateStore.saveCachedMemo(updated, synced = true)
                MemoWidgetUpdater.updateWidgetsForMemo(appContext, updated.name)
            }
    }

    suspend fun updateMemoPinned(memoName: String, pinned: Boolean): Result<Memo> {
        val cfg = settingsStore.current()
        if (!cfg.isMemosConfigured) {
            return Result.failure(IllegalStateException("Brak konfiguracji Memos."))
        }
        return memosApi.updateMemoPinned(cfg.serverUrl, cfg.accessToken, memoName, pinned)
            .onSuccess { updated ->
                if (widgetStateStore.getWidgetIdsForMemo(updated.name).isNotEmpty()) {
                    widgetStateStore.saveCachedMemo(updated, synced = true)
                    MemoWidgetUpdater.updateWidgetsForMemo(appContext, updated.name)
                }
            }
    }

    suspend fun archiveMemo(memoName: String): Result<Memo> {
        val cfg = settingsStore.current()
        if (!cfg.isMemosConfigured) {
            return Result.failure(IllegalStateException("Brak konfiguracji Memos."))
        }
        return memosApi.archiveMemo(cfg.serverUrl, cfg.accessToken, memoName)
    }

    suspend fun deleteMemo(memoName: String): Result<Unit> {
        val cfg = settingsStore.current()
        if (!cfg.isMemosConfigured) {
            return Result.failure(IllegalStateException("Brak konfiguracji Memos."))
        }
        return memosApi.deleteMemo(cfg.serverUrl, cfg.accessToken, memoName)
    }

    suspend fun transcribeVoice(audioFile: File): Result<String> {
        val cfg = settingsStore.current()
        if (!cfg.isSttConfigured) {
            return Result.failure(IllegalStateException("Skonfiguruj adres serwera STT (Parakeet) w Ustawieniach."))
        }
        return sttClient.transcribe(cfg.sttBaseUrl, audioFile, cfg.sttApiKey)
    }

    /**
     * Optimistically toggles a checklist item on [memoName], refreshes any bound widgets
     * immediately, and synchronizes the change with Memos (fetching remote first to avoid
     * overwriting unrelated edits). On network failure, keeps the optimistic state cached and
     * queues a WorkManager retry.
     */
    suspend fun toggleChecklistItem(
        memoName: String,
        lineIndex: Int,
        expectedText: String,
    ): Result<Memo> {
        val cached = widgetStateStore.getCachedMemo(memoName)
        var targetChecked: Boolean? = null

        if (cached != null) {
            val currentLines = ChecklistMarkdown.parseLines(cached.content)
            val currentTask = currentLines
                .filterIsInstance<dev.wooboo.memos.model.NoteLine.Task>()
                .firstOrNull { it.lineIndex == lineIndex }
                ?: currentLines
                    .filterIsInstance<dev.wooboo.memos.model.NoteLine.Task>()
                    .firstOrNull { it.text == expectedText }
            val nextChecked = !(currentTask?.checked ?: false)
            targetChecked = nextChecked

            val optimisticContent = ChecklistMarkdown.setTaskChecked(
                content = cached.content,
                lineIndex = lineIndex,
                checked = nextChecked,
                expectedText = expectedText,
            )
            if (optimisticContent != null) {
                val optimisticMemo = cached.copy(content = optimisticContent)
                widgetStateStore.enqueuePendingToggle(
                    PendingToggle(
                        memoName = memoName,
                        lineIndex = lineIndex,
                        targetChecked = nextChecked,
                        expectedText = expectedText,
                    )
                )
                widgetStateStore.saveCachedMemo(optimisticMemo, synced = false)
                MemoWidgetUpdater.updateWidgetsForMemo(appContext, memoName)
            }
        }

        val syncResult = flushPendingTogglesForMemo(
            memoName = memoName,
            fallbackToggle = if (targetChecked == null) {
                PendingToggle(memoName, lineIndex, targetChecked = true, expectedText = expectedText)
            } else {
                null
            },
            toggleUnknownState = targetChecked == null,
        )

        if (syncResult.isFailure) {
            widgetStateStore.saveMemoError(memoName, syncResult.exceptionOrNull()?.message ?: "Błąd synchronizacji")
            MemoWidgetUpdater.updateWidgetsForMemo(appContext, memoName)
            WidgetSyncWorker.enqueuePendingFlush(appContext)
        }
        return syncResult
    }

    suspend fun flushAllPendingToggles(): Boolean {
        val memoNames = widgetStateStore.getPendingToggles().map { it.memoName }.distinct()
        var allSucceeded = true
        for (memoName in memoNames) {
            val res = flushPendingTogglesForMemo(memoName)
            if (res.isFailure) allSucceeded = false
        }
        return allSucceeded
    }

    suspend fun refreshWidgetMemo(memoName: String): Result<Memo> {
        val pending = widgetStateStore.getPendingToggles().any { it.memoName == memoName }
        if (pending) {
            return flushPendingTogglesForMemo(memoName)
        }
        val res = getMemo(memoName)
        res.onFailure { err ->
            widgetStateStore.saveMemoError(memoName, err.message ?: "Błąd odświeżania")
            MemoWidgetUpdater.updateWidgetsForMemo(appContext, memoName)
        }
        return res
    }

    suspend fun refreshAllWidgets() {
        flushAllPendingToggles()
        val boundMemoNames = widgetStateStore.getAllBindings().map { it.memoName }.distinct()
        val cfg = settingsStore.current()
        if (!cfg.isMemosConfigured) return
        for (memoName in boundMemoNames) {
            if (widgetStateStore.getPendingToggles().any { it.memoName == memoName }) continue
            memosApi.getMemo(cfg.serverUrl, cfg.accessToken, memoName)
                .onSuccess { memo ->
                    widgetStateStore.saveCachedMemo(memo, synced = true)
                }
                .onFailure { err ->
                    widgetStateStore.saveMemoError(memoName, err.message ?: "Brak połączenia")
                }
        }
        MemoWidgetUpdater.updateAllWidgets(appContext)
    }

    private suspend fun flushPendingTogglesForMemo(
        memoName: String,
        fallbackToggle: PendingToggle? = null,
        toggleUnknownState: Boolean = false,
    ): Result<Memo> = toggleSyncMutex.withLock {
        val cfg = settingsStore.current()
        if (!cfg.isMemosConfigured) {
            return@withLock Result.failure(IllegalStateException("Brak konfiguracji Memos."))
        }
        val remote = memosApi.getMemo(cfg.serverUrl, cfg.accessToken, memoName)
            .getOrElse { return@withLock Result.failure(it) }

        val pendingForMemo = widgetStateStore.getPendingToggles().filter { it.memoName == memoName }
        var updatedContent = remote.content

        if (pendingForMemo.isNotEmpty()) {
            for (toggle in pendingForMemo) {
                val next = ChecklistMarkdown.setTaskChecked(
                    content = updatedContent,
                    lineIndex = toggle.lineIndex,
                    checked = toggle.targetChecked,
                    expectedText = toggle.expectedText,
                )
                if (next != null) {
                    updatedContent = next
                }
            }
        } else if (toggleUnknownState && fallbackToggle != null) {
            val next = ChecklistMarkdown.toggleTaskAt(
                content = updatedContent,
                lineIndex = fallbackToggle.lineIndex,
                expectedText = fallbackToggle.expectedText,
            )
            if (next != null) {
                updatedContent = next
            }
        } else {
            widgetStateStore.saveCachedMemo(remote, synced = true)
            MemoWidgetUpdater.updateWidgetsForMemo(appContext, memoName)
            return@withLock Result.success(remote)
        }

        val patched = memosApi.updateMemoContent(
            serverUrl = cfg.serverUrl,
            accessToken = cfg.accessToken,
            memoName = memoName,
            content = updatedContent,
        ).getOrElse { return@withLock Result.failure(it) }

        widgetStateStore.clearPendingTogglesForMemo(memoName)
        widgetStateStore.saveCachedMemo(patched, synced = true)
        MemoWidgetUpdater.updateWidgetsForMemo(appContext, memoName)
        Result.success(patched)
    }
}
