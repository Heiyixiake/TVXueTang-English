package com.tvxuetang.tv

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.KeyEvent
import android.webkit.WebView

/**
 * 首次启动欢迎引导页：
 * 1) 扫码下载家长端（二维码由本地 Web 页 #/welcome 用 qrcode.min.js 渲染，指向本仓库固定 Release 直链）；
 * 2) 在这台电视上配置权限（OnboardingActivity 权限清单）；
 * 3) 直接开始学习（免权限、免密码）；
 * 4) 退出到电视桌面。
 * 页面只展示一次：离开引导（看过二维码 / 去配权限 / 直接学习）后写入 welcome_seen，之后启动直接进主界面。
 */
class WelcomeActivity : Activity() {
    private var web: WebView? = null
    private val remote = RemoteKeys { }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DeviceRuntime.ensure(this)
        window.setBackgroundDrawable(ColorDrawable(TvUi.background(this)))
        val created = WebShell(this).createOrNull(Prefs.localBase(this) + "#/welcome")
        if (created == null) {
            setContentView(
                WebShell.buildUnavailableView(
                    context = this,
                    title = getString(R.string.welcome_webview_missing),
                    onRetry = { recreate() },
                    onExit = { finish() }
                )
            )
            return
        }
        created.addJavascriptInterface(DeviceBridge(this, true, created), "SOTVNative")
        web = created
        setContentView(created)
        created.requestFocus()
    }

    /** 进入「在这台电视上配置权限」；从权限页返回时回到引导页，完成时一起结束 */
    fun openPermissions() {
        startActivityForResult(
            Intent(this, OnboardingActivity::class.java).putExtra(OnboardingActivity.EXTRA_FROM_WELCOME, true),
            REQ_ONBOARDING
        )
    }

    /** 直接开始学习：免权限、免密码，按纯刷题背诵模式进入 */
    fun startStudy() {
        Prefs.setWelcomeSeen(this, true)
        Prefs.setOnboarded(this, true)
        DeviceRuntime.store.saveConfig(org.json.JSONObject().put("supervisionEnabled", false))
        DeviceRuntime.learning.status()
        GateService.hideGates()
        GateService.refreshNow()
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    fun exitToDesktop() {
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_ONBOARDING && resultCode == RESULT_OK) finish()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (MainActivity.isPowerKey(event.keyCode)) return super.dispatchKeyEvent(event)
        val view = web
        if (view != null && DeviceBridge.isTv(this)) {
            return remote.handle(view, event) || super.dispatchKeyEvent(event)
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        web = null
        super.onDestroy()
    }

    companion object {
        private const val REQ_ONBOARDING = 4301
    }
}
