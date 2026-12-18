package dev.wooboo.memos.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import dev.wooboo.memos.MemosApplication

object WidgetActionKeys {
    val MEMO_NAME = ActionParameters.Key<String>("memo_name")
    val LINE_INDEX = ActionParameters.Key<Int>("line_index")
    val EXPECTED_TEXT = ActionParameters.Key<String>("expected_text")
}

class ToggleChecklistItemAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val memoName = parameters[WidgetActionKeys.MEMO_NAME] ?: return
        val lineIndex = parameters[WidgetActionKeys.LINE_INDEX] ?: return
        val expectedText = parameters[WidgetActionKeys.EXPECTED_TEXT] ?: ""

        val repo = MemosApplication.from(context).repository
        repo.toggleChecklistItem(
            memoName = memoName,
            lineIndex = lineIndex,
            expectedText = expectedText,
        )
    }
}

class RefreshMemoWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val memoName = parameters[WidgetActionKeys.MEMO_NAME] ?: return
        val repo = MemosApplication.from(context).repository
        repo.refreshWidgetMemo(memoName)
    }
}
