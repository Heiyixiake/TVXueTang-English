package com.tvxuetang.tv

/**
 * External links and fixed release tag for this repository (Heiyixiake/TVXueTang-English).
 * The parent-app QR code on the first-run welcome page and the "Manual download" action
 * on the update screen both read their URLs from here.
 */
object AppLinks {
    const val OWNER = "Heiyixiake"
    const val REPO = "TVXueTang-English"
    const val REPO_URL = "https://github.com/Heiyixiake/TVXueTang-English"
    const val RELEASES_URL = "$REPO_URL/releases"
    /** Fixed release tag: assets are overwritten on every build so QR codes and direct links stay valid */
    const val FIXED_TAG = "en-build"
    const val TV_APK_URL = "$REPO_URL/releases/download/$FIXED_TAG/TVXueTang-English-TV.apk"
    const val MOBILE_APK_URL = "$REPO_URL/releases/download/$FIXED_TAG/TVXueTang-English-Mobile.apk"
    /** GitHub fallback download source (slower in mainland China, emergency use only) */
    const val PARENT_APK_URL_GITHUB = "$REPO_URL/releases/download/$FIXED_TAG/TVXueTang-English-Parent.apk"
    /** Primary parent-app download source: Gitee release direct link (fast in mainland China, no login needed) */
    const val PARENT_APK_URL = "https://gitee.com/jelly-mulberry/tvxuetang-en-apk/releases/download/$FIXED_TAG/TVXueTang-English-Parent.apk"
}
