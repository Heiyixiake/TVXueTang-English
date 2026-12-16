package com.tvxuetang.tv

import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import org.json.JSONObject

/**
 * 「后台保活」自检：只读取系统状态，不申请权限。
 * 品牌路径同时供开机权限引导和家长面板使用，避免两处文案漂移。
 */
object KeepAlive {
    fun ignoringBattery(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 23) return true
        return try {
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .isIgnoringBatteryOptimizations(context.packageName)
        } catch (_: Exception) { false }
    }

    fun notificationsEnabled(context: Context): Boolean = try {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            false
        } else if (Build.VERSION.SDK_INT >= 24) {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()
        } else true
    } catch (_: Exception) { true }

    fun usbDebugging(context: Context): Boolean = globalFlag(context, Settings.Global.ADB_ENABLED)
    fun developerOptions(context: Context): Boolean = globalFlag(context, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)

    private fun globalFlag(context: Context, key: String): Boolean = try {
        Settings.Global.getInt(context.contentResolver, key, 0) == 1
    } catch (_: Exception) { false }

    fun report(context: Context): JSONObject = JSONObject()
        .put("ignoringBattery", ignoringBattery(context))
        .put("notifications", notificationsEnabled(context))
        .put("usbDebugging", usbDebugging(context))
        .put("developerOptions", developerOptions(context))
        // 无障碍自愈（GuardSync.heal）依赖这个 ADB 一次性授权；面板据此提示家长
        .put("writeSecureSettings", GuardSync.hasWriteSecureSettings(context))
        // 部分固件（如 MiTV-ANTL0 Android 5.1 #219）即使授予了 WRITE_SECURE_SETTINGS 仍拒绝写入，避免面板误报绿色可用
        .put("writeSecureSettingsDenied", GuardSync.isWriteDeniedBySystem)
        .put("autoHealAdb", Prefs.autoHealAdb(context))
        .put("sdk", Build.VERSION.SDK_INT)
        .put("manufacturer", Build.MANUFACTURER)
        .put("brand", Build.BRAND)
        .put("model", Build.MODEL)
        .put("android", Build.VERSION.RELEASE)
        .put("brandTip", brandTip(BuildConfig.FLAVOR == "tv"))

    /** 按厂商给出自启动设置路径；同厂商的电视和手机路径不同。 */
    fun brandTip(tv: Boolean): String? {
        val name = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
        if (tv) return when {
            name.contains("tcl") -> "TCL TV: Settings -> Apps -> TVXueTang -> Auto-start, enable “Allow auto-start”"
            name.contains("hisense") || name.contains("vidaa") -> "Hisense TV: Settings -> App management -> TVXueTang -> Permissions -> Allow auto-start"
            name.contains("skyworth") || name.contains("coocaa") -> "Skyworth / Coocaa: Settings -> Apps -> TVXueTang -> Auto-start permission, set to Allow"
            // #141：HyperOS 电视有的版本把「应用管理」整个去掉了，家长找不到入口
            name.contains("xiaomi") || name.contains("redmi") -> "Xiaomi / Redmi TV: Settings -> Apps -> App management -> TVXueTang, allow auto-start, and set battery saver to “No restrictions”. Newer systems may not have “App management”: as long as “Guard service” and “Start on boot” look normal on this page that's fine - when you need to jump there, tap “Open system settings” below."
            name.contains("changhong") -> "Changhong TV: Settings -> App management -> TVXueTang -> Allow background running"
            name.contains("huawei") || name.contains("honor") -> "Huawei / Honor smart screen: Settings -> Apps -> App launch management -> TVXueTang -> Manual management, allow everything"
            name.contains("sony") -> "Sony TV: Settings -> Apps -> TVXueTang -> Battery -> Unrestricted"
            name.contains("samsung") -> "Samsung TV: Settings -> Apps -> TVXueTang -> Battery -> Unrestricted"
            name.contains("lg") -> "LG TV: Settings -> General -> Apps -> TVXueTang -> Battery -> No restrictions"
            name.contains("philips") -> "Philips TV: Settings -> Apps -> TVXueTang -> Auto-start / Background running, set to Allow"
            name.contains("sharp") -> "Sharp TV: Settings -> App management -> TVXueTang -> Auto-start, set to Allow"
            name.contains("konka") -> "Konka TV: Settings -> Apps -> TVXueTang -> Auto-start, set to Allow"
            name.contains("letv") -> "LeTV: Settings -> App management -> TVXueTang -> Auto-start, set to Allow"
            else -> null
        }
        return when {
            name.contains("xiaomi") || name.contains("redmi") || name.contains("poco") ->
                "Xiaomi / Redmi / POCO phone: Settings -> App settings -> App management -> TVXueTang -> Auto-start; battery saver -> No restrictions"
            name.contains("huawei") || name.contains("honor") ->
                "Huawei / Honor phone: (1) Settings -> Apps -> App launch management -> TVXueTang -> Manual management, allow everything; (2) Settings -> Battery -> More battery settings -> Keep the network connected while sleeping (so it stays reachable with the screen off); (3) pull down the recent-task card and lock it"
            name.contains("oppo") || name.contains("realme") || name.contains("oneplus") ->
                "OPPO / realme / OnePlus: Settings -> Apps -> Auto-start management -> TVXueTang; Battery -> Allow background activity"
            name.contains("vivo") || name.contains("iqoo") ->
                "vivo / iQOO: Settings -> Apps & permissions -> Permission management -> Auto-start -> TVXueTang"
            name.contains("samsung") ->
                "Samsung phone: Settings -> Battery -> Background usage limits -> Never sleeping apps, add TVXueTang"
            name.contains("meizu") ->
                "Meizu phone: Settings -> App management -> Permissions -> Background management -> Allow background running"
            else -> null
        }
    }
}