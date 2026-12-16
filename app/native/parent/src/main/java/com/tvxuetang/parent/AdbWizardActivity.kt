package com.tvxuetang.parent

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 家长端「无线 ADB 开启权限」向导：
 * 1. 分品牌 3 步开启 ADB 速查卡；
 * 2. 局域网 5555 并发快扫 + 手动输入 IP / IP:端口；
 * 3. 只做权限配置（悬浮窗 / 无障碍 / 通知使用权 / 使用情况 / 后台运行 / 防卸载），不安装、不替换电视应用；
 * 4. 逐项实时进度反馈，电视弹授权框时高亮提醒「一律允许」，完成后一键直达管理后台。
 */
class AdbWizardActivity : Activity() {
    companion object {
        const val EXTRA_PREFILL_IP = "prefill_ip"
        /** 保留兼容：现在无论传什么值都只做权限配置 */
        const val EXTRA_FIX_ONLY = "fix_only"
    }

    private val worker = Executors.newSingleThreadExecutor()
    private val scanning = AtomicBoolean(false)
    private val running = AtomicBoolean(false)

    private lateinit var views: AdbWizardViews
    private var lastDiscovered: LanNet.DiscoveredDevice? = null

    private val stepOrder = ArrayList<String>()
    private val stepMap = LinkedHashMap<String, TvProvisioner.StepUpdate>()

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(ParentLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ParentDiag.init(this)
        val palette = ParentUi.palette(this)
        ParentUi.applySystemBars(this, palette)

        val prefillIp = intent.getStringExtra(EXTRA_PREFILL_IP).orEmpty().trim()

        views = AdbWizardViews(
            activity = this,
            p = palette,
            prefillIp = prefillIp,
            callbacks = object : AdbWizardViews.Callbacks {
                override fun onBack() = finish()
                override fun onScanAdb() = triggerAdbScan()
                override fun onStartProvisioning() = startProvisioning()
                override fun onOpenConsole() = openDiscoveredConsole()
            }
        )
        setContentView(views.rootView)
        views.renderBrandGuide()
    }

    override fun onResume() {
        super.onResume()
        ParentDebugFab.attach(this, { "parent-adb-wizard" })
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun openDiscoveredConsole() {
        val d = lastDiscovered ?: return
        startActivity(
            Intent(this, DeviceConsoleActivity::class.java)
                .putExtra(DeviceConsoleActivity.EXTRA_DEVICE_ID, d.id)
                .putExtra(DeviceConsoleActivity.EXTRA_DEVICE_NAME, d.name)
                .putExtra(DeviceConsoleActivity.EXTRA_IP, d.ip)
                .putExtra(DeviceConsoleActivity.EXTRA_PORT, d.port)
        )
    }

    private fun triggerAdbScan() {
        if (!scanning.compareAndSet(false, true)) return
        views.setScanningState(scanning = true, statusText = "Scanning…", clearCandidates = true)

        worker.execute {
            val foundMap = LinkedHashMap<String, LanNet.AdbCandidate>()
            val found = try {
                LanNet.scanAdbDevices { cand ->
                    val snapshot = synchronized(foundMap) {
                        foundMap[cand.host] = cand
                        foundMap.values.sortedBy { it.ip }
                    }
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        views.setScanningState(scanning = true, statusText = "Scanning · ${snapshot.size} found")
                        views.renderCandidates(snapshot)
                    }
                }
            } catch (_: Exception) {
                emptyList()
            } finally {
                scanning.set(false)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val status = if (found.isEmpty()) "Nothing found - enter the IP manually" else "${found.size} found"
                views.setScanningState(scanning = false, statusText = status)
                views.renderCandidates(found)
            }
        }
    }

    private fun startProvisioning() {
        val parsed = LanNet.parseManualHost(views.currentIpInput(), LanNet.DEFAULT_ADB_PORT)
        if (parsed == null) {
            Toast.makeText(this, "Enter a valid device IP", Toast.LENGTH_SHORT).show()
            return
        }
        if (!running.compareAndSet(false, true)) return

        stepOrder.clear()
        stepMap.clear()
        lastDiscovered = null
        views.beginProgress()

        worker.execute {
            ParentDiag.info("AdbWizard", "start fix-permissions target=${parsed.host}")
            try {
                val crypto = AdbCrypto.loadOrCreate(this)
                val result = TvProvisioner.provision(
                    ip = parsed.ip.trim('[', ']'),
                    port = parsed.port,
                    mode = TvProvisioner.Mode.FIX_PERMISSIONS_ONLY,
                    apkFile = null,
                    preferredFlavor = null,
                    crypto = crypto,
                    listener = object : TvProvisioner.Listener {
                        override fun onStep(update: TvProvisioner.StepUpdate) {
                            if (update.id == "connect" && update.state == TvProvisioner.StepState.OK) {
                                runOnUiThread { views.setApprovalBannerVisible(false) }
                            }
                            postStep(update)
                        }

                        override fun onWaitingForTvApproval(ip: String) {
                            runOnUiThread { views.setApprovalBannerVisible(true, scroll = true) }
                        }

                        override fun onPushProgress(percent: Int) {
                            // 权限模式不推包，保留回调满足接口
                        }
                    }
                )

                result.discoveredDevice?.let { found ->
                    DeviceStore.recordDiscovered(this, listOf(found))
                }

                ParentDiag.info("AdbWizard", "done success=${result.success} summary=${result.summary.take(160)}")
                runOnUiThread {
                    lastDiscovered = result.discoveredDevice
                    views.showSummary(
                        success = result.success,
                        text = result.summary,
                        showOpenConsole = result.discoveredDevice != null,
                        scroll = true
                    )
                }
            } catch (e: Exception) {
                val msg = e.message ?: "Failed"
                ParentDiag.error("AdbWizard", "failed target=${parsed.host} msg=$msg", e)
                postStep(TvProvisioner.StepUpdate("fatal", "Preparation failed", TvProvisioner.StepState.FAIL, msg))
                runOnUiThread {
                    views.showSummary(success = false, text = msg, showOpenConsole = false)
                }
            } finally {
                running.set(false)
                runOnUiThread { views.renderAction(false) }
            }
        }
    }

    private fun postStep(update: TvProvisioner.StepUpdate) {
        runOnUiThread {
            if (update.id !in stepMap) stepOrder.add(update.id)
            stepMap[update.id] = update
            views.renderSteps(stepOrder, stepMap)
        }
    }
}
