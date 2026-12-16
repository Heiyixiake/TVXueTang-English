package com.tvxuetang.tv

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** 单线程串行同步，先验证完整批次再提交，失败保留本地题库。 */
object BankAutomation {
    private val worker = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean(false)
    private var checkedAt = 0L
    @Volatile private var autoAiFailureCount = 0
    @Volatile private var autoAiNextRetryAt = 0L
    @Volatile private var autoAiPausedFingerprint = ""
    private const val TICK_INTERVAL_MS = 15 * 60_000L
    private const val MAX_AI_BACKOFF_MS = 4 * 60 * 60_000L
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        .take(12).joinToString("") { "%02x".format(it.toInt() and 255) }

    /**
     * 区分「配置/鉴权/余额等不可自愈的失败」与「临时网络抖动」：
     * 401/402/404/未配置等错误不会靠每 15 分钟死磕自愈，在家长改配置或手动触发前暂停自动重试。
     */
    internal fun isPermanentAutoAiFailure(e: Throwable): Boolean {
        val msg = e.message.orEmpty()
        return msg.contains("Invalid API key") ||
            msg.contains("Insufficient balance") ||
            msg.contains("HTTP 404") ||
            msg.contains("Not configured") ||
            msg.contains("Please fill this in first") ||
            msg.contains("EU Local-Only build")
    }

    internal fun computeAutoAiBackoffMs(consecutiveFailures: Int): Long {
        if (consecutiveFailures <= 0) return 0L
        val shift = (consecutiveFailures - 1).coerceAtMost(4)
        return (TICK_INTERVAL_MS shl shift).coerceAtMost(MAX_AI_BACKOFF_MS)
    }

    private fun aiConfigFingerprint(store: LocalStore): String =
        hash(store.get("grading_settings", "{}") + "|" + store.get("bank_automation", "{}"))

    internal fun resetAutoAiCircuit() {
        autoAiFailureCount = 0
        autoAiNextRetryAt = 0L
        autoAiPausedFingerprint = ""
    }
    /** AI 补题可选题型（#125：电视上填空题输入麻烦，家长可以只补单选题） */
    private val QUESTION_TYPES = listOf("single", "multiple", "boolean", "text", "subjective")
    /** 老版本写死的题型，配置里没有 types 时沿用，避免升级后出题行为突然变化 */
    private val LEGACY_TYPES = listOf("single", "text")

    /** 题目禁用/删除的统一协调入口（默认走 LearningEngine 原子修复活跃轮次并刷新门卫；单测可注入替代）。 */
    internal var pauseQuestionsHandler: (LocalStore, List<String>) -> Int = { _, ids ->
        DeviceRuntime.learning.setQuestionsEnabled(ids, false).also { GateService.refreshNow() }
    }
    internal var externalRemovedHandler: (Set<String>) -> Unit = { ids ->
        if (ids.isNotEmpty()) {
            DeviceRuntime.learning.onExternalQuestionsRemoved(ids)
            GateService.refreshNow()
        }
    }

    internal fun formatFailureMessage(prefix: String, fallback: String, e: Throwable): String {
        val detail = e.message?.trim()?.take(160).orEmpty()
        return if (detail.isNotEmpty()) "$prefix: $detail. $fallback" else "$prefix. $fallback"
    }

    /** 与 BankMarket / GradingService 一致：公网远程题库必须走 HTTPS 防篡改，明文 HTTP 只允许局域网或本机地址。 */
    internal fun validateUrl(raw: String): URL {
        val url = try { URL(raw.trim()) } catch (_: Exception) {
            throw IllegalArgumentException("Use an HTTP/HTTPS URL without a username or password")
        }
        require(url.protocol in listOf("http", "https") && url.userInfo == null && url.ref == null && url.host.isNotEmpty() && url.toString().length <= 2048) {
            "Use an HTTP/HTTPS URL without a username or password"
        }
        LocalOnlyGuard.requireLocalUrl(url.toString(), "Remote bank")
        val ok = url.protocol == "https" || (url.protocol == "http" && isPrivateHost(url.host))
        require(ok) { "Public remote banks must use HTTPS. HTTP is only allowed for LAN or localhost addresses." }
        return url
    }

    private fun isPrivateHost(host: String): Boolean {
        if (host.equals("localhost", true) || host.endsWith(".local") || host.endsWith(".lan")) return true
        return try {
            val all = InetAddress.getAllByName(host)
            all.isNotEmpty() && all.all { it.isLoopbackAddress || it.isSiteLocalAddress || it.isLinkLocalAddress }
        } catch (_: Exception) { false }
    }

