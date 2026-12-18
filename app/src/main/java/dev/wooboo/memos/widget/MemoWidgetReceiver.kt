package dev.wooboo.memos.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import dev.wooboo.memos.MemosApplication
import dev.wooboo.memos.data.WidgetBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MemoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MemoWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val store = MemosApplication.from(context).widgetStateStore
        appWidgetIds.forEach { store.removeWidget(it) }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetSyncWorker.enqueueRefreshNow(context)
    }
}

/**
 * Handles Android 8+ `AppWidgetManager.requestPinAppWidget` callback so tapping "Przypnij jako
 * widget" inside a note immediately binds the new widget instance to that note.
 */
class PinWidgetCallbackReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        val app = MemosApplication.from(context)
        val memoName = intent.getStringExtra(EXTRA_MEMO_NAME)
            ?: app.widgetStateStore.consumePendingPinMemoName()
            ?: return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val cached = app.widgetStateStore.getCachedMemo(memoName)
                app.widgetStateStore.bindWidget(
                    binding = WidgetBinding(appWidgetId = appWidgetId, memoName = memoName),
                    memo = cached,
                )
                MemoWidgetUpdater.updateWidget(context, appWidgetId)
                app.repository.refreshWidgetMemo(memoName)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val EXTRA_MEMO_NAME = "extra_memo_name"
    }
}
