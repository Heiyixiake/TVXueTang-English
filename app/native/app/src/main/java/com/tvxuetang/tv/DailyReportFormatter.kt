package com.tvxuetang.tv

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.roundToInt

/**
 * 每日学习日报 Webhook 的纯协议与内容渲染模块：
 * 渠道识别、URL 安全与脱敏、钉钉 HMAC-SHA256 加签、多渠道载荷编码、返回码校验与防重调度判定。
 */
internal object DailyReportFormatter {
    internal const val MAX_DAILY_RETRIES = 3
    internal val CHANNELS = setOf("auto", "wecom", "feishu", "dingtalk", "bark", "serverchan", "custom")

    internal data class ChildSnapshot(
        val name: String,
        val answered: Int,
        val correct: Int,
        val accuracy: Int,
        val rounds: Int,
        val watchMinutes: Double,
        val dailyLimitMinutes: Int,
        val wrongCount: Int,
        val dueCount: Int,
        val streakDays: Int,
        val pendingReviews: Int
    )

    internal data class ReportData(
        val date: String,
        val device: String,
        val children: List<ChildSnapshot>
    ) {
        val hasActivity: Boolean get() = children.any { it.answered > 0 || it.watchMinutes >= 0.5 || it.pendingReviews > 0 }
        val title: String get() = "[Study report] $date · $device"
    }

    fun detectChannel(rawUrl: String): String {
        val url = try { URL(rawUrl.trim()) } catch (_: Exception) { return "custom" }
        val host = url.host.orEmpty().lowercase(Locale.US)
        return when {
            host == "qyapi.weixin.qq.com" -> "wecom"
            host == "open.feishu.cn" || host == "open.larksuite.com" -> "feishu"
            host == "oapi.dingtalk.com" -> "dingtalk"
            host == "api.day.app" -> "bark"
            host == "sctapi.ftqq.com" || host.endsWith(".ftqq.com") || host.endsWith(".push.ft07.com") -> "serverchan"
            else -> "custom"
        }
    }

    fun resolveChannel(configured: String, rawUrl: String): String {
        val clean = configured.trim().lowercase(Locale.US)
        return if (clean.isEmpty() || clean == "auto" || clean !in CHANNELS) detectChannel(rawUrl) else clean
    }

