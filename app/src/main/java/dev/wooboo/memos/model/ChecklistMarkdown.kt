package dev.wooboo.memos.model

/**
 * Pure Markdown checklist parser and deterministic line-preserving toggler.
 *
 * Handles standard Markdown task lists (`- [ ]`, `* [ ]`, `+ [ ]`, `- [x]`, `- [X]`)
 * with arbitrary indentation while keeping all other lines, formatting, and line endings
 * intact.
 */
object ChecklistMarkdown {
    private val TASK_REGEX = Regex("""^(\s*)([-*+])\s+\[([ xX])\](\s*)(.*)$""")
    private val HEADING_REGEX = Regex("""^#{1,6}\s+(.*)$""")

    fun parseLines(content: String): List<NoteLine> {
        if (content.isEmpty()) return emptyList()
        val rawLines = content.split("\n")
        val result = ArrayList<NoteLine>(rawLines.size)
        rawLines.forEachIndexed { index, raw ->
            val line = raw.removeSuffix("\r")
            val taskMatch = TASK_REGEX.matchEntire(line)
            if (taskMatch != null) {
                val indentChars = taskMatch.groupValues[1].replace("\t", "  ").length
                val checked = taskMatch.groupValues[3].equals("x", ignoreCase = true)
                val text = taskMatch.groupValues[5].trimEnd()
                result.add(
                    NoteLine.Task(
                        lineIndex = index,
                        checked = checked,
                        text = text,
                        indentLevel = (indentChars / 2).coerceAtMost(3),
                    )
                )
            } else if (line.isNotBlank()) {
                val headingMatch = HEADING_REGEX.matchEntire(line.trim())
                if (headingMatch != null) {
                    result.add(
                        NoteLine.Text(
                            lineIndex = index,
                            text = headingMatch.groupValues[1].trim(),
                            isHeading = true,
                        )
                    )
                } else {
                    result.add(
                        NoteLine.Text(
                            lineIndex = index,
                            text = line.trim(),
                            isHeading = false,
                        )
                    )
                }
            }
        }
        return result
    }

    fun hasChecklist(content: String): Boolean =
        content.lineSequence().any { TASK_REGEX.matches(it) }

    fun stats(content: String): ChecklistStats {
        var total = 0
        var completed = 0
        for (line in content.lineSequence()) {
            val match = TASK_REGEX.matchEntire(line) ?: continue
            total++
            if (match.groupValues[3].equals("x", ignoreCase = true)) {
                completed++
            }
        }
        return ChecklistStats(completed = completed, total = total)
    }

    fun extractTitle(content: String, fallback: String = "Notatka"): String {
        val firstNonBlank = content.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: return fallback

        val headingMatch = HEADING_REGEX.matchEntire(firstNonBlank)
        if (headingMatch != null) {
            return headingMatch.groupValues[1].trim().ifEmpty { fallback }
        }

        val taskMatch = TASK_REGEX.matchEntire(firstNonBlank)
        if (taskMatch != null) {
            return taskMatch.groupValues[5].trim().ifEmpty { fallback }
        }

        return firstNonBlank.take(80)
    }

    /**
     * Strips the first heading line if it matches the displayed title so widgets don't
     * show the title twice.
     */
    fun bodyLinesForWidget(content: String, title: String): List<NoteLine> {
        val parsed = parseLines(content)
        val first = parsed.firstOrNull() ?: return emptyList()
        if (first is NoteLine.Text && first.isHeading && first.text.equals(title.trim(), ignoreCase = true)) {
            return parsed.drop(1)
        }
        if (parsed.size > 1 && first is NoteLine.Text && !first.isHeading && first.text == title.trim()) {
            return parsed.drop(1)
        }
        return parsed
    }

