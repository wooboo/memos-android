package dev.wooboo.memos.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import dev.wooboo.memos.MemosApplication
import dev.wooboo.memos.R
import dev.wooboo.memos.data.CachedWidgetNote
import dev.wooboo.memos.model.ChecklistMarkdown
import dev.wooboo.memos.model.NoteLine
import dev.wooboo.memos.ui.MainActivity

class MemoWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val manager = GlanceAppWidgetManager(context)
        val appWidgetId = manager.getAppWidgetId(id)
        val store = MemosApplication.from(context).widgetStateStore

        provideContent {
            // Reading Glance Preferences ensures every bump triggers immediate recomposition.
            val prefs = currentState<Preferences>()
            @Suppress("UNUSED_VARIABLE")
            val revision = prefs[KEY_REVISION] ?: 0L
            val cachedNote = store.getCachedWidgetNote(appWidgetId)

            GlanceTheme {
                MemoWidgetContent(
                    context = context,
                    appWidgetId = appWidgetId,
                    cachedNote = cachedNote,
                )
            }
        }
    }

    companion object {
        val KEY_REVISION = longPreferencesKey("widget_revision")
    }
}

@Composable
private fun MemoWidgetContent(
    context: Context,
    appWidgetId: Int,
    cachedNote: CachedWidgetNote?,
) {
    if (cachedNote == null) {
        val configIntent = Intent(context, MemoWidgetConfigureActivity::class.java).apply {
            putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(16.dp)
                .clickable(actionStartActivity(configIntent))
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Dotknij, aby wybrać notatkę z Memos",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 13.sp,
                ),
            )
        }
        return
    }

    val memo = cachedNote.memo
    val memoName = cachedNote.binding.memoName
    val openIntent = Intent(context, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_MEMO_NAME, memoName)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(16.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        val title = memo?.displayTitle ?: "Ładowanie..."
        val stats = memo?.let { ChecklistMarkdown.stats(it.content) }

        // Header: tap title to open note in app, tap refresh to sync from Memos.
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(openIntent))
                    .padding(end = 6.dp),
            ) {
                Text(
                    text = title,
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                val subtitle = buildString {
                    if (stats != null && stats.hasTasks) {
                        append("${stats.completed}/${stats.total}")
                    }
                    if (cachedNote.pendingSync) {
                        if (isNotEmpty()) append(" · ")
                        append("oczekuje na sync")
                    } else if (!cachedNote.lastError.isNullOrBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append("offline")
                    }
                }
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        maxLines = 1,
                        style = TextStyle(
                            color = if (cachedNote.pendingSync) {
                                GlanceTheme.colors.primary
                            } else {
                                GlanceTheme.colors.onSurfaceVariant
                            },
                            fontSize = 11.sp,
                        ),
                    )
                }
            }

            Box(
                modifier = GlanceModifier
                    .size(30.dp)
                    .cornerRadius(8.dp)
                    .clickable(
                        actionRunCallback<RefreshMemoWidgetAction>(
                            actionParametersOf(WidgetActionKeys.MEMO_NAME to memoName),
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_refresh),
                    contentDescription = "Odśwież",
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(18.dp),
                )
            }
        }

        Spacer(GlanceModifier.height(6.dp))

        if (memo == null) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .clickable(
                        actionRunCallback<RefreshMemoWidgetAction>(
                            actionParametersOf(WidgetActionKeys.MEMO_NAME to memoName),
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = cachedNote.lastError ?: "Dotknij, aby załadować notatkę",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 12.sp,
                    ),
                )
            }
            return@Column
        }

        val allLines = ChecklistMarkdown.bodyLinesForWidget(memo.content, title)
        val hiddenCompletedCount = if (cachedNote.binding.hideCompleted) {
            allLines.count { it is NoteLine.Task && it.checked }
        } else {
            0
        }
        val visibleLines = if (cachedNote.binding.hideCompleted) {
            allLines.filterNot { it is NoteLine.Task && it.checked }
        } else {
            allLines
        }

        if (visibleLines.isEmpty()) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .clickable(actionStartActivity(openIntent)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (hiddenCompletedCount > 0) {
                        "Wszystko odhaczone ($hiddenCompletedCount)!"
                    } else {
                        "Pusta notatka"
                    },
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 13.sp,
                    ),
                )
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(visibleLines, itemId = { it.lineIndex.toLong() }) { line ->
                    when (line) {
                        is NoteLine.Task -> {
                            Row(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .cornerRadius(8.dp)
                                    .clickable(
                                        actionRunCallback<ToggleChecklistItemAction>(
                                            actionParametersOf(
                                                WidgetActionKeys.MEMO_NAME to memoName,
                                                WidgetActionKeys.LINE_INDEX to line.lineIndex,
                                                WidgetActionKeys.EXPECTED_TEXT to line.text,
                                            )
                                        )
                                    )
                                    .padding(
                                        start = (line.indentLevel * 14).dp,
                                        top = 4.dp,
                                        bottom = 4.dp,
                                        end = 2.dp,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Image(
                                    provider = ImageProvider(
                                        if (line.checked) R.drawable.ic_checkbox_checked
                                        else R.drawable.ic_checkbox_unchecked
                                    ),
                                    contentDescription = if (line.checked) "Odznacz" else "Zaznacz",
                                    colorFilter = ColorFilter.tint(
                                        if (line.checked) GlanceTheme.colors.primary
                                        else GlanceTheme.colors.onSurfaceVariant
                                    ),
                                    modifier = GlanceModifier.size(20.dp),
                                )
                                Spacer(GlanceModifier.width(8.dp))
                                Text(
                                    text = line.text,
                                    maxLines = 3,
                                    style = TextStyle(
                                        color = if (line.checked) {
                                            GlanceTheme.colors.onSurfaceVariant
                                        } else {
                                            GlanceTheme.colors.onSurface
                                        },
                                        fontSize = 13.sp,
                                        textDecoration = if (line.checked) {
                                            TextDecoration.LineThrough
                                        } else {
                                            TextDecoration.None
                                        },
                                    ),
                                )
                            }
                        }

                        is NoteLine.Text -> {
                            Box(
                                modifier = GlanceModifier
                                    .fillMaxWidth()
                                    .clickable(actionStartActivity(openIntent))
                                    .padding(vertical = 2.dp),
                            ) {
                                Text(
                                    text = line.text,
                                    style = TextStyle(
                                        color = GlanceTheme.colors.onSurface,
                                        fontSize = if (line.isHeading) 14.sp else 13.sp,
                                        fontWeight = if (line.isHeading) FontWeight.Bold else FontWeight.Normal,
                                    ),
                                )
                            }
                        }
                    }
                }

                if (hiddenCompletedCount > 0) {
                    item(itemId = -100L) {
                        Box(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .clickable(actionStartActivity(openIntent))
                                .padding(top = 6.dp, bottom = 2.dp),
                        ) {
                            Text(
                                text = "Ukryto ukończonych: $hiddenCompletedCount",
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = 11.sp,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

object MemoWidgetUpdater {
    suspend fun updateWidget(context: Context, appWidgetId: Int) {
        val manager = GlanceAppWidgetManager(context)
        val glanceId = runCatching { manager.getGlanceIdBy(appWidgetId) }.getOrNull() ?: return
        bumpAndUpdate(context, glanceId)
    }

    suspend fun updateWidgetsForMemo(context: Context, memoName: String) {
        val store = MemosApplication.from(context).widgetStateStore
        val ids = store.getWidgetIdsForMemo(memoName)
        if (ids.isEmpty()) return
        val manager = GlanceAppWidgetManager(context)
        ids.forEach { appWidgetId ->
            val glanceId = runCatching { manager.getGlanceIdBy(appWidgetId) }.getOrNull() ?: return@forEach
            bumpAndUpdate(context, glanceId)
        }
    }

    suspend fun updateAllWidgets(context: Context) {
        val manager = GlanceAppWidgetManager(context)
        val glanceIds = manager.getGlanceIds(MemoWidget::class.java)
        glanceIds.forEach { glanceId ->
            bumpAndUpdate(context, glanceId)
        }
    }

    private suspend fun bumpAndUpdate(context: Context, glanceId: GlanceId) {
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply {
                this[MemoWidget.KEY_REVISION] = System.nanoTime()
            }
        }
        MemoWidget().update(context, glanceId)
    }
}
