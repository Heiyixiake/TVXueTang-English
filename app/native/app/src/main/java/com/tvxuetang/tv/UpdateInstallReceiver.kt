package com.tvxuetang.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * 接收系统 PackageInstaller 的安装结果。
 *
 * 安装成功时本应用会被系统替换，进程随即结束，所以成功分支只需要清掉「安装中 / 上次失败原因」；
 * 失败分支把系统的原始原因记进 [Prefs] 和诊断日志，更新页和家长面板都能直接显示，
 * 不用再让家长去猜「是不是网络问题」。
 */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ApkInstaller.ACTION_INSTALL_RESULT) return
        // 安装回调可能单独冷启动进程，仍须落盘结果并清理会话，不能依赖主界面先初始化。
        UpdateDownload.attach(context)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Int.MIN_VALUE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // 系统把「安装确认」交回给我们：必须由这里把确认页拉起来，否则家长只看到转圈
            val confirm = if (android.os.Build.VERSION.SDK_INT >= 33)
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
            GateService.allowInstallPage()
            val targetVer = Updater.cachedInfo(context)?.latest.orEmpty()
            if (confirm != null) {
                try {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(confirm)
                    Updater.onInstallPendingUserAction(version = targetVer)
                    val targetComp = confirm.component?.flattenToShortString() ?: confirm.action.orEmpty()
                    Diag.info("Install", "user confirm page started target=$targetComp")
                    return
                } catch (e: Exception) {
                    Diag.warn("Install", "cannot start confirm page: ${e.javaClass.simpleName}")
                }
            }
            // 拉不起确认页（部分电视限制后台启动界面）：退回交给系统安装器
            if (ApkInstaller.fallbackToView(context)) {
                Updater.onInstallPendingUserAction(version = targetVer)
                Diag.info("Install", "fallback installer started")
            } else {
                val err = ApkInstaller.lastError.ifEmpty { "Can't open the install confirmation screen" }
                Prefs.setUpdateInstallError(context, err)
                Prefs.setUpdateInProgress(context, false)
                Updater.onInstallResult(success = false, message = err)
            }
            return
        }
        if (status == PackageInstaller.STATUS_SUCCESS) {
            Diag.info("Install", "install succeeded")
            Prefs.setUpdateInstallError(context, "")
            Prefs.setUpdateInProgress(context, false)
            Updater.onInstallResult(success = true, message = "Installed successfully")
            return
        }
        val detail = formatInstallFailure(status, message)
        Diag.error("Install", "install failed status=$status message=$message")
        val trimmed = detail.take(300)
        Prefs.setUpdateInstallError(context, trimmed)
        Prefs.setUpdateInProgress(context, false)
        Updater.onInstallResult(success = false, message = trimmed)
    }

    companion object {
        /**
         * 将 PackageInstaller 状态码与底层 message 映射为家长可读的中文提示。
         * 国产电视/手机 ROM 在用户取消或未授权安装时常误报 STATUS_FAILURE_INCOMPATIBLE，
         * 但 message 里带 INSTALL_FAILED_USER_RESTRICTED / INSTALL_CANCELED_BY_USER，
         * 必须优先按 message 根因归类，避免误导成「系统不兼容」。
         */
        internal fun formatInstallFailure(status: Int, message: String): String {
            val clean = message.trim()
            val upper = clean.uppercase(java.util.Locale.US)
            val text = when {
                upper.contains("INSTALL_CANCELED_BY_USER") || upper.contains("USER REJECTED") ->
                    "The install was cancelled or install permission wasn't granted"
                upper.contains("INSTALL_FAILED_USER_RESTRICTED") ->
                    "The system restricts app installs. Allow installing from unknown sources in system settings."
                upper.contains("PERMISSION DENIED") ->
                    "No install permission. Allow installing from unknown sources in system settings first."
                else -> when (status) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> "Waiting for the user to confirm the install"
                    PackageInstaller.STATUS_FAILURE_ABORTED -> "The install was cancelled"
                    PackageInstaller.STATUS_FAILURE_BLOCKED -> "The system blocks installing this app"
                    PackageInstaller.STATUS_FAILURE_CONFLICT -> "The APK conflicts with the installed version"
                    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "The APK isn't compatible with this device's system"
                    PackageInstaller.STATUS_FAILURE_INVALID -> "The APK is invalid or corrupt"
                    PackageInstaller.STATUS_FAILURE_STORAGE -> "There isn't enough storage on the device"
                    else -> "Install failed (status $status)"
                }
            }
            return if (clean.isEmpty()) text else "$text: $clean"
        }
    }
}