    /**
     * Toggles the checkbox at [lineIndex].
     *
     * If [expectedText] is provided and the line at [lineIndex] no longer matches (for example,
     * lines were inserted above on another device), falls back to toggling the unique task line
     * whose text equals [expectedText].
     *
     * Returns `null` if no matching task line could be found.
     */
    fun toggleTaskAt(
        content: String,
        lineIndex: Int,
        expectedText: String? = null,
    ): String? {
        val usesCrLf = content.contains("\r\n")
        val normalized = if (usesCrLf) content.replace("\r\n", "\n") else content
        val lines = normalized.split("\n").toMutableList()

        val targetIndex = resolveTargetLineIndex(lines, lineIndex, expectedText) ?: return null
        val match = TASK_REGEX.matchEntire(lines[targetIndex]) ?: return null

        val indent = match.groupValues[1]
        val marker = match.groupValues[2]
        val wasChecked = match.groupValues[3].equals("x", ignoreCase = true)
        val spacing = match.groupValues[4].ifEmpty { " " }
        val text = match.groupValues[5]
        val nextState = if (wasChecked) " " else "x"

        lines[targetIndex] = "$indent$marker [$nextState]$spacing$text"
        val joined = lines.joinToString("\n")
        return if (usesCrLf) joined.replace("\n", "\r\n") else joined
    }

    /**
     * Sets a task's checked state explicitly (idempotent), useful when reconciling an optimistic
     * widget toggle against fresher remote server state.
     */
    fun setTaskChecked(
        content: String,
        lineIndex: Int,
        checked: Boolean,
        expectedText: String? = null,
    ): String? {
        val usesCrLf = content.contains("\r\n")
        val normalized = if (usesCrLf) content.replace("\r\n", "\n") else content
        val lines = normalized.split("\n").toMutableList()

        val targetIndex = resolveTargetLineIndex(lines, lineIndex, expectedText) ?: return null
        val match = TASK_REGEX.matchEntire(lines[targetIndex]) ?: return null

        val indent = match.groupValues[1]
        val marker = match.groupValues[2]
        val spacing = match.groupValues[4].ifEmpty { " " }
        val text = match.groupValues[5]
        val nextState = if (checked) "x" else " "

        lines[targetIndex] = "$indent$marker [$nextState]$spacing$text"
        val joined = lines.joinToString("\n")
        return if (usesCrLf) joined.replace("\n", "\r\n") else joined
    }

    fun appendTask(content: String, taskText: String): String {
        val clean = taskText.trim()
        if (clean.isEmpty()) return content
        val newLine = "- [ ] $clean"
        return when {
            content.isBlank() -> newLine
            content.endsWith("\n") -> "$content$newLine"
            else -> "$content\n$newLine"
        }
    }

    /**
     * Converts a voice transcript into a checklist (splitting by line or comma/semicolon when
     * single-line) if the user chooses "Lista zadań" in Voice Capture.
     */
    fun transcriptToChecklist(transcript: String): String {
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) return ""
        val lines = cleaned.lines()
            .map { it.trim().trimStart('-', '*', '•', ' ') }
            .filter { it.isNotEmpty() }
        val items = if (lines.size > 1) {
            lines
        } else {
            cleaned.split(Regex("""[,;]\s+"""))
                .map { it.trim().trimEnd('.') }
                .filter { it.isNotEmpty() }
        }
        return items.joinToString("\n") { "- [ ] $it" }
    }

    private fun resolveTargetLineIndex(
        lines: List<String>,
        lineIndex: Int,
        expectedText: String?,
    ): Int? {
        if (lineIndex in lines.indices) {
            val match = TASK_REGEX.matchEntire(lines[lineIndex])
            if (match != null) {
                val text = match.groupValues[5].trimEnd()
                if (expectedText == null || text == expectedText.trimEnd()) {
                    return lineIndex
                }
            }
        }
        if (expectedText != null) {
            val trimmedExpected = expectedText.trimEnd()
            val matches = lines.indices.filter { idx ->
                val m = TASK_REGEX.matchEntire(lines[idx])
                m != null && m.groupValues[5].trimEnd() == trimmedExpected
            }
            if (matches.size == 1) return matches.first()
        }
        if (lineIndex in lines.indices && TASK_REGEX.matches(lines[lineIndex])) {
            return lineIndex
        }
        return null
    }
}
