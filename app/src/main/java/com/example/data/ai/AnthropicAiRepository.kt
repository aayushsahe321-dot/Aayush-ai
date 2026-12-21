package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.max

class AnthropicAiRepository(
    context: Context,
) : AiRepository {
    private val appContext = context.applicationContext

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val apiKey: String
        get() = BuildConfig.ANTHROPIC_API_KEY.trim()

    override val isConfigured: Boolean
        get() = apiKey.isNotEmpty() &&
            !apiKey.equals(PLACEHOLDER_KEY, ignoreCase = true) &&
            !apiKey.equals("YOUR_KEY", ignoreCase = true)

    override val modelDisplayName: String = "Claude Sonnet 5.5"

    override fun streamReply(
        history: List<AiTurn>,
        systemPrompt: String?,
    ): Flow<String> = flow {
        if (!isConfigured) {
            throw IllegalStateException(
                "ANTHROPIC_API_KEY is not configured. Add it in the Secrets panel in AI Studio to enable live Claude replies.",
            )
        }

        val messagesArray = buildMessagesJson(history)
        if (messagesArray.length() == 0) {
            throw IllegalArgumentException("Please enter a message before sending.")
        }

        val payload = JSONObject().apply {
            put("model", MODEL_ID)
            put("max_tokens", MAX_TOKENS)
            put("stream", true)
            if (!systemPrompt.isNullOrBlank()) {
                put("system", systemPrompt)
            }
            put("messages", messagesArray)
        }

        val request = Request.Builder()
            .url(ENDPOINT)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", ANTHROPIC_VERSION)
            .addHeader("content-type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            val contentType = response.header("content-type").orEmpty().lowercase()
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                val errMessage = extractApiErrorMessage(errBody)
                    ?: "Anthropic API returned HTTP ${response.code}."
                throw IOException(errMessage)
            }

            val body = response.body ?: throw IOException("Empty response from Anthropic API.")
            if ("text/event-stream" in contentType) {
                val accumulated = StringBuilder()
                val source = body.source()
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val dataStr = line.removePrefix("data:").trim()
                    if (dataStr.isEmpty() || dataStr == "[DONE]") continue

                    val event = runCatching { JSONObject(dataStr) }.getOrNull() ?: continue
                    when (event.optString("type")) {
                        "content_block_delta" -> {
                            val delta = event.optJSONObject("delta")
                            if (delta?.optString("type") == "text_delta") {
                                val chunk = delta.optString("text")
                                if (chunk.isNotEmpty()) {
                                    accumulated.append(chunk)
                                    emit(accumulated.toString())
                                }
                            }
                        }

                        "error" -> {
                            val msg = event.optJSONObject("error")?.optString("message")
                                ?.takeIf { it.isNotBlank() }
                                ?: "Streaming error from Anthropic API."
                            throw IOException(msg)
                        }
                    }
                }
                if (accumulated.isEmpty()) {
                    throw IOException("Claude returned an empty response.")
                }
            } else {
                val raw = body.string()
                val text = extractUnaryReplyText(raw)
                if (text.isBlank()) {
                    throw IOException("Claude returned an empty response.")
                }
                emit(text)
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun buildMessagesJson(rawHistory: List<AiTurn>): JSONArray {
        val cleaned = rawHistory
            .filter { it.text.isNotBlank() || !it.imageUri.isNullOrBlank() }
            .map {
                val normalizedRole = if (it.role == "assistant") "assistant" else "user"
                it.copy(role = normalizedRole)
            }

        // Drop leading assistant messages so the first turn is always "user".
        val startIdx = cleaned.indexOfFirst { it.role == "user" }
        val turns = if (startIdx >= 0) cleaned.drop(startIdx) else emptyList()

        // Collapse consecutive same-role entries to satisfy Anthropic's alternating-turn requirement.
        val merged = mutableListOf<AiTurn>()
        for (turn in turns) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.role == turn.role) {
                merged[merged.lastIndex] = prev.copy(
                    text = listOf(prev.text, turn.text).filter { it.isNotBlank() }.joinToString("\n\n"),
                    imageUri = turn.imageUri ?: prev.imageUri,
                )
            } else {
                merged.add(turn)
            }
        }

        val jsonArray = JSONArray()
        for (turn in merged) {
            val msgObj = JSONObject().apply {
                put("role", turn.role)
                val encodedImage = if (turn.role == "user" && !turn.imageUri.isNullOrBlank()) {
                    encodeImageAsBase64Jpeg(turn.imageUri)
                } else {
                    null
                }
                if (encodedImage != null) {
                    val blocks = JSONArray()
                    blocks.put(
                        JSONObject().apply {
                            put("type", "image")
                            put(
                                "source",
                                JSONObject().apply {
                                    put("type", "base64")
                                    put("media_type", "image/jpeg")
                                    put("data", encodedImage)
                                },
                            )
                        },
                    )
                    blocks.put(
                        JSONObject().apply {
                            put("type", "text")
                            put("text", turn.text.ifBlank { "Describe this image." })
                        },
                    )
                    put("content", blocks)
                } else {
                    put("content", turn.text)
                }
            }
            jsonArray.put(msgObj)
        }
        return jsonArray
    }

    private fun encodeImageAsBase64Jpeg(uriString: String): String? = runCatching {
        val uri = Uri.parse(uriString)
        val rawBytes = if (uri.scheme == "file") {
            val file = File(uri.path ?: return null)
            if (!file.exists()) return null
            file.readBytes()
        } else {
            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        val largestSide = max(boundsOpts.outWidth, boundsOpts.outHeight)
        var sampleSize = 1
        while (largestSide / sampleSize > MAX_IMAGE_DIM_PX) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: return null

        val scaled = scaleDownIfNeeded(bitmap, MAX_IMAGE_DIM_PX)
        val output = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, output)
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val largest = max(width, height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val targetW = (width * ratio).toInt().coerceAtLeast(1)
        val targetH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun extractUnaryReplyText(rawJson: String): String {
        val root = JSONObject(rawJson)
        val content = root.optJSONArray("content") ?: return ""
        val builder = StringBuilder()
        for (i in 0 until content.length()) {
            val block = content.optJSONObject(i) ?: continue
            if (block.optString("type") == "text") {
                builder.append(block.optString("text"))
            }
        }
        return builder.toString()
    }

    private fun extractApiErrorMessage(rawError: String): String? = runCatching {
        val root = JSONObject(rawError)
        root.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    companion object {
        private const val ENDPOINT = "https://api.anthropic.com/v1/messages"
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private const val MODEL_ID = "claude-sonnet-5-5"
        private const val MAX_TOKENS = 500
        private const val MAX_IMAGE_DIM_PX = 1024
        private const val PLACEHOLDER_KEY = "YOUR_ANTHROPIC_API_KEY"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
