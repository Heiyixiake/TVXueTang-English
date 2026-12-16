package com.tvxuetang.tv

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

/**
 * OpenAI 兼容模型接口的 HTTP 客户端、地址安全校验、错误本地化与 JSON 响应提取。
 */
internal object GradingClient {
    class ApiError(message: String) : Exception(message)

    internal data class ChatReply(val content: String, val finishReason: String, val reasoningChars: Int)

    private val thinkBlockRe = Regex("(?is)<(think|thinking)\\b[^>]*>.*?</\\1>")
    private val fenceBlockRe = Regex("(?s)```(?:json|JSON)?\\s*(.*?)\\s*```")
    private val maxTokensRangeBracketRe = Regex("""\[\s*\d+\s*,\s*(\d+)\s*]""")
    private val maxTokensCeilingRe = Regex("""(?:<=|at most|maximum(?:\s+allowed)?(?:\s+is)?|less than or equal to|up to|limit(?:\s+of)?|not exceed|exceeds?)\s*(\d+)""")
    private val maxTokensBetweenRe = Regex("""between\s+\d+\s+and\s+(\d+)""")

    /** 允许 http 只限局域网 / 本机（本地模型），公网必须 https，避免 API Key 明文经过互联网 */
    fun checkEndpoint(raw: String, localOnly: Boolean = LocalOnlyGuard.enabled): URL {
        val trimmed = raw.trim()
        val url = try { URL(trimmed) } catch (_: Exception) { throw IllegalArgumentException("Enter the full endpoint URL, e.g. https://api.deepseek.com/v1") }
        require(url.userInfo == null && url.ref == null && url.host.isNotEmpty()) { "The endpoint URL format is invalid" }
        if (localOnly && !LocalOnlyGuard.isLocalUrl(trimmed)) {
            throw IllegalArgumentException("EU Local-Only build: only AI services on this device or the local network are allowed (e.g. Ollama on your LAN)")
        }
        require(url.protocol == "https" || (url.protocol == "http" && privateHost(url.host))) { "Public endpoints must use HTTPS. http is only allowed for LAN addresses (e.g. local Ollama)." }
        return url
    }

    fun isPrivateAddress(address: InetAddress): Boolean =
        address.isSiteLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress

    fun isPrivateAddresses(addresses: Array<InetAddress>): Boolean =
        addresses.isNotEmpty() && addresses.all(::isPrivateAddress)

    fun privateHost(host: String): Boolean = try {
        isPrivateAddresses(InetAddress.getAllByName(host))
    } catch (_: Exception) { false }

    private fun base(raw: String): String =
        raw.trim().trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/models").trimEnd('/')

    fun chatUrl(raw: String): String { checkEndpoint(raw); return base(raw) + "/chat/completions" }
    fun modelsUrl(raw: String): String { checkEndpoint(raw); return base(raw) + "/models" }
    fun hostOf(raw: String): String = try { URL(raw).host ?: "" } catch (_: Exception) { "invalid-url" }

    fun validateTemperature(value: Double): Double {
        require(value.isFinite() && value in 0.0..2.0) { "Temperature must be between 0 and 2" }
        return value
    }

    private fun isMaxTokensRangeError(lower: String): Boolean =
        ("max_tokens" in lower || "max_completion_tokens" in lower) && listOf(
            "range", "exceed", "maximum", "at most", "less than", "<=", "between",
            "too large", "out of", "limit", "invalid max_tokens", "invalid max_completion_tokens"
        ).any { it in lower }

    private fun nextClampedMaxTokens(lower: String, current: Int): Int? {
        val parsed = listOf(maxTokensRangeBracketRe, maxTokensCeilingRe, maxTokensBetweenRe)
            .firstNotNullOfOrNull { re -> re.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull() }
        if (parsed != null && parsed in 512 until current) return parsed
        return when {
            current > 8192 -> 8192
            current > 4096 -> 4096
            else -> null
        }
    }

