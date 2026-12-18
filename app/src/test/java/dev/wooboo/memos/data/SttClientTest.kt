package dev.wooboo.memos.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class SttClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: SttClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = SttClient()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `transcribe posts multipart audio to v1 audio transcriptions and parses text`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"text": "Kupić mleko i chleb."}""")
        )

        val tempAudio = File.createTempFile("voice-test", ".m4a")
        tempAudio.writeBytes(byteArrayOf(1, 2, 3, 4))
        try {
            val res = client.transcribe(server.url("/").toString(), tempAudio)
            assertTrue(res.isSuccess)
            assertEquals("Kupić mleko i chleb.", res.getOrThrow())

            val req = server.takeRequest()
            assertEquals("POST", req.method)
            assertEquals("/v1/audio/transcriptions", req.path)
            assertTrue(req.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        } finally {
            tempAudio.delete()
        }
    }

    @Test
    fun `resolveTranscriptionUrl handles base url, v1 url, and full endpoint`() {
        assertEquals(
            "https://stt.example.com/v1/audio/transcriptions",
            client.resolveTranscriptionUrl("https://stt.example.com").toString(),
        )
        assertEquals(
            "https://stt.example.com/v1/audio/transcriptions",
            client.resolveTranscriptionUrl("https://stt.example.com/v1").toString(),
        )
        assertEquals(
            "https://stt.example.com/v1/audio/transcriptions",
            client.resolveTranscriptionUrl("https://stt.example.com/v1/audio/transcriptions").toString(),
        )
    }

    @Test
    fun `checkHealth returns model info from Parakeet health endpoint`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"status":"ok","model":"selcukkubur/parakeet-ultra-mlx"}""")
        )

        val res = client.checkHealth(server.url("/").toString())
        assertTrue(res.isSuccess)
        assertEquals("ok · selcukkubur/parakeet-ultra-mlx", res.getOrThrow())
        assertEquals("/health", server.takeRequest().path)
    }
}
