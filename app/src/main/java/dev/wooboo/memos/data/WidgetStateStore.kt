package dev.wooboo.memos.data

import android.content.Context
import dev.wooboo.memos.model.Memo
import org.json.JSONArray
import org.json.JSONObject

data class WidgetBinding(
    val appWidgetId: Int,
    val memoName: String,
    val hideCompleted: Boolean = false,
)

data class PendingToggle(
    val memoName: String,
    val lineIndex: Int,
    val targetChecked: Boolean,
    val expectedText: String,
)

data class CachedWidgetNote(
    val binding: WidgetBinding,
    val memo: Memo?,
    val pendingSync: Boolean = false,
    val lastError: String? = null,
    val lastSyncedAtMs: Long = 0L,
)

/**
 * SharedPreferences-backed store for widget bindings, cached memos, and offline checklist
 * toggles. Safe and fast to access from Activities, Glance widgets, BroadcastReceivers, and
 * WorkManager workers in the same app process.
 */
class WidgetStateStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun bindWidget(binding: WidgetBinding, memo: Memo? = null) {
        val editor = prefs.edit()
        val ids = getBoundWidgetIds().toMutableSet()
        ids.add(binding.appWidgetId)
        editor.putStringSet(KEY_WIDGET_IDS, ids.map { it.toString() }.toSet())
        editor.putString(
            bindingKey(binding.appWidgetId),
            JSONObject().apply {
                put("appWidgetId", binding.appWidgetId)
                put("memoName", binding.memoName)
                put("hideCompleted", binding.hideCompleted)
            }.toString(),
        )
        if (memo != null) {
            putMemoInternal(editor, memo, lastSyncedAtMs = System.currentTimeMillis(), clearError = true)
        }
        editor.apply()
    }

    @Synchronized
    fun getBinding(appWidgetId: Int): WidgetBinding? {
        val raw = prefs.getString(bindingKey(appWidgetId), null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            WidgetBinding(
                appWidgetId = json.getInt("appWidgetId"),
                memoName = json.getString("memoName"),
                hideCompleted = json.optBoolean("hideCompleted", false),
            )
        }.getOrNull()
    }

    @Synchronized
    fun getAllBindings(): List<WidgetBinding> =
        getBoundWidgetIds().mapNotNull { getBinding(it) }

    @Synchronized
    fun getWidgetIdsForMemo(memoName: String): List<Int> =
        getAllBindings().filter { it.memoName == memoName }.map { it.appWidgetId }

    @Synchronized
    fun removeWidget(appWidgetId: Int) {
        val ids = getBoundWidgetIds().toMutableSet()
        ids.remove(appWidgetId)
        prefs.edit()
            .putStringSet(KEY_WIDGET_IDS, ids.map { it.toString() }.toSet())
            .remove(bindingKey(appWidgetId))
            .apply()
    }

    @Synchronized
    fun saveCachedMemo(memo: Memo, synced: Boolean = true, error: String? = null) {
        val editor = prefs.edit()
        putMemoInternal(
            editor = editor,
            memo = memo,
            lastSyncedAtMs = if (synced) System.currentTimeMillis() else getLastSyncedAt(memo.name),
            clearError = error == null,
        )
        if (error != null) {
            editor.putString(errorKey(memo.name), error)
        }
        editor.apply()
    }

    @Synchronized
    fun saveMemoError(memoName: String, error: String) {
        prefs.edit().putString(errorKey(memoName), error).apply()
    }

    @Synchronized
    fun getCachedMemo(memoName: String): Memo? {
        val raw = prefs.getString(memoKey(memoName), null) ?: return null
        return runCatching { MemosApiClient.parseMemo(JSONObject(raw)) }.getOrNull()
    }

    @Synchronized
    fun getCachedWidgetNote(appWidgetId: Int): CachedWidgetNote? {
        val binding = getBinding(appWidgetId) ?: return null
        val memo = getCachedMemo(binding.memoName)
        val pending = getPendingToggles().any { it.memoName == binding.memoName }
        val error = prefs.getString(errorKey(binding.memoName), null)
        return CachedWidgetNote(
            binding = binding,
            memo = memo,
            pendingSync = pending,
            lastError = error,
            lastSyncedAtMs = getLastSyncedAt(binding.memoName),
        )
    }

    @Synchronized
    fun enqueuePendingToggle(toggle: PendingToggle) {
        val current = getPendingToggles().toMutableList()
        // Replace any previous pending toggle for the same memo + line so rapid taps coalesce.
        current.removeAll { it.memoName == toggle.memoName && it.lineIndex == toggle.lineIndex }
        current.add(toggle)
        writePendingToggles(current)
    }

    @Synchronized
    fun clearPendingTogglesForMemo(memoName: String) {
        val remaining = getPendingToggles().filterNot { it.memoName == memoName }
        writePendingToggles(remaining)
    }

    @Synchronized
    fun getPendingToggles(): List<PendingToggle> {
        val raw = prefs.getString(KEY_PENDING_TOGGLES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        PendingToggle(
                            memoName = obj.getString("memoName"),
                            lineIndex = obj.getInt("lineIndex"),
                            targetChecked = obj.getBoolean("targetChecked"),
                            expectedText = obj.optString("expectedText", ""),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun setPendingPinMemoName(memoName: String?) {
        prefs.edit().apply {
            if (memoName == null) remove(KEY_PENDING_PIN_MEMO)
            else putString(KEY_PENDING_PIN_MEMO, memoName)
        }.apply()
    }

    @Synchronized
    fun consumePendingPinMemoName(): String? {
        val value = prefs.getString(KEY_PENDING_PIN_MEMO, null)
        if (value != null) {
            prefs.edit().remove(KEY_PENDING_PIN_MEMO).apply()
        }
        return value
    }

    private fun getBoundWidgetIds(): Set<Int> =
        prefs.getStringSet(KEY_WIDGET_IDS, emptySet())
            ?.mapNotNull { it.toIntOrNull() }
            ?.toSet()
            ?: emptySet()

    private fun getLastSyncedAt(memoName: String): Long =
        prefs.getLong(syncedAtKey(memoName), 0L)

    private fun putMemoInternal(
        editor: android.content.SharedPreferences.Editor,
        memo: Memo,
        lastSyncedAtMs: Long,
        clearError: Boolean,
    ) {
        editor.putString(memoKey(memo.name), MemosApiClient.serializeMemo(memo).toString())
        editor.putLong(syncedAtKey(memo.name), lastSyncedAtMs)
        if (clearError) editor.remove(errorKey(memo.name))
    }

    private fun writePendingToggles(toggles: List<PendingToggle>) {
        val arr = JSONArray()
        toggles.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("memoName", t.memoName)
                    put("lineIndex", t.lineIndex)
                    put("targetChecked", t.targetChecked)
                    put("expectedText", t.expectedText)
                }
            )
        }
        prefs.edit().putString(KEY_PENDING_TOGGLES, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "memos_widgets"
        private const val KEY_WIDGET_IDS = "widget_ids"
        private const val KEY_PENDING_TOGGLES = "pending_toggles"
        private const val KEY_PENDING_PIN_MEMO = "pending_pin_memo"

        private fun bindingKey(appWidgetId: Int) = "binding_$appWidgetId"
        private fun memoKey(memoName: String) = "memo_$memoName"
        private fun syncedAtKey(memoName: String) = "synced_at_$memoName"
        private fun errorKey(memoName: String) = "error_$memoName"
    }
}
