package com.tvxuetang.parent

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * English-only locale runtime for the standalone parent app (zero third-party deps):
 * - the whole app ships in English (`en`); the phone's system language and
 *   stored preferences can no longer switch the UI language;
 * - method signatures are kept unchanged so callers don't need edits.
 */
object ParentLocale {
    private const val PREF_FILE = "sotv_parent_prefs"
    private const val KEY_LANGUAGE = "language"
    const val SYSTEM = "system"
    const val LOCKED = "en"

    data class Option(val code: String, val nativeLabel: String)

    val OPTIONS = listOf(Option("en", "English"))

    val SUPPORTED = OPTIONS.map { it.code }

    fun getSetting(context: Context): String = LOCKED

    fun setSetting(context: Context, value: String) {
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, LOCKED)
            .apply()
    }

    fun normalizeSetting(raw: String?): String = LOCKED

    fun matchSupported(tag: String?): String? = LOCKED

    fun effectiveCode(context: Context): String = LOCKED

    fun toJavaLocale(code: String): Locale = Locale.ENGLISH

    fun wrap(base: Context): Context {
        val target = Locale.ENGLISH
        Locale.setDefault(target)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(target)
        return base.createConfigurationContext(cfg)
    }
}
