package dev.wooboo.memos.model

data class Memo(
    val name: String,
    val content: String,
    val pinned: Boolean = false,
    val visibility: String = "PRIVATE",
    val state: String = "NORMAL",
    val tags: List<String> = emptyList(),
    val createTime: String = "",
    val updateTime: String = "",
    val snippet: String = "",
    val property: MemoProperty = MemoProperty(),
    val attachments: List<MemoAttachment> = emptyList(),
) {
    val uid: String
        get() = name.removePrefix("memos/")

    val displayTitle: String
        get() = property.title.takeIf { it.isNotBlank() }
            ?: ChecklistMarkdown.extractTitle(content)

    val hasChecklist: Boolean
        get() = property.hasTaskList || ChecklistMarkdown.hasChecklist(content)
}

data class MemoProperty(
    val title: String = "",
    val hasTaskList: Boolean = false,
    val hasIncompleteTasks: Boolean = false,
    val hasLink: Boolean = false,
    val hasCode: Boolean = false,
    val hasInlineImage: Boolean = false,
)

data class MemoAttachment(
    val name: String,
    val filename: String,
    val type: String,
    val size: Long = 0L,
)

data class MemoUser(
    val name: String,
    val username: String,
    val displayName: String,
)

sealed interface NoteLine {
    val lineIndex: Int

    data class Task(
        override val lineIndex: Int,
        val checked: Boolean,
        val text: String,
        val indentLevel: Int = 0,
    ) : NoteLine

    data class Text(
        override val lineIndex: Int,
        val text: String,
        val isHeading: Boolean = false,
    ) : NoteLine
}

data class ChecklistStats(
    val completed: Int,
    val total: Int,
) {
    val hasTasks: Boolean get() = total > 0
}
