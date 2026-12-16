package com.tvxuetang.parent

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/**
 * 读取本仓库 `update.json` 获取最新 APK 元信息并下载缓存：
 * 只走 GitHub Release 直链，不再依赖任何第三方分发平台。
 */
object ReleaseApkFetcher {
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 10; TVXueTang-Parent) AppleWebKit/537.36"
    private const val MAX_APK_BYTES = 150L * 1024L * 1024L
    private const val MAX_REDIRECTS = 6

    private val MANIFEST_URLS = listOf(ParentLinks.RAW_UPDATE_JSON)

    data class ReleaseMeta(
        val flavor: TvProvisioner.TargetFlavor,
        val version: String,
        val downloadUrl: String,
        val sha256: String,
        val expectedSize: Long,
        val source: String
    )

    fun fetchLatestMeta(flavor: TvProvisioner.TargetFlavor): ReleaseMeta {
        val errors = ArrayList<String>()
        for (url in MANIFEST_URLS) {
            try {
                fetchFromManifest(url, flavor)?.let { return it }
            } catch (e: Exception) {
                errors.add("${URL(url).host}: ${e.message}")
            }
        }
        throw IOException("Failed to get the APK. Check your network and try again")
    }

    private fun fetchFromManifest(manifestUrl: String, flavor: TvProvisioner.TargetFlavor): ReleaseMeta? {
        val conn = (URL(manifestUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", USER_AGENT)
        }
        return try {
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            val text = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            val root = JSONObject(text)
            val version = root.optString("version").trim().removePrefix("v").ifEmpty { "latest" }
            val asset = root.optJSONObject("assets")?.optJSONObject(flavor.manifestKey) ?: return null
            val dl = asset.optString("url").trim()
            if (!dl.startsWith("https://")) return null
            ReleaseMeta(
                flavor = flavor,
                version = version,
                downloadUrl = dl,
                sha256 = asset.optString("sha256").trim().lowercase(Locale.ROOT),
                expectedSize = asset.optLong("size", 0L).coerceAtLeast(0L),
                source = "GitHub Release"
            )
        } finally {
            conn.disconnect()
        }
    }

    /**
     * 下载并缓存目标 APK，校验 ZIP 魔数与可选 SHA-256。
     */
    fun downloadApk(
        context: Context,
        meta: ReleaseMeta,
        onProgress: (percent: Int) -> Unit
    ): File {
        val dir = File(context.cacheDir, "apks").apply { mkdirs() }
        val safeVersion = meta.version.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(dir, "tvxuetang-en-${meta.flavor.manifestKey}-v$safeVersion.apk")

        if (isValidCachedApk(target, meta.sha256, meta.expectedSize)) {
            onProgress(100)
            return target
        }

        val tmp = File(dir, "${target.name}.downloading")
        if (tmp.exists()) tmp.delete()

        var currentUrl = meta.downloadUrl
        var redirects = 0
        var conn: HttpURLConnection? = null
        try {
            while (true) {
                val u = URL(currentUrl)
                require(u.protocol == "https") { "APKs can only be downloaded over HTTPS" }
                val c = (u.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 25_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                val code = c.responseCode
                if (code in 301..308) {
                    val loc = c.getHeaderField("Location").orEmpty().trim()
                    c.disconnect()
                    if (loc.isEmpty() || ++redirects > MAX_REDIRECTS) {
                        throw IOException("Unexpected download redirect (HTTP $code)")
                    }
                    currentUrl = URL(u, loc).toString()
                    continue
                }
                if (code !in 200..299) {
                    c.disconnect()
                    throw IOException("APK download failed (HTTP $code)")
                }
                conn = c
                break
            }

            val active = conn!!
            val total = active.contentLengthLong.takeIf { it > 0L } ?: meta.expectedSize
            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            var lastPct = -1
            val buf = ByteArray(16 * 1024)

            active.inputStream.use { input ->
                FileOutputStream(tmp).use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        written += n
                        if (written > MAX_APK_BYTES) {
                            throw IOException("The APK exceeds the 150 MB limit; download aborted")
                        }
                        output.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        if (total > 0L) {
                            val pct = ((written * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }

            if (written < 1024L || !hasZipMagic(tmp)) {
                throw IOException("The downloaded file is not a valid APK")
            }
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (meta.sha256.length == 64 && !actualSha.equals(meta.sha256, ignoreCase = true)) {
                throw IOException("APK SHA-256 verification failed. Please try again")
            }

            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            onProgress(100)
            return target
        } catch (e: Exception) {
            tmp.delete()
            throw e
        } finally {
            conn?.disconnect()
        }
    }

    private fun isValidCachedApk(file: File, expectedSha256: String, expectedSize: Long): Boolean {
        if (!file.isFile || file.length() < 1024L || !hasZipMagic(file)) return false
        if (expectedSize > 0L && file.length() != expectedSize) return false
        if (expectedSha256.length == 64) {
            val sha = sha256Hex(file)
            if (!sha.equals(expectedSha256, ignoreCase = true)) return false
        }
        return true
    }

    internal fun hasZipMagic(file: File): Boolean {
        if (!file.isFile || file.length() < 4) return false
        val header = ByteArray(4)
        FileInputStream(file).use { fis ->
            if (fis.read(header) != 4) return false
        }
        return header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
