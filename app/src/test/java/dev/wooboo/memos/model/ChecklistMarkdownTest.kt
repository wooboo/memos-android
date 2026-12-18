package dev.wooboo.memos.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChecklistMarkdownTest {

    @Test
    fun `parses headings, tasks with indentation, and plain text`() {
        val md = """
            # Zakupy
            - [ ] Mleko
              - [x] Owsiane
            * [X] Chleb
            Komentarz luzem
        """.trimIndent()

        val lines = ChecklistMarkdown.parseLines(md)
        assertEquals(5, lines.size)

        val heading = lines[0] as NoteLine.Text
        assertTrue(heading.isHeading)
        assertEquals("Zakupy", heading.text)

        val t1 = lines[1] as NoteLine.Task
        assertEquals(1, t1.lineIndex)
        assertFalse(t1.checked)
        assertEquals("Mleko", t1.text)
        assertEquals(0, t1.indentLevel)

        val t2 = lines[2] as NoteLine.Task
        assertEquals(2, t2.lineIndex)
        assertTrue(t2.checked)
        assertEquals("Owsiane", t2.text)
        assertEquals(1, t2.indentLevel)

        val t3 = lines[3] as NoteLine.Task
        assertTrue(t3.checked)
        assertEquals("Chleb", t3.text)

        val plain = lines[4] as NoteLine.Text
        assertFalse(plain.isHeading)
        assertEquals("Komentarz luzem", plain.text)
    }

    @Test
    fun `toggleTaskAt flips state and preserves markers, indentation, and CRLF`() {
        val md = "# Lista\r\n  * [ ] Masło\r\n- [x] Jajka"
        val toggled1 = ChecklistMarkdown.toggleTaskAt(md, lineIndex = 1, expectedText = "Masło")
        assertEquals("# Lista\r\n  * [x] Masło\r\n- [x] Jajka", toggled1)

        val toggled2 = ChecklistMarkdown.toggleTaskAt(toggled1!!, lineIndex = 2, expectedText = "Jajka")
        assertEquals("# Lista\r\n  * [x] Masło\r\n- [ ] Jajka", toggled2)
    }

    @Test
    fun `setTaskChecked falls back to unique text match when remote lines shifted`() {
        val remoteAfterInsertAbove = """
            # Zakupy
            - [ ] Nowa pozycja z webu
            - [ ] Mleko
            - [ ] Chleb
        """.trimIndent()

        // Widget originally knew "Mleko" at line 1, now it is at line 2 on server.
        val updated = ChecklistMarkdown.setTaskChecked(
            content = remoteAfterInsertAbove,
            lineIndex = 1,
            checked = true,
            expectedText = "Mleko",
        )
        assertNotNull(updated)
        assertEquals(
            """
            # Zakupy
            - [ ] Nowa pozycja z webu
            - [x] Mleko
            - [ ] Chleb
            """.trimIndent(),
            updated,
        )
    }

    @Test
    fun `toggleTaskAt returns null when line is not a task`() {
        val md = "Zwykła notatka bez zadań"
        assertNull(ChecklistMarkdown.toggleTaskAt(md, lineIndex = 0))
    }

    @Test
    fun `bodyLinesForWidget strips duplicate leading title`() {
        val md = "# Zakupy\n- [ ] Mleko\n- [x] Kawa"
        val title = ChecklistMarkdown.extractTitle(md)
        assertEquals("Zakupy", title)

        val body = ChecklistMarkdown.bodyLinesForWidget(md, title)
        assertEquals(2, body.size)
        assertTrue(body.all { it is NoteLine.Task })
    }

    @Test
    fun `transcriptToChecklist splits comma separated spoken items`() {
        val result = ChecklistMarkdown.transcriptToChecklist("Mleko, chleb, pomidory.")
        assertEquals("- [ ] Mleko\n- [ ] chleb\n- [ ] pomidory", result)
    }

    @Test
    fun `stats counts completed and total tasks`() {
        val md = "- [x] A\n- [ ] B\n- [X] C\nNot a task"
        val stats = ChecklistMarkdown.stats(md)
        assertEquals(2, stats.completed)
        assertEquals(3, stats.total)
        assertTrue(stats.hasTasks)
    }
}
