package com.materialchat.data.remote.api

import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression: the stream producer pushes events with trySend from the OkHttp thread. With
 * callbackFlow's default 64-slot buffer, a burst of SSE lines arriving while the collector was
 * busy (a Room write, a buffering proxy flushing at once) overflowed the buffer and trySend
 * silently dropped chunks — and sometimes the terminal Done — so replies were cut off.
 */
class ChatApiBurstNoDropTest {

    @Test
    fun `a burst of chunks behind a slow collector loses nothing`() = runBlocking {
        val chunkCount = 400
        val body = buildString {
            repeat(chunkCount) { i ->
                append("data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"w$i \"}}]}\n\n")
            }
            append("data: [DONE]\n\n")
        }
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("text/event-stream".toMediaType()))
                    .build()
            }
            .build()

        val events = ChatApiClient(okHttpClient = client).streamOpenAiChat(
            baseUrl = "https://example.test",
            model = "m",
            messages = emptyList(),
            apiKey = "k"
        )
            // A consumer that is slower than the parser, like the Room-writing collector.
            .onEach { Thread.sleep(1) }
            .toList()

        val content = events.filterIsInstance<StreamingEvent.Content>().joinToString("") { it.content }
        val expected = (0 until chunkCount).joinToString("") { "w$it " }
        assertEquals(expected, content)
        assertTrue("terminal Done must survive the burst", events.any { it is StreamingEvent.Done })
    }

    @Test
    fun `a malformed line mid-reply is skipped instead of cutting the reply off`() = runBlocking {
        val body = buildString {
            append("data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Hello \"}}]}\n\n")
            append("data: not-json-from-a-proxy\n\n")
            append("data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"world.\"}}]}\n\n")
            append("data: [DONE]\n\n")
        }
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("text/event-stream".toMediaType()))
                    .build()
            }
            .build()
        val events = ChatApiClient(okHttpClient = client).streamOpenAiChat(
            baseUrl = "https://example.test",
            model = "m",
            messages = emptyList(),
            apiKey = "k"
        ).toList()
        val content = events.filterIsInstance<StreamingEvent.Content>().joinToString("") { it.content }
        assertEquals("Hello world.", content)
        assertTrue(events.none { it is StreamingEvent.Error })
        assertTrue(events.any { it is StreamingEvent.Done })
    }
}
