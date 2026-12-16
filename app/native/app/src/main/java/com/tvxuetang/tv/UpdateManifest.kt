package com.tvxuetang.tv

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 读取本仓库 main 分支的更新清单 `update.json`（GitHub Raw / jsDelivr 双线路）：
 * 发现比当前版本更新的版本后，由更新页走应用内下载并覆盖安装。
 * 不再接入任何第三方分发平台账号。
 */
object UpdateManifest {
    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 5.0; TVXueTang) AppleWebKit/537.36 TVXueTang-Updater"

    private val URLS = listOf(
        "https://raw.githubusercontent.com/${Updater.OWNER_REPO}/main/update.json",
        "https://cdn.jsdelivr.net/gh/${Updater.OWNER_REPO}@main/update.json"
    )

    fun info(context: Context, current: String, currentCode: Int): Updater.Info? {
        var last: Exception? = null
        for (url in URLS) {
            try {
                val root = JSONObject(get(url))
                val latest = root.optString("version").trim().removePrefix("v")
                if (latest.isEmpty()) return null
                val code = root.optInt("versionCode", 0)
                if (!Updater.isNewer(latest, current) && !(latest == current && code > currentCode)) return null
                val asset = root.optJSONObject("assets")?.optJSONObject("tv")
                val download = asset?.optString("url").orEmpty().trim()
                if (download.isEmpty()) return null
                return Updater.Info(
                    latest = latest,
                    current = current,
                    force = root.optBoolean("force", false),
                    notes = root.optString("notes").trim(),
                    url = download,
                    sha256 = asset?.optString("sha256").orEmpty().trim(),
                    source = "GitHub Release"
                )
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IllegalStateException("Unable to read the update manifest")
    }

    private fun get(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 7_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode !in 200..299) throw java.io.IOException("HTTP ${conn.responseCode}")
            conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            conn.disconnect()
        }
    }
}