    fun settings(store: LocalStore): JSONObject = JSONObject(store.get("bank_automation", "{}"))
        .apply {
            if (!has("sources")) put("sources", JSONArray())
            if (optJSONArray("types") == null || optJSONArray("types")!!.length() == 0) put("types", JSONArray(LEGACY_TYPES))
        }
        .put("running", running.get()).put("status", JSONObject(store.get("bank_automation_status", "{}")))

    fun save(store: LocalStore, input: JSONObject): JSONObject {
        val sources = input.optJSONArray("sources") ?: JSONArray()
        require(sources.length() <= 20) { "You can add up to 20 remote banks" }
        val names = mutableSetOf<String>()
        val urls = mutableSetOf<String>()
        val clean = JSONArray()
        for (i in 0 until sources.length()) {
            val source = sources.getJSONObject(i)
            val name = source.getString("name").trim()
            require(name.length in 1..40 && names.add(name)) { "Remote bank names must be unique and 1-40 characters" }
            val url = validateUrl(source.getString("url"))
            require(urls.add(url.toString())) { "Each remote URL can only be added once" }
            clean.put(JSONObject().put("name", name).put("url", url.toString()).put("enabled", source.optBoolean("enabled", true)))
        }
        val minimum = input.optInt("minimum", 30)
        val batch = input.optInt("batch", 10)
        val attempts = input.optInt("masteryAttempts", 5)
        val accuracy = input.optInt("masteryAccuracy", 90)
        require(minimum in 1..500 && batch in 1..20 && attempts in 1..100 && accuracy in 50..100) { "Auto-bank settings are out of range" }
        val topic = input.optString("topic").trim()
        require(topic.length <= 2000) { "Topic scope can't exceed 2,000 characters" }
        val types = input.optJSONArray("types")?.let { array ->
            (0 until array.length()).map { array.optString(it) }.filter { it in QUESTION_TYPES }.distinct()
        }
        if (input.has("types")) require(!types.isNullOrEmpty()) { "Select at least one question type for auto-fill" }
        val saved = if (types?.isNotEmpty() == true) types
            else settings(store).optJSONArray("types")?.let { array -> (0 until array.length()).map { array.optString(it) }.filter { it in QUESTION_TYPES } }.orEmpty()
                .ifEmpty { LEGACY_TYPES }
        store.set("bank_automation", JSONObject().put("sources", clean).put("autoAi", input.optBoolean("autoAi"))
            .put("minimum", minimum).put("batch", batch).put("masteryAttempts", attempts).put("masteryAccuracy", accuracy)
            .put("topic", topic).put("types", JSONArray(saved)).toString())
        resetAutoAiCircuit()
        return settings(store)
    }

