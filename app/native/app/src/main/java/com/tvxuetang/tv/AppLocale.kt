package com.tvxuetang.tv

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * English-only locale runtime (zero third-party deps, API 21+ compatible):
 * - the whole app ships in English (`en`); the device system language, stored
 *   preferences and URL parameters can no longer switch the UI language;
 * - method signatures are kept unchanged so callers don't need edits; any
 *   unknown input falls back to `en`.
 */
object AppLocale {
    const val SYSTEM = "system"
    const val LOCKED = "en"

    val SUPPORTED = listOf(LOCKED)
    val VALID_SETTINGS = listOf(LOCKED)

    /** Normalize a config value: everything resolves to `en`. */
    fun normalizeSetting(raw: String?): String = LOCKED

    /** Any BCP-47 / Android Locale tag maps to `en`. */
    fun matchSupported(tag: String?): String? = LOCKED

    /** Resolve the active locale: always `en`, never the system language. */
    fun resolveLocaleCode(setting: String?, systemLocale: Locale = systemLocale()): String = LOCKED

    /** Active locale code (used by the WebView and LAN APIs). */
    fun effectiveCode(context: Context): String = LOCKED

    fun systemLocale(): Locale = Locale.ENGLISH

    fun toJavaLocale(code: String): Locale = Locale.ENGLISH

    /** Called from Activity.attachBaseContext(): always applies an English configuration. */
    fun wrap(base: Context): Context {
        val target = Locale.ENGLISH
        Locale.setDefault(target)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(target)
        return base.createConfigurationContext(cfg)
    }
}
