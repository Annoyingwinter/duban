package com.duban.app.ai

import android.util.Base64
import com.duban.app.diag.brief
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

sealed class AiResult {
    data class Ok(val content: String) : AiResult()
    data class Failed(val reason: String) : AiResult()
}

fun interface AiChat {
    /** Asks for a JSON object reply. Images are JPEG bytes. */
    suspend fun chat(system: String, user: String, images: List<ByteArray>): AiResult
}

/** DeepSeek's OpenAI-compatible chat endpoint, called directly so the app needs no network library. */
class DeepSeekClient(private val key: () -> String?, private val log: (String) -> Unit = {}) : AiChat {

    override suspend fun chat(system: String, user: String, images: List<ByteArray>): AiResult =
        request(system, user, images, jsonReply = true)

    /** A plain round trip, for the "test connection" button. */
    suspend fun ping(): AiResult = request("你是一个连通性测试。", "只回复两个字：正常", emptyList(), jsonReply = false)

    private suspend fun request(system: String, user: String, images: List<ByteArray>, jsonReply: Boolean): AiResult =
        withContext(Dispatchers.IO) {
            val apiKey = key()?.trim().orEmpty()
            if (apiKey.isEmpty()) {
                log("没调用模型：没有填写 API key")
                return@withContext AiResult.Failed("没有填写 API key")
            }
            val startedAt = System.currentTimeMillis()
            fun elapsedText(): String {
                val ms = System.currentTimeMillis() - startedAt
                return if (ms < 10_000) String.format("%.1f 秒", ms / 1000.0) else "${ms / 1000} 秒"
            }

            // Short text requests (chat notifications / quick-add) should fail fast rather than hanging 2 minutes.
            val isQuickText = images.isEmpty() && user.length < 4_000
            val connectMs = if (isQuickText) 8_000 else 15_000
            val readMs = if (isQuickText) 20_000 else 90_000
            val maxTokens = if (isQuickText) 512 else 4096

            val userContent: Any = if (images.isEmpty()) user else JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", user))
                images.forEach { bytes ->
                    val data = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                    put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", data)))
                }
            }
            val body = JSONObject()
                .put("model", MODEL)
                .put("stream", false)
                .put("max_tokens", maxTokens)
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", userContent)))
            if (jsonReply) body.put("response_format", JSONObject().put("type", "json_object"))
            // deepseek-flash thinks before answering by default (effort high): many seconds of reasoning per
            // request, and the reasoning also eats into max_tokens. Pulling a task out of a message needs none.
            body.put("thinking", JSONObject().put("type", "disabled"))

            var connection: HttpURLConnection? = null
            try {
                connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = connectMs
                    readTimeout = readMs
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val detail = runCatching {
                        connection.errorStream?.bufferedReader()?.use { it.readText() }
                            ?.let { JSONObject(it).optJSONObject("error")?.optString("message") }
                            ?.trim()?.take(80)
                    }.getOrNull()
                    log("模型请求失败：${describe(code, detail)}，用时 ${elapsedText()}，${images.size} 张图")
                    return@withContext AiResult.Failed(describe(code, detail))
                }
                val reply = connection.inputStream.bufferedReader().use { it.readText() }
                val content = JSONObject(reply).getJSONArray("choices").getJSONObject(0)
                    .getJSONObject("message").optString("content")
                log("模型请求成功，用时 ${elapsedText()}，${images.size} 张图" + if (content.isBlank()) "，但返回为空" else "")
                // In JSON mode the API may return only spaces when the model's output was not JSON.
                if (content.isBlank()) AiResult.Failed("模型返回为空") else AiResult.Ok(content)
            } catch (e: Exception) {
                val reason = when (e) {
                    is java.net.UnknownHostException -> "连不上 api.deepseek.com（没网或域名解析失败）"
                    is java.net.SocketTimeoutException -> "等模型回复超时"
                    is javax.net.ssl.SSLException -> "安全连接失败（网络被拦截或手机时间不对）"
                    else -> e.brief()
                }
                log("模型请求出错：$reason，用时 ${elapsedText()}")
                AiResult.Failed("网络错误：$reason")
            } finally {
                connection?.disconnect()
            }
        }

    private fun describe(code: Int, detail: String? = null): String {
        val base = when (code) {
            401 -> "HTTP 401：API key 不对"
            402 -> "HTTP 402：账户余额不足"
            429 -> "HTTP 429：请求太频繁"
            else -> "HTTP $code"
        }
        return if (!detail.isNullOrBlank() && code !in listOf(401, 402, 429)) "$base（$detail）" else base
    }

    companion object {
        const val ENDPOINT = "https://api.deepseek.com/chat/completions"
        const val MODEL = "deepseek-flash"
    }
}