    @Synchronized fun tick(store: LocalStore) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (checkedAt > 0 && now - checkedAt < TICK_INTERVAL_MS) return
        checkedAt = now
        start(store, manual = false)
    }

    fun start(store: LocalStore, manual: Boolean = true) {
        if (manual) resetAutoAiCircuit()
        if (!running.compareAndSet(false, true)) return
        worker.execute {
            val report = JSONObject().put("at", System.currentTimeMillis())
            try {
                val config = settings(store)
                val results = JSONArray()
                val sources = config.getJSONArray("sources")
                for (i in 0 until sources.length()) {
                    val source = sources.getJSONObject(i)
                    if (!source.optBoolean("enabled", true)) continue
                    if (LocalOnlyGuard.enabled && !LocalOnlyGuard.isLocalUrl(source.optString("url"))) continue
                    val entry = JSONObject().put("name", source.getString("name"))
                    try { entry.put("imported", syncSource(store, source)).put("ok", true) }
                    catch (e: Exception) {
                        Diag.warn("BankAuto", "syncSource failed name=${source.optString("name")}: ${e.javaClass.simpleName}: ${e.message}")
                        entry.put("ok", false).put("message", formatFailureMessage("Sync failed", "Local banks were kept", e))
                    }
                    results.put(entry)
                }
                report.put("sources", results)
                if (config.optBoolean("autoAi")) {
                    val fp = aiConfigFingerprint(store)
                    val now = android.os.SystemClock.elapsedRealtime()
                    val pausedByConfig = !manual && autoAiPausedFingerprint.isNotEmpty() && autoAiPausedFingerprint == fp
                    val inBackoff = !manual && autoAiNextRetryAt > now
                    if (pausedByConfig) {
                        val prevMsg = try { JSONObject(store.get("bank_automation_status", "{}")).optString("message") } catch (_: Exception) { "" }
                        report.put("ok", false).put("paused", true)
                            .put("message", prevMsg.ifEmpty { "Auto-fill is paused. Fix the model API settings, then tap “Sync / Fill now”." })
                        return@execute
                    }
                    if (!inBackoff) {
                        val all = store.questions(limit = 50000)
                        val mastered = mutableListOf<String>()
                        for (i in 0 until all.length()) {
                            val q = all.getJSONObject(i); val stats = q.optJSONObject("stats") ?: continue
                            val answered = stats.optInt("answered")
                            if (answered >= config.optInt("masteryAttempts", 5) && stats.optInt("correct") * 100 >= answered * config.optInt("masteryAccuracy", 90)) mastered.add(q.getString("id"))
                        }
                        if (mastered.isNotEmpty()) pauseQuestionsHandler(store, mastered)
                        report.put("pausedMastered", mastered.size)
                        if (store.countQuestions() < config.optInt("minimum", 30)) {
                            val result = GradingService.generateQuestions(store, JSONObject().put("topic", config.getString("topic"))
                                .put("count", config.optInt("batch", 10))
                                .put("types", config.optJSONArray("types")?.takeIf { it.length() > 0 } ?: JSONArray(LEGACY_TYPES))
                                .put("difficulty", "mixed").put("withTip", true).put("skipDuplicates", true))
                            val items = result.getJSONArray("items")
                            for (i in 0 until items.length()) items.getJSONObject(i).put("bank", "AI fill")
                            if (items.length() > 0) store.importQuestions(items)
                            report.put("generated", items.length())
                        }
                        resetAutoAiCircuit()
                    }
                }
                report.put("ok", true)
            } catch (e: Exception) {
                Diag.warn("BankAuto", "autoAi failed: ${e.javaClass.simpleName}: ${e.message}")
                if (isPermanentAutoAiFailure(e)) {
                    autoAiPausedFingerprint = aiConfigFingerprint(store)
                    autoAiFailureCount++
                    report.put("paused", true)
                } else {
                    autoAiFailureCount++
                    autoAiNextRetryAt = android.os.SystemClock.elapsedRealtime() + computeAutoAiBackoffMs(autoAiFailureCount)
                }
                report.put("ok", false).put("message", formatFailureMessage("Auto-fill failed", "Existing questions were kept", e))
            }
            finally { store.set("bank_automation_status", report.toString()); running.set(false) }
        }
    }

    fun syncSource(store: LocalStore, source: JSONObject): Int {
        var current = validateUrl(source.getString("url"))
        var connection = current.openConnection() as HttpURLConnection
        val text = try {
            var code: Int
            var redirects = 0
            while (true) {
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                connection.instanceFollowRedirects = false
                code = connection.responseCode
                if (code !in listOf(301, 302, 303, 307, 308)) break
                require(redirects++ < 5) { "Too many redirects" }
                val loc = connection.getHeaderField("Location") ?: break
                val next = validateUrl(URL(current, loc).toString())
                connection.disconnect()
                current = next
                connection = current.openConnection() as HttpURLConnection
            }
            require(code in 200..299)
            connection.inputStream.use { input ->
                val buffer = java.io.ByteArrayOutputStream(); val chunk = ByteArray(8192)
                while (true) { val count = input.read(chunk); if (count < 0) break; buffer.write(chunk, 0, count); require(buffer.size() <= 4_000_000) }
                buffer.toString("UTF-8").removePrefix("\uFEFF").trim()
            }
        } finally { connection.disconnect() }
        val items = if (text.startsWith("[")) JSONArray(text) else JSONObject(text).getJSONArray("items")
        require(items.length() in 1..50000) { "Remote banks must contain 1-50,000 questions" }
        val sourceId = hash(source.getString("url"))
        val db = store.writableDatabase
        var committed = false
        var removedIds: Set<String> = emptySet()
        db.beginTransaction()
        try {
            val old = mutableListOf<String>()
            db.rawQuery("SELECT id,details FROM questions", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val rawDetails = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    val remoteSource = try { JSONObject(rawDetails).optString("remoteSource") } catch (_: Exception) { "" }
                    if (remoteSource == sourceId) old.add(cursor.getString(0))
                }
            }
            val keep = mutableSetOf<String>()
            for (i in 0 until items.length()) {
                val q = items.getJSONObject(i)
                val id = "remote_${sourceId}_" + hash(q.optString("id").ifBlank { q.getString("q") })
                require(keep.add(id)) { "The remote bank has duplicate IDs or duplicate question text" }
                q.put("id", id).put("bank", "Remote ·" + source.getString("name")).put("remoteSource", sourceId)
                store.upsertQuestion(q)
            }
            val removed = old.filter { it !in keep }
            if (removed.isNotEmpty()) {
                store.deleteQuestions(removed)
                removedIds = removed.toSet()
            }
            db.setTransactionSuccessful()
            committed = true
            return items.length()
        } finally {
            db.endTransaction()
            if (committed) {
                if (removedIds.isNotEmpty()) externalRemovedHandler(removedIds)
                store.pruneMedia()
            }
        }
    }
}