    /** 校验 Webhook 地址：公网必须 HTTPS，HTTP 仅限局域网/本机；EU 隐私版严格禁止公网地址。 */
    fun validateUrl(raw: String, localOnly: Boolean = LocalOnlyGuard.enabled): URL {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= 2048) { "Enter a valid webhook URL" }
        val url = try { URL(trimmed) } catch (_: Exception) {
            throw IllegalArgumentException("The webhook URL is invalid - it must start with https://")
        }
        require(url.protocol in listOf("http", "https") && url.userInfo == null && url.ref == null && url.host.isNotEmpty()) {
            "Use an HTTP/HTTPS URL without a username or password"
        }
        if (localOnly && !LocalOnlyGuard.isLocalUrl(trimmed)) {
            throw IllegalArgumentException("EU Local-Only build: reports can only be pushed to a webhook on this device or the local network")
        }
        require(url.protocol == "https" || LocalOnlyGuard.isLocalHost(url.host)) {
            "Public webhook URLs must use HTTPS. HTTP is only allowed for LAN or localhost addresses."
        }
        return url
    }

    /** 对前端只展示协议 + 主机 + 脱敏占位，绝不回显包含 Token/Key 的路径或查询参数。 */
    fun maskUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            val u = URL(trimmed)
            val port = if (u.port > 0) ":${u.port}" else ""
            "${u.protocol}://${u.host}$port/••••"
        } catch (_: Exception) {
            "Configured"
        }
    }

    /** 钉钉加签（HMAC-SHA256）：无 secret 时原样返回。 */
    fun signDingTalkUrl(rawUrl: String, secret: String, timestampMs: Long): String {
        val key = secret.trim()
        if (key.isEmpty()) return rawUrl
        val stringToSign = "$timestampMs\n$key"
        val mac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        }
        val sign = URLEncoder.encode(MediaStore.encodeBase64(mac.doFinal(stringToSign.toByteArray(Charsets.UTF_8))), "UTF-8")
        val sep = if ('?' in rawUrl) "&" else "?"
        return "${rawUrl}${sep}timestamp=$timestampMs&sign=$sign"
    }

    fun renderText(report: ReportData, markdown: Boolean): String = buildString {
        if (markdown) append("### ").append(report.title).append("\n\n")
        else append(report.title).append("\n")
        if (report.children.isEmpty()) {
            append("No study or viewing records today")
            return@buildString
        }
        report.children.forEachIndexed { idx, c ->
            if (idx > 0) append("\n")
            append(if (markdown) "**${c.name}**" else "[${c.name}]").append("\n")
            if (c.answered == 0 && c.watchMinutes < 0.5 && c.pendingReviews == 0) {
                append("No quiz or viewing records today\n")
            } else {
                if (c.answered > 0) {
                    append("· Quiz: ").append(c.answered).append(" questions (accuracy ").append(c.accuracy)
                        .append("%, passed ").append(c.rounds).append(" groups)\n")
                } else {
                    append("· Quiz: 0 questions\n")
                }
                append("· Watching: ").append(c.watchMinutes.roundToInt()).append(" min")
                if (c.dailyLimitMinutes > 0) append(" / limit ").append(c.dailyLimitMinutes).append(" min")
                append("\n")
                append("· Mistakes to clear: ").append(c.wrongCount).append(" questions · To review: ").append(c.dueCount)
                    .append(" questions · Streak: ").append(c.streakDays).append(" days\n")
                if (c.pendingReviews > 0) append("· Awaiting parent review: ").append(c.pendingReviews).append(" questions\n")
            }
        }
    }.trim()

    fun buildPayload(channel: String, report: ReportData): JSONObject {
        val plain = renderText(report, markdown = false)
        val md = renderText(report, markdown = true)
        return when (channel) {
            "wecom" -> JSONObject().put("msgtype", "markdown").put("markdown", JSONObject().put("content", md))
            "feishu" -> JSONObject().put("msg_type", "text").put("content", JSONObject().put("text", plain))
            "dingtalk" -> JSONObject().put("msgtype", "markdown")
                .put("markdown", JSONObject().put("title", report.title).put("text", md))
            "bark" -> JSONObject().put("title", report.title).put("body", plain).put("group", "TVXueTang")
            "serverchan" -> JSONObject().put("title", report.title).put("desp", md)
            else -> {
                val arr = JSONArray()
                report.children.forEach { c ->
                    arr.put(
                        JSONObject()
                            .put("name", c.name).put("answered", c.answered).put("correct", c.correct)
                            .put("accuracy", c.accuracy).put("rounds", c.rounds)
                            .put("watchMinutes", (c.watchMinutes * 10.0).roundToInt() / 10.0)
                            .put("wrongCount", c.wrongCount).put("dueCount", c.dueCount)
                            .put("streakDays", c.streakDays).put("pendingReviews", c.pendingReviews)
                    )
                }
                JSONObject()
                    .put("event", "daily_report").put("date", report.date).put("device", report.device)
                    .put("title", report.title).put("text", plain).put("children", arr)
            }
        }
    }

    /** 校验各推送渠道的 HTTP 与业务返回码；成功返回 null，失败返回可读中文提示。 */
    fun verifyProviderResponse(channel: String, httpCode: Int, responseBody: String): String? {
        val body = responseBody.trim()
        if (httpCode !in 200..299) {
            val detail = body.take(120)
            return "Push failed (HTTP $httpCode)" + if (detail.isNotEmpty()) ": $detail" else ""
        }
        val json = (if (body.startsWith("{")) try { JSONObject(body) } catch (_: Exception) { null } else null)
            ?: return null
        return when (channel) {
            "wecom", "dingtalk" -> {
                val code = json.optInt("errcode", 0)
                if (code != 0) "Push rejected (errcode=$code): ${json.optString("errmsg").take(100)}" else null
            }
            "feishu" -> {
                val code = if (json.has("code")) json.optInt("code", 0) else json.optInt("StatusCode", 0)
                if (code != 0) {
                    val msg = json.optString("msg").ifEmpty { json.optString("StatusMessage") }
                    "Feishu push failed (code=$code): ${msg.take(100)}"
                } else null
            }
            "bark" -> {
                val code = json.optInt("code", 200)
                if (code != 200) "Bark push failed (code=$code): ${json.optString("message").take(100)}" else null
            }
            "serverchan" -> {
                val code = json.optInt("code", 0)
                if (code != 0) "ServerChan push failed (code=$code): ${json.optString("message").take(100)}" else null
            }
            else -> null
        }
    }

    /** 纯调度判定：保证每天只成功发送一次；失败按退避间隔最多重试 3 次。 */
    fun shouldTriggerScheduledPush(
        enabled: Boolean,
        hasUrl: Boolean,
        nowHour: Int,
        nowMinute: Int,
        targetHour: Int,
        targetMinute: Int,
        todayKey: String,
        lastSentDay: String,
        retryDay: String,
        retryCount: Int,
        nowElapsed: Long,
        nextRetryAt: Long
    ): Boolean {
        if (!enabled || !hasUrl || todayKey.isEmpty()) return false
        if (lastSentDay == todayKey) return false
        if (nowHour * 60 + nowMinute < targetHour * 60 + targetMinute) return false
        if (retryDay == todayKey && retryCount >= MAX_DAILY_RETRIES) return false
        if (retryDay == todayKey && nowElapsed < nextRetryAt) return false
        return true
    }
}
