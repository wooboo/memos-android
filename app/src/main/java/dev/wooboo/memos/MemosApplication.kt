package dev.wooboo.memos

import android.app.Application
import android.content.Context
import dev.wooboo.memos.data.MemoRepository
import dev.wooboo.memos.data.SettingsStore
import dev.wooboo.memos.data.WidgetStateStore
import dev.wooboo.memos.widget.WidgetSyncWorker

class MemosApplication : Application() {
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var widgetStateStore: WidgetStateStore
        private set
    lateinit var repository: MemoRepository
        private set

    override fun onCreate() {
        super.onCreate()
        settingsStore = SettingsStore(this)
        widgetStateStore = WidgetStateStore(this)
        repository = MemoRepository(
            appContext = this,
            settingsStore = settingsStore,
            widgetStateStore = widgetStateStore,
        )
        WidgetSyncWorker.schedulePeriodicRefresh(this)
    }

    companion object {
        fun from(context: Context): MemosApplication =
            context.applicationContext as MemosApplication
    }
}