    /** 仅当上游明确报错不支持对应可选字段或超出上限时才降级重试，避免对无关 400 做无效重试。 */
    fun applyRequestFallback(body: JSONObject, error: String?): String? {
        val message = error.orEmpty()
        if (!message.contains("HTTP 400") && !message.contains("HTTP 422")) return null
        val lower = message.lowercase(Locale.US)
        if (isMaxTokensRangeError(lower)) {
            val tokenKey = when {
                body.has("max_tokens") -> "max_tokens"
                body.has("max_completion_tokens") -> "max_completion_tokens"
                else -> null
            }
            if (tokenKey != null) {
                val current = body.optInt(tokenKey, 0)
                val clamped = nextClampedMaxTokens(lower, current)
                if (clamped != null) {
                    body.put(tokenKey, clamped)
                    return "clamp $tokenKey → $clamped"
                }
            }
            return null
        }
        return when {
            body.has("response_format") && ("response_format" in lower || "json_object" in lower) -> {
                body.remove("response_format")
                "without response_format"
            }
            body.has("top_p") && "top_p" in lower -> {
                body.remove("top_p")
                "without top_p"
            }
            body.has("max_tokens") && ("max_tokens" in lower || "max_completion_tokens" in lower) -> {
                body.put("max_completion_tokens", body.remove("max_tokens"))
                "max_tokens → max_completion_tokens"
            }
            else -> null
        }
    }

