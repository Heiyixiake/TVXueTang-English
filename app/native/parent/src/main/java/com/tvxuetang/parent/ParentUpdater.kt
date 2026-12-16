package com.tvxuetang.parent

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * 家长端独立 App 自动检查更新（零新增权限，保持 INTERNET + ACCESS_NETWORK_STATE 红线）：
 * 发现新版本后在首页弹出轻提示卡片，点击跳转到本仓库 GitHub Release 由手机浏览器手动下载覆盖安装。
 */
object ParentUpdater {
    private const val PREFS = "sotv_parent_update"
    private const val KEY_CHECKED_AT = "checked_at"
    private const val KEY_CACHED_JSON = "cached_info"
    private const val KEY_DISMISSED_VERSION = "dismissed_version"
    private const val CACHE_MS = 6L * 60 * 60 * 1000L
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 10; TVXueTang-Parent) AppleWebKit/537.36"
    internal const val RELEASES_FALLBACK_URL = ParentLinks.RELEASES_URL

    private val MANIFEST_URLS = listOf(ParentLinks.RAW_UPDATE_JSON)

    data class UpdateInfo(
        val version: String,
        val versionCode: Int,
        val notes: String,
        val pageUrl: String,
        val fallbackUrl: String,
        val source: String = ""
    )

    private fun sp(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isDismissed(context: Context, version: String): Boolean =
        version.isNotBlank() && sp(context).getString(KEY_DISMISSED_VERSION, "") == version.trim()

    fun dismiss(context: Context, version: String) {
        sp(context).edit().putString(KEY_DISMISSED_VERSION, version.trim()).apply()
    }

    fun check(context: Context, forceRefresh: Boolean = false, onResult: (UpdateInfo?, String?) -> Unit) {
        if (BuildConfig.LOCAL_ONLY) {
            onResult(null, "Online updates are not available in this local-only build")
            return
        }
        val app = context.applicationContext
        val prefs = sp(app)
        if (!forceRefresh && System.currentTimeMillis() - prefs.getLong(KEY_CHECKED_AT, 0L) < CACHE_MS) {
            val cached = readCached(app)
            val newer = cached?.takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }
            onResult(newer, null)
            return
        }
        Thread {
            val (info, err) = checkNow(app)
            onResult(info, err)
        }.apply { name = "parent-update-check"; isDaemon = true }.start()
    }

    private fun checkNow(context: Context): Pair<UpdateInfo?, String?> {
        val errors = ArrayList<String>()
        // 只读取本仓库的 update.json（不再调用任何第三方分发平台接口）
        for (url in MANIFEST_URLS) {
            try {
                val text = httpGet(url)
                val parsed = parseManifestUpdate(text, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
                saveCheckResult(context, parsed)
                ParentDiag.info("Update", "manifest ok host=${URL(url).host} newer=${parsed?.version ?: "none"}")
                return parsed to null
            } catch (e: Exception) {
                errors.add("${URL(url).host}: ${e.message}")
                ParentDiag.warn("Update", "manifest failed url=$url err=${e.message}")
            }
        }
        return null to errors.firstOrNull().orEmpty().ifBlank { "Check failed. Please check your network" }
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", USER_AGENT)
        }
        return try {
            if (conn.responseCode !in 200..299) throw java.io.IOException("HTTP ${conn.responseCode}")
            conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            conn.disconnect()
        }
    }

    private fun saveCheckResult(context: Context, info: UpdateInfo?) {
        val edit = sp(context).edit().putLong(KEY_CHECKED_AT, System.currentTimeMillis())
        if (info == null) {
            edit.remove(KEY_CACHED_JSON)
        } else {
            val obj = JSONObject()
                .put("version", info.version)
                .put("versionCode", info.versionCode)
                .put("notes", info.notes)
                .put("pageUrl", info.pageUrl)
                .put("fallbackUrl", info.fallbackUrl)
                .put("source", info.source)
            edit.putString(KEY_CACHED_JSON, obj.toString())
        }
        edit.apply()
    }

    private fun readCached(context: Context): UpdateInfo? {
        val raw = sp(context).getString(KEY_CACHED_JSON, "").orEmpty()
        if (raw.isEmpty()) return null
        return try {
            val o = JSONObject(raw)
            UpdateInfo(
                version = o.optString("version"),
                versionCode = o.optInt("versionCode", 0),
                notes = o.optString("notes"),
                pageUrl = o.optString("pageUrl"),
                fallbackUrl = o.optString("fallbackUrl", RELEASES_FALLBACK_URL),
                source = o.optString("source")
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun resolveDownloadUrl(assetUrl: String): String {
        val asset = assetUrl.trim()
        if (asset.startsWith("https://")) return asset
        return RELEASES_FALLBACK_URL
    }

    internal fun parseManifestUpdate(
        jsonText: String,
        currentVersion: String,
        currentVersionCode: Int
    ): UpdateInfo? {
        val root = JSONObject(jsonText)
        val ver = root.optString("version").trim().removePrefix("v")
        val code = root.optInt("versionCode", 0)
        if (ver.isEmpty()) return null
        if (!isNewer(ver, currentVersion) && !(ver == currentVersion && code > currentVersionCode)) return null
        val parent = root.optJSONObject("assets")?.optJSONObject("parent")
        val assetUrl = parent?.optString("url").orEmpty().trim()
        val primary = resolveDownloadUrl(assetUrl)
        val fallback = if (assetUrl.startsWith("https://") && assetUrl != primary) assetUrl else RELEASES_FALLBACK_URL
        return UpdateInfo(
            version = ver,
            versionCode = code,
            notes = root.optString("notes").trim(),
            pageUrl = primary,
            fallbackUrl = fallback,
            source = "GitHub Release"
        )
    }

    internal fun isNewer(latest: String, current: String): Boolean {
        val remoteClean = latest.trim().removePrefix("v").removePrefix("V").substringBefore('+')
        val localClean = current.trim().removePrefix("v").removePrefix("V").substringBefore('+')
        if (remoteClean.isEmpty()) return false
        val remoteCore = remoteClean.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val localCore = localClean.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(remoteCore.size, localCore.size)) {
            val x = remoteCore.getOrElse(i) { 0 }
            val y = localCore.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        val remotePre = remoteClean.substringAfter('-', "")
        val localPre = localClean.substringAfter('-', "")
        if (remotePre.isEmpty() && localPre.isEmpty()) return false
        if (remotePre.isEmpty() && localPre.isNotEmpty()) return true
        if (remotePre.isNotEmpty() && localPre.isEmpty()) return false
        val rParts = remotePre.split('.', '-')
        val lParts = localPre.split('.', '-')
        for (i in 0 until minOf(rParts.size, lParts.size)) {
            val rp = rParts[i]
            val lp = lParts[i]
            if (rp == lp) continue
            val rn = rp.toIntOrNull()
            val ln = lp.toIntOrNull()
            return when {
                rn != null && ln != null -> rn > ln
                rn != null -> false
                ln != null -> true
                else -> rp > lp
            }
        }
        return rParts.size > lParts.size
    }

    fun openDownloadPage(activity: Activity, info: UpdateInfo) {
        val targets = listOf(info.pageUrl, info.fallbackUrl, RELEASES_FALLBACK_URL)
            .map { it.trim() }
            .filter { it.startsWith("https://") }
            .distinct()
        for (target in targets) {
            try {
                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                ParentDiag.info("Update", "opened download page host=${URL(target).host}")
                return
            } catch (e: Exception) {
                ParentDiag.warn("Update", "open browser failed for $target: ${e.javaClass.simpleName}")
            }
        }
        val copyUrl = targets.firstOrNull() ?: RELEASES_FALLBACK_URL
        ParentUi.copyToClipboard(activity, "TVXueTang Parent Update", copyUrl, activity.getString(R.string.updater_no_browser_copied))
    }

    fun showUpdateDialog(activity: Activity, info: UpdateInfo) {
        val cleanNotes = info.notes.lineSequence()
            .filter { !it.contains("[force]", true) && it.isNotBlank() }
            .joinToString("\n")
            .ifBlank { activity.getString(R.string.updater_default_notes) }
        val actionLabel = activity.getString(R.string.updater_btn_download)
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.updater_new_version, info.version))
            .setMessage(activity.getString(R.string.updater_current_and_notes, BuildConfig.VERSION_NAME, cleanNotes))
            .setPositiveButton(actionLabel) { _, _ -> openDownloadPage(activity, info) }
            .setNegativeButton(activity.getString(R.string.updater_btn_later), null)
            .show()
    }

    fun buildUpdateCard(activity: Activity, p: ParentUi.Palette, info: UpdateInfo, onDismiss: () -> Unit): View {
        val card = ParentUi.card(activity, p, paddingDp = 14)
        val top = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(activity).apply {
            text = activity.getString(R.string.updater_new_version, info.version)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(ParentUi.badge(activity, info.source.ifBlank { activity.getString(R.string.updater_badge_available) }, p.accentSoft, p.accentText))
        card.addView(top)

        val firstLine = info.notes.lineSequence()
            .map { it.trim().removePrefix("-").removePrefix("•").trim() }
            .firstOrNull { it.isNotBlank() && !it.startsWith("#") && !it.equals("v${info.version}", true) }
            ?: activity.getString(R.string.updater_keep_devices)
        card.addView(TextView(activity).apply {
            text = firstLine
            textSize = 12.5f
            maxLines = 2
            setTextColor(p.textMuted)
            setPadding(0, ParentUi.dp(activity, 5), 0, ParentUi.dp(activity, 10))
        })

        val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(ParentUi.primaryButton(activity, p, activity.getString(R.string.updater_btn_download)) {
            openDownloadPage(activity, info)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f)
        })
        actions.addView(ParentUi.spacer(activity, 1, 8))
        actions.addView(ParentUi.secondaryButton(activity, p, activity.getString(R.string.updater_btn_details)) {
            showUpdateDialog(activity, info)
        })
        actions.addView(ParentUi.spacer(activity, 1, 8))
        actions.addView(ParentUi.secondaryButton(activity, p, activity.getString(R.string.updater_btn_dismiss)) {
            dismiss(activity, info.version)
            onDismiss()
        })
        card.addView(actions)
        return card
    }
}
