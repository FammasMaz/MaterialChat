package com.materialchat.data.remote.api

import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Provider
import com.materialchat.domain.model.ProviderType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageGenerationModelTest {
    @Test
    fun `default is selectable and sent as a bare model on both endpoints`() {
        val expected = "gpt-image-2.6-sunburst"
        assertEquals(expected, AppPreferences.DEFAULT_IMAGE_GENERATION_MODEL)
        assertTrue(expected in AppPreferences.SUPPORTED_IMAGE_GENERATION_MODELS)
        for (model in listOf(expected, " ")) {
            val direct = request(ProviderType.OPENAI_COMPATIBLE, model)
            assertEquals(expected, direct.value("model"))
            assertFalse("response_format" in direct)
            assertFalse("quality" in direct)
            val codex = request(ProviderType.CODEX_NATIVE, model)
            assertEquals("gpt-5.4", codex.value("model"))
            assertEquals(expected, codex.tool().value("model"))
            assertEquals("medium", codex.tool().value("quality"))
        }
    }

    @Test
    fun `saved tiers and manual model IDs are not upgraded`() {
        for (quality in listOf("low", "medium", "high")) {
            val preset = "codex/gpt-image-2-$quality"
            val tool = request(ProviderType.CODEX_NATIVE, preset).tool()
            assertEquals("gpt-image-2", tool.value("model"))
            assertEquals(quality, tool.value("quality"))
            assertEquals(preset, request(ProviderType.OPENAI_COMPATIBLE, preset).value("model"))
        }
        val custom = "gpt-image-2.5-flare"
        assertEquals(custom, request(ProviderType.CODEX_NATIVE, custom).tool().value("model"))
        val proxy = request(ProviderType.OPENAI_COMPATIBLE, "vendor/custom")
        assertEquals("vendor/custom", proxy.value("model"))
        assertEquals("b64_json", proxy.value("response_format"))
    }

    private fun JsonObject.tool() = getValue("tools").jsonArray.single().jsonObject
    private fun JsonObject.value(key: String) = getValue(key).jsonPrimitive.content

    private fun request(type: ProviderType, model: String): JsonObject = runBlocking {
        lateinit var payload: JsonObject
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            payload = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            val result = if (type == ProviderType.CODEX_NATIVE) {
                """data: {"type":"response.output_item.done","item":{"type":"image_generation_call","result":"YQ=="}}"""
            } else {
                """{"data":[{"b64_json":"YQ=="}]}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(result.toResponseBody()).build()
        }.build()
        val image = ChatApiClient(http).generateImage(
            provider = Provider.openAiTemplate().copy(type = type, baseUrl = "https://example.invalid"),
            prompt = "a cat",
            model = model,
            apiKey = """{"providerType":"CODEX_NATIVE","accessToken":"test"}"""
        ).getOrThrow()
        assertEquals("YQ==", image.base64Data)
        payload
    }
}