    fun request(url: String, key: String, body: JSONObject?, timeout: Int = 30000): JSONObject {
        val started = System.currentTimeMillis()
        val host = hostOf(url)
        val method = if (body == null) "GET" else "POST"
        fun elapsed() = System.currentTimeMillis() - started
        LocalOnlyGuard.requireLocalUrl(url, "AI service (e.g. Ollama on your LAN)")
        val connection = URL(url).openConnection() as HttpURLConnection
        var responded = false
        try {
            connection.requestMethod = method
            connection.connectTimeout = 20000; connection.readTimeout = timeout
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("User-Agent", "TVXueTang")
            if (key.isNotEmpty()) connection.setRequestProperty("Authorization", "Bearer $key")
            if (body != null) { connection.doOutput = true; connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) } }
            val code = connection.responseCode
            responded = true
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var n: Int
                while (input.read(buf).also { n = it } >= 0) {
                    if (out.size() + n > 2_000_000) {
                        Diag.warn("AI", "$method $host response too large bytes>${out.size()} elapsed=${elapsed()}ms")
                        throw ApiError("Response is too large")
                    }
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            } ?: ByteArray(0)
            val text = String(bytes, Charsets.UTF_8)
            if (code !in 200..299) {
                val detail = extractErrorDetail(text)
                Diag.warn("AI", "$method $host http=$code elapsed=${elapsed()}ms timeout=${timeout}ms detail=${detail.take(120)}")
                throw ApiError(localizeApiError(code, detail))
            }
            Diag.info("AI", "$method $host http=$code elapsed=${elapsed()}ms bytes=${bytes.size}")
            return try { JSONObject(text) } catch (_: Exception) {
                Diag.warn("AI", "$method $host not-json elapsed=${elapsed()}ms")
                throw ApiError("The response isn't JSON. Make sure the URL points to an OpenAI-compatible endpoint.")
            }
        } catch (e: ApiError) {
            throw e
        } catch (e: UnknownHostException) {
            Diag.warn("AI", "$method $host failed=${e.javaClass.simpleName} elapsed=${elapsed()}ms")
            throw ApiError("Can't resolve the domain. Check your network or the URL.")
        } catch (e: SocketTimeoutException) {
            val connectStage = !responded && e.message.orEmpty().contains("connect", ignoreCase = true)
            Diag.warn("AI", "$method $host failed=${e.javaClass.simpleName} stage=${if (connectStage) "connect" else "read"} elapsed=${elapsed()}ms timeout=${timeout}ms")
            throw ApiError(if (connectStage)
                "Timed out connecting to $host (20s). The TV may not be able to reach this address. Check that the TV has internet, or compare using a phone hotspot."
            else
                "Connected to $host, but nothing came back within ${timeout / 1000}s. The model may be too slow or the service is rate limiting.")
        } catch (e: ConnectException) {
            Diag.warn("AI", "$method $host failed=${e.javaClass.simpleName} elapsed=${elapsed()}ms detail=${e.message.orEmpty().take(120)}")
            throw ApiError("Can't connect to $host (${e.message?.take(60)})")
        } catch (e: SSLException) {
            Diag.warn("AI", "$method $host failed=${e.javaClass.simpleName} elapsed=${elapsed()}ms detail=${e.message.orEmpty().take(120)}")
            throw ApiError("HTTPS handshake failed; the device's system may be too old: ${e.message?.take(60)}")
        } catch (e: IOException) {
            Diag.warn("AI", "$method $host failed=${e.javaClass.simpleName} elapsed=${elapsed()}ms detail=${e.message.orEmpty().take(160)}")
            throw e
        } finally { connection.disconnect() }
    }

    fun localizeApiError(code: Int, rawDetail: String?): String {
        val detail = rawDetail.orEmpty().trim()
        val lower = detail.lowercase(Locale.US)
        return when {
            code == 402 || lower.contains("insufficient balance") || lower.contains("insufficient_quota") || lower.contains("exceeded your current quota") ->
                "Your account balance is too low. Top up with the provider first, then try again."
            code == 401 || code == 403 || lower.contains("invalid_api_key") || lower.contains("incorrect api key") || lower.contains("authentication fails") ->
                "The API key is invalid or unauthorized. Check that it was entered correctly."
            code == 404 || lower.contains("model_not_found") || lower.contains("does not exist") ->
                "The endpoint URL or model name doesn't exist (HTTP $code). Check the endpoint (e.g. /v1) and the model name."
            code == 429 || lower.contains("rate limit") || lower.contains("too many requests") ->
                "Too many requests or the rate limit was reached. Please try again later."
            code == 400 && (
                (lower.contains("messages.content.type") && lower.contains("'text'")) ||
                    (lower.contains("image_url") && (lower.contains("not support") || lower.contains("unknown variant") || lower.contains("invalid") || lower.contains("Invalid"))) ||
                    lower.contains("does not support image") ||
                    lower.contains("vision is not supported")
                ) ->
                "The selected model can't read images. Switch to a vision model in AI settings, or turn off “Image support (handwriting grading)”."
            lower.contains("context length") || lower.contains("maximum context") ||
                (lower.contains("token") && lower.contains("limit") && !lower.contains("max_tokens") && !lower.contains("max_completion_tokens")) ->
                "The input is too long for a single request. Please shorten it and try again."
            code in listOf(500, 502, 503, 504) || lower.contains("overloaded") || lower.contains("service unavailable") ->
                "The AI service is busy (HTTP $code). Please try again later."
            else -> "The service returned an error (HTTP $code)" + if (detail.isNotEmpty()) ": ${detail.take(120)}" else ""
        }
    }

    /** 解析 chat/completions 响应正文，识别思考模型耗尽输出预算或长度截断，给出可执行提示。 */
    fun extractChatReply(envelope: JSONObject): ChatReply {
        val choice = envelope.optJSONArray("choices")?.optJSONObject(0)
        val message = choice?.optJSONObject("message")
            ?: throw ApiError("The response isn't in chat/completions format")
        val finishReason = if (choice.isNull("finish_reason")) "" else choice.optString("finish_reason").trim()
        val content = if (message.isNull("content")) "" else message.optString("content").trim()
        val reasoning = listOf("reasoning_content", "reasoning").firstNotNullOfOrNull { key ->
            if (message.isNull(key)) null else message.optString(key).trim().takeIf { it.isNotEmpty() }
        }.orEmpty()
        if (content.isEmpty()) {
            if (finishReason.equals("length", ignoreCase = true) || reasoning.isNotEmpty()) {
                throw ApiError("The model's reasoning was too long and it never produced the questions. Ask for fewer questions at a time or switch to a non-reasoning model.")
            }
            throw ApiError("The model returned empty content. Try again or switch models.")
        }
        if (finishReason.equals("length", ignoreCase = true) && !hasValidJsonObject(content)) {
            throw ApiError("The model's output was cut off by the length limit, so the JSON is incomplete. Ask for fewer questions at a time or switch to a non-reasoning model.")
        }
        return ChatReply(content, finishReason, reasoning.length)
    }

    fun chat(config: JSONObject, messages: JSONArray, maxTokens: Int, timeout: Int = 30000): String {
        val started = System.currentTimeMillis()
        val model = config.optString("model")
        val body = JSONObject().put("model", model).put("messages", messages)
            .put("temperature", validateTemperature(config.optDouble("temperature", 0.0)))
            .put("max_tokens", maxTokens).put("response_format", JSONObject().put("type", "json_object"))
        val url = chatUrl(config.getString("endpoint"))
        val key = config.optString("apiKey")
        var attempt = 0
        var envelope: JSONObject? = null
        while (envelope == null) {
            try {
                envelope = request(url, key, body, timeout)
            } catch (e: ApiError) {
                if (attempt >= 6) throw e
                val fallback = applyRequestFallback(body, e.message) ?: throw e
                attempt++
                Diag.info("AI", "chat ${hostOf(url)} retry#$attempt $fallback model=$model")
            }
        }
        val response = envelope ?: throw ApiError("The model returned no result")
        val reply = try {
            extractChatReply(response)
        } catch (e: ApiError) {
            Diag.warn("AI", "chat ${hostOf(url)} unusable-reply model=$model elapsed=${System.currentTimeMillis() - started}ms detail=${e.message.orEmpty().take(120)}")
            throw e
        }
        Diag.info(
            "AI",
            "chat ok model=$model elapsed=${System.currentTimeMillis() - started}ms chars=${reply.content.length} reasoning=${reply.reasoningChars} finish=${reply.finishReason.ifEmpty { "none" }} retried=${attempt > 0}"
        )
        return reply.content
    }

    private fun JSONObject.nonBlankScalar(key: String): String {
        if (isNull(key)) return ""
        val value = opt(key) ?: return ""
        if (value is JSONObject || value is JSONArray) return ""
        return value.toString().trim()
    }

    fun extractErrorDetail(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            val json = JSONObject(trimmed)
            val errorObj = json.optJSONObject("error")
            errorObj?.nonBlankScalar("message").orEmpty()
                .ifBlank { json.nonBlankScalar("message") }
                .ifBlank { json.nonBlankScalar("error") }
                .ifBlank {
                    errorObj?.let {
                        listOf(it.nonBlankScalar("type"), it.nonBlankScalar("code"))
                            .filter(String::isNotEmpty)
                            .distinct()
                            .joinToString(": ")
                    }.orEmpty()
                }
                .ifBlank { errorObj?.toString()?.takeIf { it != "{}" }?.take(160).orEmpty() }
                .ifBlank { trimmed.take(160) }
        } catch (_: Exception) {
            trimmed.take(160)
        }
    }

    private fun hasValidJsonObject(text: String): Boolean {
        val stripped = thinkBlockRe.replace(text, "").trim()
        for (match in fenceBlockRe.findAll(stripped)) {
            if (findFirstJsonObject(match.groupValues[1]) != null) return true
        }
        return findFirstJsonObject(stripped) != null
    }

    fun extractJson(text: String): JSONObject {
        val stripped = thinkBlockRe.replace(text, "").trim()
        for (match in fenceBlockRe.findAll(stripped)) {
            findFirstJsonObject(match.groupValues[1])?.let { return it }
        }
        findFirstJsonObject(stripped)?.let { return it }
        throw ApiError("The model didn't return JSON as requested: " + stripped.ifEmpty { text }.take(80))
    }

    private fun findFirstJsonObject(input: String): JSONObject? {
        var pos = 0
        while (pos < input.length) {
            val start = input.indexOf('{', pos)
            if (start < 0) return null
            var depth = 0
            var inString = false
            var escaped = false
            var end = -1
            for (i in start until input.length) {
                val c = input[i]
                if (inString) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '"') {
                        inString = false
                    }
                } else {
                    when (c) {
                        '"' -> inString = true
                        '{' -> depth++
                        '}' -> {
                            depth--
                            if (depth == 0) {
                                end = i
                                break
                            }
                        }
                    }
                }
            }
            if (end > start) {
                try {
                    return JSONObject(input.substring(start, end + 1))
                } catch (_: Exception) {
                    // 跳过非 JSON 花括号片段（如 LaTeX 公式或说明文字）继续扫描
                }
            }
            pos = start + 1
        }
        return null
    }

    /** 剔除题目 JSON 里任何内联的 Base64 图片字段，避免数十万字符把文本提示词撑爆。 */
    fun stripInlineQuestionMedia(question: JSONObject): JSONObject {
        val copy = JSONObject(question.toString())
        if (copy.optString("image").startsWith("data:image/", ignoreCase = true)) {
            copy.remove("image")
        }
        copy.optJSONArray("images")?.let { arr ->
            val kept = JSONArray()
            for (i in 0 until arr.length()) {
                val v = arr.optString(i)
                if (!v.startsWith("data:image/", ignoreCase = true)) kept.put(v)
            }
            if (kept.length() == 0) copy.remove("images") else copy.put("images", kept)
        }
        copy.optJSONArray("optionImages")?.let { arr ->
            val kept = JSONArray()
            var anyKept = false
            for (i in 0 until arr.length()) {
                val v = arr.optString(i)
                val clean = if (v.startsWith("data:image/", ignoreCase = true)) "" else v
                if (clean.isNotEmpty()) anyKept = true
                kept.put(clean)
            }
            if (!anyKept) copy.remove("optionImages") else copy.put("optionImages", kept)
        }
        return copy
    }
}
