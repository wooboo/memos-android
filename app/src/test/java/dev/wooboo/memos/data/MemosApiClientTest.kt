package dev.wooboo.memos.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MemosApiClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: MemosApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = MemosApiClient()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `listMemos calls api memos without v1 prefix and parses response`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "memos": [
                        {
                          "name": "memos/abc123",
                          "content": "# Zakupy\n- [ ] Mleko",
                          "pinned": true,
                          "visibility": "PRIVATE",
                          "state": "NORMAL",
                          "tags": ["dom"],
                          "property": {
                            "title": "Zakupy",
                            "hasTaskList": true,
                            "hasIncompleteTasks": true
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )

        val result = client.listMemos(server.url("/").toString(), "pat-secret")
        assertTrue(result.isSuccess)
        val memos = result.getOrThrow()
        assertEquals(1, memos.size)
        assertEquals("memos/abc123", memos[0].name)
        assertEquals("Zakupy", memos[0].displayTitle)
        assertTrue(memos[0].pinned)
        assertTrue(memos[0].hasChecklist)
        assertEquals(listOf("dom"), memos[0].tags)

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertTrue(recorded.path!!.startsWith("/api/memos?"))
        assertEquals("Bearer pat-secret", recorded.getHeader("Authorization"))
    }

    @Test
    fun `updateMemoContent patches memo with updateMask=content`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "name": "memos/abc123",
                      "content": "- [x] Mleko",
                      "visibility": "PRIVATE",
                      "state": "NORMAL"
                    }
                    """.trimIndent()
                )
        )

        val result = client.updateMemoContent(
            serverUrl = server.url("/").toString(),
            accessToken = "pat-secret",
            memoName = "memos/abc123",
            content = "- [x] Mleko",
        )
        assertTrue(result.isSuccess)
        assertEquals("- [x] Mleko", result.getOrThrow().content)

        val recorded = server.takeRequest()
        assertEquals("PATCH", recorded.method)
        assertEquals("/api/memos/abc123?updateMask=content", recorded.path)
        assertEquals("Bearer pat-secret", recorded.getHeader("Authorization"))
        assertTrue(recorded.body.readUtf8().contains("- [x] Mleko"))
    }

    @Test
    fun `getCurrentUser calls api auth me`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"user":{"name":"users/wooboo","username":"wooboo","displayName":"Piotr"}}""")
        )

        val res = client.getCurrentUser(server.url("/").toString(), "token-123")
        assertTrue(res.isSuccess)
        assertEquals("wooboo", res.getOrThrow().username)
        assertEquals("Piotr", res.getOrThrow().displayName)
        assertEquals("/api/auth/me", server.takeRequest().path)
    }
}
